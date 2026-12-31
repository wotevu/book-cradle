package io.github.wotevu.bookcradle.look

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.res.*
import org.jetbrains.compose.resources.stringResource

/** Top bar of a secondary screen: back, title with subtitle, and icon buttons. */
@Composable
fun TopBar(
    title: String,
    modifier: Modifier = Modifier,
    about: String? = null,
    onBack: (() -> Unit)? = null,
    buttons: @Composable RowScope.() -> Unit = {},
) =
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .padding(start = EDGE - 12.dp, end = EDGE - 10.dp),
        Arrangement.spacedBy(2.dp),
        Alignment.CenterVertically,
    ) {
        if (onBack != null) IconTap(Icons.back, stringResource(Res.string.back), onBack)
        else Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(start = 2.dp)) {
            Text(
                title,
                Modifier.semantics { heading() },
                style = Look.type.bar,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (about != null)
                Text(
                    about,
                    color = Look.colors.soft,
                    style = Look.type.chipSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
        }
        buttons()
    }

/**
 * Header of a tab: title in the serif font, an optional quiet line below ([about]), a [sign] beside
 * it, and icon buttons.
 */
@Composable
fun PageHead(
    title: String,
    modifier: Modifier = Modifier,
    about: String? = null,
    sign: @Composable () -> Unit = {},
    buttons: @Composable RowScope.() -> Unit = {},
) =
    PageHead(
        {
            Text(
                title,
                Modifier.semantics { heading() },
                style = Look.type.page,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (about != null)
                Text(
                    about,
                    color = Look.colors.soft,
                    style = Look.type.small,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
        },
        modifier,
        sign,
        buttons,
    )

/** The same with [words] of its own. */
@Composable
fun PageHead(
    words: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    sign: @Composable () -> Unit = {},
    buttons: @Composable RowScope.() -> Unit = {},
) =
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = EDGE, end = EDGE - 10.dp, top = 12.dp, bottom = 16.dp),
        Arrangement.spacedBy(2.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), content = words)
        sign()
        buttons()
    }

/**
 * Status bar inset. Every screen keeps it free, except one starting with a [NightBand], which draws
 * behind the status bar.
 */
@Composable fun Modifier.clockRoom() = windowInsetsPadding(WindowInsets.statusBars)

/**
 * Tracks whether the status bar is over something other than the screen background: the night sky,
 * which is dark in light themes too. The shell picks readable status bar icon colours accordingly.
 */
class UnderClock {
    private val skies = mutableStateListOf<Any>()
    /** Whether the night sky is behind the status bar. */
    val sky
        get() = skies.isNotEmpty()

    internal fun put(o: Any) {
        skies += o
    }

    internal fun take(o: Any) {
        skies -= o
    }
}

val LocalUnderClock = staticCompositionLocalOf { UnderClock() }

/**
 * Registers the night sky as being behind the status bar while this is composed and [there] is
 * true.
 */
@Composable
fun SkyUnderClock(there: Boolean = true) {
    val under = LocalUnderClock.current
    if (there)
        DisposableEffect(under) {
            val mine = Any()
            under.put(mine)
            onDispose { under.take(mine) }
        }
}

/**
 * Bottom bar of the visible screen. Transient messages are shown above it so they do not cover its
 * buttons.
 */
class Foot {
    private val bars = mutableStateMapOf<Any, Int>()
    /** Height of the bottom bar in pixels; 0 if there is none. */
    val room
        get() = bars.values.maxOrNull() ?: 0

    internal fun put(o: Any, height: Int) {
        if (bars[o] != height) bars[o] = height
    }

    internal fun take(o: Any) {
        bars -= o
    }
}

val LocalFoot = staticCompositionLocalOf { Foot() }

/** Called by a bottom bar to report its height to the shell. */
@Composable
fun Modifier.atFoot(): Modifier {
    val foot = LocalFoot.current
    val mine = remember { Any() }
    DisposableEffect(foot) { onDispose { foot.take(mine) } }
    return onSizeChanged { foot.put(mine, it.height) }
}

/**
 * Overlay at the top of a screen whose sky extends behind the status bar. Once [scrolled], it gives
 * the status bar the screen background again, so content does not show through.
 */
@Composable
fun BoxScope.ClockVeil(scrolled: Boolean) {
    SkyUnderClock(!scrolled)
    val seen by
        animateFloatAsState(
            if (scrolled) 1f else 0f,
            if (Look.still) snap() else tween(140),
            label = "veil",
        )
    Box(
        Modifier.align(Alignment.TopCenter)
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars)
            .graphicsLayer { alpha = seen }
            .background(Look.colors.bg)
    )
}

/**
 * Overlay at the bottom of the window: the screen background behind the navigation buttons of the
 * system, so content does not show through between them. It has no height where the system is
 * controlled by gestures only.
 */
@Composable
fun BoxScope.KeysVeil() =
    Box(
        Modifier.align(Alignment.BottomCenter)
            .fillMaxWidth()
            .windowInsetsBottomHeight(WindowInsets.tappableElement)
            .testTag("keys")
            .background(Look.colors.bg)
    )
