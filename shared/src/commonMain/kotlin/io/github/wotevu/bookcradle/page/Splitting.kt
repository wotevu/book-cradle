package io.github.wotevu.bookcradle.page

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints

/**
 * A text laid out in lines, with a dash wherever a line ends inside a word. The dashes are not part
 * of the book: [toShown] and [toOwn] translate between places in the text as it was given and as it
 * is shown.
 */
class SplitText(val layout: TextLayoutResult, private val cuts: IntArray = none) {
    /** The letter [at] of the given text, in [layout]. */
    fun toShown(at: Int): Int = at + cuts.count { it <= at }

    /** Whether a word was split before the letter [at]. */
    fun cutAt(at: Int): Boolean = at in cuts

    /** The reverse. A dash counts as the letter after it. */
    fun toOwn(at: Int): Int {
        var n = 0
        while (n < cuts.size && cuts[n] + n < at) n++
        return at - n
    }
}

/**
 * Lays [text] out like [TextMeasurer.measure], [width] pixels wide, and splits words where a line
 * would otherwise end early. [indent] and [hang]: of the first line and of the others, as in
 * [style]. Without [hyphens] no word is split.
 */
fun TextMeasurer.split(
    text: AnnotatedString,
    style: TextStyle,
    width: Int,
    indent: Float,
    hyphens: Hyphens?,
    hang: Float = 0f,
): SplitText {
    fun lay(t: AnnotatedString) =
        measure(t, style, TextOverflow.Visible, constraints = Constraints.fixedWidth(width))
    if (hyphens == null) return SplitText(lay(text), none)
    // All of it on one line tells how wide each part is, whatever its style.
    val line = measure(text, style, softWrap = false, maxLines = 1)
    if (line.size.width <= width) return SplitText(lay(text), none)
    val dash = measure(AnnotatedString("-"), style).let { it.getLineRight(0) - it.getLineLeft(0) }
    val cuts =
        cuts(text.text, width - 1f - hang, indent - hang, dash, hyphens) {
            line.getHorizontalPosition(it, usePrimaryDirection = true)
        }
    if (cuts.isEmpty()) return SplitText(lay(text), none)
    val shown = lay(text.withDashes(cuts))
    // The system has the last word on where lines end. If it sees one of them differently, a dash
    // would stand in the middle of a line: then this paragraph does without.
    val fits =
        cuts.withIndex().all { (n, c) ->
            val dashAt = c + n
            shown.getLineEnd(shown.getLineForOffset(dashAt)) == dashAt + 1
        }
    return if (fits) SplitText(shown, cuts) else SplitText(lay(text), none)
}

private val none = IntArray(0)

/**
 * The places where a line ends inside a word. [at]: how far to the right a letter begins if all of
 * the text is on one line, which begins at [indent].
 */
internal fun cuts(
    text: String,
    width: Float,
    indent: Float,
    dash: Float,
    hyphens: Hyphens,
    at: (Int) -> Float,
): IntArray {
    val cuts = ArrayList<Int>()
    /** Where the present line begins, and how much room it has. */
    var start = 0
    var room = width - indent
    var from = 0
    fun reach(to: Int) = at(to) - at(start)
    while (from < text.length) {
        var end = from
        while (
            end < text.length && !text[end].isWhitespace() && !(end > from && ends(text[end - 1]))
        ) end++
        if (end > from && reach(end) > room) {
            // This piece does not fit any more; a part of it may.
            val cut = split(text, from, end, hyphens).lastOrNull { reach(it) + dash <= room }
            if (cut != null) {
                cuts += cut
                start = cut
                from = cut
            } else {
                // A piece wider than a line is broken by the system wherever it likes.
                if (start == from) return cuts.toIntArray()
                start = from
            }
            room = width
            continue
        }
        from = end
        while (from < text.length && text[from].isWhitespace()) from++
    }
    return cuts.toIntArray()
}

/** A line may end after these without anything added. */
private fun ends(c: Char) = c == '-' || c == '\u2010' || c == '\u2013' || c == '\u2014'

/** The places where the words in a piece of text may be split. */
private fun split(text: String, from: Int, to: Int, hyphens: Hyphens): List<Int> {
    val out = ArrayList<Int>()
    var i = from
    while (i < to) {
        val a = i
        while (i < to && text[i].isLetter()) i++
        // Letters beside a digit are no ordinary word.
        val number = a > from && text[a - 1].isDigit() || i < to && text[i].isDigit()
        if (i > a && !number) hyphens.splits(text.substring(a, i)).mapTo(out) { a + it }
        while (i < to && !text[i].isLetter()) i++
    }
    return out
}

/** Puts a dash before each of [cuts]. It looks like the word it is in. */
private fun AnnotatedString.withDashes(cuts: IntArray): AnnotatedString {
    val out = StringBuilder(text.length + cuts.size)
    var from = 0
    for (c in cuts) {
        out.append(text, from, c).append('-')
        from = c
    }
    out.append(text, from, text.length)
    fun <T : AnnotatedString.Annotation> List<AnnotatedString.Range<T>>.moved() = map { r ->
        AnnotatedString.Range(
            r.item,
            r.start + cuts.count { it <= r.start },
            r.end + cuts.count { it < r.end },
            r.tag,
        )
    }
    return AnnotatedString(out.toString(), spanStyles.moved(), paragraphStyles.moved())
}
