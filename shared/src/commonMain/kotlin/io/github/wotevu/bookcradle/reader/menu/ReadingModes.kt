package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.core.ReadingMode
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.Dice
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Shapes
import io.github.wotevu.bookcradle.look.fromSettings
import io.github.wotevu.bookcradle.look.mix
import io.github.wotevu.bookcradle.page.flip
import io.github.wotevu.bookcradle.res.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Reading mode and page animation, for the sheet over a book and for the settings. */
fun modeName(m: ReadingMode) =
    when (m) {
        ReadingMode.SCROLL -> Res.string.reading_scroll
        ReadingMode.LEFT_TO_RIGHT -> Res.string.reading_ltr
        ReadingMode.RIGHT_TO_LEFT -> Res.string.reading_rtl
    }

private fun modeAbout(m: ReadingMode) =
    when (m) {
        ReadingMode.SCROLL -> Res.string.reading_scroll_about
        ReadingMode.LEFT_TO_RIGHT -> Res.string.reading_ltr_about
        ReadingMode.RIGHT_TO_LEFT -> Res.string.reading_rtl_about
    }

/** Names of the [Flips] kinds. */
private val flipNames =
    listOf(
        Res.string.flip_none,
        Res.string.flip_curl,
        Res.string.flip_straight,
        Res.string.flip_slide,
        Res.string.flip_push,
        Res.string.flip_fade,
    )

/** One choice: a picture with its name below. */
@Composable
private fun Choice(
    name: StringResource,
    chosen: Boolean,
    modifier: Modifier,
    onChoose: () -> Unit,
    draw: DrawScope.() -> Unit,
) =
    Column(
        modifier
            .clip(Shapes.chosen)
            .selectable(chosen, role = Role.RadioButton, onClick = onChoose),
        Arrangement.spacedBy(4.dp),
        Alignment.CenterHorizontally,
    ) {
        Canvas(
            Modifier.fillMaxWidth()
                .height(84.dp)
                .clip(Shapes.chosen)
                .border(
                    if (chosen) 2.dp else 1.dp,
                    if (chosen) Look.colors.accent else Look.colors.line,
                    Shapes.chosen,
                ),
            draw,
        )
        Text(
            stringResource(name),
            color = if (chosen) Look.colors.accent else Look.colors.soft,
            style = chosenIn(Look.type.tab, chosen),
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }

@Composable
fun ModeTiles() {
    val now = fromSettings { ReadingMode.now }
    val c = Look.colors
    Column {
        Row(Modifier.selectableGroup().padding(top = 6.dp), Arrangement.spacedBy(8.dp)) {
            for (m in ReadingMode.entries) Choice(
                modeName(m),
                m == now,
                Modifier.weight(1f),
                { ReadingMode.now = m },
            ) {
                sign(m, if (m == now) c.text else c.soft, c.accent)
            }
        }
        Text(
            stringResource(modeAbout(now)),
            Modifier.padding(top = 6.dp, bottom = 8.dp),
            c.soft,
            style = Look.type.small,
        )
    }
}

/** Icon: two pages in reading order, or one long page, with an arrow for the direction. */
private fun DrawScope.sign(m: ReadingMode, ink: Color, arrow: Color) {
    val u = size.height / 84
    val thin = Stroke(1.6f * u)
    val mid = Offset(size.width / 2, size.height / 2 - 7 * u)
    fun page(x: Float, y: Float, w: Float, h: Float, alpha: Float = 1f) {
        val at = Offset(mid.x + (x - w / 2) * u, mid.y + (y - h / 2) * u)
        val col = ink.copy(alpha = alpha)
        drawRoundRect(col, at, Size(w * u, h * u), CornerRadius(2.5f * u), thin)
        var line = 6f
        while (line < h - 4) {
            drawLine(
                col.copy(alpha = alpha * .55f),
                at + Offset(4 * u, line * u),
                at + Offset((if (line > h - 9) w * .6f else w - 4) * u, line * u),
                1.4f * u,
            )
            line += 5
        }
    }
    fun arrow(dx: Float, dy: Float) {
        val a = Offset(mid.x, mid.y + 34 * u)
        val tip = a + Offset(dx, dy) * (8 * u)
        val back = a - Offset(dx, dy) * (8 * u)
        drawLine(arrow, back, tip, 2 * u, StrokeCap.Round)
        for (s in listOf(-1, 1)) drawLine(
            arrow,
            tip,
            tip - Offset(dx * 4 - dy * 4 * s, dy * 4 - dx * 4 * s) * u,
            2 * u,
            StrokeCap.Round,
        )
    }
    when (m) {
        ReadingMode.SCROLL -> {
            page(0f, -3f, 26f, 42f)
            arrow(0f, 1f)
        }
        ReadingMode.LEFT_TO_RIGHT -> {
            page(-13f, 0f, 22f, 32f)
            page(13f, 0f, 22f, 32f, .5f)
            arrow(1f, 0f)
        }
        ReadingMode.RIGHT_TO_LEFT -> {
            page(13f, 0f, 22f, 32f)
            page(-13f, 0f, 22f, 32f, .5f)
            arrow(-1f, 0f)
        }
    }
}

/** Looping previews of the page animations in the book's colours. Static on e-paper. */
@Composable
fun FlipTiles() {
    val mirror = fromSettings { ReadingMode.now == ReadingMode.RIGHT_TO_LEFT }
    val chosen = fromSettings { ReadingMode.flip }
    val back = Color(fromSettings { S.backColor() }).copy(alpha = 1f)
    val ink = Color(fromSettings { S.fontColor() }).copy(alpha = 1f)
    var t by remember { mutableFloatStateOf(.62f) }
    if (!Look.still)
        LaunchedEffect(Unit) {
            val from = withInfiniteAnimationFrameMillis { it }
            while (true) {
                t = (withInfiniteAnimationFrameMillis { it - from } % 2400) / 2400f
            }
        }
    val old = remember(back, ink) { leaf(back, ink, 3) }
    val new = remember(back, ink) { leaf(mix(back, ink, .14f), ink, 4) }
    Column(Modifier.selectableGroup().padding(vertical = 6.dp), Arrangement.spacedBy(10.dp)) {
        for (three in ReadingMode.flips.chunked(3)) Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (k in three) Choice(
                flipNames[k],
                k == chosen,
                Modifier.weight(1f),
                { ReadingMode.flip = k },
            ) {
                val at = ((t - .25f) * 2).coerceIn(0f, 1f)
                val gone = k == 0 && t <= .5f
                withTransform({
                    scale(size.width / old.width, size.height / old.height, Offset.Zero)
                }) {
                    flip(k, old, if (gone) old else new, true, at, mirror)
                }
            }
        }
    }
}

/** A tiny page with lines of text. */
private fun leaf(back: Color, ink: Color, seed: Long) =
    ImageBitmap(150, 168).also { page ->
        val c = Canvas(page)
        val p = Paint().apply { color = back }
        c.drawRect(0f, 0f, 150f, 168f, p)
        p.color = mix(back, ink, .6f)
        val r = Dice(seed)
        for (y in 1..10) c.drawRect(
            15f,
            y * 14.3f,
            150 * (.6f + r.nextFloat() * .3f),
            y * 14.3f + 3.4f,
            p,
        )
    }
