package io.github.wotevu.bookcradle.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.wotevu.bookcradle.config.BESIDE
import io.github.wotevu.bookcradle.config.Between
import io.github.wotevu.bookcradle.config.Further
import io.github.wotevu.bookcradle.config.MixColour
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.AppTheme
import io.github.wotevu.bookcradle.look.BottomSheet
import io.github.wotevu.bookcradle.look.EDGE
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.ListRow
import io.github.wotevu.bookcradle.look.LocalPalette
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Moon
import io.github.wotevu.bookcradle.look.NightBand
import io.github.wotevu.bookcradle.look.Rule
import io.github.wotevu.bookcradle.look.SectionHead
import io.github.wotevu.bookcradle.look.Segments
import io.github.wotevu.bookcradle.look.Shapes
import io.github.wotevu.bookcradle.look.Toggle
import io.github.wotevu.bookcradle.look.TopBar
import io.github.wotevu.bookcradle.look.accents
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.rememberBack
import org.jetbrains.compose.resources.stringResource

/** Navigation route of this screen. */
const val COLOURS = "colours"

/** App colour settings screen. */
@Composable
fun ColoursScreen(vm: ColoursViewModel = viewModel { ColoursViewModel() }) {
    val state by vm.state.collectAsStateWithLifecycle()
    val back = rememberBack()
    var mixing by rememberSaveable { mutableStateOf(false) }
    Colours(
        state,
        vm,
        onBack = back,
        onMix = { mixing = true },
    )
    // Bottom sheets are separate windows and would show above the app lock.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (S.askAtStart()) mixing = false }
    if (mixing)
        BottomSheet({ mixing = false }) {
            MixColour(
                stringResource(Res.string.accent_colour),
                Look.colors.accent.toArgb(),
                false,
                { mixing = false },
            ) {
                vm.accent(it)
            }
        }
}

@Composable
fun Colours(
    state: ColoursState,
    vm: ColoursViewModel,
    onBack: () -> Unit,
    onMix: () -> Unit,
) =
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        // Which half (day or night) a theme is being chosen for; null if none.
        var half by rememberSaveable { mutableStateOf<Boolean?>(null) }
        Column(Modifier.widthIn(max = WIDEST)) {
            TopBar(stringResource(Res.string.colours), onBack = onBack)
            Column(
                Modifier.verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp)
            ) {
                val page = Modifier.padding(horizontal = EDGE)
                val list = Modifier.padding(horizontal = BESIDE)
                SectionHead(
                    stringResource(Res.string.theme),
                    page,
                    note =
                        if (state.paper) stringResource(Res.string.theme_rests)
                        else stringResource(Res.string.to_choose_from, state.themes.size),
                )
                ThemeGrid(state.themes, state.chosen, page, vm::choose)

                SectionHead(stringResource(Res.string.day_and_night), page)
                Column(list) { DayAndNight(state, vm) { half = it } }

                SectionHead(
                    stringResource(Res.string.accent_colour),
                    page,
                    note = accentName(state.accent),
                )
                // The dots are centred in larger touch targets, so the row starts further out.
                Accents(state, vm::accent, onMix, Modifier.padding(horizontal = EDGE - 6.dp))

                Rule(Modifier.padding(top = 18.dp, bottom = 4.dp))
                Column(list) {
                    Switch(
                        Icons.moon,
                        stringResource(Res.string.pure_black),
                        stringResource(Res.string.pure_black_about),
                        state.black,
                        vm::black,
                    )
                    Between()
                    Switch(
                        Icons.eye,
                        stringResource(Res.string.paper_screen),
                        stringResource(Res.string.paper_screen_about),
                        state.paper,
                        vm::paper,
                    )
                }
            }
        }
        half?.let { night ->
            BottomSheet({ half = null }) {
                Text(
                    stringResource(if (night) Res.string.by_night else Res.string.by_day),
                    Modifier.padding(bottom = 14.dp).semantics { heading() },
                    style = Look.type.title,
                )
                ThemeGrid(state.themes, if (night) state.night else state.day, Modifier) {
                    half = null
                    vm.half(night, it)
                }
            }
        }
    }

@Composable
private fun Switch(
    icon: ImageVector,
    name: String,
    about: String,
    on: Boolean,
    change: (Boolean) -> Unit,
) =
    ListRow(
        name,
        Modifier.toggleable(on, role = Role.Switch, onValueChange = change),
        icon,
        about,
    ) {
        Toggle(on, null)
    }

@Composable
private fun DayAndNight(state: ColoursState, vm: ColoursViewModel, onHalf: (Boolean) -> Unit) {
    val dark = isSystemInDarkTheme()
    val day = stringResource(Res.string.day)
    val night = stringResource(Res.string.night)
    Switch(
        Icons.phone,
        stringResource(Res.string.follow_phone),
        stringResource(Res.string.follow_phone_about),
        state.follow,
    ) {
        vm.follow(it, dark)
    }
    Between()
    ListRow(
        stringResource(Res.string.theme_now),
        icon = if (state.isNight) Icons.moon else Icons.sun,
        about = if (state.follow) stringResource(Res.string.theme_now_until) else null,
    ) {
        Segments(listOf(false, true), state.isNight, vm::wear, Modifier.width(132.dp)) {
            if (it) night else day
        }
    }
    Between()
    ListRow(
        stringResource(Res.string.by_day),
        icon = Icons.sun,
        about = stringResource(state.day.name),
        onClick = { onHalf(false) },
    ) {
        Further()
    }
    Between()
    ListRow(
        stringResource(Res.string.by_night),
        icon = Icons.moon,
        about = stringResource(state.night.name),
        onClick = { onHalf(true) },
    ) {
        Further()
    }
}

