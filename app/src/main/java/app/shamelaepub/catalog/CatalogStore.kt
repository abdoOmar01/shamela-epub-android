package app.shamelaepub.catalog

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/**
 * The list of shamela.ws books (title, author, section, id), built from the site's public
 * section pages, kept on disk and refreshed weekly. Searching it needs no network.
 */
class CatalogStore(private val file: File, private val fetcher: CatalogFetcher = CatalogFetcher()) {
    data class State(
        val index: SearchIndex? = null,
        /** Non-null while downloading: sections fetched so far / total. */
        val loading: Pair<Int, Int>? = null,
        /** The last download failed. Search still works when there is an [index]. */
        val error: String? = null,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var job: Job? = null

    /** Load the saved catalog, and download it if there is none or it is over a week old (or [force]). */
    @Synchronized
    fun ensure(force: Boolean = false) {
        if (job?.isActive == true) return
        job = scope.launch {
            if (_state.value.index == null) {
                load()?.let { _state.value = State(index = SearchIndex(it)) }
            }
            val current = _state.value.index?.data
            val stale = current == null || System.currentTimeMillis() - current.fetchedAt > MAX_AGE_MS
            if (force || stale) refresh()
        }
    }

    private fun load(): CatalogData? = runCatching { json.decodeFromString<CatalogData>(file.readText()) }
        .onFailure { if (file.exists()) Log.w(TAG, "unreadable catalog", it) }
        .getOrNull()

    private suspend fun refresh() {
        _state.update { it.copy(loading = 0 to 0, error = null) }
        try {
            val data = fetcher.download { done, total -> _state.update { s -> s.copy(loading = maxOf(done, s.loading?.first ?: 0) to total) } }
            val tmp = File(file.path + ".tmp")
            tmp.writeText(json.encodeToString(data))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
            _state.value = State(index = SearchIndex(data))
        } catch (e: Exception) {
            Log.w(TAG, "catalog download failed", e)
            _state.update {
                it.copy(
                    loading = null,
                    error = if (e is IOException) "تعذر الاتصال بالمكتبة الشاملة لتنزيل قائمة الكتب. تحقق من الإنترنت." else "تعذر تنزيل قائمة الكتب: ${e.message}",
                )
            }
        }
    }

    companion object {
        private const val TAG = "CatalogStore"
        private const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
        private val json = Json { ignoreUnknownKeys = true }
    }
}
