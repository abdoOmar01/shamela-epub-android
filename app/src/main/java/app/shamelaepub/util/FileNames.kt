package app.shamelaepub.util

/**
 * File names from the JS core are cut to 120 characters, but Android's file systems limit
 * names to 255 *bytes*, and an Arabic letter takes two.
 */
object FileNames {
    const val MAX_BYTES = 240

    /**
     * [name] shortened to [maxBytes] (keeping the volume [label] and the extension at its end),
     * and numbered if it is already in [used].
     */
    fun unique(name: String, label: String, used: Set<String>, maxBytes: Int = MAX_BYTES): String {
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val ext = name.substring(dot)
        val stem = name.substring(0, dot)
        val volume = if (label.isNotEmpty() && stem.endsWith(" - $label")) " - $label" else ""
        val base = stem.removeSuffix(volume)
        var n = 1
        while (true) {
            val tail = volume + (if (n > 1) " ($n)" else "") + ext
            val candidate = cut(base, maxBytes - tail.toByteArray().size) + tail
            if (candidate !in used) return candidate
            n++
        }
    }

    /** The longest prefix of [s] that fits in [maxBytes] of UTF-8, never splitting a character. */
    private fun cut(s: String, maxBytes: Int): String {
        var bytes = 0
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            bytes += when {
                cp < 0x80 -> 1
                cp < 0x800 -> 2
                cp < 0x10000 -> 3
                else -> 4
            }
            if (bytes > maxBytes) return s.substring(0, i).trimEnd()
            i += Character.charCount(cp)
        }
        return s
    }
}
