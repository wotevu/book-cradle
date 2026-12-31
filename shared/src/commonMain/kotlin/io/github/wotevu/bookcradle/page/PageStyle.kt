package io.github.wotevu.bookcradle.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.wotevu.bookcradle.core.Align
import io.github.wotevu.bookcradle.core.Chapter
import io.github.wotevu.bookcradle.core.Format
import io.github.wotevu.bookcradle.core.Paragraph
import io.github.wotevu.bookcradle.core.Preview
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Span
import io.github.wotevu.bookcradle.core.Themes
import io.github.wotevu.bookcradle.look.Fonts
import io.github.wotevu.bookcradle.look.fromSettings
import io.github.wotevu.bookcradle.look.hsv
import kotlin.math.roundToInt

/**
 * How the text of a page looks: the settings at one moment. A change of the settings makes a new
 * one. Sizes are in pixels; [density] is their number in a dp.
 */
class PageStyle(
    val density: Float,
    private val upright: FontFamily,
    /** The same font in the weight of bold words. */
    private val strong: FontFamily,
) {
    val size = S.fontSize() * density
    val color = Color(S.fontColor() or 0xFF000000.toInt())
    val night = Themes.dark(S.fontColor())
    private val link = Color((if (night) S.linkNight() else S.linkDay()) or 0xFF000000.toInt())

    /** Space between two lines, beyond the height of the font. */
    val lineExtra = (if (preview) 2 else 5 * S.lineSpace()) * density

    /** How much wider than usual the letters are. */
    val stretch = 1 + S.fontScale() * .01f
    private val italic = S.italic() && !preview
    /** For a font without italics of its own: how far its letters lean instead, if they can. */
    private val lean = if (canLean && !Fonts.hasItalics(name)) S.italicSkew() else 0f

    /** The letters lean by themselves, or by [lean]. */
    private fun slope(on: Boolean) = if (on && lean == 0f) FontStyle.Italic else FontStyle.Normal

    /** For some letters of a text that may lean as a whole. */
    private fun leaning(on: Boolean): TextGeometricTransform? {
        val more = (if (on) lean else 0f) - if (italic) lean else 0f
        return if (more == 0f) null else TextGeometricTransform(skewX = more)
    }

    private val justify = S.justify() && !preview

    private val text =
        TextStyle(
            color = color,
            fontSize = size.sp,
            fontFamily = upright,
            fontWeight = FontWeight(weight),
            fontStyle = slope(italic),
            textGeometricTransform =
                if (italic && lean != 0f) TextGeometricTransform(skewX = lean) else null,
            letterSpacing = (S.fontSpace() * .01f).em,
            textDecoration = if (S.underline()) TextDecoration.Underline else null,
            shadow =
                if (S.shadow())
                    Shadow(
                        if (night) Color.Black else Color(0x55000000),
                        Offset(.9f, .9f) * density,
                        1.4f * density,
                    )
                else null,
            lineBreak = LineBreak.Simple,
            // Letters stand where they belong, not at whole pixels.
            textMotion = if (S.smooth()) TextMotion.Animated else TextMotion.Static,
            lineHeightStyle =
                LineHeightStyle(LineHeightStyle.Alignment.Top, LineHeightStyle.Trim.None),
        )

    /** The edges of the letters are smooth. */
    val smooth = S.smooth()

    /** The height of a line of the font, found with the first chapter. */
    private var natural = 0
    /**
     * Some systems put a part of the space between two lines above the letters; here all of it is
     * below them.
     */
    private var drop = 0f

    private fun even(align: TextAlign, indent: TextIndent) =
        text.copy(
            textAlign = align,
            textIndent = indent,
            lineHeight = (natural + lineExtra).sp,
        )

    private fun findHeights(measurer: TextMeasurer) {
        if (natural > 0) return
        val own = measurer.measure("Ag", text)
        natural = own.size.height
        drop = measurer.measure("Ag", even(TextAlign.Start, TextIndent.None)).firstBaseline
        drop -= own.firstBaseline
    }

    /** From one line to the next. */
    val pitch
        get() = (if (natural > 0) natural.toFloat() else size * 1.28f) + lineExtra

    /** For a single word in the middle of the page. */
    fun word(size: Float) = text.copy(fontSize = size.sp)

    private fun face(bold: Boolean, slanted: Boolean) =
        SpanStyle(
            fontFamily = if (bold) strong else upright,
            fontWeight = FontWeight(if (bold) heavy else weight),
            fontStyle = slope(slanted),
            textGeometricTransform = leaning(slanted),
        )

    private fun look(f: Format): SpanStyle? =
        when (f) {
            is Format.Face -> face(f.bold, f.italic)
            is Format.Underline -> SpanStyle(textDecoration = TextDecoration.Underline)
            is Format.Strike -> SpanStyle(textDecoration = TextDecoration.LineThrough)
            is Format.Raise ->
                SpanStyle(
                    baselineShift = if (f.up) BaselineShift.Superscript else BaselineShift.Subscript
                )
            is Format.Size -> SpanStyle(fontSize = f.by.em)
            is Format.Ink -> readable(Color(f.color), night)?.let { SpanStyle(it) }
            is Format.Link -> SpanStyle(link)
            is Format.Picture -> null
        }

    /**
     * Lays a chapter out in lines [width] pixels wide, for pages [room] pixels high with [columns]
     * columns. [sizeOf] gives the size of a picture. The work is done on the screen's thread, which
     * is the only one all systems allow it on; [rest] is called between paragraphs to let the
     * screen draw.
     */
    suspend fun lay(
        chapter: Chapter,
        width: Int,
        room: Int,
        columns: Int,
        measurer: TextMeasurer,
        hyphens: Hyphens?,
        sizeOf: suspend (String) -> IntSize?,
        rest: suspend () -> Unit = {},
    ): Laid {
        val wide = (width / stretch).toInt().coerceAtLeast(1)
        findHeights(measurer)
        val spans = spansOf(chapter)
        // The book's own spacing and indents, instead of those of the settings.
        val spaced = preview || S.keepSpacing()
        val indented = preview || S.keepIndents()
        val extra = if (spaced) 0f else (size * 1.28f + lineExtra) * S.paragraphSpace() / 100f
        val first = if (preview || !S.indent()) 0f else S.indentSize() * size * 1.07f
        val (usualTop, usualBottom) = if (spaced) 0f to 0f else usualGap(chapter.paragraphs)
        val even =
            justify ||
                chapter.paragraphs.count { it.look.align == Align.JUSTIFY } * 2 >
                    chapter.paragraphs.size
        val blocks = ArrayList<Block>(chapter.paragraphs.size)
        var y = 0
        for ((i, p) in chapter.paragraphs.withIndex()) {
            rest()
            val from = chapter.starts[i]
            val to =
                if (i + 1 < chapter.starts.size) chapter.starts[i + 1] - 1 else chapter.text.length
            val l = p.look
            val align =
                when {
                    l.align == Align.CENTER || p.picture -> TextAlign.Center
                    l.align == Align.END -> TextAlign.End
                    even -> TextAlign.Justify
                    else -> TextAlign.Start
                }
            val left = l.left * size
            val indent =
                if (p.heading > 0 || align == TextAlign.Center || align == TextAlign.End) 0f
                // Lines that hang out do so in every case.
                else l.indent?.takeIf { indented || it < 0 }?.let { it * size } ?: first
            // The first line may begin further to the left than the others.
            val head = (left + indent).coerceAtLeast(0f) / stretch
            val body = left.coerceAtLeast(0f) / stretch
            val x = minOf(head, body)
            val mine = spans[i]
            val pictures = ArrayList<Pic>()
            for (s in mine) (s.format as? Format.Picture)?.let { f ->
                pictures += Pic(s.from - from, f.href, fit(sizeOf(f.href), wide, width, room))
            }
            // Lines with larger or smaller letters, or with pictures, are as high as they need.
            val free = pictures.isNotEmpty() || mine.any { it.format is Format.Size }
            val style =
                even(align, TextIndent((head - x).sp, (body - x).sp)).let {
                    if (free) it.copy(lineHeight = TextUnit.Unspecified) else it
                }
            val part = parts(chapter.text.substring(from, to), from, mine)
            val room = (wide - x).toInt().coerceAtLeast(1)
            val laid =
                if (pictures.isEmpty())
                    measurer.split(part, style, room, head - x, hyphens, body - x)
                else
                    SplitText(
                        measurer.measure(
                            part,
                            style,
                            TextOverflow.Visible,
                            constraints = Constraints.fixedWidth(room),
                            placeholders =
                                pictures.map {
                                    AnnotatedString.Range(
                                        Placeholder(
                                            it.size.width.sp,
                                            it.size.height.sp,
                                            PlaceholderVerticalAlign.AboveBaseline,
                                        ),
                                        it.at,
                                        it.at + 1,
                                    )
                                },
                        )
                    )
            val plain = p.heading == 0 && !p.picture
            var above = (if (plain) (l.top - usualTop).coerceAtLeast(0f) else l.top) * size
            var below = (if (plain) (l.bottom - usualBottom).coerceAtLeast(0f) else l.bottom) * size
            if (from < to) below += extra
            if (p.heading > 0) {
                if (i > 0) above += size * .5f
                below += size * .7f
            } else if (preview && l.top == 0f && l.bottom == 0f) below += size * .85f
            val b =
                Block(
                    from,
                    laid,
                    x,
                    y + above.toInt(),
                    if (free) 0f else drop,
                    if (free) lineExtra else 0f,
                    if (free) 0f else lineExtra,
                    below.toInt(),
                    pictures,
                )
            blocks += b
            y = b.end
        }
        return Laid(chapter, this, blocks, width, room, columns)
    }

    /** What applies to each paragraph, in the order it is applied. */
    private fun spansOf(c: Chapter): List<List<Span>> {
        val out = List(c.paragraphs.size) { ArrayList<Span>(2) }
        fun put(s: Span) {
            var i = c.paragraphAt(s.from)
            while (i < out.size && c.starts[i] < s.to) out[i++].add(s)
        }
        for (s in c.text.spans) if (s.format !is Format.Link && s.from < s.to) put(s)
        if (S.firstChars() || S.firstWord()) emphasis(c.text, S.firstChars(), S.firstWord(), ::put)
        for (s in c.text.spans) if (s.format is Format.Link && s.from < s.to) put(s)
        return out
    }

    private fun parts(text: String, from: Int, spans: List<Span>): AnnotatedString {
        if (spans.isEmpty()) return AnnotatedString(text)
        return AnnotatedString(
            text,
            spans.mapNotNull { s ->
                val a = (s.from - from).coerceAtLeast(0)
                val b = (s.to - from).coerceAtMost(text.length)
                val look = look(s.format)
                if (look == null || a >= b) null else AnnotatedString.Range(look, a, b)
            },
        )
    }

    /**
     * Small ornaments keep their size in dp; larger pictures use the full width, but never more
     * than a page. The width is in letters, which may be stretched.
     */
    private fun fit(own: IntSize?, wide: Int, width: Int, room: Int): IntSize {
        val w = own?.width ?: width
        val h = own?.height ?: (width / 2)
        val most = w * density * if (w > 300 || S.imageFit()) 40 else 1
        var pw = minOf(width.toFloat(), most)
        var ph = pw * h / w
        if (ph > room - size) {
            pw *= (room - size) / ph
            ph = room - size
        }
        return IntSize(
            (pw / stretch).toInt().coerceIn(1, wide),
            ph.toInt().coerceAtLeast(1),
        )
    }

    companion object {
        /**
         * The publisher's style uses the font of the system, no indent of its own and a blank line
         * between paragraphs, like a browser.
         */
        private val preview
            get() = Preview.on

        private val name
            get() = if (preview) "Default" else S.fontName()

        private val weight
            get() =
                if (preview) 400 else if (S.bold()) maxOf(700, S.fontWeight()) else S.fontWeight()

        private val heavy
            get() = maxOf(700, weight + 300).coerceAtMost(900)

        /** The style of the present settings; a new one when any of them changes. */
        @Composable
        fun remembered(): PageStyle {
            val density = LocalDensity.current.density
            val now = fromSettings { settings.map { it() } }
            val plain = preview
            val upright = Fonts.rememberFamily(name, weight)
            val strong = Fonts.rememberFamily(name, heavy)
            return remember(density, upright, strong, now, plain) {
                PageStyle(density, upright, strong)
            }
        }

        private val settings by lazy {
            S.visual - S.flip +
                listOf(
                    S.indent,
                    S.indentSize,
                    S.keepIndents,
                    S.keepSpacing,
                    S.firstWord,
                    S.firstChars,
                    S.nightImages,
                    S.nightImagesDim,
                    S.imageFit,
                    S.imageClear,
                    S.linkDay,
                    S.linkNight,
                )
        }
    }
}

