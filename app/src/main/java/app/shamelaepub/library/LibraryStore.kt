package app.shamelaepub.library

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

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
 * Converted books, one folder per book under filesDir/library/<bookId>/ holding the
 * EPUB file(s), their covers and a meta.json. Converting a book again replaces its folder.
 */
class LibraryStore(context: Context) {
    val root: File = File(context.filesDir, "library").apply { mkdirs() }
    private val _entries = MutableStateFlow<List<LibraryEntry>>(emptyList())
    val entries: StateFlow<List<LibraryEntry>> = _entries.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _entries.value = root.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
            .orEmpty()
            .mapNotNull { dir ->
                runCatching { json.decodeFromString<LibraryEntry>(File(dir, META).readText()) }.getOrNull()
            }
            .sortedByDescending { it.createdAt }
    }

    fun bookDir(bookId: Int) = File(root, bookId.toString())

    fun file(entry: LibraryEntry, f: LibraryFile) = File(bookDir(entry.bookId), f.name)

    fun cover(entry: LibraryEntry, f: LibraryFile): File? = f.cover?.let { File(bookDir(entry.bookId), it) }

    /** A fresh staging folder for a conversion in progress. */
    fun stagingDir(bookId: Int): File = File(root, ".staging-$bookId").apply {
        deleteRecursively()
        mkdirs()
    }

    /** Replace the book's folder with a finished staging folder and record its metadata. */
    fun commit(staging: File, entry: LibraryEntry): LibraryEntry {
        File(staging, META).writeText(json.encodeToString(entry))
        val target = bookDir(entry.bookId)
        target.deleteRecursively()
        if (!staging.renameTo(target)) {
            staging.copyRecursively(target, overwrite = true)
            staging.deleteRecursively()
        }
        refresh()
        return entry
    }

    fun delete(bookId: Int) {
        bookDir(bookId).deleteRecursively()
        refresh()
    }

    companion object {
        private const val META = "meta.json"
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
