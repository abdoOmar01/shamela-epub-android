package app.shamelaepub.ui

import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shamelaepub.MainActivity
import app.shamelaepub.Settings
import app.shamelaepub.Sharing
import app.shamelaepub.catalog.CatalogStore
import app.shamelaepub.engine.ConversionQueue
import app.shamelaepub.engine.ConversionRepository
import app.shamelaepub.engine.Notifications
import app.shamelaepub.library.ConvertOptions
import app.shamelaepub.library.LibraryStore
import app.shamelaepub.util.ArabicFormat.ar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(
    ui: UiState,
    library: LibraryStore,
    catalog: CatalogStore,
    settings: Settings,
    downloads: ConversionQueue = ConversionRepository,
    /** Queue a book; null options are the saved defaults. */
    onDownload: (bookId: Int, options: ConvertOptions?, fresh: Boolean) -> Unit,
) {
    ShamelaTheme {
        val scope = rememberCoroutineScope()
        val snackbar = remember { SnackbarHostState() }
        val entries by library.entries.collectAsStateWithLifecycle()
        val catalogState by catalog.state.collectAsStateWithLifecycle()
        val downloadState by downloads.state.collectAsStateWithLifecycle()
        val defaults by settings.options.collectAsStateWithLifecycle(initialValue = ConvertOptions())
        val actions = rememberFileActions(ui)
        var tab by ui.tab
        var sheet by ui.sheet
        var showSettings by ui.settings

        LaunchedEffect(Unit) { catalog.ensure() }
        LaunchedEffect(Unit) {
            downloads.finished.collect { done ->
                val single = done.entry.files.singleOrNull()
                // Launched, so that one message on screen doesn't hold up the next book's.
                launch {
                    val result = snackbar.showSnackbar(done.text, if (single != null) "فتح" else "عرض", duration = SnackbarDuration.Long)
                    if (result != SnackbarResult.ActionPerformed) return@launch
                    if (single != null) actions.open(library.file(done.entry, single)) else ui.show(MainActivity.TAB_LIBRARY)
                }
            }
        }
        BackHandler(tab != MainActivity.TAB_SEARCH) { tab = MainActivity.TAB_SEARCH }
        BackHandler(showSettings) { showSettings = false }

        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (!showSettings) {
                    Column {
                        DownloadBar(
                            downloadState,
                            onCancel = downloads::cancel,
                            // Not fresh: pick up what the failed attempt already downloaded.
                            onRetry = { onDownload(it.bookId, it.options, false) },
                            onDismiss = downloads::dismiss,
                        )
                        Tabs(tab) { tab = it }
                    }
                }
            },
        ) { padding ->
            val modifier = Modifier.padding(padding).consumeWindowInsets(padding)
            val screen = if (showSettings) "settings" else tab
            // Keeps each screen's scroll position and state while another one is showing.
            rememberSaveableStateHolder().SaveableStateProvider(screen) {
                when (screen) {
                    "settings" -> SettingsScreen(
                        options = defaults,
                        onOptions = { change -> scope.launch { settings.update(change) } },
                        catalog = catalogState,
                        onReloadCatalog = { catalog.ensure(force = true) },
                        onBack = { showSettings = false },
                        modifier = modifier,
                    )
                    MainActivity.TAB_LIBRARY -> {
                        val context = LocalContext.current
                        LibraryScreen(
                            entries = entries,
                            library = library,
                            actions = actions,
                            onDetails = { sheet = it },
                            onDelete = {
                                library.delete(it.bookId)
                                Notifications.dismiss(context, it.bookId)
                            },
                            onFindBooks = { tab = MainActivity.TAB_SEARCH },
                            modifier = modifier,
                        )
                    }
                    else -> SearchScreen(
                        ui = ui,
                        catalog = catalogState,
                        entries = entries.orEmpty(),
                        downloads = downloadState,
                        onReloadCatalog = { catalog.ensure(force = true) },
                        onPick = { sheet = it },
                        onDownload = { onDownload(it, null, false) },
                        modifier = modifier,
                    )
                }
            }
        }

        sheet?.let { id ->
            val entry = entries?.find { it.bookId == id }
            val book = catalogState.index?.book(id)
            ModalBottomSheet(
                onDismissRequest = { sheet = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            ) {
                BookSheet(
                    title = entry?.title ?: book?.title ?: "كتاب رقم ${ar(id)}",
                    author = entry?.shortAuthor?.ifBlank { null } ?: book?.author.orEmpty(),
                    section = book?.let { catalogState.index?.categoryNames?.get(it.category) },
                    entry = entry,
                    pending = downloadState.isPending(id),
                    defaults = defaults,
                    onOpen = { entry?.let { actions.open(library.files(it).first()) } },
                    onShare = { entry?.let { actions.share(library.files(it), it.title) } },
                    onShowInLibrary = { ui.show(MainActivity.TAB_LIBRARY) },
                    onDownload = { options, fresh ->
                        sheet = null
                        onDownload(id, options, fresh)
                    },
                )
            }
        }
    }
}

@Composable
private fun Tabs(tab: String, onSelect: (String) -> Unit) {
    NavigationBar {
        NavigationBarItem(
            selected = tab == MainActivity.TAB_SEARCH,
            onClick = { onSelect(MainActivity.TAB_SEARCH) },
            icon = { Icon(Icons.Outlined.Search, null) },
            label = { Text("بحث") },
        )
        NavigationBarItem(
            selected = tab == MainActivity.TAB_LIBRARY,
            onClick = { onSelect(MainActivity.TAB_LIBRARY) },
            icon = { Icon(Icons.AutoMirrored.Outlined.LibraryBooks, null) },
            label = { Text("مكتبتي") },
        )
    }
}

/** Outlives the screen, so rotating the phone doesn't cut a copy short. */
private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

@Composable
private fun rememberFileActions(ui: UiState): FileActions {
    val context = LocalContext.current
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Sharing.EPUB)) { uri ->
        val src = ui.pendingSave.value?.let(::File)
        ui.pendingSave.value = null
        if (uri == null) return@rememberLauncherForActivityResult
        val app = context.applicationContext
        saveScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openOutputStream(uri, "wt")!!.use { out -> src!!.inputStream().use { it.copyTo(out) } }
                }.onFailure {
                    // Don't leave an empty or half-written book behind.
                    runCatching { DocumentsContract.deleteDocument(app.contentResolver, uri) }
                }.isSuccess
            }
            toast(app, if (ok) "حُفظت النسخة." else "تعذر حفظ النسخة.")
        }
    }
    return remember(context, saveLauncher) {
        FileActions(
            open = { f ->
                launch(context, Sharing.openIntent(context, f), "لا يوجد تطبيق لقراءة الكتب على هذا الجهاز. ثبّت قارئ EPUB، أو شارك الكتاب إلى كيندل.")
            },
            share = { files, title -> launch(context, Sharing.shareIntent(context, files, title), "لا يوجد تطبيق للمشاركة.") },
            save = { f ->
                ui.pendingSave.value = f.path
                saveLauncher.launch(f.name)
            },
        )
    }
}
