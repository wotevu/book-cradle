package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wotevu.bookcradle.core.Aloud
import io.github.wotevu.bookcradle.core.Reciter
import io.github.wotevu.bookcradle.core.Rules
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.reader.Panels
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Stage
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Actions of the read-aloud panel buttons. */
interface AloudActions {
    /** The panel is being touched: it must not auto-hide now. */
    fun stay()

    fun stop()

    fun page(by: Int)

    fun sentence(by: Int)

    fun toggle()

    fun options()

    val loudest: Int
    var volume: Int
}

/**
 * The compact read-aloud panel: less than a quarter of the screen so the text stays visible. Finer
 * settings are one level further in.
 */
@Composable
fun AloudPanel(states: StateFlow<Reciter.State>, act: AloudActions) {
    val state by states.collectAsStateWithLifecycle()
    val c = Look.colors
    Box(Modifier.fillMaxWidth(), Alignment.BottomCenter) {
        Column(
            Modifier.widthIn(max = WIDE)
                .fillMaxWidth()
                .clip(Shapes.sheet)
                .background(c.card)
                .topLine(c.rim)
                .navigationBarsPadding()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            act.stay()
                        }
                    }
                }
                .padding(start = 14.dp, end = 6.dp, top = 9.dp, bottom = 10.dp)
        ) {
            // The sliders are packed tighter than Android's minimum touch size; each still has
            // minus and plus buttons.
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                var loud by remember { mutableIntStateOf(act.volume) }
                Amount(stringResource(Res.string.aloud_volume), loud, 0..act.loudest, null) {
                    loud = it
                    act.volume = it
                }
                Amount(
                    stringResource(Res.string.aloud_pitch),
                    now(S.pitch),
                    1..20,
                    S.pitch.default,
                ) {
                    S.pitch.set(it)
                }
                Amount(stringResource(Res.string.reader_speed), now(S.speed), 1..60, 10) {
                    S.speed.set(it)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp, end = 8.dp),
                Arrangement.SpaceBetween,
                Alignment.CenterVertically,
            ) {
                Key(Icons.x, Res.string.aloud_stop, 22.dp, c.soft, act::stop)
                Key(Icons.prev1, Res.string.aloud_page_back) { act.page(-1) }
                Key(Icons.rew, Res.string.aloud_sentence_back, 26.dp) { act.sentence(-1) }
                val paused = state == Reciter.State.PAUSED
                val says =
                    stringResource(if (paused) Res.string.aloud_go_on else Res.string.aloud_pause)
                Box(
                    Modifier.size(52.dp)
                        .clip(Shapes.button)
                        .background(c.accent)
                        .clickable(role = Role.Button, onClick = act::toggle),
                    Alignment.Center,
                ) {
                    Icon(
                        if (paused) Icons.play else Icons.pause,
                        says,
                        Modifier.size(26.dp),
                        c.onAccent,
                    )
                }
                Key(Icons.ffw, Res.string.aloud_sentence_on, 26.dp) { act.sentence(1) }
                Key(Icons.next1, Res.string.aloud_page_on) { act.page(1) }
                Key(Icons.more, Res.string.aloud_more, 22.dp, c.soft, act::options)
            }
        }
    }
}

@Composable
private fun Key(
    icon: ImageVector,
    name: StringResource,
    size: Dp = 24.dp,
    ink: Color = Look.colors.text,
    onClick: () -> Unit,
) =
    Box(
        Modifier.size(44.dp).clip(Shapes.choice).clickable(role = Role.Button, onClick = onClick),
        Alignment.Center,
    ) {
        Icon(icon, stringResource(name), Modifier.size(size), ink)
    }

/** Tapping the number resets it to [usual]. */
@Composable
private fun Amount(
    name: String,
    value: Int,
    range: IntRange,
    usual: Int?,
    onChange: (Int) -> Unit,
) =
    Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
        var at by remember(value) { mutableIntStateOf(value) }
        val c = Look.colors
        val reset = stringResource(Res.string.aloud_usual, name)
        Text(name, Modifier.width(58.dp), c.soft, style = Look.type.small, maxLines = 1)
        Text(
            "$at",
            Modifier.width(26.dp)
                .then(
                    if (usual != null)
                        Modifier.clip(Shapes.tag).clickable(onClickLabel = reset) {
                            onChange(usual)
                        }
                    else Modifier
                ),
            style = Look.type.smallStrong,
            textAlign = TextAlign.End,
        )
        SlideBar(
            at.toFloat(),
            { at = it.roundToInt().coerceIn(range) },
            name,
            Modifier.weight(1f).height(30.dp).padding(start = 8.dp, end = 4.dp),
            range.first.toFloat()..range.last.toFloat(),
        ) {
            onChange(at)
        }
        for ((icon, says, to) in
            listOf(
                Triple(Icons.minus, stringResource(Res.string.stepper_less, name), value - 1),
                Triple(Icons.plus, stringResource(Res.string.stepper_more, name), value + 1),
            )) Box(
            Modifier.size(32.dp, 30.dp)
                .clip(Shapes.tag)
                .clickable(to in range, role = Role.Button) { onChange(to) }
                .semantics { contentDescription = says },
            Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(16.dp), if (icon === Icons.plus) c.accent else c.soft)
        }
    }

// Secondary panels

val divideNames =
    listOf(
        Res.string.divide_comma,
        Res.string.divide_sentence,
        Res.string.divide_paragraph,
        Res.string.divide_page,
    )

