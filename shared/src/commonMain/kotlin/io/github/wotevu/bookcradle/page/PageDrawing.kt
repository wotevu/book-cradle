package io.github.wotevu.bookcradle.page

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import io.github.wotevu.bookcradle.core.Mark
import io.github.wotevu.bookcradle.core.ReadingMode
import io.github.wotevu.bookcradle.core.S
import kotlin.math.max
import kotlin.math.min

/** Draws the page as it is now, also in the middle of a turn. */
internal fun DrawScope.page(s: PageState) {
    // Read here, so that the page is drawn again when something has come.
    s.news
    val u = s.turn
    if (u != null) {
        val mirror = s.reading == ReadingMode.RIGHT_TO_LEFT
        flip(u.kind, u.old, u.new, u.next, u.t, mirror, u.lifted, u.top)
    } else page(s, s.page, s.y, s.settled)
}

/** A picture of the page at this place, for turning it. */
internal fun pictureOf(
    s: PageState,
    p: Laid? = s.page,
    y: Int = s.y,
    settled: Boolean = p !== s.page || y != s.y || s.settled,
): ImageBitmap {
    val b = ImageBitmap(s.width, s.height)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(b), s.size.toSize()) {
        page(s, p, y, settled)
    }
    return b
}

private fun DrawScope.page(s: PageState, p: Laid?, y: Int, settled: Boolean) {
    paper(s)
    if (p == null) return
    val word = s.word
    when {
        word != null -> word(p.style, s, word)
        s.blind >= 0 -> {
            var next = y
            repeat(s.columns) { next = p.next(next) }
            val edge = s.areaTop + s.blind
            clipRect(top = edge) { columns(s, p, y, true) }
            if (next < p.height) clipRect(bottom = edge) { columns(s, p, next, true) }
            drawRect(s.edge, Offset(0f, edge - 1), Size(size.width, 1 + s.dp(1f)))
        }
        s.flows -> flow(s, p, y)
        else -> columns(s, p, y, settled)
    }
    statusLine(s, p, y)
    if (S.ruler()) ruler(s, p.style)
}

/** The picture of the paper behind the text. */
internal class Paper(val tile: ImageBitmap) {
    val pattern = ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
}

private fun DrawScope.paper(s: PageState) {
    drawRect(Color(S.backColor() or 0xFF000000.toInt()))
    val paper = s.paper ?: return
    val tile = paper.tile
    val alpha = S.textureAlpha() / 100f
    if (S.texture().startsWith("file:")) {
        // A picture of one's own fills the page.
        val k = max(size.width / tile.width, size.height / tile.height)
        val w = (tile.width * k).whole()
        val h = (tile.height * k).whole()
        drawImage(
            tile,
            dstOffset = IntOffset(((size.width - w) / 2).whole(), ((size.height - h) / 2).whole()),
            dstSize = IntSize(w, h),
            alpha = alpha,
            filterQuality = FilterQuality.Medium,
        )
    } else drawRect(paper.pattern, alpha = alpha)
}

/** The chapter at the top and as many neighbours as are in view. */
private fun DrawScope.flow(s: PageState, p: Laid, y: Int) {
    clipRect(top = s.areaTop.toFloat(), bottom = s.areaBottom.toFloat()) {
        var top = s.areaTop - y
        part(s, p, top)
        if (s.endless) {
            var i = p.chapter.index
            while (top > s.areaTop) {
                val q = s.here(--i) ?: break
                top -= q.height + s.seam
                part(s, q, top)
            }
            var low = s.areaTop - y + p.height + s.seam
            i = p.chapter.index
            while (low < s.areaBottom) {
                val q = s.here(++i) ?: break
                part(s, q, low)
                low += q.height + s.seam
            }
        }
    }
    s.selection?.let { handles(s, p, it) }
}

/** A chapter whose first line is at [top] on the screen, as far as it is in view. */
private fun DrawScope.part(s: PageState, p: Laid, top: Int) {
    val from = (s.areaTop - top).coerceAtLeast(0)
    val to = min(p.height, s.areaBottom - top)
    if (from < to) translate(s.left.toFloat(), top.toFloat()) { lines(s, p, from, to) }
}

