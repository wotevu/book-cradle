package io.github.wotevu.bookcradle.page

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Page turn animations, drawn by [flip]. Kinds: 0 instant, 1 curl held by the corner, 2 straight
 * curl from the side, 3 slide, 4 push, 5 fade, [UP] for changing chapter in scroll mode.
 */
object Flips {
    const val UP = 6

    fun time(kind: Int) = if (kind in 1..2) 460L else 300L

    /** Default corner lift of a curl that is not held, as a fraction of the page height. */
    fun lift(at: Float) = sin(at * PI).toFloat() * .16f
}

/**
 * Draws progress [at] (0 to 1) of turning from page [old] to page [new], both of the same size.
 * [mirror]: the next page comes from the left, for right-to-left reading. [top]: the curl uses the
 * upper corner instead of the lower; [lift] is how far the corner is off its edge.
 */
fun DrawScope.flip(
    kind: Int,
    old: ImageBitmap,
    new: ImageBitmap,
    forward: Boolean,
    at: Float,
    mirror: Boolean,
    lift: Float = Flips.lift(at),
    top: Boolean = false,
) {
    val w = old.width.toFloat()
    val h = old.height.toFloat()
    // Pages that move aside are not to be seen beside the page.
    clipRect(0f, 0f, w, h) {
        when (kind) {
            1,
            2 -> {
                // The fold is drawn mirrored, with the page pictures mirrored back.
                withTransform({ if (mirror) scale(-1f, 1f, Offset(w / 2, 0f)) }) {
                    val up = if (kind == 1) lift else 0f
                    if (forward) curl(old, new, at, up, top, mirror)
                    else curl(new, old, 1 - at, up, top, mirror)
                }
            }
            3 -> {
                val s = if (mirror) 1 else -1
                if (forward) cover(old, new, s * w * at) else cover(new, old, s * w * (1 - at))
            }
            4 -> {
                val s = if (forward != mirror) -1 else 1
                drawImage(old, Offset(s * w * at, 0f))
                drawImage(new, Offset(s * w * (at - 1), 0f))
            }
            5 -> {
                drawImage(old)
                drawImage(new, alpha = (255 * at).toInt() / 255f)
            }
            Flips.UP -> {
                val s = if (forward) -1 else 1
                drawImage(old, Offset(0f, s * h * at))
                drawImage(new, Offset(0f, s * h * (at - 1)))
            }
            else -> drawImage(new)
        }
    }
}

/** The upper page slides away, uncovering the lower one. */
private fun DrawScope.cover(upper: ImageBitmap, lower: ImageBitmap, dx: Float) {
    val w = upper.width.toFloat()
    val h = upper.height.toFloat()
    val d = w * .05f
    drawImage(lower)
    // The shadow at the edge of the upper page, while that edge is on the page.
    fun shadow(edge: Float, to: Float) =
        drawRect(
            Brush.linearGradient(
                listOf(Color(0x90000000), Color.Transparent),
                Offset(edge, 0f),
                Offset(to, 0f),
            ),
            Offset(minOf(edge, to), 0f),
            Size(d, h),
        )
    if (dx > 0f && dx < w) shadow(dx, dx - d)
    if (dx < 0f && dx > -w) shadow(w + dx, w + dx + d)
    drawImage(upper, Offset(dx, 0f))
}

