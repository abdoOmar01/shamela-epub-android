package app.shamelaepub.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatTest {
    @Test
    fun countsFollowArabicGrammar() {
        fun files(n: Int) = ArabicFormat.count(n, ArabicFormat.FILE)
        assertEquals("ملف واحد", files(1))
        assertEquals("ملفان", files(2))
        assertEquals("٣ ملفات", files(3))
        assertEquals("١٠ ملفات", files(10))
        assertEquals("١١ ملفًا", files(11))
        assertEquals("٩٩ ملفًا", files(99))
        assertEquals("١٠٠ ملف", files(100))
        assertEquals("١٠٢ ملف", files(102))
        assertEquals("١٠٣ ملفات", files(103))
        assertEquals("٠ ملف", files(0))
    }

    @Test
    fun longArabicNamesFitTheFileSystemAndKeepTheirVolume() {
        // What the JS core produces at most: 120 characters, plus the volume.
        val name = "ص".repeat(120) + " - ج ١٠٠.epub"
        assertTrue(name.toByteArray().size > 255)
        val fitted = FileNames.unique(name, "ج ١٠٠", emptySet())
        assertTrue(fitted.toByteArray().size <= FileNames.MAX_BYTES)
        assertTrue(fitted.endsWith("ص - ج ١٠٠.epub"))
    }

    @Test
    fun shortNamesStayAndRepeatedOnesAreNumbered() {
        val name = "صحيح مسلم - ج ١.epub"
        assertEquals(name, FileNames.unique(name, "ج ١", emptySet()))
        assertEquals("صحيح مسلم - ج ١ (2).epub", FileNames.unique(name, "ج ١", setOf(name)))
        assertEquals("a (3).epub", FileNames.unique("a.epub", "", setOf("a.epub", "a (2).epub")))
    }

    @Test
    fun cuttingNeverSplitsACharacter() {
        val fitted = FileNames.unique("😀😀😀.epub", "", emptySet(), maxBytes = 14)
        assertEquals("😀😀.epub", fitted)
    }

    @Test
    fun tellsLinksFromBookNames() {
        assertTrue(UrlParser.looksLikeLink("https://example.com/x"))
        assertTrue(UrlParser.looksLikeLink("Shamela.ws/author/5"))
        assertFalse(UrlParser.looksLikeLink("صحيح البخاري"))
        assertNull(UrlParser.parseBookId("https://shamela.ws/book/0"))
    }
}
