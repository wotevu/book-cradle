package io.github.wotevu.bookcradle.look

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos

/**
 * The app mark, as on the launcher icon. Its last book tips and leans back while something is
 * loading. Omit [ground] on the sky and at small sizes.
 */
@Composable
fun AppMark(
    size: Dp,
    modifier: Modifier = Modifier,
    rocking: Boolean = false,
    ground: Boolean = true,
) {
    val c = Look.colors
    val turn by
        if (rocking && !Look.still)
            rememberInfiniteTransition(label = "books")
                .animateFloat(
                    0f,
                    (2 * PI).toFloat(),
                    infiniteRepeatable(tween(1500, easing = LinearEasing)),
                    label = "books",
                )
        else remember { mutableFloatStateOf(0f) }
    val books = if (ground && !c.paper) c.onSky else c.text
    val last = if (c.paper) c.text else if (ground) c.skyAccent else c.accent
    Canvas(
        modifier
            .size(size)
            .then(
                if (ground && !c.paper) Modifier.clip(RoundedCornerShape(22)).nightSky(11, 0)
                else Modifier
            )
    ) {
        books(books, last, ground, LEAN - (LEAN - 1) * (1 - cos(turn)) / 2)
    }
}

/** Lean of the last book, in degrees. */
private const val LEAN = 16f

/**
 * Three books on a shelf, the last one leaning by [lean], in the numbers of the launcher icon. With
 * [ground] they are as large as on the icon, otherwise they fill the square.
 */
private fun DrawScope.books(books: Color, last: Color, ground: Boolean, lean: Float) {
    val k = size.minDimension / if (ground) 72f else 52f
    /** The last book, or the space it takes with a margin of [room]. */
    fun leaning(room: Float = 0f) =
        Path().apply {
            addRect(Rect(64.5f - room, 33f - room, 75.5f + room, 79f + room))
            transform(
                Matrix().apply {
                    translate(70f, 79f)
                    rotateZ(-lean)
                    translate(-70f, -79f)
                }
            )
        }
    withTransform({
        translate(center.x, center.y)
        scale(k, k, Offset.Zero)
        translate(-52.7f, -55.7f)
    }) {
        fun others() {
            drawRect(books, Offset(30f, 31f), Size(11f, 48f))
            drawRect(books, Offset(45f, 37f), Size(11f, 42f))
        }
        // In one colour, a thin gap separates the last two books.
        if (books == last) clipPath(leaning(1.6f), ClipOp.Difference) { others() } else others()
        drawPath(leaning(), last)
    }
}

/** Full-screen empty state: app mark, message and actions. */
@Composable
fun QuietPage(
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    rocking: Boolean = false,
    button: @Composable () -> Unit = {},
) =
    Column(
        modifier.fillMaxSize().padding(horizontal = 24.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally,
    ) {
        AppMark(112.dp, Modifier.padding(bottom = 14.dp), rocking)
        Text(title, style = Look.type.title, textAlign = TextAlign.Center)
        Text(
            text,
            Modifier.widthIn(max = 300.dp).padding(bottom = 10.dp),
            Look.colors.soft,
            textAlign = TextAlign.Center,
        )
        button()
    }