/** Paper fold: the fold line lies halfway between the corner and the position it was dragged to. */
private fun DrawScope.curl(
    upper: ImageBitmap,
    lower: ImageBitmap,
    at: Float,
    lift: Float,
    top: Boolean,
    mirror: Boolean,
) {
    val w = upper.width.toFloat()
    val h = upper.height.toFloat()
    fun page(b: ImageBitmap, alpha: Float = 1f) =
        if (mirror) scale(-1f, 1f, Offset(w / 2, 0f)) { drawImage(b, alpha = alpha) }
        else drawImage(b, alpha = alpha)
    page(lower)
    if (at >= 1f) return
    if (at <= 0f) {
        page(upper)
        return
    }
    val edge = if (top) 0f else h
    var px = w - 2 * w * at
    var py = edge + (if (top) 1 else -1) * lift * h
    // Paper does not stretch: the corner stays within one page width of the spine.
    val reach = hypot(px, py - edge)
    if (reach > w) {
        px *= w / reach
        py = edge + (py - edge) * w / reach
    }
    val dx = px - w
    val dy = py - edge
    val len = hypot(dx, dy).coerceAtLeast(1f)
    val nx = dx / len
    val ny = dy / len // points away from the corner
    val mx = (px + w) / 2
    val my = (py + edge) / 2
    val far = 3 * (w + h)
    fun half(side: Int) =
        Path().apply {
            val ax = mx - ny * far
            val ay = my + nx * far
            val bx = mx + ny * far
            val by = my - nx * far
            moveTo(ax, ay)
            lineTo(bx, by)
            lineTo(bx + nx * far * side, by + ny * far * side)
            lineTo(ax + nx * far * side, ay + ny * far * side)
            close()
        }
    val flat = half(1)
    val gone = half(-1)
    // A gradient from the fold line towards or away from the corner.
    fun across(length: Float, vararg stops: Pair<Float, Color>) =
        Brush.linearGradient(
            *stops,
            start = Offset(mx, my),
            end = Offset(mx + nx * length, my + ny * length),
        )
    val page = Size(w, h)
    // The part that is still flat.
    clipPath(flat) { page(upper) }
    // The fold's shadow on the page below.
    val deep = w * .11f * sin(at * PI).toFloat() + 1
    clipPath(gone) {
        drawRect(
            across(-deep, 0f to Color(0x98000000), .4f to Color(0x38000000), 1f to Color(0)),
            size = page,
        )
    }
    // The folded part, mirrored across the fold line.
    val fold =
        Matrix().also {
            val k = 2 * (mx * nx + my * ny)
            it[0, 0] = 1 - 2 * nx * nx
            it[1, 0] = -2 * nx * ny
            it[3, 0] = k * nx
            it[0, 1] = -2 * nx * ny
            it[1, 1] = 1 - 2 * ny * ny
            it[3, 1] = k * ny
        }
    val flap = Path()
    flap.op(Path().apply { addRect(Rect(0f, 0f, w, h)) }, gone, PathOperation.Intersect)
    flap.transform(fold)
    // The flap's soft shadow on the flat part, around its free edges.
    val free = len / 2
    val paper = back(upper)
    clipPath(flat) { shadowed(flap, paper, w * .035f, Color(0x80000000)) }
    // The back of the sheet: faint show-through of the text, plus shading to look curved.
    clipPath(flap) {
        clipPath(flat) {
            drawRect(paper, size = page)
            withTransform({ transform(fold) }) { page(upper, 46 / 255f) }
            val wide = (w * .24f).coerceAtMost(free.coerceAtLeast(1f))
            drawRect(
                across(
                    wide,
                    0f to Color(0x78000000),
                    .22f to Color(0x10000000),
                    .42f to Color(0x26FFFFFF),
                    .75f to Color(0x0C000000),
                    1f to Color(0),
                ),
                size = page,
            )
        }
    }
}

/** The colour of the back of [sheet]: its own paper, a little lighter. */
private fun back(sheet: ImageBitmap): Color {
    val one = IntArray(1)
    sheet.readPixels(one, sheet.width / 2, 2, 1, 1)
    fun lighter(shift: Int) = ((one[0] shr shift and 0xFF) * 9 + 255) / 10
    return Color(lighter(16), lighter(8), lighter(0))
}

/**
 * Fills [path] with [color] and lets it cast a soft [shadow] all around, [radius] wide. Compose has
 * no such thing for a path, so each system draws it.
 */
internal expect fun DrawScope.shadowed(path: Path, color: Color, radius: Float, shadow: Color)
