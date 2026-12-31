package io.github.wotevu.bookcradle.page

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.IntSize
import io.github.wotevu.bookcradle.core.Chapter
import kotlin.math.max
import kotlin.math.min

/** A picture in a paragraph, in place of the letter [at]. */
class Pic(val at: Int, val href: String, val size: IntSize)

/**
 * A paragraph in its place. [from] is its first letter in the chapter, [x] and [top] are where its
 * text begins, and [drop] is how much lower than that its layout puts the letters. [spread] is
 * space to be added after each line; [slack] is space that each line has already. [below] is the
 * space after the paragraph.
 */
class Block(
    val from: Int,
    val text: SplitText,
    val x: Float,
    val top: Int,
    private val drop: Float,
    val spread: Float,
    val slack: Float,
    below: Int,
    val pictures: List<Pic>,
) {
    val lines
        get() = text.layout.lineCount

    /** Where the next paragraph begins, with the space above it. */
    val end = top + (text.layout.size.height + spread * lines).whole() + below

    /** Where the layout is drawn, for line [j]. */
    fun y(j: Int = 0) = top - drop + j * spread
}

/**
 * A chapter laid out in lines and split into pages. Places in it are pixels from its top, letters
 * are counted from its first one.
 */
class Laid(
    val chapter: Chapter,
    val style: PageStyle,
    private val blocks: List<Block>,
    /** The width and height of a page, and its columns. */
    val width: Int,
    val room: Int,
    val columns: Int,
) {
    val height = blocks.lastOrNull()?.end ?: 0

    // One entry for each line of the chapter.
    private val tops: IntArray
    /** Where the letters of the line end, without the space below them. */
    private val feet: IntArray
    private val starts: IntArray
    private val owners: IntArray
    /** The first line of each block. */
    private val heads = IntArray(blocks.size)

    init {
        val n = blocks.sumOf { it.lines }
        tops = IntArray(n)
        feet = IntArray(n)
        starts = IntArray(n)
        owners = IntArray(n)
        var i = 0
        for ((k, b) in blocks.withIndex()) {
            heads[k] = i
            val l = b.text.layout
            for (j in 0 until b.lines) {
                // The space above a paragraph belongs to its first line, that below to its last.
                tops[i] =
                    if (j > 0) (b.top + l.getLineTop(j) + j * b.spread).whole()
                    else if (k > 0) blocks[k - 1].end else 0
                feet[i] = (b.top + l.getLineBottom(j) + j * b.spread - b.slack).whole()
                starts[i] = b.from + b.text.toOwn(l.getLineStart(j))
                owners[i++] = k
            }
        }
    }

    val last
        get() = tops.size - 1

    // ---- Lines

    /** The last entry of [a] that is not above [v]; the first one if all are. */
    private fun find(a: IntArray, v: Int): Int {
        var low = 0
        var high = a.size
        while (low < high) {
            val k = (low + high) / 2
            if (a[k] <= v) low = k + 1 else high = k
        }
        return max(0, low - 1)
    }

    fun lineAt(y: Int) = find(tops, y)

    fun lineOf(letter: Int) = find(starts, letter.coerceIn(0, chapter.text.length))

    fun lineTop(l: Int) = if (l > last) height else tops[l]

    fun lineStart(l: Int) = if (l > last) chapter.text.length else starts[l]

    /** After the last letter of the line that can be seen. */
    private fun lineEnd(l: Int): Int {
        var e = lineStart(l + 1)
        while (e > starts[l] && chapter.text[e - 1].isWhitespace()) e--
        return e
    }

    fun blank(l: Int) = lineEnd(l) == starts[l]

    /** Where the letters of this line stand. */
    fun baseline(l: Int): Float {
        val b = blocks[owners[l]]
        val j = l - heads[owners[l]]
        return b.y(j) + b.text.layout.getLineBaseline(j)
    }

    // ---- Pages

    /** The last line that fits completely in a column starting at [y]. */
    private fun lastFull(y: Int): Int {
        val first = lineAt(y)
        var l = lineAt(y + room)
        while (l > first && feet[l] > y + room) l--
        return l
    }

    /** Where the column after the one that starts at [y] starts. */
    fun next(y: Int): Int = lineTop(lastFull(y) + 1)

    /** Where the pages of the chapter start. */
    val pages: IntArray by lazy {
        val out = ArrayList<Int>()
        var y = 0
        while (y < height || out.isEmpty()) {
            out += y
            repeat(columns) { if (y < height) y = next(y) }
        }
        out.toIntArray()
    }

    /** At the end of the chapter this is the last page, even if that starts a little below [y]. */
    fun pageAt(y: Int): Int =
        if (y + room >= height) pages.size - 1
        else pages.indexOfLast { it <= y + 1 }.coerceAtLeast(0)

    /** The start of the page that ends just above [y]. */
    fun before(y: Int): Int {
        var end = y
        repeat(columns) {
            var l = lineAt(end - 1)
            val foot = feet[l]
            while (l > 0 && foot - tops[l - 1] <= room) l--
            end = tops[l]
        }
        return end
    }

    fun top(letter: Int): Int = tops[lineOf(letter)]

    /** Shows the end of the chapter: its last line at the bottom, no line cut at the top. */
    val end: Int by lazy {
        val want = height - room
        if (want <= 0) 0
        else {
            val l = lineAt(want)
            tops[if (tops[l] < want && l < last) l + 1 else l]
        }
    }

    fun firstLetter(y: Int): Int {
        val l = lineAt(y)
        val cut = l < last && y - tops[l] > (tops[l + 1] - tops[l]) / 2
        return starts[if (cut) l + 1 else l]
    }

    // ---- Letters

    /** The left edge of a letter, or the right edge of the one before it with [end]. */
    fun x(letter: Int, end: Boolean): Float {
        val l = lineOf(if (end) max(0, letter - 1) else letter)
        val b = blocks[owners[l]]
        val t = b.text.layout
        val j = l - heads[owners[l]]
        val own = letter - b.from
        val at =
            when {
                end && letter >= lineEnd(l) -> t.getLineRight(j)
                end -> t.getHorizontalPosition(b.text.toShown(own - 1) + 1, true)
                else -> t.getHorizontalPosition(b.text.toShown(own), true)
            }
        return (b.x + at) * style.stretch
    }

    /** The letter nearest to a place. */
    fun letterAt(x: Float, y: Int): Int {
        val l = lineAt(y)
        val b = blocks[owners[l]]
        val j = l - heads[owners[l]]
        val t = b.text.layout
        val at =
            t.getOffsetForPosition(
                Offset(x / style.stretch - b.x, (t.getLineTop(j) + t.getLineBottom(j)) / 2)
            )
        return (b.from + b.text.toOwn(at)).coerceIn(starts[l], max(starts[l], lineEnd(l)))
    }

    /** The letter under a place; null beside the text. */
    fun letterUnder(x: Float, y: Int): Int? {
        if (y !in 0..<height) return null
        val l = lineAt(y)
        val b = blocks[owners[l]]
        val j = l - heads[owners[l]]
        val left = (b.x + b.text.layout.getLineLeft(j)) * style.stretch
        val right = (b.x + b.text.layout.getLineRight(j)) * style.stretch
        if (x < left - 4 || x > right + 4) return null
        val o = letterAt(x, y)
        return if (o > starts[l] && x(o, false) > x) o - 1 else o
    }

    /** The word at a letter; null for a space. */
    fun wordAt(letter: Int): IntRange? {
        val c = chapter.text
        if (letter !in c.indices || c[letter].isWhitespace()) return null
        val b = blocks[chapter.paragraphAt(letter)]
        val w: TextRange = b.text.layout.getWordBoundary(b.text.toShown(letter - b.from))
        var from = b.from + b.text.toOwn(w.start)
        var to = b.from + b.text.toOwn(w.end)
        // To the system, a dash that splits a word ends it.
        if (
            from > letter ||
                to <= letter ||
                b.text.cutAt(from - b.from) ||
                b.text.cutAt(to - b.from)
        ) {
            from = letter
            to = letter + 1
            while (from > b.from && c[from - 1].isLetterOrDigit()) from--
            while (to < c.length && c[to].isLetterOrDigit()) to++
        }
        return if (from < to) from..<to else null
    }

    /** One rectangle for each line of these letters between two places. */
    fun bands(r: IntRange, from: Int = 0, to: Int = height): List<Rect> {
        val a = max(lineOf(r.first), lineAt(from))
        val b = min(lineOf(r.last), lineAt(to))
        return (a..b).map { l ->
            val s = max(r.first, starts[l])
            val e = min(r.last + 1, lineEnd(l))
            val base = baseline(l)
            val x1 = x(s, false)
            val x2 = if (e <= s) x1 else x(e, true)
            Rect(min(x1, x2), base - style.size * 1.05f, max(x1, x2), base + style.size * .34f)
        }
    }

    // ---- Drawing

    /**
     * Draws the lines between two places; the top of the chapter is at the origin. [picture] draws
     * a picture into its place.
     */
    fun draw(on: DrawScope, from: Int, to: Int, picture: DrawScope.(Pic, Rect) -> Unit) =
        with(on) {
            var k = owners[lineAt(from)]
            while (k < blocks.size && blocks[k].top < to) {
                val b = blocks[k++]
                val t = b.text.layout
                fun text(y: Float, clip: Rect?) =
                    withTransform({
                        scale(style.stretch, 1f, Offset.Zero)
                        translate(b.x, y)
                        if (clip != null) clipRect(clip.left, clip.top, clip.right, clip.bottom)
                    }) {
                        if (style.smooth) drawText(t) else hard { drawText(t) }
                    }
                if (b.spread == 0f) text(b.y(), null)
                else {
                    // Letters may reach a little below their line.
                    val low = style.size * .06f
                    for (j in 0 until b.lines) {
                        val y = b.y(j)
                        val foot = t.getLineBottom(j) + low
                        val head = if (j == 0) -low else t.getLineTop(j) + low
                        if (y + foot > from && y + head < to)
                            text(y, Rect(-b.x - style.size, head, t.size.width + style.size, foot))
                    }
                }
                b.pictures.forEachIndexed { n, p ->
                    val r = t.placeholderRects.getOrNull(n) ?: return@forEachIndexed
                    val y = b.y(t.getLineForOffset(p.at))
                    picture(
                        p,
                        Rect(
                            (b.x + r.left) * style.stretch,
                            y + r.top,
                            (b.x + r.right) * style.stretch,
                            y + r.bottom,
                        ),
                    )
                }
            }
        }
}
