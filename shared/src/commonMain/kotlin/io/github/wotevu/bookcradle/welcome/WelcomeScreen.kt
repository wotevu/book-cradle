package io.github.wotevu.bookcradle.welcome

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.wotevu.bookcradle.config.BESIDE
import io.github.wotevu.bookcradle.config.DictionaryRows
import io.github.wotevu.bookcradle.core.Act
import io.github.wotevu.bookcradle.core.Keep
import io.github.wotevu.bookcradle.core.ReadingMode
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.AppMark
import io.github.wotevu.bookcradle.look.ButtonKind
import io.github.wotevu.bookcradle.look.CradleButton
import io.github.wotevu.bookcradle.look.EDGE
import io.github.wotevu.bookcradle.look.Hairline
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.ListRow
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Moon
import io.github.wotevu.bookcradle.look.NightBand
import io.github.wotevu.bookcradle.look.OnSky
import io.github.wotevu.bookcradle.look.SkyUnderClock
import io.github.wotevu.bookcradle.look.fromSettings
import io.github.wotevu.bookcradle.look.nightSky
import io.github.wotevu.bookcradle.reader.menu.ChosenTheme
import io.github.wotevu.bookcradle.reader.menu.FlipTiles
import io.github.wotevu.bookcradle.reader.menu.LayoutGrid
import io.github.wotevu.bookcradle.reader.menu.ModeTiles
import io.github.wotevu.bookcradle.reader.menu.PagePreview
import io.github.wotevu.bookcradle.reader.menu.PageThemes
import io.github.wotevu.bookcradle.reader.menu.Switch
import io.github.wotevu.bookcradle.reader.menu.Words
import io.github.wotevu.bookcradle.reader.menu.sampleText
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.ColoursViewModel
import io.github.wotevu.bookcradle.shell.ThemeGrid
import io.github.wotevu.bookcradle.stage.BackHandler
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

const val WELCOME = "welcome"

/** The steps of the introduction, in order. */
private enum class Step(val title: StringResource, val about: StringResource) {
    HELLO(Res.string.app_name, Res.string.welcome_text),
    BOOKS(Res.string.welcome_books, Res.string.welcome_books_about),
    APP(Res.string.welcome_app, Res.string.welcome_app_about),
    PAGE(Res.string.welcome_page, Res.string.welcome_page_about),
    MODE(Res.string.welcome_mode, Res.string.welcome_mode_about),
    WORDS(Res.string.welcome_words, Res.string.welcome_words_about),
}

/**
 * The introduction on first start, also reachable from the settings. Every choice is applied at
 * once, so leaving early loses nothing.
 */
@Composable
fun WelcomeScreen(signedIn: Boolean, onSignIn: () -> Unit, onDone: () -> Unit) {
    val pager = rememberPagerState { Step.entries.size }
    val scope = rememberCoroutineScope()
    val still = Look.still
    val alone = fromSettings { S.noServer() }
    val step = Step.entries[pager.currentPage]
    val last = Step.entries.last()
    // Without a server or the choice to do without one, the other screens have nothing to show.
    val mayGoOn = signedIn || alone

    fun go(to: Int) {
        scope.launch { if (still) pager.scrollToPage(to) else pager.animateScrollToPage(to) }
    }

    BackHandler(pager.currentPage > 0) { go(pager.currentPage - 1) }
    // The pager can be swiped, but not past the choice of books.
    LaunchedEffect(pager.settledPage, mayGoOn) {
        if (pager.settledPage > Step.BOOKS.ordinal && !mayGoOn)
            pager.scrollToPage(Step.BOOKS.ordinal)
    }
    Column(Modifier.fillMaxSize().background(Look.colors.bg)) {
        HorizontalPager(
            pager,
            Modifier.weight(1f),
            userScrollEnabled = mayGoOn || step == Step.HELLO,
        ) { n ->
            when (val s = Step.entries[n]) {
                Step.HELLO -> Hello()
                else ->
                    Column(Modifier.fillMaxSize()) {
                        Head(s, onSkip = onDone.takeIf { mayGoOn && s != last })
                        when (s) {
                            Step.BOOKS -> Books(signedIn, alone, onSignIn)
                            Step.APP -> AppTheme()
                            Step.PAGE -> PageLook()
                            Step.MODE -> Mode()
                            else -> Content(BESIDE) { DictionaryRows() }
                        }
                    }
            }
        }
        Row(
            Modifier.fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = EDGE, vertical = 14.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            if (step != Step.HELLO)
                CradleButton(
                    stringResource(Res.string.back),
                    { go(pager.currentPage - 1) },
                    Modifier.weight(1f),
                    ButtonKind.OUTLINED,
                )
            CradleButton(
                stringResource(
                    when (step) {
                        Step.HELLO -> Res.string.welcome_begin
                        last -> Res.string.welcome_open
                        else -> Res.string.welcome_next
                    }
                ),
                { if (step == last) onDone() else go(pager.currentPage + 1) },
                Modifier.weight(if (step == Step.HELLO) 1f else 1.6f),
                enabled = step != Step.BOOKS || mayGoOn,
            )
        }
    }
}

