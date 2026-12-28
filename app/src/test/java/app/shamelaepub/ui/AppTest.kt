package app.shamelaepub.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.shamelaepub.MainActivity
import app.shamelaepub.ShamelaApp
import app.shamelaepub.catalog.CatalogBook
import app.shamelaepub.catalog.CatalogData
import app.shamelaepub.catalog.Category
import app.shamelaepub.engine.ConversionJob
import app.shamelaepub.engine.ConversionRepository
import app.shamelaepub.engine.Finished
import app.shamelaepub.library.ConvertOptions
import app.shamelaepub.library.LibraryEntry
import app.shamelaepub.library.LibraryFile
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File

/**
 * Drives the real activity on Robolectric (no network, no WebView: the download service isn't run).
 * Each screen is also drawn to build/screenshots, for looking at.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi")
class AppTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<ShamelaApp>()
    private val downloads = ConversionRepository
    private var scenario: ActivityScenario<MainActivity>? = null

    private val books = listOf(
        CatalogBook(1681, "صحيح البخاري - ط السلطانية", "البخاري", 6),
        CatalogBook(1727, "صحيح مسلم", "مسلم بن الحجاج", 6),
        CatalogBook(735, "شرح صحيح البخاري لابن بطال", "ابن بطال", 7),
        CatalogBook(12014, "رياض الصالحين", "النووي", 6),
        CatalogBook(9942, "الأصول من علم الأصول", "ابن عثيمين", 11),
    ) + (1..60).map { CatalogBook(20000 + it, "كتاب الأربعين رقم $it", "مؤلف", 6) }

    @Before
    fun setUp() {
        val catalog = CatalogData(
            System.currentTimeMillis(),
            listOf(Category(1, "العقيدة"), Category(6, "كتب السنة"), Category(7, "شروح الحديث"), Category(11, "أصول الفقه")),
            books,
        )
        File(app.filesDir, "catalog.json").writeText(Json.encodeToString(catalog))
        resetDownloads()
    }

    @After
    fun tearDown() {
        scenario?.close()
        resetDownloads()
    }

    private fun resetDownloads() {
        downloads.failAll("other")
        downloads.state.value.failures.forEach(downloads::dismiss)
    }

    private fun addToLibrary(id: Int, title: String, author: String, parts: Int = 1): LibraryEntry {
        val dir = app.library.stagingDir(id)
        val files = (1..parts).map { n ->
            val name = "$id-$n.epub"
            File(dir, name).writeBytes(ByteArray(300_000))
            LibraryFile(name, if (parts > 1) "ج $n" else "", 412, 300_000)
        }
        val e = LibraryEntry(id, title, author, author, parts, System.currentTimeMillis(), ConvertOptions(), files)
        app.library.commit(dir, e)
        return e
    }

    private fun start(intent: Intent = Intent(app, MainActivity::class.java)) {
        scenario = ActivityScenario.launch(intent)
        rule.waitUntil(10_000) { app.catalog.state.value.index != null && app.library.entries.value != null }
        rule.waitForIdle()
    }

    private fun waitForText(text: String) = rule.waitUntil(10_000) {
        rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    /** [dialog]: also draw the sheet on top, which is a window of its own that captureToImage leaves out. */
    private fun shot(name: String, dialog: Boolean = false) {
        rule.waitForIdle()
        val main = rule.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap()
        val image = main.copy(Bitmap.Config.ARGB_8888, true)
        if (dialog) rule.runOnUiThread { ShadowDialog.getLatestDialog().window!!.decorView.draw(Canvas(image)) }
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private val field get() = rule.onNode(hasSetTextAction())

    @Test
    fun searchThenOpenTheBookSheet() {
        start()
        waitForText("ابحث في ٦٥ كتابًا")
        shot("search-empty")
        field.performTextInput("بخاري")
        waitForText("صحيح البخاري - ط السلطانية")
        shot("search-results")
        rule.onNodeWithText("صحيح البخاري - ط السلطانية").performClick()
        waitForText("خيارات التنزيل")
        rule.onNodeWithText("خيارات التنزيل").performClick()
        waitForText("حذف التشكيل")
        shot("sheet", dialog = true)
        // A choice made in the sheet shows in its summary.
        rule.onNodeWithText("حذف التشكيل").performClick()
        waitForText("بأرقام الصفحات، بلا تشكيل")
    }

    @Test
    fun aPastedLinkIsTheFirstResult() {
        start()
        field.performTextInput("https://shamela.ws/book/9942/5#p1")
        waitForText("الأصول من علم الأصول")
        shot("search-link")
        field.performTextReplacement("https://shamela.ws/book/555")
        waitForText("كتاب رقم ٥٥٥") // not on the list, but can still be downloaded
        field.performTextReplacement("https://example.com/book/9942")
        waitForText("هذا ليس رابط كتاب")
        shot("search-bad-link")
        field.performTextReplacement("قققق")
        waitForText("لا توجد نتائج")
    }

    @Test
    fun rotationKeepsTheSearch() {
        start()
        rule.onNodeWithText("كتب السنة").performClick()
        field.performTextInput("صحيح")
        waitForText("صحيح مسلم")
        scenario!!.recreate()
        waitForText("صحيح مسلم")
        assertTrue(rule.onAllNodesWithText("شرح صحيح البخاري لابن بطال").fetchSemanticsNodes().isEmpty()) // other section
        rule.onNodeWithText("مكتبتي").performClick()
        waitForText("مكتبتك فارغة")
        shot("library-empty")
        scenario!!.recreate()
        waitForText("مكتبتك فارغة")
    }

    @Test
    @Config(fontScale = 1.3f)
    fun isArabicOnAnEnglishPhoneAndKeepsItsTextSize() {
        start()
        rule.onNodeWithText("ورّاق").assertExists()
        scenario!!.onActivity {
            assertEquals("en", app.resources.configuration.locales[0].language)
            assertEquals("ar", it.resources.configuration.locales[0].language)
            assertEquals(View.LAYOUT_DIRECTION_RTL, it.resources.configuration.layoutDirection)
            assertEquals(1.3f, it.resources.configuration.fontScale)
            assertEquals("إغلاق الورقة", it.getString(androidx.compose.ui.R.string.close_sheet))
        }
    }

    @Test
    fun backGoesToSearchFirst() {
        start()
        rule.onNodeWithText("مكتبتي").performClick()
        waitForText("مكتبتك فارغة")
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitForText("ابحث في")
    }

    @Test
    fun libraryShowsBooksAndTheirParts() {
        addToLibrary(12014, "رياض الصالحين", "النووي")
        addToLibrary(1681, "صحيح البخاري - ط السلطانية", "البخاري", parts = 3)
        start()
        rule.onNodeWithText("مكتبتي").performClick()
        waitForText("رياض الصالحين")
        rule.onNodeWithText("عرض الأجزاء").performClick()
        waitForText("ج 3")
        shot("library")
    }

    @Test
    fun sheetOfADownloadedBook() {
        addToLibrary(12014, "رياض الصالحين", "النووي")
        start()
        field.performTextInput("رياض")
        waitForText("رياض الصالحين")
        rule.onNodeWithText("رياض الصالحين").performClick()
        waitForText("إعادة التنزيل بهذه الخيارات")
        shot("sheet-downloaded", dialog = true)
    }

    @Test
    fun downloadsShowProgressQueueAndFailures() {
        start()
        fun job(i: Int) = ConversionJob(books[i].id, ConvertOptions(), title = books[i].title)
        downloads.enqueue(job(3)); downloads.enqueue(job(0)); downloads.enqueue(job(1))
        downloads.startNext()
        downloads.progress("pages", 600, 1000)
        waitForText("٦٠٠ من ١٠٠٠")
        waitForText("في الانتظار: كتابان")
        shot("downloading")
        rule.onNodeWithText("جارٍ تنزيل الصفحات", substring = true).performClick()
        waitForText("صحيح مسلم")
        shot("queue", dialog = true)
        rule.runOnIdle { downloads.cancel(job(1)) }
        rule.runOnIdle { downloads.cancel(job(0)) }
        downloads.fail("offline")
        waitForText("لا يوجد اتصال بالإنترنت")
        shot("failed")
        rule.onNodeWithContentDescription("إخفاء").performClick()
        rule.waitUntil { downloads.state.value.failures.isEmpty() }
    }

    @Test
    fun aFinishedBookIsAnnounced() {
        start()
        val entry = addToLibrary(1727, "صحيح مسلم", "مسلم")
        downloads.complete(Finished(entry, "network", false))
        waitForText("«صحيح مسلم» جاهز في مكتبتك.")
        shot("finished")
    }

    @Test
    fun settingsOpenAndClose() {
        start()
        rule.onNodeWithContentDescription("الإعدادات").performClick()
        waitForText("خيارات التنزيل المعتادة")
        shot("settings")
        rule.onNodeWithContentDescription("رجوع").performClick()
        waitForText("ابحث في")
    }

    @Test
    fun sharedTextIsLookedUp() {
        start(Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "رياض الصالحين"))
        waitForText("النووي")
    }

    @Test
    fun aSharedLinkIsQueuedButNotAgainFromRecents() {
        val share = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND)
            .putExtra(Intent.EXTRA_TEXT, "كتاب https://shamela.ws/book/9942")
        start(share)
        rule.waitUntil(10_000) { downloads.state.value.isPending(9942) }
        scenario!!.close()
        resetDownloads()
        start(Intent(share).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
        assertEquals(null, downloads.state.value.current)
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp-night-xhdpi")
    fun darkTheme() {
        addToLibrary(12014, "رياض الصالحين", "النووي")
        start()
        downloads.enqueue(ConversionJob(1727, ConvertOptions(), title = "صحيح مسلم"))
        downloads.startNext()
        downloads.progress("pages", 300, 1000)
        rule.onNodeWithText("كتب السنة").performClick()
        waitForText("رياض الصالحين")
        shot("dark-search")
        rule.onNodeWithText("رياض الصالحين").performClick()
        waitForText("خيارات التنزيل")
        shot("dark-sheet", dialog = true)
    }
}
