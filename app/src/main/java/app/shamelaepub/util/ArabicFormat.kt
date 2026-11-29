package app.shamelaepub.util

import java.util.Locale

/** Number and size formatting used by the web UI (public/js/app.js). */
object ArabicFormat {
    private const val AR_DIGITS = "٠١٢٣٤٥٦٧٨٩"

    fun ar(n: Any): String = n.toString().map { c -> if (c in '0'..'9') AR_DIGITS[c - '0'] else c }.joinToString("")

    fun size(bytes: Long): String = if (bytes >= 1024 * 1024) {
        "${ar(String.format(Locale.ROOT, "%.1f", bytes / 1024.0 / 1024.0))} م.ب"
    } else {
        "${ar(maxOf(1L, Math.round(bytes / 1024.0)))} ك.ب"
    }
}
