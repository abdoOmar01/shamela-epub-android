package app.shamelaepub.engine

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.os.Looper
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import app.shamelaepub.ShamelaApp
import app.shamelaepub.library.ConvertOptions
import app.shamelaepub.library.LibraryFile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import java.io.File
import java.util.concurrent.TimeUnit

/** The service with a stand-in for the engine: Robolectric's WebView runs no JavaScript, so the tests report back for it. */
@RunWith(RobolectricTestRunner::class)
class ConversionServiceTest {
    private val app = ApplicationProvider.getApplicationContext<ShamelaApp>()
    private val q = ConversionRepository
    private val s get() = q.state.value
    private lateinit var controller: ServiceController<ConversionService>
    private val service get() = controller.get()
    private val meta = BookMeta(1, title = "كتاب", volumes = 1)
    private var destroyed = false

    private fun staging() = File(app.filesDir, "library").listFiles { f -> f.name.startsWith(".staging") }.orEmpty().toList()
    private fun results() = shadowOf(app.getSystemService(NotificationManager::class.java)).activeNotifications.filter { it.tag != null }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!condition()) {
            idle()
            assertTrue("timed out: $what; $s", System.currentTimeMillis() < end)
            Thread.sleep(5)
        }
    }

    private fun enqueue(vararg ids: Int) = ids.forEach { q.enqueue(ConversionJob(it, ConvertOptions())) }

    private fun start() {
        controller = Robolectric.buildService(ConversionService::class.java, Intent(app, ConversionService::class.java))
        controller.create().startCommand(0, 1)
        idle()
    }

    /** The engine is up and has begun on this book. */
    private fun waitUntilConverting(id: Int) =
        waitFor("converting $id") { s.running?.job?.bookId == id && service.engineBusy }

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        clear()
        // FileProvider remembers the first test's files folder, and each test has its own.
        val cache = FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }
        (cache.get(null) as MutableMap<*, *>).clear()
    }

    @After
    fun tearDown() {
        if (!destroyed) controller.destroy()
        clear()
    }

    private fun clear() {
        q.failAll("other")
        s.failures.forEach(q::dismiss)
    }

    @Test
    fun worksThroughTheQueueThenStops() {
        enqueue(1, 2)
        start()
        assertNull(s.running) // the engine isn't up yet
        service.onEngineReady()
        waitUntilConverting(1)
        service.onJobDone(meta, listOf(LibraryFile("a.epub")))
        waitUntilConverting(2)
        assertFalse(shadowOf(service).isStoppedBySelf)
        service.onJobError("not_found", "")
        waitFor("stopped") { shadowOf(service).isStoppedBySelf }
        assertNull(s.current)
        assertEquals("not_found", s.failures.single().code)
        waitFor("saved") { app.library.entries.value.orEmpty().map { it.bookId } == listOf(1) }
        // One result each, not one overwriting the other.
        assertEquals(setOf("book-1", "book-2"), results().map { it.tag }.toSet())
        waitFor("no leftovers") { staging().isEmpty() }
    }

    @Test
    fun aCancelPressedWhileTheBookIsBeingBuiltIsHonoured() {
        enqueue(1, 2)
        start()
        service.onEngineReady()
        waitUntilConverting(1)
        q.cancelCurrent()
        service.onJobDone(meta, listOf(LibraryFile("a.epub"))) // the engine couldn't stop in time
        waitUntilConverting(2)
        assertTrue(s.failures.isEmpty())
        assertTrue(app.library.entries.value.orEmpty().none { it.bookId == 1 })
    }

    @Test
    fun cancellingTheOnlyBookStopsTheService() {
        enqueue(1)
        start()
        q.cancelCurrent() // before the engine is up
        waitFor("stopped") { shadowOf(service).isStoppedBySelf }
        assertNull(s.current)
        assertTrue(s.failures.isEmpty())
    }

    @Test
    fun theSystemTimeLimitLeavesNothingRunning() {
        enqueue(1, 2)
        start()
        service.onEngineReady()
        waitUntilConverting(1)
        service.onTimeout(1, 1)
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertNull(s.current)
        assertEquals(listOf("time_limit", "time_limit"), s.failures.map { it.code })
    }

    @Test
    fun beingDestroyedLeavesNothingRunning() {
        enqueue(1)
        start()
        service.onEngineReady()
        waitUntilConverting(1)
        controller.destroy()
        destroyed = true
        assertNull(s.current)
        assertEquals("interrupted", s.failures.single().code)
    }

    @Test
    fun anEngineThatDiesCostsOneBookAndARepeatStopsTheQueue() {
        enqueue(1, 2, 3)
        start()
        shadowOf(Looper.getMainLooper()).idleFor(21, TimeUnit.SECONDS) // never reported ready
        assertEquals(listOf(1), s.failures.map { it.job.bookId })
        assertFalse(shadowOf(service).isStoppedBySelf)
        service.onEngineReady() // the new engine works
        waitUntilConverting(2)
        assertEquals(listOf(3), s.waiting.map { it.bookId })
        service.onJobDone(meta.copy(id = 2), listOf(LibraryFile("a.epub")))
        waitUntilConverting(3)
    }

    @Test
    fun anEngineThatNeverStartsGivesUp() {
        enqueue(1, 2, 3)
        start()
        repeat(2) { shadowOf(Looper.getMainLooper()).idleFor(21, TimeUnit.SECONDS) }
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertNull(s.current)
        assertEquals(3, s.failures.size)
    }
}
