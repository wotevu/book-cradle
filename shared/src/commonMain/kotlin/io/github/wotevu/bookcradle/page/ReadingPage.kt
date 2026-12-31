package io.github.wotevu.bookcradle.page

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Textures
import io.github.wotevu.bookcradle.look.fromSettings

/** The state of a page, for as long as the screen it is on is there. */
@Composable
fun rememberPageState(): PageState {
    val scope = rememberCoroutineScope()
    val fonts = LocalFontFamilyResolver.current
    return remember(fonts) { PageState(scope, fonts) }
}

/** The page of an open book. [top] and [bottom] are the parts that the system covers, in pixels. */
@Composable
fun ReadingPage(state: PageState, modifier: Modifier = Modifier, top: Int = 0, bottom: Int = 0) {
    val style = PageStyle.remembered()
    // What does not need the text to be laid out again.
    val shown = fromSettings { edge.map { it() } }
    val paper = fromSettings { S.texture() to S.textureBlur() }
    val line = Look.colors.accent
    SideEffect {
        state.edge = line
        state.restyle(style)
    }
    LaunchedEffect(shown) { state.resettle() }
    LaunchedEffect(top, bottom) { state.place(state.size, top, bottom) }
    LaunchedEffect(paper) {
        state.paper = Textures.tile(paper.first)?.let { Paper(Textures.blur(it, paper.second / 4)) }
    }
    val scope = rememberCoroutineScope()
    val slop = LocalViewConfiguration.current.touchSlop
    val felt = LocalHapticFeedback.current
    val touch =
        remember(state, slop) {
            PageTouch(state, scope, slop) {
                felt.performHapticFeedback(HapticFeedbackType.LongPress)
            }
        }
    // The ring at the end of a chapter turns for as long as it is seen.
    LaunchedEffect(state.pulled) {
        while (state.ring.visible && !S.eink()) {
            withFrameNanos {}
            state.news++
        }
    }
    Canvas(
        modifier
            .fillMaxSize()
            .onSizeChanged { state.place(it, top, bottom) }
            .pointerInput(touch) { awaitPointerEventScope { with(touch) { watch() } } }
    ) {
        shown.size
        state.pulled
        if (size.width >= 1 && size.height >= 1) {
            page(state)
            if (state.turn == null) state.ring.draw(this, state.width, state.height, style.color)
        }
    }
}

/** Settings of what is around the text and on it. */
private val edge by lazy {
    listOf(
        S.readingMode,
        S.endless,
        S.timeLeft,
        S.timeLeftBarOnly,
        S.miniBar,
        S.barOnTop,
        S.barMargin,
        S.barChapterTop,
        S.barChapterMargin,
        S.barChapter,
        S.barChapterAlign,
        S.barBattery,
        S.barProgress,
        S.barChapterPages,
        S.barTotalPages,
        S.barBack,
        S.clock12,
        S.printPages,
        S.dualPage,
        S.dualLandscapeOnly,
        S.backColor,
        S.textureAlpha,
        S.ruler,
        S.rulerSize,
        S.rulerStyle,
        S.rulerColor,
        S.rulerAlpha,
    )
}
