package io.github.wotevu.bookcradle.look

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.core.hex
import io.github.wotevu.bookcradle.core.readColor
import io.github.wotevu.bookcradle.res.*
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.jetbrains.compose.resources.stringResource

/** "#1A2B3C", with the alpha byte first if [alpha]. */
fun hex(c: Int, alpha: Boolean = false): String =
    if (alpha) "#" + c.hex(8) else "#" + (c and 0xFFFFFF).hex(6)

private val ready =
    listOf(
        Color.White.toArgb(),
        Color.Gray.toArgb(),
        Color.Black.toArgb(),
        Color.Red.toArgb(),
        Color.Yellow.toArgb(),
        Color.Green.toArgb(),
        Color.Cyan.toArgb(),
        Color.Blue.toArgb(),
        Color.Magenta.toArgb(),
    )

/**
 * Colour picker: wheel, presets, a slider per channel and a hex field. With [alpha] the colour can
 * be translucent.
 */
@Composable
fun Mixer(
    color: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    alpha: Boolean = false,
) =
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        fun solid(c: Int) =
            (c and 0xFFFFFF) or if (alpha) color and 0xFF000000.toInt() else 0xFF000000.toInt()
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Box(
                Modifier.width(56.dp)
                    .height(124.dp)
                    .clip(Shapes.choice)
                    .background(Color(color))
                    .border(1.dp, Look.colors.line, Shapes.choice)
            )
            Wheel(color) { onChange(solid(it)) }
            Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                for (three in ready.chunked(3)) Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (c in three) {
                        val name = hex(c)
                        Box(
                            Modifier.weight(1f)
                                .height(36.dp)
                                .clip(Shapes.chosen)
                                .background(Color(c))
                                .border(1.dp, Look.colors.line, Shapes.chosen)
                                .selectable(solid(c) == color, role = Role.RadioButton) {
                                    onChange(solid(c))
                                }
                                .semantics { contentDescription = name }
                        )
                    }
                }
            }
        }
        for ((name, shift) in
            listOf(Res.string.mix_red to 16, Res.string.mix_green to 8, Res.string.mix_blue to 0) +
                if (alpha) listOf(Res.string.mix_alpha to 24) else emptyList()) {
            val says = stringResource(name)
            val v = color ushr shift and 255
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(says, Modifier.width(76.dp), Look.colors.soft, style = Look.type.small)
                SlideBar(
                    v.toFloat(),
                    {
                        onChange(
                            color and
                                (255 shl shift).inv() or
                                (it.toInt().coerceIn(0, 255) shl shift)
                        )
                    },
                    says,
                    Modifier.weight(1f).height(34.dp),
                    0f..255f,
                )
                Text(
                    "$v",
                    Modifier.width(38.dp),
                    style = Look.type.smallStrong,
                    textAlign = TextAlign.End,
                )
            }
        }
        // Typed text is left alone while it already matches the colour or is not yet valid.
        var typed by remember { mutableStateOf(hex(color, alpha)) }
        fun read(s: String) =
            readColor(if (s.startsWith("#")) s else "#$s")?.let { if (alpha) it else solid(it) }
        if (read(typed).let { it != null && it != color }) typed = hex(color, alpha)
        Field(
            typed,
            {
                typed = it
                read(it)?.let(onChange)
            },
            stringResource(Res.string.mix_number),
            Modifier.padding(top = 2.dp),
            wrong = read(typed) == null,
        )
    }

/** Hue goes around the wheel, saturation from the centre outwards. */
@Composable
private fun Wheel(color: Int, onPick: (Int) -> Unit) {
    val pick by rememberUpdatedState(onPick)
    val says = stringResource(Res.string.mix_wheel)
    val rim = Look.colors.line
    val mark = Look.colors
    val hues = remember {
        List(13) { Color.hsv(it * 30f % 360, 1f, 1f) }
    }
    Canvas(
        Modifier.size(124.dp)
            .semantics { contentDescription = says }
            .pointerInput(Unit) {
                awaitEachGesture {
                    fun at(p: Offset) {
                        val x = p.x - size.width / 2f
                        val y = p.y - size.height / 2f
                        pick(
                            Color.hsv(
                                    (atan2(y, x) * 180 / PI.toFloat() + 360) % 360,
                                    (hypot(x, y) / (size.width / 2f)).coerceIn(0f, 1f),
                                    1f,
                                )
                                .toArgb()
                        )
                    }
                    val down = awaitFirstDown()
                    down.consume()
                    at(down.position)
                    while (true) {
                        val e =
                            awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!e.pressed) break
                        e.consume()
                        at(e.position)
                    }
                }
            }
    ) {
        val r = size.minDimension / 2
        drawCircle(Brush.sweepGradient(hues))
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f))))
        drawCircle(rim, r - .5.dp.toPx(), style = Stroke(1.dp.toPx()))
        val h = Color(color).hsv()
        val a = h.hue / 180 * PI.toFloat()
        val at = center + Offset(cos(a), sin(a)) * (h.saturation * (r - 7.dp.toPx()))
        drawCircle(mark.shade, 7.dp.toPx(), at)
        drawCircle(mark.star, 5.5.dp.toPx(), at)
        drawCircle(Color(color or Color.Black.toArgb()), 4.dp.toPx(), at)
    }
}