// ---- Themes

@Composable
internal fun ThemeGrid(
    themes: List<ThemeItem>,
    chosen: AppTheme,
    modifier: Modifier,
    onChoose: (AppTheme) -> Unit,
) =
    Column(modifier.selectableGroup(), Arrangement.spacedBy(16.dp)) {
        for (three in themes.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            for (t in three) ThemeTile(t, t.theme.id == chosen.id, Modifier.weight(1f)) {
                onChoose(t.theme)
            }
            repeat(3 - three.size) { Spacer(Modifier.weight(1f)) }
        }
    }

/**
 * Theme preview: night sky with a half moon, two text lines and a filled button. The selected one
 * has an accent border and a tick.
 */
@Composable
private fun ThemeTile(t: ThemeItem, on: Boolean, modifier: Modifier, onClick: () -> Unit) =
    Column(
        modifier.selectable(on, role = Role.RadioButton, onClick = onClick),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterHorizontally,
    ) {
        val p = t.palette
        val look = Look.colors
        Box(
            Modifier.fillMaxWidth()
                .height(112.dp)
                .clip(Shapes.card)
                .background(p.bg)
                .border(if (on) 2.dp else 1.dp, if (on) look.accent else look.frame, Shapes.card)
        ) {
            Column {
                CompositionLocalProvider(LocalPalette provides p) {
                    NightBand(Modifier.height(46.dp), count = 14) {
                        Moon(
                            .5f,
                            22.dp,
                            modifier =
                                Modifier.align(Alignment.End).padding(top = 9.dp, end = 10.dp),
                        )
                    }
                }
                Line(54, p.text, Modifier.padding(start = 10.dp, top = 9.dp))
                Line(36, p.faint, Modifier.padding(start = 10.dp, top = 7.dp))
            }
            Box(
                Modifier.align(Alignment.BottomStart)
                    .padding(10.dp)
                    .size(40.dp, 15.dp)
                    .clip(Shapes.tag)
                    .background(p.accent)
            )
            if (on)
                Box(
                    Modifier.align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(19.dp)
                        .clip(Shapes.tag)
                        .background(look.accent)
                        .then(
                            if (look.paper) Modifier.border(1.dp, look.onAccent, Shapes.tag)
                            else Modifier
                        ),
                    Alignment.Center,
                ) {
                    Icon(Icons.check, null, Modifier.size(14.dp), look.onAccent)
                }
        }
        Text(
            stringResource(t.theme.name),
            style = if (on) Look.type.smallStrong else Look.type.small,
            textAlign = TextAlign.Center,
        )
    }

@Composable
private fun Line(width: Int, color: Color, modifier: Modifier) =
    Box(modifier.size(width.dp, 4.dp).clip(Shapes.bar).background(color))

// ---- Accent colour

@Composable
private fun accentName(c: Int) =
    stringResource(
        if (c == 0) Res.string.accent_own
        else accents.firstOrNull { it.color.toArgb() == c }?.name ?: Res.string.accent_custom
    )

@Composable
private fun Accents(
    state: ColoursState,
    onChoose: (Int) -> Unit,
    onMix: () -> Unit,
    modifier: Modifier,
) =
    FlowRow(modifier.fillMaxWidth().selectableGroup()) {
        Dot(stringResource(Res.string.accent_own), state.chosen.palette.accent, state.accent == 0) {
            onChoose(0)
        }
        for (a in accents) Dot(stringResource(a.name), a.color, a.color.toArgb() == state.accent) {
            onChoose(a.color.toArgb())
        }
        // A custom colour, or one not in the preset list.
        if (state.accent != 0 && accents.none { it.color.toArgb() == state.accent })
            Dot(stringResource(Res.string.accent_custom), Color(state.accent), true, onMix)
        val line = Look.colors.faint
        val name = stringResource(Res.string.accent_mix)
        Box(
            Modifier.size(43.dp)
                .clip(Shapes.pill)
                .clickable(role = Role.Button, onClick = onMix)
                .semantics { contentDescription = name }
                .drawBehind {
                    drawCircle(
                        line,
                        14.25.dp.toPx(),
                        style =
                            Stroke(
                                1.5.dp.toPx(),
                                pathEffect =
                                    PathEffect.dashPathEffect(
                                        floatArrayOf(4.dp.toPx(), 3.dp.toPx())
                                    ),
                            ),
                    )
                },
            Alignment.Center,
        ) {
            Icon(Icons.plus, null, Modifier.size(16.dp), Look.colors.soft)
        }
    }

@Composable
private fun Dot(name: String, color: Color, on: Boolean, onClick: () -> Unit) {
    val ring = Look.colors.text
    val rim = Look.colors.rim
    Box(
        Modifier.size(43.dp)
            .clip(Shapes.pill)
            .selectable(on, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name }
            .drawBehind {
                drawCircle(color, 15.dp.toPx())
                drawCircle(rim, 15.dp.toPx(), style = Stroke(1.dp.toPx()))
                if (on) drawCircle(ring, 18.dp.toPx(), style = Stroke(2.dp.toPx()))
            }
    )
}
