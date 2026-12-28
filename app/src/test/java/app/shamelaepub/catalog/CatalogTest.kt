package app.shamelaepub.catalog

import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogTest {
    // Shapes copied from shamela.ws's home page and a section page.
    private val home = """
        <ul><li class="cat_title"><a href="https://shamela.ws/category/1"><span class="cat-name">العقيدة</span><span class="cat-num">808 كتاب</span></a></li>
        <li class="cat_title"><a href="https://shamela.ws/category/6"><span class="cat-name">كتب السنة</span><span class="cat-num">400 كتاب</span></a></li>
        <li><a href="https://shamela.ws/category/6"><span class="cat-name">كتب السنة</span></a></li>
        <li><a href="https://shamela.ws/category/6/extra">not a section link</a></li></ul>
    """.trimIndent()

    private fun section(vararg books: Triple<Int, String, String>) = """<ul class="book-list" id="cat_books">""" +
        books.joinToString("") { (id, title, author) ->
            """<li class="book_item"> <a href="https://shamela.ws/book/$id" class="book_title">$title</a> """ +
                """<a href="https://shamela.ws/author/1" class="book-author">$author</a> <p class="des">الكتاب: …</p></li>"""
        } + "</ul>"

    private val sunnah = section(
        Triple(1681, "صحيح البخاري - ط السلطانية", "البخاري"),
        Triple(1727, "صحيح مسلم", "مسلم بن الحجاج"),
        Triple(735, "شرح صحيح البخاري لابن بطال", "ابن بطال"),
        Triple(1711, "رياض الصالحين", "النووي"),
    )

    @Test
    fun parsesSectionsAndBooks() {
        assertEquals(listOf(Category(1, "العقيدة"), Category(6, "كتب السنة")), CatalogParser.categories(home))
        val books = CatalogParser.books(sunnah, 6)
        assertEquals(4, books.size)
        assertEquals(CatalogBook(1681, "صحيح البخاري - ط السلطانية", "البخاري", 6), books[0])
    }

    private fun index() = SearchIndex(
        CatalogData(
            0,
            listOf(Category(1, "العقيدة"), Category(6, "كتب السنة")),
            CatalogParser.books(sunnah, 6) + CatalogBook(9942, "الأصول من علم الأصول", "ابن عثيمين", 1),
        ),
    )

    @Test
    fun ranksTitlePrefixFirstThenShorter() {
        val ids = index().search("صحيح البخاري").map { it.id }
        assertEquals(listOf(1681, 735), ids)
    }

    @Test
    fun matchesWordPrefixesAuthorsAndIgnoresHamzaAndTashkeel() {
        val idx = index()
        assertEquals(listOf(1681, 735), idx.search("البخار").map { it.id })
        assertEquals(listOf(9942), idx.search("الاصول").map { it.id })      // أ → ا
        assertEquals(listOf(1711), idx.search("رِيَاضُ").map { it.id })     // tashkeel ignored
        assertEquals(listOf(1711), idx.search("النووي").map { it.id })      // author
        assertEquals(listOf(9942), idx.search("عثيمين الأصول").map { it.id }) // words in any order, across fields
        assertTrue(idx.search("مسند").isEmpty())
        assertTrue(idx.search("لبخاري").isEmpty())                          // matches start of words only
    }

    @Test
    fun theArticleIsOptional() {
        val idx = index()
        assertEquals(listOf(1681, 735), idx.search("بخاري").map { it.id })
        assertEquals(listOf(1711), idx.search("رياض صالحين").map { it.id })
        assertEquals(listOf(1711), idx.search("نووي").map { it.id })
    }

    @Test
    fun longSectionsAndResultsAreComplete() {
        // كتب السنة has 1,245 books.
        val books = (1..1300).map { CatalogBook(it, "كتاب $it", "", 6) }
        val idx = SearchIndex(CatalogData(0, listOf(Category(6, "كتب السنة")), books))
        assertEquals(1300, idx.search("", category = 6).size)
        assertEquals(1300, idx.search("كتاب").size)
        assertEquals("كتاب 7", idx.book(7)!!.title)
    }

    @Test
    fun filtersBySection() {
        val idx = index()
        assertEquals(listOf(9942), idx.search("", category = 1).map { it.id })
        assertEquals(4, idx.search("", category = 6).size)
        assertTrue(idx.search("الأصول", category = 6).isEmpty())
        assertTrue(idx.search("").isEmpty())
    }

    @Test
    fun fetcherDownloadsEverySection() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.url.encodedPath) {
                "/" -> MockResponse(body = home)
                "/category/1" -> MockResponse(body = section(Triple(9942, "الأصول من علم الأصول", "ابن عثيمين")))
                "/category/6" -> MockResponse(body = sunnah)
                else -> MockResponse(code = 404)
            }
        }
        server.start()
        try {
            val progress = mutableListOf<Pair<Int, Int>>()
            val data = CatalogFetcher(base = server.url("/").toString(), backoffMs = 1)
                .download { d, t -> synchronized(progress) { progress += d to t } }
            assertEquals(5, data.books.size)
            assertEquals(2, data.categories.size)
            assertEquals(2 to 2, progress.last())
            assertTrue(server.takeRequest().headers["User-Agent"]!!.contains("shamela-epub"))
        } finally {
            server.close()
        }
    }
}
