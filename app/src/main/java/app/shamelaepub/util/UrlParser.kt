package app.shamelaepub.util

/** Port of the web app's core/url.js `parseBookId`. */
object UrlParser {
    private val BARE_ID = Regex("""^\d{1,9}$""")
    private val BOOK_URL = Regex("""shamela\.ws/(?:index\.php/)?book/(\d{1,9})(?!\d)""", RegexOption.IGNORE_CASE)

    /** Book id from a shamela.ws book URL (or a bare id), or null. Also finds a URL inside shared text. */
    fun parseBookId(input: String?): Int? {
        val s = input?.trim() ?: return null
        if (BARE_ID.matches(s)) return s.toInt().takeIf { it > 0 }
        return BOOK_URL.find(s)?.groupValues?.get(1)?.toInt()
    }

    fun bookUrl(id: Int) = "https://shamela.ws/book/$id"
}
