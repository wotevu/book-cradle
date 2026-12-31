package io.github.wotevu.bookcradle.look

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp

/** The stars on a grid of 92 by 64; each is joined to the next, and the last to the fourth. */
private val stars =
    listOf(8 to 22, 24 to 14, 40 to 18, 54 to 28, 58 to 46, 78 to 50, 82 to 32).map { (x, y) ->
        Offset(x.toFloat(), y.toFloat())
    }

/** The small constellation beside the name of the app. */
@Composable
fun SevenStars(modifier: Modifier = Modifier) {
    val ink = Look.colors.accent
    Canvas(modifier) {
        val k = size.width / 92
        for ((a, b) in stars.zipWithNext() + (stars.last() to stars[3])) drawLine(
            ink,
            a * k,
            b * k,
            1.dp.toPx(),
            alpha = .55f,
        )
        for (s in stars) drawCircle(ink, 3 * k, s * k)
    }
}
