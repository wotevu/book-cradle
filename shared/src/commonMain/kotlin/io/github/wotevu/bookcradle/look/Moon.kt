package io.github.wotevu.bookcradle.look

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Progress shown as a moon: a sliver at the start, full when the book is finished. [part] is 0
 * to 1. The caller must state the progress in text for screen readers.
 */
@Composable
fun Moon(
    part: Float,
    size: Dp = 22.dp,
    lit: Color = Look.colors.accent,
    modifier: Modifier = Modifier,
) {
    val unlit = Look.colors.unlit
    val rim = Look.colors.rim
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension * .375f
        val c = center
        drawCircle(unlit, r, c)
        drawCircle(rim, r, c, style = Stroke(this.size.minDimension / 24f))
        val p = part.coerceIn(0f, 1f)
        if (p >= .995f) {
            drawCircle(lit, r, c)
            return@Canvas
        }
        if (p <= .005f) return@Canvas
        // The lit side is the right half; the terminator is half an ellipse that bulges right while
        // waxing and left later.
        val w = abs(1 - 2 * p) * r
        val path =
            Path().apply {
                moveTo(c.x, c.y - r)
                arcTo(Rect(Offset(c.x - r, c.y - r), Size(2 * r, 2 * r)), -90f, 180f, false)
                arcTo(
                    Rect(Offset(c.x - w, c.y - r), Size(2 * w, 2 * r)),
                    90f,
                    if (p < .5f) -180f else 180f,
                    false,
                )
                close()
            }
        drawPath(path, lit)
    }
}
