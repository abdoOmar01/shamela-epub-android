package app.shamelaepub.engine

import android.util.Base64
import android.webkit.JavascriptInterface
import app.shamelaepub.library.LibraryFile
import app.shamelaepub.util.FileNames
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

@Serializable
data class BookMeta(
    val id: Int,
    val title: String = "",
    val author: String = "",
    val shortAuthor: String = "",
    val source: String = "network",
    val volumes: Int = 1,
)

/**
 * Receives calls from engine.js (window.AndroidBridge). Methods run on WebView's
 * JavaBridge thread; file output for the current job is written straight to its
 * staging folder, and completion is handed back to ConversionService via [listener].
 */
class EngineBridge(private val listener: Listener) {
    interface Listener {
        fun onEngineReady()
        fun onJobDone(meta: BookMeta, files: List<LibraryFile>)
        fun onJobError(code: String, message: String)
    }

    @Volatile private var staging: File? = null
    private var meta: BookMeta? = null
    private val files = mutableListOf<LibraryFile>()
    private var current: LibraryFile? = null
    private var out: FileOutputStream? = null
    private var failure: Exception? = null

    /** Called by the service before each conversion starts. */
    @Synchronized
    fun begin(stagingDir: File) {
        closeOut()
        staging = stagingDir
        meta = null
        files.clear()
        current = null
        failure = null
    }

    @JavascriptInterface
    fun onReady() = listener.onEngineReady()

    @JavascriptInterface
    fun onProgress(phase: String, done: Int, total: Int) = ConversionRepository.progress(phase, done, total)

    @JavascriptInterface
    fun onTitle(title: String) = ConversionRepository.title(title)

    @JavascriptInterface
    @Synchronized
    fun onMeta(json: String) {
        meta = runCatching { jsonFormat.decodeFromString<BookMeta>(json) }.getOrNull()
    }

    @JavascriptInterface
    @Synchronized
    fun onFileBegin(filename: String, label: String, pages: Int, size: Int) {
        if (failure != null) return
        try {
            val dir = staging ?: error("no job")
            val name = FileNames.unique(filename, label, files.map { it.name }.toSet())
            current = LibraryFile(name = name, label = label, pages = pages, size = size.toLong())
            out = FileOutputStream(File(dir, name))
        } catch (e: Exception) {
            failure = e
        }
    }

    @JavascriptInterface
    @Synchronized
    fun onFileChunk(b64: String) {
        if (failure != null) return
        try {
            out!!.write(Base64.decode(b64, Base64.DEFAULT))
        } catch (e: Exception) {
            failure = e
        }
    }

    @JavascriptInterface
    @Synchronized
    fun onCover(b64: String) {
        val f = current ?: return
        if (failure != null) return
        val name = f.name.removeSuffix(".epub") + ".jpg"
        runCatching {
            File(staging, name).writeBytes(Base64.decode(b64, Base64.DEFAULT))
            current = f.copy(cover = name)
        } // a missing cover is not fatal
    }

    @JavascriptInterface
    @Synchronized
    fun onFileEnd() {
        closeOut()
        current?.let { files += it }
        current = null
    }

    @JavascriptInterface
    fun onDone(count: Int) {
        val (m, list, err) = synchronized(this) { Triple(meta, files.toList(), failure) }
        when {
            err != null -> listener.onJobError("storage", err.message ?: err.toString())
            m == null || list.isEmpty() -> listener.onJobError("other", "no output")
            else -> listener.onJobDone(m, list)
        }
    }

    @JavascriptInterface
    fun onError(code: String, message: String) {
        synchronized(this) { closeOut() }
        listener.onJobError(code, message)
    }

    private fun closeOut() {
        runCatching { out?.close() }
        out = null
    }

    companion object {
        private val jsonFormat = Json { ignoreUnknownKeys = true }
    }
}
