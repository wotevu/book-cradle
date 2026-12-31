package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wotevu.bookcradle.core.Pref
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Stage
import io.github.wotevu.bookcradle.time.two
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** The current value of a setting, as Compose state. */
@Composable fun <T : Any> now(p: Pref<T>): T = fromSettings { p() }

/** A settings row: name, optional description and a control at the end. */
@Composable
fun Line(
    name: String,
    modifier: Modifier = Modifier,
    about: String? = null,
    icon: ImageVector? = null,
    end: @Composable RowScope.() -> Unit = {},
) =
    Row(
        modifier.fillMaxWidth().heightIn(min = 46.dp).padding(vertical = 5.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(21.dp), Look.colors.accent)
        Column(Modifier.weight(1f)) {
            Text(name, style = Look.type.body.copy(fontSize = 15.sp))
            if (about != null) Text(about, color = Look.colors.soft, style = Look.type.tiny)
        }
        end()
    }

@Composable
fun Switch(
    name: String,
    on: Boolean,
    about: String? = null,
    icon: ImageVector? = null,
    change: (Boolean) -> Unit,
) =
    Line(
        name,
        Modifier.clip(Shapes.tag).toggleable(on, role = Role.Switch, onValueChange = change),
        about,
        icon,
    ) {
        Toggle(on, null)
    }

@Composable
fun Switch(name: String, p: Pref<Boolean>, about: String? = null) =
    Switch(name, now(p), about) { p.set(it) }

@Composable
fun Number(
    name: String,
    p: Pref<Int>,
    range: IntRange,
    step: Int = 1,
    about: String? = null,
    show: @Composable (Int) -> String = { "$it" },
) =
    Line(name, about = about) {
        Stepper(now(p), { p.set(it) }, name, range = range, step = step, show = show)
    }

/** A row opening a sub-screen. [value] is the current choice. */
@Composable
fun Further(
    name: String,
    about: String? = null,
    icon: ImageVector? = null,
    value: String? = null,
    onClick: () -> Unit,
) =
    Line(
        name,
        Modifier.clip(Shapes.tag).clickable(role = Role.Button, onClick = onClick),
        about,
        icon,
    ) {
        if (value != null)
            Text(
                value,
                Modifier.widthIn(max = 150.dp),
                Look.colors.soft,
                style = Look.type.small,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        Icon(Icons.next, null, Modifier.size(18.dp), Look.colors.faint)
    }

@Composable
fun Choice(name: String, on: Boolean, about: String? = null, onClick: () -> Unit) =
    Line(
        name,
        Modifier.clip(Shapes.tag).selectable(on, role = Role.RadioButton, onClick = onClick),
        about,
    ) {
        if (on) Icon(Icons.check, null, Modifier.size(20.dp), Look.colors.accent)
    }

/** The selected picture's label is bold, so it shows on e-paper too. */
@Composable
internal fun chosenIn(style: androidx.compose.ui.text.TextStyle, on: Boolean) =
    if (on) style.copy(fontWeight = Look.type.strong.fontWeight) else style

/** Section heading, below a divider unless it is the [first] one. */
@Composable
fun Group(name: String, about: String? = null, first: Boolean = false) =
    Column(Modifier.fillMaxWidth().padding(top = if (first) 4.dp else 18.dp, bottom = 4.dp)) {
        if (!first) Rule(Modifier.padding(bottom = 18.dp), 0.dp)
        Text(
            name,
            Modifier.semantics { heading() },
            Look.colors.accent,
            style = Look.type.strong,
        )
        if (about != null)
            Text(
                about,
                Modifier.padding(top = 2.dp),
                Look.colors.soft,
                style = Look.type.small,
            )
    }

/** Text button in the accent colour. */
@Composable
fun Words(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    color: Color = Look.colors.accent,
    enabled: Boolean = true,
    onClick: () -> Unit,
) =
    Row(
        modifier
            .clip(Shapes.tag)
            .clickable(enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 4.dp),
        Arrangement.spacedBy(7.dp),
        Alignment.CenterVertically,
    ) {
        val ink = if (enabled) color else Look.colors.faint
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), ink)
        Text(text, color = ink, style = Look.type.smallStrong, maxLines = 1)
    }

/** Resets these settings to their defaults. */
@Composable
fun Resets(name: String, vararg p: Pref<*>) =
    Row(Modifier.fillMaxWidth(), Arrangement.End) {
        Words(name, icon = Icons.refresh, color = Look.colors.soft) { p.forEach { it.reset() } }
    }

/**
 * Slider with its name and value above and [step] buttons at both ends. The number follows the
 * finger; the setting is saved on release.
 */
