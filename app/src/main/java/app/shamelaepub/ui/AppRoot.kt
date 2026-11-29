package app.shamelaepub.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shamelaepub.MainActivity
import app.shamelaepub.Settings
import app.shamelaepub.Sharing
import app.shamelaepub.catalog.CatalogStore
import app.shamelaepub.engine.ConversionRepository
import app.shamelaepub.util.UrlParser
import app.shamelaepub.library.LibraryStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** UI state that intents (shared links, notification taps) can change from MainActivity. */
class UiState {
    val tab = mutableStateOf(MainActivity.TAB_CONVERT)
    val url = mutableStateOf("")
    val inputError = mutableStateOf<String?>(null)
    val searchQuery = mutableStateOf("")
}

/** What a file card can do with an EPUB in the library. */
class FileActions(
    val open: (File) -> Unit,
    val share: (List<File>, String) -> Unit,
    val save: (File) -> Unit,
)

@Composable
fun AppRoot(
    ui: UiState,
    library: LibraryStore,
    catalog: CatalogStore,
    settings: Settings,
    onConvert: (bookId: Int, fresh: Boolean) -> Unit,
) {
    ShamelaTheme {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val entries by library.entries.collectAsStateWithLifecycle()
        val pendingSave = remember { mutableStateOf<File?>(null) }
        val saveLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument(Sharing.EPUB),
        ) { uri ->
            val src = pendingSave.value
            pendingSave.value = null
            if (uri == null || src == null) return@rememberLauncherForActivityResult
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)!!.use { out -> src.inputStream().use { it.copyTo(out) } }
                    }.isSuccess
                }
                toast(context, if (ok) "حُفظ الملف." else "تعذر حفظ الملف.")
            }
        }
        val actions = remember {
            FileActions(
                open = { f -> launch(context) { context.startActivity(Sharing.openIntent(context, f)) } },
                share = { fs, title -> launch(context) { context.startActivity(Sharing.shareIntent(context, fs, title)) } },
                save = { f ->
                    pendingSave.value = f
                    saveLauncher.launch(f.name)
                },
            )
        }

        Scaffold(
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = ui.tab.value == MainActivity.TAB_SEARCH,
                        onClick = { ui.tab.value = MainActivity.TAB_SEARCH },
                        icon = { Icon(Icons.Outlined.Search, null) },
                        label = { Text("بحث") },
                    )
                    NavigationBarItem(
                        selected = ui.tab.value == MainActivity.TAB_CONVERT,
                        onClick = { ui.tab.value = MainActivity.TAB_CONVERT },
                        icon = { Icon(Icons.Outlined.Transform, null) },
                        label = { Text("تحويل") },
                    )
                    NavigationBarItem(
                        selected = ui.tab.value == MainActivity.TAB_LIBRARY,
                        onClick = { ui.tab.value = MainActivity.TAB_LIBRARY },
                        icon = { Icon(Icons.AutoMirrored.Outlined.MenuBook, null) },
                        label = { Text("المكتبة") },
                    )
                }
            },
        ) { padding ->
            val modifier = Modifier.padding(padding)
            when (ui.tab.value) {
                MainActivity.TAB_SEARCH -> SearchScreen(
                    catalog = catalog,
                    queryState = ui.searchQuery,
                    entries = entries,
                    onPick = { id ->
                        ui.url.value = UrlParser.bookUrl(id)
                        ui.inputError.value = null
                        ui.tab.value = MainActivity.TAB_CONVERT
                    },
                    onConvertNow = { id ->
                        ui.url.value = UrlParser.bookUrl(id)
                        ui.inputError.value = null
                        ui.tab.value = MainActivity.TAB_CONVERT
                        ConversionRepository.clear()
                        onConvert(id, false)
                    },
                    modifier = modifier,
                )
                MainActivity.TAB_LIBRARY -> LibraryScreen(
                    entries = entries,
                    library = library,
                    actions = actions,
                    onReconvert = { id ->
                        ui.url.value = UrlParser.bookUrl(id)
                        ui.tab.value = MainActivity.TAB_CONVERT
                    },
                    modifier = modifier,
                )
                else -> ConvertScreen(
                    ui = ui,
                    library = library,
                    settings = settings,
                    actions = actions,
                    onConvert = onConvert,
                    modifier = modifier,
                )
            }
        }
    }
}

private fun launch(context: Context, block: () -> Unit) {
    try {
        block()
    } catch (e: ActivityNotFoundException) {
        toast(context, "لا يوجد تطبيق يفتح ملفات EPUB على هذا الجهاز.")
    }
}

fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