private fun DrawScope.columns(s: PageState, p: Laid, y: Int, settled: Boolean) {
    var at = y
    for (k in 0 until s.columns) {
        if (at >= p.height) break
        val end = p.next(at)
        val low =
            if (settled || s.columns > 1) min(s.areaBottom, s.areaTop + end - at) else s.areaBottom
        clipRect(top = s.areaTop.toFloat(), bottom = max(low, s.areaTop + 1).toFloat()) {
            translate(
                (s.left + k * (s.columnWidth + s.gap)).toFloat(),
                (s.areaTop - at).toFloat(),
            ) {
                lines(s, p, at, if (settled || s.columns > 1) end else at + s.room)
            }
        }
        at = end
    }
    if (p === s.page) s.selection?.let { handles(s, p, it) }
}

/** The text between two places of a chapter, with everything that is marked in it. */
private fun DrawScope.lines(s: PageState, p: Laid, from: Int, to: Int) {
    val marks = s.marksOf(p.chapter)
    for ((m, r) in marks) mark(s, p, m, r, from, to)
    if (p === s.page) {
        val chosen = if (p.style.night) CHOSEN_NIGHT else CHOSEN_DAY
        s.found?.let { shade(s, p, it, from, to, FOUND) }
        s.spoken?.let { shade(s, p, it, from, to, chosen) }
        s.selection?.let { shade(s, p, it, from, to, chosen) }
    }
    p.draw(this, from, to) { pic, box -> picture(s, p.style, pic, box) }
    for ((m, r) in marks) if (m.note.isNotEmpty()) noteSign(s, p, r)
    if (S.printPages()) printPages(s, p, from, to)
}

private fun DrawScope.picture(s: PageState, style: PageStyle, pic: Pic, box: Rect) {
    val most = max(box.width, box.height).whole()
    val b = s.gallery?.get(pic.href, most)
    if (b == null) {
        drawRoundRect(
            style.color.copy(alpha = .12f),
            box.topLeft,
            box.size,
            CornerRadius(s.dp(4f)),
        )
        return
    }
    val light = if (style.night && S.nightImages()) 1 - S.nightImagesDim() / 100f else 1f
    drawImage(
        b,
        dstOffset = IntOffset(box.left.whole(), box.top.whole()),
        dstSize = IntSize(box.width.whole(), box.height.whole()),
        colorFilter =
            if (light < 1f)
                ColorFilter.colorMatrix(ColorMatrix().apply { setToScale(light, light, light, 1f) })
            else null,
        filterQuality = FilterQuality.Medium,
    )
}

private fun inView(r: IntRange, p: Laid, from: Int, to: Int) =
    p.top(r.last) >= p.lineTop(p.lineAt(from)) && p.top(r.first) < to

private fun DrawScope.shade(
    s: PageState,
    p: Laid,
    r: IntRange,
    from: Int,
    to: Int,
    color: Color,
) {
    if (!inView(r, p, from, to)) return
    val d = s.dp(1.5f)
    for (b in p.bands(r, from, to)) if (b.width > 0)
        drawRoundRect(
            color,
            Offset(b.left - d, b.top),
            Size(b.width + 2 * d, b.height),
            CornerRadius(2 * d),
        )
}

private fun DrawScope.mark(s: PageState, p: Laid, m: Mark, r: IntRange, from: Int, to: Int) {
    if (!inView(r, p, from, to)) return
    val thick = s.dp(1.6f)
    val full = Color(m.color or 0xFF000000.toInt())
    for (b in p.bands(r, from, to)) when (m.style) {
        Mark.FILLED ->
            drawRect(full.copy(alpha = if (p.style.night) .44f else .5f), b.topLeft, b.size)
        Mark.UNDER -> drawRect(full, Offset(b.left, b.bottom - thick), Size(b.width, thick))
        Mark.STRIKE ->
            drawRect(
                full,
                Offset(b.left, b.bottom - p.style.size * .62f),
                Size(b.width, thick),
            )
        else -> {
            val wave = Path()
            val step = s.dp(3f)
            var x = b.left
            var up = true
            wave.moveTo(x, b.bottom - thick)
            while (x < b.right) {
                wave.relativeQuadraticTo(step / 2, if (up) -step else step, step, 0f)
                x += step
                up = !up
            }
            drawPath(wave, full, style = Stroke(thick))
        }
    }
}

