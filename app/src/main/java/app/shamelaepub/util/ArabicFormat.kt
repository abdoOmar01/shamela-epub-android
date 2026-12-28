package app.shamelaepub.util

import java.util.Locale

/** Number and size formatting used by the web UI (public/js/app.js), plus Arabic plurals. */
object ArabicFormat {
    private const val AR_DIGITS = "٠١٢٣٤٥٦٧٨٩"

    fun ar(n: Any): String = n.toString().map { c -> if (c in '0'..'9') AR_DIGITS[c - '0'] else c }.joinToString("")

    fun size(bytes: Long): String = if (bytes >= 1024 * 1024) {
        "${ar(String.format(Locale.ROOT, "%.1f", bytes / 1024.0 / 1024.0))} م.ب"
    } else {
        "${ar(maxOf(1L, Math.round(bytes / 1024.0)))} ك.ب"
    }

    /** The forms a counted noun takes: ملف واحد، ملفان، ٣ ملفات، ١١ ملفًا، ١٠٠ ملف. */
    class Noun(val one: String, val two: String, val few: String, val many: String, val other: String)

    val FILE = Noun("ملف واحد", "ملفان", "ملفات", "ملفًا", "ملف")
    val PAGE = Noun("صفحة واحدة", "صفحتان", "صفحات", "صفحة", "صفحة")
    val BOOK = Noun("كتاب واحد", "كتابان", "كتب", "كتابًا", "كتاب")
    val PART = Noun("جزء واحد", "جزآن", "أجزاء", "جزءًا", "جزء")

    fun count(n: Int, noun: Noun): String = when {
        n == 1 -> noun.one
        n == 2 -> noun.two
        n % 100 in 3..10 -> "${ar(n)} ${noun.few}"
        n % 100 in 11..99 -> "${ar(n)} ${noun.many}"
        else -> "${ar(n)} ${noun.other}"
    }
}
