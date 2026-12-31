package io.github.wotevu.bookcradle.core

/** What a part of a text looks like, or what it is. */
sealed interface Format {
    data class Face(val bold: Boolean, val italic: Boolean) : Format

    data object Underline : Format

    data object Strike : Format

    /** Superscript, or subscript if not [up]. */
    data class Raise(val up: Boolean) : Format

    /** Relative to the text around it. */
    data class Size(val by: Float) : Format

    data class Ink(val color: Int) : Format

    /** An image in place of one letter, with its path in the book. */
    data class Picture(val href: String) : Format

    /** A path in the book, or an address outside of it. */
    data class Link(val href: String) : Format
}

/** [format] for the letters [from] until [to]. */
class Span(val from: Int, val to: Int, val format: Format)

/** A text with styles on parts of it. */
class Styled(private val text: String, val spans: List<Span> = emptyList()) : CharSequence by text {
    override fun toString() = text

    fun substring(from: Int, to: Int) = text.substring(from, to)

    /** The format of this kind on the letter [at], if any. */
    inline fun <reified T : Format> at(at: Int): T? =
        spans.firstOrNull { it.format is T && at >= it.from && at < it.to }?.format as T?

    /** Applies the rules one after the other. Styles stay on the letters they were on. */
    fun swap(rules: List<Swap>): Styled = rules.fold(this) { t, rule -> t.swap(rule) }

    private class Change(val from: Int, val to: Int, val at: Int, val end: Int)

    private fun swap(rule: Swap): Styled {
        val out = StringBuilder()
        val changes = ArrayList<Change>()
        var from = 0
        for (m in rule.matches(text)) {
            out.append(text, from, m.range.first)
            val at = out.length
            out.append(rule.with(m))
            from = m.range.last + 1
            changes += Change(m.range.first, from, at, out.length)
        }
        if (changes.isEmpty()) return this
        out.append(text, from, text.length)
        // The last change that begins before the place decides where it is now.
        fun last(place: Int): Change? {
            val k = changes.binarySearch { it.from.compareTo(place) }
            return changes.getOrNull(if (k >= 0) k - 1 else -k - 2)
        }
        fun moved(place: Int, inside: (Change) -> Int): Int {
            val c = last(place) ?: return place
            return if (place < c.to) inside(c) else place - c.to + c.end
        }
        return Styled(
            out.toString(),
            spans.mapNotNull { s ->
                // New text that covers only a part of a style does not get it.
                val a = moved(s.from) { it.end }
                val b = moved(s.to) { it.at }
                if (a < b) Span(a, b, s.format) else null
            },
        )
    }
}

/** Puts a [Styled] together. */
class Styling {
    private val text = StringBuilder()
    private val spans = ArrayList<Span>()
    val length
        get() = text.length

    fun add(s: CharSequence) {
        if (s is Styled) s.spans.mapTo(spans) { Span(it.from + length, it.to + length, it.format) }
        text.append(s)
    }

    fun add(c: Char) {
        text.append(c)
    }

    fun format(from: Int, format: Format) {
        spans += Span(from, length, format)
    }

    fun done() = Styled(text.toString(), spans)
}
