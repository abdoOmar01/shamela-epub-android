package app.shamelaepub.catalog

import kotlinx.serialization.Serializable
import org.jsoup.Jsoup

@Serializable
data class Category(val id: Int, val name: String)

@Serializable
data class CatalogBook(val id: Int, val title: String, val author: String = "", val category: Int = 0)

@Serializable
data class CatalogData(
    val fetchedAt: Long,
    val categories: List<Category>,
    val books: List<CatalogBook>,
)

/** Reads shamela.ws's public listing pages: the home page's sections and each section's book list. */
object CatalogParser {
    private val CATEGORY_HREF = Regex("""/category/(\d{1,6})/?$""")
    private val BOOK_HREF = Regex("""/book/(\d{1,9})/?$""")

    /** Sections linked from the home page, e.g. `<a href=".../category/1"><span class="cat-name">العقيدة</span>…`. */
    fun categories(html: String): List<Category> =
        Jsoup.parse(html).select("a[href*=/category/]").mapNotNull { a ->
            val id = CATEGORY_HREF.find(a.attr("href"))?.groupValues?.get(1)?.toInt() ?: return@mapNotNull null
            val name = a.selectFirst(".cat-name")?.text()?.trim() ?: return@mapNotNull null
            Category(id, name)
        }.distinctBy { it.id }

    /** Books on a section page: `<li class="book_item"><a class="book_title" href=".../book/ID">…</a><a class="book-author">…</a>`. */
    fun books(html: String, categoryId: Int): List<CatalogBook> =
        Jsoup.parse(html).select("li.book_item").mapNotNull { li ->
            val link = li.selectFirst("a.book_title") ?: return@mapNotNull null
            val id = BOOK_HREF.find(link.attr("href"))?.groupValues?.get(1)?.toInt() ?: return@mapNotNull null
            val title = link.text().trim().ifEmpty { return@mapNotNull null }
            CatalogBook(id, title, li.selectFirst("a.book-author")?.text()?.trim().orEmpty(), categoryId)
        }
}

/**
 * Arabic-aware matching, using the same normalization as the web core's `normalizeTitle`
 * (clean.js) but keeping word boundaries: tashkeel removed, أإآٱ→ا, ى→ي, ة→ه, no tatweel.
 */
object ArabicSearch {
    private val TASHKEEL = Regex("[ؐ-ًؚ-ٰٟۖ-ۜ۟-۪ۨ-ۭ]")
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")

    fun normalize(s: String): String = s.replace(TASHKEEL, "")
        .replace(Regex("[أإآٱ]"), "ا")
        .replace('ى', 'ي')
        .replace('ة', 'ه')
        .replace("ـ", "")
        .lowercase()
        .replace(NON_WORD, " ")
        .trim()
}

/** In-memory search over the catalog, with normalized titles and authors computed once. */
class SearchIndex(val data: CatalogData) {
    private val titles = data.books.map { " " + ArabicSearch.normalize(it.title) + " " }
    private val authors = data.books.map { " " + ArabicSearch.normalize(it.author) + " " }
    private val byId = data.books.associateBy { it.id }
    val categoryNames: Map<Int, String> = data.categories.associate { it.id to it.name }
    val size get() = data.books.size

    fun book(id: Int): CatalogBook? = byId[id]

    /**
     * Books whose title/author contain every word of the query (word prefixes count, so
     * «البخار» finds «البخاري», and so does «بخاري» without its «ال»). Best first: title starts
     * with the query, then contains it as a phrase, then has all words, then matches through the
     * author. Shorter titles win ties. With no query, all of [category]'s books in the site's order.
     */
    fun search(query: String, category: Int? = null): List<CatalogBook> {
        val q = ArabicSearch.normalize(query)
        val words = q.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) {
            return if (category == null) emptyList() else data.books.filter { it.category == category }
        }
        val hits = ArrayList<Pair<Int, Int>>() // index, rank
        for (i in data.books.indices) {
            if (category != null && data.books[i].category != category) continue
            val t = titles[i]
            val a = authors[i]
            if (!words.all { w -> t.hasWord(w) || a.hasWord(w) }) continue
            val rank = when {
                t.startsWith(" $q") || t.startsWith(" ال$q") -> 0
                t.hasWord(q) -> 1
                words.all { w -> t.hasWord(w) } -> 2
                else -> 3
            }
            hits += i to rank
        }
        return hits.sortedWith(compareBy({ it.second }, { data.books[it.first].title.length }))
            .map { data.books[it.first] }
    }

    private fun String.hasWord(w: String) = contains(" $w") || contains(" ال$w")
}
