package app.shamelaepub

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import app.shamelaepub.engine.ConversionJob
import app.shamelaepub.engine.ConversionService
import app.shamelaepub.ui.AppRoot
import app.shamelaepub.ui.UiState
import app.shamelaepub.util.UrlParser
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app get() = application as ShamelaApp
    private val ui = UiState()
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppRoot(
                ui = ui,
                library = app.library,
                catalog = app.catalog,
                settings = app.settings,
                onConvert = ::convert,
            )
        }
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** A shamela link shared to the app, or opened with it, starts a conversion right away. */
    private fun handleIntent(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_TAB)?.let { ui.tab.value = it }
        val text = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        } ?: return
        val id = UrlParser.parseBookId(text)
        ui.tab.value = TAB_CONVERT
        if (id == null) {
            if (intent.action == Intent.ACTION_SEND && !text.contains("://")) {
                // Shared text that isn't a link (e.g. a book title selected in another app): look it up.
                ui.searchQuery.value = text.trim().take(200)
                ui.tab.value = TAB_SEARCH
            } else {
                ui.url.value = text.trim()
                ui.inputError.value = INVALID_URL
            }
            return
        }
        ui.url.value = UrlParser.bookUrl(id)
        convert(id, fresh = false)
    }

    private fun convert(bookId: Int, fresh: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        ui.inputError.value = null
        lifecycleScope.launch {
            ConversionService.enqueue(this@MainActivity, ConversionJob(bookId, app.settings.current(), fresh))
        }
    }

    companion object {
        const val EXTRA_TAB = "tab"
        const val TAB_CONVERT = "convert"
        const val TAB_LIBRARY = "library"
        const val TAB_SEARCH = "search"
        const val INVALID_URL = "الرابط غير صحيح. مثال: https://shamela.ws/book/9942"
    }
}
