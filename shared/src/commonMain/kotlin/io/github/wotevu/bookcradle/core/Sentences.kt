package io.github.wotevu.bookcradle.core

/** Splits a chapter into the pieces that are spoken one after another. */
object Sentences {
    private const val ENDS = ".!?。！？…"
    private const val AFTER = "\"'”’»)]』」】》*"
    private val short =
        setOf(
            "mr",
            "mrs",
            "ms",
            "dr",
            "st",
            "prof",
            "sr",
            "jr",
            "vs",
            "lt",
            "sgt",
            "capt",
            "gen",
            "col",
            "rev",
            "etc",
            "e.g",
            "i.e",
            "mt",
        )
    /** Abbreviations only when a number follows: "No. 5", but "She said no." */
    private val beforeNumbers = setOf("no", "vol", "ch", "fig", "nos", "pp", "p")

    /**
     * [mode]: 0 comma, 1 full stop, 2 paragraph, 3 page ([pages] then gives the page start
     * offsets).
     */
    fun split(text: CharSequence, mode: Int, pages: IntArray? = null): List<IntRange> {
        val out = ArrayList<IntRange>()
        fun add(from: Int, to: Int) {
            var a = from
            var b = to
            while (a < b && (text[a].isWhitespace() || text[a] == '\uFFFC')) a++
            while (b > a && (text[b - 1].isWhitespace() || text[b - 1] == '\uFFFC')) b--
            if (b > a) { // speech engines reject very long input
                while (b - a > 3500) {
                    val cut =
                        (a + 3400 downTo a + 1).firstOrNull { text[it].isWhitespace() }
                            ?: (a + 3400)
                    out += a until cut
                    a = if (text[cut].isWhitespace()) cut + 1 else cut
                }
                out += a until b
            }
        }
        if (mode == 3 && pages != null) {
            for (i in pages.indices) add(pages[i], pages.getOrElse(i + 1) { text.length })
            return out
        }
        var from = 0
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\n') {
                add(from, i)
                from = i + 1
                i++
                continue
            }
            if (mode >= 2) {
                i++
                continue
            }
            val stop = c in ENDS || mode == 0 && c in ",;:，；：、"
            if (!stop) {
                i++
                continue
            }
            var j = i + 1
            while (j < text.length && text[j] in ENDS) j++
            val dots = j - i
            while (j < text.length && text[j] in AFTER) j++
            val wide = c in "。！？，；：、"
            val gap = j >= text.length || text[j].isWhitespace()
            val real =
                when {
                    wide -> true
                    !gap -> false
                    c == '.' && dots == 1 -> !isShort(text, from, i) && !goesOn(text, j)
                    c == '…' || dots > 1 && c == '.' -> !goesOn(text, j)
                    else -> !(j - i > 1 && goesOn(text, j)) // “What?” she asked. stays one piece
                }
            if (real) {
                add(from, j)
                from = j
            }
            i = j
        }
        add(from, text.length)
        return out
    }

    private fun goesOn(text: CharSequence, at: Int): Boolean {
        var i = at
        while (i < text.length && text[i] == ' ') i++
        return i < text.length && text[i].isLowerCase()
    }

    private fun isShort(text: CharSequence, from: Int, dot: Int): Boolean {
        var i = dot
        while (i > from && (text[i - 1].isLetter() || text[i - 1] == '.')) i--
        val w = text.subSequence(i, dot).toString()
        var n = dot + 1
        while (n < text.length && text[n] == ' ') n++
        val next = text.getOrNull(n)
        if (w.lowercase() in beforeNumbers) return next?.isDigit() == true
        if (w.lowercase() in short) return true
        if (w.length != 1 || next == null) return false
        // Initials. "A" and "I" are also words, so they need an adjacent initial.
        if (w.lowercase() != "a" && w.lowercase() != "i") return true
        return next.isUpperCase() && text.getOrNull(n + 1) == '.' ||
            i >= 3 &&
                text[i - 1] == ' ' &&
                text[i - 2] == '.' &&
                text[i - 3].isUpperCase() &&
                (i == 3 || !text[i - 4].isLetter())
    }

    /** Whether there is something to speak; lines of only stars or dashes are skipped. */
    fun speakable(s: String) = s.any { it.isLetterOrDigit() }
}
