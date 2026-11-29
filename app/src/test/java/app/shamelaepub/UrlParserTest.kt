package app.shamelaepub

import app.shamelaepub.util.ArabicFormat
import app.shamelaepub.util.UrlParser.parseBookId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UrlParserTest {
    // Same cases as test/core.test.mjs in the web app.
    @Test
    fun parsesBookIds() {
        assertEquals(1681, parseBookId("https://shamela.ws/book/1681"))
        assertEquals(9942, parseBookId("  https://shamela.ws/book/9942/5#p1 "))
        assertEquals(23599, parseBookId("shamela.ws/index.php/book/23599/50"))
        assertEquals(9942, parseBookId("9942"))
        assertNull(parseBookId("https://example.com/book/12"))
        assertNull(parseBookId("https://shamela.ws/author/57"))
        assertNull(parseBookId(""))
        assertNull(parseBookId(null))
    }

    @Test
    fun findsUrlInsideSharedText() {
        assertEquals(9942, parseBookId("كتاب رائع https://shamela.ws/book/9942 من المكتبة"))
    }

    @Test
    fun formatsArabic() {
        assertEquals("١٢٣", ArabicFormat.ar(123))
        assertEquals("١ ك.ب", ArabicFormat.size(10))
        assertEquals("٢٠ ك.ب", ArabicFormat.size(20 * 1024))
        assertEquals("١.٥ م.ب", ArabicFormat.size(1536 * 1024))
    }
}
