package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.config.Squares
import io.github.wotevu.bookcradle.config.seat
import io.github.wotevu.bookcradle.config.words
import io.github.wotevu.bookcradle.core.ReadingMode
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.reader.Zones
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Stage
import org.jetbrains.compose.resources.stringResource

/** What lies over the page while a tip is shown. */
private val DIM = Color(0xEB000000)
private val ON_DIM = Color(0xFFF3F0E8)

/** Shown with the first book: what a tap does. The one that ends it opens the [menu]. */
fun Stage.readerTip(menu: () -> Unit) {
    S.tipReader.set(false)
    tip { o ->
        Box(
            Modifier.fillMaxSize().clickable(null, null, role = Role.Button) { o.then(menu) },
            Alignment.Center,
        ) {
            if (ReadingMode.now.pages || Zones.grid() != null) Areas(Modifier.fillMaxSize())
            else
                Column(
                    Modifier.fillMaxWidth(),
                    Arrangement.spacedBy(16.dp),
                    Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.hand, null, Modifier.size(56.dp), ON_DIM)
                    Text(
                        stringResource(Res.string.tip_tap_anywhere),
                        Modifier.padding(horizontal = 40.dp),
                        ON_DIM,
                        style = Look.type.title,
                        textAlign = TextAlign.Center,
                    )
                }
        }
    }
}

/** The gestures of read aloud, once, before it begins. Back leaves it without starting. */
fun Stage.aloudTip(start: () -> Unit) {
    S.tipAloud.set(false)
    tip { o ->
        TipCard(stringResource(Res.string.set_gestures)) {
            TipLine({ gesture(it, 1, 0f, 0f) }, stringResource(Res.string.tip_aloud_tap))
            TipLine({ gesture(it, 1, 0f, 1f) }, stringResource(Res.string.tip_aloud_line))
            TipLine({ gesture(it, 2, 0f, 1f) }, stringResource(Res.string.tip_aloud_speed))
            TipLine({ gesture(it, 1, 1f, 0f) }, stringResource(Res.string.tip_aloud_stop))
            TipLine(stringResource(Res.string.tip_aloud_lock)) {
                Icon(Icons.unlock, null, Modifier.size(26.dp), Look.colors.accent)
            }
            CradleButton(
                stringResource(Res.string.tip_start),
                { o.then(start) },
                Modifier.fillMaxWidth().padding(top = 16.dp),
            )
        }
    }
}

/** Asks for what read aloud needs to go on in the background. [go] is called in any case. */
fun Stage.askToRunOn(go: () -> Unit) =
    ask(
        say(Res.string.run_on),
        say(Res.string.run_on_text),
        say(Res.string.run_on_yes),
        say(Res.string.run_on_no),
        go,
    ) {
        runOn(go)
    }

/** The areas of the page for taps, drawn over it. */
@Composable
private fun Areas(modifier: Modifier) =
    BoxWithConstraints(modifier.fillMaxWidth().padding(6.dp)) {
        val spots = remember { Zones.grid()?.let(Squares::nine) ?: Squares.zones(S.tapZones()) }
        val wide = maxWidth
        val high = maxHeight
        // Later areas lie on top of earlier ones, so each hides what is below it.
        for (s in spots) for (f in s.frames) Box(
            Modifier.offset(wide * f.left, high * f.top)
                .size(wide * (f.right - f.left), high * (f.bottom - f.top))
                .padding(3.dp)
                .clip(Shapes.choice)
                .background(Color(0xFF15161B))
                .border(1.dp, ON_DIM.copy(alpha = .45f), Shapes.choice)
        )
        val seats = remember(wide, high) { spots.indices.map { seat(spots, it, 148f, 280f) } }
        spots.forEachIndexed { i, s ->
            val w = wide * (seats[i].wide / 148f) - 8.dp
            Column(
                Modifier.offset(wide * seats[i].x - w / 2, high * seats[i].y - 40.dp)
                    .size(w, 80.dp),
                Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                Alignment.CenterHorizontally,
            ) {
                Icon(s.act.words.icon, null, Modifier.size(26.dp), ON_DIM)
                Text(
                    stringResource(s.act.words.short),
                    color = ON_DIM,
                    style = Look.type.smallStrong,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
        }
    }

@Composable
private fun BoxScope.TipCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) =
    Column(
        Modifier.align(Alignment.BottomCenter)
            .padding(12.dp)
            .widthIn(max = WIDE)
            .fillMaxWidth()
            .clip(Shapes.card)
            .background(Look.colors.card)
            .border(1.dp, Look.colors.line, Shapes.card)
            .verticalScroll(rememberScrollState())
            .padding(18.dp)
    ) {
        Text(title, Modifier.semantics { heading() }, style = Look.type.title)
        Spacer(Modifier.height(8.dp))
        content()
    }

@Composable
private fun TipLine(draw: DrawScope.(Color) -> Unit, text: String) {
    val ink = Look.colors.accent
    TipLine(text) { Canvas(Modifier.size(30.dp)) { draw(ink) } }
}

@Composable
private fun TipLine(text: String, sign: @Composable () -> Unit) =
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp), Alignment.Center) { sign() }
        Text(text, Modifier.weight(1f), style = Look.type.body)
    }

/** One or two [fingers] that move along x or y, or stay where they are. */
private fun DrawScope.gesture(ink: Color, fingers: Int, x: Float, y: Float) {
    val u = size.width / 30
    val still = x == 0f && y == 0f
    for (k in 0 until fingers) {
        val at = Offset(size.width / 2 + (k * 2 - fingers + 1) * 6 * u, size.height / 2)
        drawCircle(ink, 3.6f * u, at)
        if (still)
            drawCircle(
                ink.copy(alpha = .55f),
                8 * u,
                at,
                style = androidx.compose.ui.graphics.drawscope.Stroke(1.6f * u),
            )
        else
            for (way in listOf(-1, 1)) {
                val go = Offset(x, y) * way.toFloat()
                val side = Offset(go.y, go.x)
                val tip = at + go * (13 * u)
                drawLine(ink, at + go * (6.5f * u), tip, 1.8f * u, StrokeCap.Round)
                for (s in listOf(-1f, 1f)) drawLine(
                    ink,
                    tip,
                    tip - go * (3.2f * u) + side * (3.2f * u * s),
                    1.8f * u,
                    StrokeCap.Round,
                )
            }
    }
}

/** A layer over the whole page, which stays in view behind it. */
private fun Stage.tip(content: @Composable BoxScope.(Over) -> Unit) =
    over({}) { o ->
        Box(
            Modifier.fillMaxSize()
                .background(DIM)
                .pointerInput(Unit) {}
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
        ) {
            content(o)
        }
    }
