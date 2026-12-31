package io.github.wotevu.bookcradle.config

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.core.Act
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.ListRow
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Segments
import io.github.wotevu.bookcradle.look.Shapes
import io.github.wotevu.bookcradle.look.SlideBar
import io.github.wotevu.bookcradle.look.Stepper
import io.github.wotevu.bookcradle.look.Toggle
import io.github.wotevu.bookcradle.look.fromSettings
import io.github.wotevu.bookcradle.res.*
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** Scrolls the searched setting to the middle of the screen and highlights it briefly. */
@Composable
internal fun Sought(on: Boolean, marked: Boolean = true, content: @Composable () -> Unit) {
    val bring = remember { BringIntoViewRequester() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val room = with(LocalDensity.current) { 140.dp.toPx() }
    LaunchedEffect(on, size.height > 0) {
        if (on && size.height > 0)
            bring.bringIntoView(Rect(0f, -room, size.width.toFloat(), size.height + room))
    }
    Box(
        Modifier.fillMaxWidth()
            .bringIntoViewRequester(bring)
            .onSizeChanged { size = it }
            .then(
                if (on && marked) Modifier.clip(Shapes.tile).background(Look.colors.accentBg)
                else Modifier
            )
    ) {
        content()
    }
}

/** Current value at the end of a clickable row, in the accent colour, without a border. */
@Composable
internal fun Value(text: String, modifier: Modifier = Modifier) =
    Text(
        text,
        modifier.widthIn(max = 156.dp),
        Look.colors.accent,
        style = Look.type.body,
        textAlign = TextAlign.End,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )

/**
 * Whether a choice shows its options in a separate row below the name. That row has its own
 * divider, so no other follows.
 */
@Composable
internal fun Setting.wide() =
    this is Setting.Choice &&
        beside &&
        !(options.size < 3 && options.all { stringResource(it).length < 9 })

/** One settings row, rendered according to its type. */
@Composable
internal fun Line(s: Setting, ways: SettingsWays) {
    val name = stringResource(s.name)
    val about = s.about?.let { stringResource(it) }
    when (s) {
        is Setting.Switch -> {
            val on = fromSettings { s.pref() }
            ListRow(
                name,
                Modifier.toggleable(on, role = Role.Switch, onValueChange = s::set),
                about = about,
            ) {
                Toggle(on, null)
            }
        }
        is Setting.Choice -> {
            val now = fromSettings { s.now }
            if (!s.beside)
                ListRow(name, about = about, onClick = { ways.ask(Ask.Pick(s)) }) {
                    Value(stringResource(s.options[now]))
                }
            else if (!s.wide())
                ListRow(name, about = about) {
                    Segments(s.options.indices.toList(), now, s::set, Modifier.width(158.dp)) {
                        stringResource(s.options[it])
                    }
                }
            else
                Column(Modifier.padding(bottom = 4.dp)) {
                    ListRow(name, about = about)
                    Segments(
                        s.options.indices.toList(),
                        now,
                        s::set,
                        Modifier.padding(horizontal = 4.dp),
                    ) {
                        stringResource(s.options[it])
                    }
                }
        }
        is Setting.Number -> {
            val now = fromSettings { s.read() }
            if (s.slide) Slide(s, name, about, now) { ways.ask(Ask.Figure(s)) }
            else
                ListRow(name, about = about, onClick = { ways.ask(Ask.Figure(s)) }) {
                    Stepper(now, s::set, name, range = s.range, step = s.step, show = s.show)
                }
        }
        is Setting.Time ->
            ListRow(name, about = about, onClick = { ways.ask(Ask.Clock(s)) }) {
                Value(fromSettings { s.pref() })
            }
        is Setting.Words ->
            ListRow(
                name,
                about = fromSettings { s.pref() }.ifEmpty { about },
                onClick = { ways.ask(Ask.Type(s)) },
            ) {
                Icon(Icons.edit, null, Modifier.size(18.dp), Look.colors.faint)
            }
        is Setting.Slot -> {
            val now = Act.of(fromSettings { s.pref() })
            ListRow(
                name,
                about = about,
                onClick = {
                    ways.ask(
                        Ask.Action(name, now) {
                            s.pref.set(it.name)
                            s.then()
                        }
                    )
                },
            ) {
                Value(stringResource(now.words.name))
            }
        }
        is Setting.Order -> {
            val n = fromSettings { s.pref().split(',').count { it in s.all } }
            ListRow(name, about = about, onClick = { ways.ask(Ask.Order(s)) }) {
                Value(stringResource(Res.string.send_nth, n, s.all.size))
            }
        }
        is Setting.Link ->
            ListRow(name, icon = s.icon, about = about, onClick = { s.go(ways) }) {
                s.value?.invoke()?.let {
                    Text(
                        it,
                        Modifier.widthIn(max = 130.dp),
                        Look.colors.soft,
                        style = Look.type.small,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (s.leads) Further()
            }
        is Setting.Own -> s.content(s, ways)
    }
}

/**
 * A slider setting. The label follows the finger; the setting is saved on release. Tapping the
 * number lets it be typed.
 */
@Composable
private fun Slide(s: Setting.Number, name: String, about: String?, now: Int, onType: () -> Unit) =
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp)) {
        var at by remember(now) { mutableIntStateOf(now) }
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(name, style = Look.type.strong)
                if (about != null)
                    Text(
                        about,
                        Modifier.padding(top = 1.dp),
                        Look.colors.soft,
                        style = Look.type.small,
                    )
            }
            Value(
                s.show(at),
                Modifier.clip(Shapes.chosen)
                    .clickable(
                        onClickLabel = stringResource(Res.string.set_type_number),
                        role = Role.Button,
                        onClick = onType,
                    )
                    .padding(horizontal = 4.dp, vertical = 8.dp),
            )
        }
        SlideBar(
            at.toFloat(),
            { x ->
                at =
                    (s.range.first + ((x - s.range.first) / s.step).roundToInt() * s.step).coerceIn(
                        s.range
                    )
            },
            name,
            Modifier.fillMaxWidth().height(38.dp),
            s.range.first.toFloat()..s.range.last.toFloat(),
        ) {
            s.set(at)
        }
    }
