package app.shamelaepub

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.shamelaepub.engine.ConversionJob
import app.shamelaepub.engine.ConversionService
import app.shamelaepub.library.ConvertOptions
import app.shamelaepub.ui.AppRoot
import app.shamelaepub.ui.UiState
import app.shamelaepub.util.UrlParser
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val app get() = application as ShamelaApp
    private val ui = UiState()
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    /**
     * The app is Arabic whatever the phone's language. This makes the libraries' own strings Arabic
     * too, such as the labels a screen reader speaks for sheets and progress bars.
     */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        applyOverrideConfiguration(Configuration().apply {
            setLocale(Locale.forLanguageTag("ar"))
            fontScale = 0f // "not set": keep the user's text size
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let(ui::restore)
        enableEdgeToEdge()
        setContent {
            AppRoot(
                ui = ui,
                library = app.library,
                catalog = app.catalog,
                settings = app.settings,
                onDownload = ::download,
            )
        }
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        ui.save(outState)
    }

    override fun onStart() {
        super.onStart()
        visible = true
    }

    override fun onStop() {
        visible = false
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** A shamela link shared to the app, or opened with it, starts a download right away. */
    private fun handleIntent(intent: Intent?) {
        intent ?: return
        // Reopened from Recents: Android hands over the old intent again, which was dealt with back then.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.getStringExtra(EXTRA_TAB)?.let { ui.show(it) }
        val text = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }?.trim() ?: return
        ui.show(TAB_SEARCH)
        val id = UrlParser.parseBookId(text)
        if (id != null) {
            download(id, null, fresh = false)
        } else {
            // A book title selected in another app, or a link the search screen will call wrong.
            ui.category.value = null
            ui.query.value = text.take(200)
        }
    }

    /** Queue a book. [options] null means the saved defaults. */
    private fun download(bookId: Int, options: ConvertOptions?, fresh: Boolean) {
        val title = app.library.entries.value?.find { it.bookId == bookId }?.title
            ?: app.catalog.state.value.index?.book(bookId)?.title
        lifecycleScope.launch {
            val job = ConversionJob(bookId, options ?: app.settings.current(), fresh, title.orEmpty())
            ConversionService.enqueue(this@MainActivity, job)
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                app.settings.shouldAskForNotifications()
            ) {
                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    companion object {
        const val EXTRA_TAB = "tab"
        const val TAB_SEARCH = "search"
        const val TAB_LIBRARY = "library"

        /** Whether the app is on screen, where results show up without a notification. */
        @Volatile
        var visible = false
            private set
    }
}
