package app.shamelaepub.library

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

@Serializable
data class ConvertOptions(
    val pageMarkers: Boolean = true,
    val noTashkeel: Boolean = false,
    val splitVolumes: Boolean = false,
    val breakAfterNotes: Boolean = false,
)

@Serializable
data class LibraryFile(
    val name: String,
    val label: String = "",
    val pages: Int = 0,
    val size: Long = 0,
    val cover: String? = null,
)

@Serializable
data class LibraryEntry(
    val bookId: Int,
    val title: String,
    val author: String = "",
    val shortAuthor: String = "",
    val volumes: Int = 1,
    val createdAt: Long,
    val options: ConvertOptions = ConvertOptions(),
    val files: List<LibraryFile> = emptyList(),
) {
    val displayTitle get() = if (shortAuthor.isNotBlank()) "$title — $shortAuthor" else title
}

/**
 * Downloaded books, one folder per book under [root]/<bookId>/ holding the EPUB file(s),
 * their covers and a meta.json. Downloading a book again replaces its folder.
 *
 * Functions that touch the disk block, except [delete] and [discard], which work in the background.
 */
class LibraryStore(
    private val root: File,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val _entries = MutableStateFlow<List<LibraryEntry>?>(null)

    /** Newest first; null until the library has been read from disk. */
    val entries: StateFlow<List<LibraryEntry>?> = _entries.asStateFlow()

    init {
        root.mkdirs()
        // Listed now, before any new download can add its own folder to the leftovers.
        val leftovers = root.listFiles { f -> f.name.startsWith(".") }.orEmpty().toList()
        scope.launch {
            recover(leftovers)
            refresh()
        }
    }

    /** Clean up after a process that died mid-download, or mid-[commit]. */
    @Synchronized
    private fun recover(leftovers: List<File>) {
        for (dir in leftovers) {
            if (dir.name.startsWith(BACKUP)) {
                val target = File(root, dir.name.removePrefix(BACKUP).substringBefore('-'))
                if (!target.exists() && dir.renameTo(target)) continue
            }
            dir.deleteRecursively()
        }
    }

    @Synchronized
    fun refresh() {
        _entries.value = root.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
            .orEmpty()
            .mapNotNull { dir ->
                runCatching { json.decodeFromString<LibraryEntry>(File(dir, META).readText()) }.getOrNull()
            }
            .sortedByDescending { it.createdAt }
    }

    private fun bookDir(bookId: Int) = File(root, bookId.toString())

    fun file(entry: LibraryEntry, f: LibraryFile) = File(bookDir(entry.bookId), f.name)

    fun files(entry: LibraryEntry) = entry.files.map { file(entry, it) }

    fun cover(entry: LibraryEntry, f: LibraryFile): File? = f.cover?.let { File(bookDir(entry.bookId), it) }

    /** A fresh staging folder for a download in progress. */
    fun stagingDir(bookId: Int): File = File(root, "$STAGING$bookId-${System.nanoTime()}").apply {
        if (!mkdirs()) throw IOException("could not create $name")
    }

    /** Throw away a staging folder. */
    fun discard(staging: File) {
        scope.launch { staging.deleteRecursively() }
    }

    /**
     * Replace the book's folder with a finished staging folder and record its metadata.
     * If anything fails, the copy that was there before stays.
     */
    @Synchronized
    fun commit(staging: File, entry: LibraryEntry) {
        val target = bookDir(entry.bookId)
        val backup = File(root, "$BACKUP${entry.bookId}-${System.nanoTime()}")
        try {
            File(staging, META).writeText(json.encodeToString(entry))
            if (target.exists() && !target.renameTo(backup)) throw IOException("could not replace ${target.name}")
            if (!staging.renameTo(target)) throw IOException("could not save ${target.name}")
        } catch (e: Exception) {
            if (backup.exists()) backup.renameTo(target)
            staging.deleteRecursively()
            throw e
        }
        backup.deleteRecursively()
        refresh()
    }

    fun delete(bookId: Int) {
        _entries.value = _entries.value?.filterNot { it.bookId == bookId } // gone from the list at once
        scope.launch {
            synchronized(this@LibraryStore) {
                bookDir(bookId).deleteRecursively()
                refresh()
            }
        }
    }

    companion object {
        private const val META = "meta.json"
        private const val STAGING = ".staging-"
        private const val BACKUP = ".old-"
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