/** A small sign at the end of a highlight that has a note. */
private fun DrawScope.noteSign(s: PageState, p: Laid, r: IntRange) {
    val x = p.x(r.last + 1, true)
    val y = p.baseline(p.lineOf(r.last)) - p.style.size * .95f
    val d = s.dp(5f)
    drawCircle(Color(0xFFFFD54F), d, Offset(x + d * .4f, y))
    for (k in -1..1) drawRect(
        Color(0xFF5D4037),
        Offset(x - d * .1f, y + k * d * .4f - 1),
        Size(d, 2f),
    )
}

/** Page numbers of the printed book, if it has them. */
private fun DrawScope.printPages(s: PageState, p: Laid, from: Int, to: Int) {
    for ((id, at) in p.chapter.shownIds) {
        if (!id.startsWith("page:")) continue
        val l = p.lineOf(at)
        if (p.lineTop(l) < from || p.lineTop(l) >= to) continue
        val t =
            s.small.measure(
                id.substring(5),
                TextStyle(p.style.color.copy(alpha = .59f), s.dp(9.5f).sp),
            )
        val right = s.columnWidth + min(s.left.toFloat(), s.dp(13f))
        drawText(t, topLeft = Offset(right - t.size.width, p.baseline(l) - t.firstBaseline))
    }
}

/** The handles of a selection; the tip of the roof points to its start or end. */
private fun DrawScope.handles(s: PageState, p: Laid, r: IntRange) {
    val half = s.dp(12.5f)
    val roof = s.dp(12f)
    for (end in listOf(false, true)) {
        val at = s.handle(p, if (end) r.last + 1 else r.first, end)
        drawPath(
            Path().apply {
                moveTo(at.x, at.y)
                lineTo(at.x + half, at.y + roof)
                lineTo(at.x - half, at.y + roof)
                close()
            },
            Color(0xFF56C3F2),
        )
        drawRect(
            Color(0xFF1B87C9),
            Offset(at.x - half, at.y + roof),
            Size(2 * half, s.dp(22f)),
        )
    }
}

private fun DrawScope.ruler(s: PageState, style: PageStyle) {
    val high = style.pitch * S.rulerSize()
    val start = if (s.rulerY < 0) s.areaTop + s.room / 3f else s.rulerY
    val top = start.coerceIn(s.areaTop.toFloat(), max(s.areaTop.toFloat(), s.areaBottom - high))
    val color =
        Color(S.rulerColor() or 0xFF000000.toInt()).copy(alpha = (100 - S.rulerAlpha()) / 100f)
    if (S.rulerStyle() == 0) drawRect(color, Offset(0f, top), Size(size.width, high))
    else {
        drawRect(color, size = Size(size.width, top))
        drawRect(
            color,
            Offset(0f, top + high),
            Size(size.width, (size.height - top - high).coerceAtLeast(0f)),
        )
    }
}

private fun DrawScope.word(style: PageStyle, s: PageState, word: String) {
    var high = style.size * 1.7f
    var t = s.small.measure(word, style.word(high), softWrap = false, maxLines = 1)
    val most = size.width * .92f
    if (t.size.width > most) {
        high *= most / t.size.width
        t = s.small.measure(word, style.word(high), softWrap = false, maxLines = 1)
    }
    drawText(
        t,
        topLeft = Offset((size.width - t.size.width) / 2, size.height * .45f - t.firstBaseline),
    )
}

private val FOUND = Color(0x80FFB300)
private val CHOSEN_NIGHT = Color(0xFF136DA5)
private val CHOSEN_DAY = Color(0xFFA5D3F2)
