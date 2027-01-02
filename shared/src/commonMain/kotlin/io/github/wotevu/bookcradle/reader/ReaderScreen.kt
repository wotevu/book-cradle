package io.github.wotevu.bookcradle.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.wotevu.bookcradle.core.Rules
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.fromSettings
import io.github.wotevu.bookcradle.page.ReadingPage
import io.github.wotevu.bookcradle.page.rememberPageState
import io.github.wotevu.bookcradle.reader.menu.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.BackHandler
import io.github.wotevu.bookcradle.stage.Stage
import io.github.wotevu.bookcradle.time.now
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * The screen a [book] is read on. [top] and [bottom] are what the system covers of it, in pixels.
 * [cfi] is the place to open it at; [aloud]: it is read aloud from the start. [made] is given the
 * reader for as long as the screen is there.
 */
@Composable
fun ReaderScreen(
    stage: Stage,
    device: Device,
    book: Long,
    trail: Trail,
    cfi: String = "",
    aloud: Boolean = false,
    top: Int = 0,
    bottom: Int = 0,
    made: (Reader?) -> Unit = {},
) {
    val page = rememberPageState()
    val scope = rememberCoroutineScope()
    val r = remember(book, page) { Reader(stage, device, scope, page, book, trail) }
    LaunchedEffect(r) { r.open(cfi, aloud) }
    val night by rememberUpdatedState(isSystemInDarkTheme())
    LifecycleStartEffect(r) {
        r.shown()
        // Only while the page is seen: reminders are for someone who looks at it.
        val clock = scope.launch {
            while (true) {
                r.tick(night)
                delay(60_000L - now().second * 1000)
            }
        }
        onStopOrDispose {
            clock.cancel()
            r.hidden()
        }
    }
    DisposableEffect(r) {
        made(r)
        val changed: (Rules.Kind) -> Unit = { if (it == Rules.Kind.PAGE) r.rebuild() }
        Rules.changed = changed
        onDispose {
            // Another reading screen may be there already.
            if (Rules.changed === changed) Rules.changed = {}
            r.over()
            made(null)
        }
    }
    // The settings that change the text itself, not only how it looks.
    val text = fromSettings { rebuilding.map { it() } }
    var first by remember(r) { mutableStateOf(true) }
    LaunchedEffect(r, text) { if (first) first = false else r.rebuild() }
    // The list of buttons lies over the menu, which follows it.
    val buttons = fromSettings { S.barButtons() }
    LaunchedEffect(r, buttons) { r.refreshMenu() }
    device.follow(r.menu != null, r.looking)

    val focus = remember { FocusRequester() }
    val covered = device.covered
    // Keys go to the page again when a panel over it has closed.
    LaunchedEffect(covered) { if (!covered) focus.requestFocus() }
    // Whatever covers the page is closed by the window.
    BackHandler(!covered, r::back)
    Box(Modifier.fillMaxSize().focusRequester(focus).onKeyEvent(r::key).focusable()) {
        ReadingPage(page, top = top, bottom = bottom)
        Around(r, bottom)
        val warm = fromSettings { if (S.blueFilter()) S.blueFilterStrength() * 1.5f / 255 else 0f }
        if (warm > 0) Box(Modifier.fillMaxSize().background(Color(0xFFFF9100).copy(alpha = warm)))
    }
}

private val rebuilding =
    listOf(
        S.theme,
        S.trimBlank,
        S.footnotes,
        S.bookFonts,
        S.keepStyles,
        S.keepAlign,
        S.keepSizes,
        S.keepColors,
        S.nameRegex,
    )

/** What lies over the page: the menu, bars, hints and the box for selected text. */
@Composable
private fun BoxScope.Around(r: Reader, bottom: Int) {
    val low = with(LocalDensity.current) { bottom.toDp() }
    r.chosen?.let {
        // Below the camera also where the page is not.
        val top =
            WindowInsets.statusBars.union(WindowInsets.displayCutout).getTop(LocalDensity.current)
        SelectionBox(
            it,
            maxOf(top, r.page.top0),
            r::style,
            r::color,
            { w -> r.words(w) },
            r::more,
        )
    }
    if (r.sizing)
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = low + 48.dp)) {
            SizeBar { r.sizing = false }
        }
    if (r.fromResults)
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = low + 48.dp)) {
            BackToResults({ r.leaveResults(true) }) { r.leaveResults(false) }
        }
    val locked = r.locked
    if (locked) TouchLock(r::refuse)
    if (locked || r.voicePanel == Reader.VoicePanel.BUTTON)
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = low + 44.dp)) {
            VoiceKeys(locked, { r.showVoice(true) }, r::lock)
        }
    else if (r.voicePanel == Reader.VoicePanel.OPEN)
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            AloudPanel(r.voice, r.aloud)
        }
    r.menu?.let { ReaderMenu(it, r.actions) }
    Hint(r)
    if (r.leaving)
        Box(Modifier.align(Alignment.Center)) {
            PageHint(
                stringResource(if (r.aloudOn) Res.string.aloud_let_go else Res.string.scroll_let_go)
            )
        }
    if (r.busy || r.page.waiting && r.page.page == null)
        Box(Modifier.align(Alignment.Center)) { PageWaits() }
}

/** What a gesture is changing, for a moment. */
@Composable
private fun BoxScope.Hint(r: Reader) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(r) {
        r.hint.collectLatest {
            shown = it.isNotEmpty()
            if (shown) {
                delay(1200)
                r.hint.value = ""
            }
        }
    }
    if (shown) Box(Modifier.align(Alignment.Center)) { PageHint(r.hint) }
}