/**
 * A colour of the book, adjusted to be readable on this page. Null for black, white and grey, which
 * books use for ordinary text, so that the chosen colour applies.
 */
internal fun readable(color: Color, night: Boolean): Color? {
    val h = color.hsv()
    if (h.saturation < .15f || h.value < .15f) return null
    val light = color.luminance()
    return when {
        night && light < .3f -> Color.hsv(h.hue, minOf(h.saturation, .55f), maxOf(h.value, .92f))
        !night && light > .3f -> Color.hsv(h.hue, maxOf(h.saturation, .6f), minOf(h.value, .5f))
        else -> Color(color.toArgb() or 0xFF000000.toInt())
    }
}

/**
 * The space above and below, in ems, that most plain paragraphs of a chapter ask for: the book's
 * own paragraph spacing. The setting replaces it, so only what goes beyond it is kept, such as a
 * scene break.
 */
fun usualGap(l: List<Paragraph>): Pair<Float, Float> {
    val plain = l.filter { it.heading == 0 && !it.picture && it.text.isNotEmpty() }
    fun usual(of: (Paragraph) -> Float): Float {
        val most = plain.groupingBy(of).eachCount().maxByOrNull { it.value } ?: return 0f
        return if (most.value * 2 > plain.size) most.key else 0f
    }
    return usual { it.look.top } to usual { it.look.bottom }
}

/**
 * Makes the first half of each word bold ([halves]), or the [first] word of each sentence, by
 * passing the parts on to [put].
 */
internal fun emphasis(text: CharSequence, halves: Boolean, first: Boolean, put: (Span) -> Unit) {
    val bold = Format.Face(bold = true, italic = false)
    var fresh = true
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (!c.isLetter()) {
            when {
                c == '\n' || c in ".!?。！？" -> fresh = true
                !c.isWhitespace() && c !in "\"'“”‘’" -> fresh = false
            }
            i++
            continue
        }
        val a = i
        while (i < text.length && text[i].isLetter()) i++
        if (first && fresh) put(Span(a, i, bold))
        else if (halves) put(Span(a, a + (i - a + 1) / 2, bold))
        fresh = false
    }
}

/** Rounds to a whole pixel. */
internal fun Float.whole() = roundToInt()