@Composable
fun Slide(
    name: String,
    value: Int,
    range: IntRange,
    step: Int,
    show: @Composable (Int) -> String,
    fine: Int = step,
    less: @Composable () -> Unit = { Sign(Icons.minus) },
    more: @Composable () -> Unit = { Sign(Icons.plus) },
    live: Boolean = false,
    onChange: (Int) -> Unit,
) =
    Column(Modifier.fillMaxWidth()) {
        var at by remember(value) { mutableIntStateOf(value) }
        Row(
            Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = 6.dp),
            Arrangement.SpaceBetween,
        ) {
            Text(name, color = Look.colors.soft, style = Look.type.small)
            Text(show(at), style = Look.type.smallStrong)
        }
        @Composable
        fun end(says: String, to: Int, sign: @Composable () -> Unit) =
            Box(
                Modifier.size(30.dp, 36.dp)
                    .clip(Shapes.tag)
                    .clickable(value != to, role = Role.Button) { onChange(to) }
                    .semantics { contentDescription = says },
                Alignment.Center,
            ) {
                sign()
            }
        Row(verticalAlignment = Alignment.CenterVertically) {
            end(stringResource(Res.string.stepper_less, name), (value - fine).coerceIn(range), less)
            SlideBar(
                at.toFloat(),
                { x ->
                    at =
                        (range.first + ((x - range.first) / step).roundToInt() * step).coerceIn(
                            range
                        )
                    if (live) onChange(at)
                },
                name,
                Modifier.weight(1f).height(38.dp).padding(horizontal = 4.dp),
                range.first.toFloat()..range.last.toFloat(),
            ) {
                onChange(at)
            }
            end(stringResource(Res.string.stepper_more, name), (value + fine).coerceIn(range), more)
        }
    }

@Composable
internal fun Sign(icon: ImageVector) = Icon(icon, null, Modifier.size(17.dp), Look.colors.soft)

/** Number input. While the input is not a valid number, the setting keeps the last one. */
@Composable
fun NumberField(p: Pref<Int>, name: String, range: IntRange) {
    var typed by remember { mutableStateOf("${p()}") }
    Field(
        typed,
        { s ->
            typed = s.filter { it.isDigit() }.take(5)
            typed.toIntOrNull()?.let { p.set(it.coerceIn(range)) }
        },
        name,
        Modifier.width(76.dp),
        keyboard = KeyboardType.Number,
        wrong = typed.toIntOrNull()?.let { it in range } != true,
    )
}

/** Time of day, stored as "6:00". */
@OptIn(ExperimentalMaterial3Api::class)
fun Stage.askTime(title: String, p: Pref<String>) = sheet {
    val (h, m) =
        remember {
            p().split(':').let {
                (it[0].trim().toIntOrNull() ?: 0).coerceIn(0, 23) to
                    (it.getOrNull(1)?.trim()?.toIntOrNull() ?: 0).coerceIn(0, 59)
            }
        }
    val state = rememberTimePickerState(h, m, true)
    SheetBody(
        head = { SheetTitle(title) },
        foot = {
            NoYes(
                stringResource(Res.string.cancel),
                ::close,
                stringResource(Res.string.save),
                {
                    then {
                        p.set("${state.hour}:${two(state.minute)}")
                    }
                },
            )
        },
    ) {
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), Alignment.Center) { TimeInput(state) }
    }
}

/** Custom colour picker for [name]. */
fun Stage.askColor(name: String, now: Int, alpha: Boolean = false, done: (Int) -> Unit) = sheet {
    var c by remember { mutableIntStateOf(if (alpha) now else now or 0xFF000000.toInt()) }
    SheetBody(
        .95f,
        head = { SheetTitle(name) },
        foot = {
            NoYes(
                stringResource(Res.string.cancel),
                ::close,
                stringResource(Res.string.reader_use_colour),
                { then { done(c) } },
            )
        },
    ) {
        Mixer(c, { c = it }, alpha = alpha)
    }
}

/** A row whose colour can be changed. */
@Composable
fun Over.ColourLine(name: String, p: Pref<Int>, alpha: Boolean = false, about: String? = null) {
    val c = now(p)
    val says = hex(c, alpha)
    Line(
        name,
        Modifier.clip(Shapes.tag).clickable(role = Role.Button) {
            a.askColor(name, p(), alpha) { p.set(it) }
        },
        about,
    ) {
        Text(says, color = Look.colors.soft, style = Look.type.small)
        Box(
            Modifier.size(30.dp)
                .clip(Shapes.pill)
                .dot(Color(if (alpha) c else c or 0xFF000000.toInt()), Look.colors.line)
        )
    }
}

internal fun Modifier.dot(fill: Color, line: Color) =
    background(fill).border(1.dp, line, Shapes.pill)

/** Focuses the field and shows the keyboard when the sheet opens. */
@Composable
fun Modifier.typeHere(): Modifier {
    val f = remember { FocusRequester() }
    LaunchedEffect(Unit) { f.requestFocus() }
    return focusRequester(f)
}

/** A thin line along the sheet's top edge, fading at the sides; plain on e-paper. */
internal fun Modifier.topLine(line: Color) =
    border(1.dp, Brush.verticalGradient(0f to line, .12f to Color.Transparent), Shapes.sheet)