/** Read-aloud options. Changes apply at once; "Undo" reverts what was changed here. */
fun Stage.aloudOptions() {
    val numbers = listOf(S.divide, S.stopMinutes, S.intervalMs, S.pitch, S.speed)
    val switches = listOf(S.stopAfter, S.stopPauses, S.askBeforeSpeak, S.noFocus)
    val before = numbers.map { it() }
    val on = switches.map { it() }
    sheet {
        SheetBody(
            head = { SheetTitle(stringResource(Res.string.read_aloud)) },
            foot = {
                NoYes(
                    stringResource(Res.string.reader_undo),
                    {
                        val divide = S.divide()
                        numbers.forEachIndexed { i, p -> p.set(before[i]) }
                        switches.forEachIndexed { i, p -> p.set(on[i]) }
                        if (divide != S.divide()) Aloud.rebuild()
                        close()
                    },
                    stringResource(Res.string.reader_done),
                    ::close,
                )
            },
        ) {
            Further(
                stringResource(Res.string.aloud_voice),
                icon = Icons.voice,
                about = stringResource(Res.string.aloud_voice_about),
            ) {
                a.voices()
            }
            Further(
                stringResource(Res.string.aloud_names),
                icon = Icons.names,
                about = stringResource(Res.string.set_spoken_about),
            ) {
                Panels.names(a, kind = Rules.Kind.SPEECH)
            }
            Further(
                stringResource(Res.string.divide),
                icon = Icons.list,
                value = stringResource(divideNames[now(S.divide).coerceIn(divideNames.indices)]),
            ) {
                a.choose(Res.string.divide, divideNames, S.divide()) {
                    S.divide.set(it)
                    Aloud.rebuild()
                }
            }
            Slide(
                stringResource(Res.string.set_interval_ms),
                now(S.intervalMs),
                0..3000,
                50,
                { stringResource(Res.string.set_ms, it) },
                fine = 10,
            ) {
                S.intervalMs.set(it)
            }
            Text(
                stringResource(Res.string.set_interval_about),
                color = Look.colors.soft,
                style = Look.type.tiny,
            )
            Hairline()
            Switch(stringResource(Res.string.set_timer), S.stopAfter)
            OnlyIf(now(S.stopAfter)) {
                Line(stringResource(Res.string.minutes)) {
                    NumberField(S.stopMinutes, stringResource(Res.string.minutes), 0..5000)
                }
                val pause = stringResource(Res.string.aloud_pause)
                val stop = stringResource(Res.string.aloud_stop)
                Line(stringResource(Res.string.aloud_time_up)) {
                    Segments(
                        listOf(false, true),
                        now(S.stopPauses),
                        { S.stopPauses.set(it) },
                        Modifier.width(150.dp),
                    ) {
                        if (it) pause else stop
                    }
                }
            }
            Group(stringResource(Res.string.aloud_else))
            Switch(
                stringResource(Res.string.aloud_ask),
                S.askBeforeSpeak,
                stringResource(Res.string.aloud_ask_about),
            )
            Switch(
                stringResource(Res.string.aloud_beside),
                S.noFocus,
                stringResource(Res.string.aloud_beside_about),
            )
            Further(stringResource(Res.string.set_gestures), icon = Icons.touch) {
                a.tell(say(Res.string.set_gestures), say(Res.string.set_gestures_text))
            }
            Further(stringResource(Res.string.set_battery), icon = Icons.shield) { a.systemPage() }
            Resets(stringResource(Res.string.aloud_reset), S.pitch, S.speed)
        }
    }
}

/** A voice of the system's speech. [internet]: it needs a connection. */
class SpokenVoice(val name: String, val language: String, val internet: Boolean)

/**
 * The [engines], as id and name, if there is a choice, and the [voices] of the system. [system]
 * opens its own settings.
 */
fun Stage.voiceList(
    engines: List<Pair<String, String>>,
    voices: List<SpokenVoice>,
    system: (() -> Unit)? = null,
) = sheet {
    val engine = now(S.engine)
    val voice = now(S.voice)
    SheetBody(
        scrolls = false,
        head = { SheetTitle(stringResource(Res.string.aloud_voice)) },
        foot = {
            if (system != null)
                CradleButton(
                    stringResource(Res.string.voice_phone),
                    system,
                    Modifier.weight(1f),
                    ButtonKind.TONAL,
                )
        },
    ) {
        LazyColumn(Modifier.weight(1f, fill = false).selectableGroup()) {
            if (engines.isNotEmpty())
                item { Group(stringResource(Res.string.voice_engine), first = true) }
            items(if (engines.isEmpty()) engines else listOf("" to null) + engines) { (id, label) ->
                Choice(label ?: stringResource(Res.string.voice_engine_phone), engine == id) {
                    then {
                        if (S.engine() != id) {
                            S.voice.set("")
                            S.engine.set(id)
                        }
                    }
                }
            }
            item {
                Group(stringResource(Res.string.aloud_voice), first = engines.isEmpty())
                Choice(stringResource(Res.string.voice_usual), voice.isEmpty()) {
                    then { S.voice.set("") }
                }
            }
            items(voices) { v ->
                Choice(
                    v.language,
                    voice == v.name,
                    v.name +
                        if (v.internet) " · " + stringResource(Res.string.voice_internet) else "",
                ) {
                    then { S.voice.set(v.name) }
                }
            }
        }
    }
}
