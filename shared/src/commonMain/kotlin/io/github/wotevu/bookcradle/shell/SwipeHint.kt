package io.github.wotevu.bookcradle.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.res.*
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** How far the hand moves to each side of the middle. */
private val REACH = 76.dp

/** How much of the Library shows when Home gives way. */
private val PEEK = 92.dp

/** How often the hand swipes. */
private const val ROUNDS = 5

/** Moves the pages by [by] pixels. A finger on them takes over at once. */
private suspend fun PagerState.pull(by: Float, ms: Int) = scroll {
    var was = 0f
    animate(0f, by, animationSpec = tween(ms, easing = FastOutSlowInEasing)) { v, _ ->
        scrollBy(v - was)
        was = v
    }
}

/**
 * While [on], a tap anywhere ends the hint and does nothing else; a swipe goes through to the
 * pages. This has to stay in place when the hint ends: taking it away in the middle of a swipe
 * would cancel the swipe.
 */
internal fun Modifier.endsOnTap(on: () -> Boolean, onEnd: () -> Unit) =
    pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (on())
                waitForUpOrCancellation(PointerEventPass.Initial)?.let {
                    it.consume()
                    onEnd()
                }
        }
    }

/**
 * Shown on Home after the introduction, because nothing else tells that the Library lies beside it:
 * a hand swipes to the left, and Home gives way a little. Ends with the first swipe.
 */
@Composable
internal fun BoxScope.SwipeHint(pager: PagerState, onEnd: () -> Unit) {
    val ground = Look.colors.bg
    val still = Look.still
    val peek = with(LocalDensity.current) { PEEK.toPx() }
    // 0: the hand is at the right; 1: at the left.
    val way = remember { Animatable(if (still) .5f else 0f) }
    val seen = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(pager) {
        pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) onEnd() }
    }
    if (!still)
        LaunchedEffect(pager) {
            delay(900)
            repeat(ROUNDS) {
                way.snapTo(0f)
                seen.animateTo(1f, tween(260))
                coroutineScope {
                    launch { way.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
                    pager.pull(peek, 900)
                }
                seen.animateTo(0f, tween(260))
                pager.pull(-peek, 420)
                delay(1100)
            }
            // The hand stays in the middle until something is touched.
            way.snapTo(.5f)
            seen.animateTo(1f, tween(260))
        }
    Column(
        Modifier.align(Alignment.BottomCenter)
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to ground.copy(alpha = 0f),
                    .4f to ground.copy(alpha = .94f),
                    1f to ground,
                )
            )
            .navigationBarsPadding()
            .padding(top = 96.dp, bottom = 40.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterHorizontally,
    ) {
        val c = Look.colors
        Box(
            Modifier.size(REACH * 2 + 64.dp, 64.dp).drawBehind {
                // The trail the finger leaves, brightest at the finger.
                val from = size.width / 2 + REACH.toPx()
                val to = from - REACH.toPx() * 2 * way.value
                if (from - to > 1f)
                    drawLine(
                        Brush.horizontalGradient(
                            listOf(c.accent.copy(alpha = .75f * seen.value), Color.Transparent),
                            to,
                            from,
                        ),
                        Offset(to, 20.dp.toPx()),
                        Offset(from, 20.dp.toPx()),
                        3.dp.toPx(),
                    )
            },
            Alignment.Center,
        ) {
            Icon(
                Icons.hand,
                null,
                Modifier.size(52.dp).graphicsLayer {
                    translationX = REACH.toPx() * (1 - 2 * way.value)
                    translationY = 8.dp.toPx()
                    alpha = seen.value
                },
                c.text,
            )
        }
        Text(
            stringResource(Res.string.swipe_hint),
            style = Look.type.title,
            textAlign = TextAlign.Center,
        )
    }
}