@Composable
private fun Hello() {
    SkyUnderClock()
    val page = Look.colors.bg
    // A light page meets the sky at an edge, as at the head of every screen; a dark one fades in.
    val foot = if (Look.colors.light) Color.Transparent else page
    OnSky {
        Column(
            Modifier.fillMaxSize()
                .nightSky(11, 90, page)
                .background(Brush.verticalGradient(.75f to Color.Transparent, 1f to foot))
                .padding(horizontal = 36.dp),
            Arrangement.Center,
            Alignment.CenterHorizontally,
        ) {
            AppMark(120.dp, rocking = true, ground = false)
            Text(
                stringResource(Res.string.app_name),
                Modifier.padding(top = 26.dp),
                style = Look.type.page,
            )
            Text(
                stringResource(Res.string.welcome_text),
                Modifier.padding(top = 6.dp),
                style = Look.type.quote,
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(Res.string.welcome_text_about),
                Modifier.padding(top = 22.dp),
                Look.colors.soft,
                style = Look.type.small,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Title over the night sky, with a row of moons that fill up step by step. */
@Composable
private fun Head(s: Step, onSkip: (() -> Unit)?) {
    SkyUnderClock()
    // The first step is only a greeting and is not counted.
    val all = Step.entries.size - 1
    val progress = stringResource(Res.string.welcome_step, s.ordinal, all)
    NightBand(seed = 7L + s.ordinal, count = 40, clock = true) {
        Row(
            Modifier.fillMaxWidth().height(48.dp).padding(horizontal = EDGE),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).clearAndSetSemantics { contentDescription = progress },
                Arrangement.spacedBy(6.dp),
            ) {
                for (n in 1..all) Moon(
                    if (n < s.ordinal) 1f else if (n == s.ordinal) .5f else 0f,
                    18.dp,
                )
            }
            if (onSkip != null) Words(stringResource(Res.string.welcome_skip), onClick = onSkip)
        }
        Text(
            stringResource(s.title),
            Modifier.padding(start = EDGE, end = EDGE, top = 4.dp),
            style = Look.type.title,
        )
        Text(
            stringResource(s.about),
            Modifier.padding(start = EDGE, end = EDGE, top = 4.dp, bottom = 20.dp),
            Look.colors.soft,
            style = Look.type.small,
        )
    }
}

@Composable
private fun Content(side: Dp = EDGE, content: @Composable ColumnScope.() -> Unit) =
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = side, vertical = 16.dp),
        content = content,
    )

@Composable
private fun Books(signedIn: Boolean, alone: Boolean, onSignIn: () -> Unit) = Content {
    if (signedIn)
        ListRow(
            stringResource(Res.string.welcome_signed_in, Keep.user),
            icon = Icons.server,
            about = Keep.server.substringAfter("://"),
            warm = true,
        ) {
            Icon(Icons.check, null, tint = Look.colors.accent)
        }
    else {
        ListRow(
            stringResource(Res.string.welcome_server),
            icon = Icons.server,
            about = stringResource(Res.string.welcome_server_about),
            warm = true,
            onClick = onSignIn,
        ) {
            Icon(Icons.next, null, tint = Look.colors.faint)
        }
        Hairline()
        ListRow(
            stringResource(Res.string.welcome_phone),
            icon = Icons.phone,
            about = stringResource(Res.string.welcome_phone_about),
            onClick = { S.noServer.set(true) },
        ) {
            if (alone) Icon(Icons.check, null, tint = Look.colors.accent)
        }
    }
}

@Composable
private fun AppTheme(vm: ColoursViewModel = viewModel()) = Content {
    val state by vm.state.collectAsStateWithLifecycle()
    val dark = isSystemInDarkTheme()
    ThemeGrid(state.themes, state.chosen, Modifier) { vm.choose(it) }
    Spacer(Modifier.height(14.dp))
    Hairline()
    Switch(
        stringResource(Res.string.follow_phone),
        state.follow,
        stringResource(Res.string.follow_phone_about),
    ) {
        vm.follow(it, dark)
    }
}

/** Page theme and layout, with real text above that follows each choice. */
@Composable
private fun PageLook() =
    Column(Modifier.fillMaxSize()) {
        PagePreview(
            sampleText(),
            Modifier.fillMaxWidth().padding(start = EDGE, end = EDGE, top = 16.dp).height(210.dp),
        )
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Part(Res.string.welcome_page_theme, Modifier.weight(1f))
                ChosenTheme(Modifier.padding(end = EDGE, top = 16.dp, bottom = 8.dp))
            }
            PageThemes(Modifier.padding(horizontal = EDGE))
            Part(Res.string.welcome_page_layout)
            LayoutGrid(Modifier.padding(horizontal = EDGE))
        }
    }

@Composable
private fun Part(name: StringResource, modifier: Modifier = Modifier) =
    Text(
        stringResource(name),
        modifier.padding(start = EDGE, end = EDGE, top = 16.dp, bottom = 8.dp),
        style = Look.type.section,
    )

@Composable
private fun Mode() = Content {
    ModeTiles()
    if (fromSettings { ReadingMode.now.pages }) {
        FlipTiles()
        Switch(
            stringResource(Res.string.turn_sound),
            S.turnSound,
            stringResource(Res.string.turn_sound_about),
        )
    } else
        Switch(
            stringResource(Res.string.reading_endless),
            S.endless,
            stringResource(Res.string.reading_endless_about),
        )
    val keys = fromSettings {
        S.keyVolumeUp() == Act.PAGE_UP.name && S.keyVolumeDown() == Act.PAGE_DOWN.name
    }
    Switch(stringResource(Res.string.welcome_volume), keys) { on ->
        S.keyVolumeUp.set(if (on) Act.PAGE_UP.name else Act.NONE.name)
        S.keyVolumeDown.set(if (on) Act.PAGE_DOWN.name else Act.NONE.name)
    }
}
