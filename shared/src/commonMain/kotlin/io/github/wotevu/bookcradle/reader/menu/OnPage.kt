package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.stringResource

/** Themes overlays on the page with the page's colors. */
@Composable
fun OnPage(content: @Composable () -> Unit) {
    val app = Look.colors
    val back = now(S.backColor)
    val ink = now(S.fontColor)
    val p =
        remember(app, back, ink) {
            app.onPage(Color(back).copy(alpha = 1f), Color(ink).copy(alpha = 1f))
        }
    CompositionLocalProvider(
        LocalPalette provides p,
        LocalContentColor provides p.text,
        content = content,
    )
}

@Composable
private fun Modifier.onPage(shape: Shape) =
    clip(shape).background(Look.colors.card).border(1.dp, Look.colors.line, shape)

/** A hint in the middle of the page about what a gesture is changing. */
@Composable
fun PageHint(texts: StateFlow<String>) {
    val t by texts.collectAsStateWithLifecycle()
    PageHint(t)
}

@Composable
fun PageHint(text: String) = OnPage {
    Text(
        text,
        Modifier.onPage(Shapes.choice).padding(horizontal = 18.dp, vertical = 11.dp),
        style = Look.type.strong,
        textAlign = TextAlign.Center,
    )
}

/** After jumping to a search result: a way back to the list and a close button. */
@Composable
fun BackToResults(onBack: () -> Unit, onClose: () -> Unit) = OnPage {
    Row(
        Modifier.onPage(Shapes.choice).height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.fillMaxHeight()
                .clickable(role = Role.Button, onClick = onBack)
                .padding(start = 18.dp, end = 10.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            Icon(Icons.search, null, Modifier.size(18.dp), Look.colors.accent)
            Text(
                stringResource(Res.string.search_again),
                color = Look.colors.accent,
                style = Look.type.button,
            )
        }
        IconTap(
            Icons.x,
            stringResource(Res.string.reader_close),
            onClose,
            Modifier.padding(end = 4.dp),
            Look.colors.soft,
        )
    }
}

private val DOT = 50.dp

/**
 * While the page is read aloud and the panel is away: the button that brings the panel back, and
 * the lock. Only the lock is left while touches are [locked], and it stays where it is.
 */
@Composable
fun VoiceKeys(locked: Boolean, onPanel: () -> Unit, onLock: (Boolean) -> Unit) =
    Row(
        Modifier.height(DOT),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        LockKey(locked) { onLock(!locked) }
        if (locked) Spacer(Modifier.size(DOT)) else VoiceDot(onPanel)
    }

@Composable
private fun LockKey(locked: Boolean, onClick: () -> Unit) = OnPage {
    Box(
        Modifier.size(DOT).clip(Shapes.choice).clickable(role = Role.Button, onClick = onClick),
        Alignment.Center,
    ) {
        Icon(
            if (locked) Icons.lock else Icons.unlock,
            stringResource(if (locked) Res.string.touch_unlock else Res.string.touch_lock),
            Modifier.size(26.dp),
            Look.colors.accent,
        )
    }
}

/** Takes every touch, so that nothing below it moves or opens. */
@Composable
fun TouchLock(onTouch: () -> Unit) =
    Box(
        Modifier.fillMaxSize().pointerInput(onTouch) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false).consume()
                onTouch()
                do {
                    val e = awaitPointerEvent()
                    e.changes.forEach { it.consume() }
                } while (e.changes.any { it.pressed })
            }
        }
    )

/** Brings back the hidden read-aloud panel. */
@Composable
private fun VoiceDot(onClick: () -> Unit) = OnPage {
    Box(
        Modifier.size(DOT).onPage(Shapes.choice).clickable(role = Role.Button, onClick = onClick),
        Alignment.Center,
    ) {
        Icon(
            Icons.listen,
            stringResource(Res.string.aloud_panel),
            Modifier.size(22.dp),
            Look.colors.accent,
        )
    }
}

/** Loading indicator: the animated app logo in the middle of the page. */
@Composable
fun PageWaits() = OnPage {
    val waiting = stringResource(Res.string.open_waiting)
    AppMark(96.dp, Modifier.semantics { contentDescription = waiting }, rocking = true)
}
