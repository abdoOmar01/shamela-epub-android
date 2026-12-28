package app.shamelaepub.library

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LibraryStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val root get() = tmp.root
    // Unconfined: background work runs straight away.
    private fun store() = LibraryStore(root, CoroutineScope(Dispatchers.Unconfined))

    private fun entry(id: Int, title: String = "ك", at: Long = 1) =
        LibraryEntry(id, title, createdAt = at, files = listOf(LibraryFile("a.epub")))

    private fun LibraryStore.add(e: LibraryEntry, content: String = "x") {
        val dir = stagingDir(e.bookId)
        File(dir, "a.epub").writeText(content)
        commit(dir, e)
    }

    @Test
    fun keepsBooksAcrossLaunchesNewestFirst() {
        store().apply { add(entry(1, at = 1)); add(entry(2, at = 2)) }
        val s = store()
        assertEquals(listOf(2, 1), s.entries.value!!.map { it.bookId })
        assertTrue(s.files(s.entries.value!![0]).single().exists())
    }

    @Test
    fun downloadingAgainReplacesTheBook() {
        val s = store()
        s.add(entry(1), "old"); s.add(entry(1, "جديد"), "new")
        assertEquals("جديد", s.entries.value!!.single().title)
        assertEquals("new", s.files(s.entries.value!!.single()).single().readText())
        assertEquals(listOf("1"), root.list()!!.toList())
    }

    @Test
    fun aFailedSaveKeepsTheOldCopy() {
        val s = store()
        s.add(entry(1), "old")
        try {
            s.commit(File(root, ".staging-gone"), entry(1, "جديد"))
            fail()
        } catch (_: Exception) {}
        s.refresh()
        assertEquals("old", s.files(s.entries.value!!.single()).single().readText())
    }

    @Test
    fun startupClearsLeftoversAndRestoresAnInterruptedReplacement() {
        store().add(entry(1), "old")
        File(root, "1").renameTo(File(root, ".old-1-99")) // died between the two renames
        File(root, ".staging-2").mkdirs()
        val s = store()
        assertEquals("old", s.files(s.entries.value!!.single()).single().readText())
        assertEquals(listOf("1"), root.list()!!.toList())
    }

    @Test
    fun deletes() {
        val s = store()
        s.add(entry(1))
        s.delete(1)
        assertTrue(s.entries.value!!.isEmpty())
        assertFalse(File(root, "1").exists())
    }
}
