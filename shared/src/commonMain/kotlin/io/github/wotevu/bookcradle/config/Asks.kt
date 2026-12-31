package io.github.wotevu.bookcradle.config

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wotevu.bookcradle.core.Act
import io.github.wotevu.bookcradle.core.Pref
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.BottomSheet
import io.github.wotevu.bookcradle.look.ButtonKind
import io.github.wotevu.bookcradle.look.CradleButton
import io.github.wotevu.bookcradle.look.Field
import io.github.wotevu.bookcradle.look.IconTap
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.ListRow
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Mixer
import io.github.wotevu.bookcradle.look.Toggle
import io.github.wotevu.bookcradle.look.fromSettings
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.Title
import io.github.wotevu.bookcradle.shell.TwoButtons
import io.github.wotevu.bookcradle.stage.keyName
import io.github.wotevu.bookcradle.stage.number
import io.github.wotevu.bookcradle.time.two
import org.jetbrains.compose.resources.stringResource

/** The open settings bottom sheet, shown over whichever screen requested it. */
@Composable
fun Asks(ways: SettingsWays) {
    val ask by ways.vm.ask.collectAsStateWithLifecycle()
    // Bottom sheets are separate windows and would show above the app lock.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (S.askAtStart()) ways.vm.close() }
    ask?.let { a -> BottomSheet(ways.vm::close) { AskContent(a, ways) } }
}

@Composable
fun AskContent(a: Ask, ways: SettingsWays) =
    Column(Modifier.fillMaxWidth()) {
        val vm = ways.vm
        fun then(what: () -> Unit) {
            vm.close()
            what()
        }
        when (a) {
            is Ask.Pick -> {
                Title(stringResource(a.line.name))
                About(a.line)
                Column(Modifier.selectableGroup()) {
                    a.line.options.forEachIndexed { i, n ->
                        One(stringResource(n), i == a.line.now) { then { a.line.set(i) } }
                    }
                }
            }
            is Ask.Action -> ActionList(a, ::then)
            is Ask.Type -> TypeWords(a.line, ::then, vm::close)
            is Ask.Figure -> TypeNumber(a.line, ::then, vm::close)
            is Ask.Clock -> Clock(a.line, ::then, vm::close)
            is Ask.Order -> ButtonList(a.line, vm::close)
            Ask.Key -> PressKey(vm)
            is Ask.Tell -> {
                Title(stringResource(a.name))
                Quiet(stringResource(a.text))
                Close(vm::close)
            }
            is Ask.Sure -> {
                Title(stringResource(a.name))
                Quiet(stringResource(a.text))
                TwoButtons(stringResource(a.yes), { then { a.act(ways) } }, vm::close)
            }
            is Ask.Paper -> {
                Title(a.name)
                Text(a.text, color = Look.colors.soft, style = Look.type.small)
                Close(vm::close)
            }
            Ask.Crash -> CrashReport(vm::close)
        }
    }

@Composable private fun Quiet(text: String) = Text(text, color = Look.colors.soft)

@Composable
private fun About(s: Setting) {
    s.about?.let {
        Text(
            stringResource(it),
            Modifier.padding(bottom = 4.dp),
            Look.colors.soft,
            style = Look.type.small,
        )
    }
}

@Composable
private fun Close(onClose: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(top = 18.dp), Arrangement.End) {
        CradleButton(stringResource(Res.string.lib_close), onClose, kind = ButtonKind.TONAL)
    }

@Composable
private fun One(
    name: String,
    on: Boolean,
    icon: ImageVector? = null,
    about: String? = null,
    onClick: () -> Unit,
) =
    ListRow(
        name,
        Modifier.selectable(on, role = Role.RadioButton, onClick = onClick),
        icon,
        about,
        warm = on,
    ) {
        if (on) Icon(Icons.check, null, Modifier.size(20.dp), Look.colors.accent)
    }

/** All 33 actions, to assign to one slot. */
@Composable
private fun ActionList(a: Ask.Action, then: (() -> Unit) -> Unit) {
    Title(a.place)
    Text(
        stringResource(Res.string.set_choose_action, Act.entries.size),
        color = Look.colors.soft,
        style = Look.type.small,
    )
    Column(Modifier.selectableGroup()) {
        for ((group, acts) in actGroups) {
            if (group != null) Over(stringResource(group))
            for (x in acts) One(
                stringResource(x.words.name),
                x == a.now,
                x.words.icon,
                x.words.about?.let { stringResource(it) },
            ) {
                then { a.put(x) }
            }
        }
    }
}

/** The keyboard opens with the sheet. */
@Composable
private fun Modifier.typeHere(): Modifier {
    val f = remember { FocusRequester() }
    LaunchedEffect(Unit) { f.requestFocus() }
    return focusRequester(f)
}

@Composable
private fun TypeWords(s: Setting.Words, then: (() -> Unit) -> Unit, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(s.pref()) }
    val name = stringResource(s.name)
    val fits = s.fits(text)
    val keep = {
        if (fits)
            then {
                s.pref.set(text)
                s.then()
            }
    }
    Title(name)
    About(s)
    Field(
        text,
        { text = it },
        name,
        Modifier.padding(top = 8.dp).typeHere(),
        lines = s.lines,
        onAction = keep,
        wrong = !fits,
    )
    if (!fits && s.wrong != null)
        Text(
            stringResource(s.wrong),
            Modifier.padding(top = 6.dp),
            Look.colors.red,
            style = Look.type.small,
        )
    TwoButtons(stringResource(Res.string.save), keep, onClose, fits)
}

/** The typed integer, if it is within the range. */
internal fun figure(typed: String, range: IntRange) =
    typed.trim().toIntOrNull()?.takeIf { it in range }

@Composable
private fun TypeNumber(s: Setting.Number, then: (() -> Unit) -> Unit, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("${s.read()}") }
    val v = figure(text, s.range)
    val name = stringResource(s.name)
    val keep = { if (v != null) then { s.set(v) } }
    Title(name)
    Text(
        stringResource(Res.string.set_from_to, s.range.first, s.range.last),
        Modifier.padding(bottom = 8.dp),
        Look.colors.soft,
        style = Look.type.small,
    )
    Field(
        text,
        { text = it.filter { c -> c.isDigit() }.take(5) },
        name,
        Modifier.typeHere(),
        keyboard = KeyboardType.Number,
        onAction = keep,
        wrong = v == null,
    ) {
        if (v != null) Text(s.show(v), color = Look.colors.soft, style = Look.type.small)
    }
    TwoButtons(stringResource(Res.string.save), keep, onClose, v != null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Clock(s: Setting.Time, then: (() -> Unit) -> Unit, onClose: () -> Unit) {
    val (h, m) = remember { hourAndMinute(s.pref()) }
    val state = rememberTimePickerState(h, m, true)
    Title(stringResource(s.name))
    Box(Modifier.fillMaxWidth().padding(top = 8.dp), Alignment.Center) { TimeInput(state) }
    TwoButtons(
        stringResource(Res.string.save),
        {
            then {
                s.pref.set("${state.hour}:${two(state.minute)}")
                s.then()
            }
        },
        onClose,
    )
}

internal fun hourAndMinute(s: String) =
    s.split(':').let {
        (it[0].trim().toIntOrNull() ?: 0).coerceIn(0, 23) to
            (it.getOrNull(1)?.trim()?.toIntOrNull() ?: 0).coerceIn(0, 59)
    }

/**
 * Color picker; nothing changes until the button is pressed. Also used for the app's accent color.
 */
@Composable
fun MixColor(name: String, now: Int, alpha: Boolean, onClose: () -> Unit, onDone: (Int) -> Unit) {
    var c by rememberSaveable { mutableIntStateOf(if (alpha) now else now or 0xFF000000.toInt()) }
    Title(name)
    Mixer(c, { c = it }, alpha = alpha)
    TwoButtons(
        stringResource(Res.string.set_use_color),
        {
            onClose()
            onDone(c)
        },
        onClose,
    )
}

/**
 * Button rows whose items can be hidden and reordered. The setting lists the visible names in
 * order.
 */
object Chosen {
    fun of(p: Pref<String>, all: List<String>) = p().split(',').filter { it in all }

    /**
     * Rows keep their position when toggled; the enabled ones fill their own slots in their chosen
     * order.
     */
    fun lines(all: List<String>, on: List<String>): List<String> {
        val next = on.iterator()
        return all.map { if (it in on) next.next() else it }
    }

    fun switched(all: List<String>, on: List<String>, n: String, there: Boolean) =
        if (!there) on - n
        else
            on.toMutableList().apply {
                val i = indexOfFirst { all.indexOf(it) > all.indexOf(n) }
                add(if (i < 0) size else i, n)
            }

    fun raised(on: List<String>, n: String): List<String> {
        val i = on.indexOf(n)
        return if (i < 1) on
        else
            on.toMutableList().apply {
                removeAt(i)
                add(i - 1, n)
            }
    }
}

@Composable
internal fun ButtonList(s: Setting.Order, onClose: () -> Unit) {
    val on = fromSettings { Chosen.of(s.pref, s.all) }
    fun put(l: List<String>) {
        s.pref.set(l.joinToString(","))
        s.then()
    }
    Title(stringResource(s.name))
    About(s)
    for (n in Chosen.lines(s.all, on)) {
        val name = stringResource(s.label(n))
        val there = n in on
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            ListRow(
                name,
                Modifier.weight(1f).toggleable(there, role = Role.Switch) {
                    put(Chosen.switched(s.all, on, n, it))
                },
            ) {
                Toggle(there, null)
            }
            if (on.indexOf(n) > 0)
                IconTap(
                    Icons.up,
                    stringResource(Res.string.set_move_up, name),
                    { put(Chosen.raised(on, n)) },
                    tint = Look.colors.soft,
                )
            else Box(Modifier.size(42.dp))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 18.dp), Arrangement.spacedBy(8.dp, Alignment.End)) {
        CradleButton(
            stringResource(Res.string.set_reset),
            {
                s.pref.reset()
                s.then()
            },
            kind = ButtonKind.OUTLINED,
        )
        CradleButton(stringResource(Res.string.set_done), onClose)
    }
}

/**
 * Keys without a settings row of their own, each mapped to an action: "24=SPEAK" in the setting.
 */
object KeyMap {
    fun now(): Map<Int, Act> =
        S.strings(S.keyMap)
            .map { it.split('=') }
            .filter { it.size == 2 && it[0].toIntOrNull() != null }
            .associate { it[0].toInt() to Act.of(it[1]) }

    private fun keep(m: Map<Int, Act>) = S.save(S.keyMap, m.map { "${it.key}=${it.value.name}" })

    fun put(key: Int, act: Act) = keep(now() + (key to act))

    fun drop(key: Int) = keep(now() - key)

    /** "Page down"; the number for a key without a name. */
    fun name(key: Int) = keyName(key)
}

/** Adds the next key pressed (except Back) to the list, then asks which action it should have. */
@Composable
private fun PressKey(vm: SettingsViewModel) {
    val f = remember { FocusRequester() }
    LaunchedEffect(Unit) { f.requestFocus() }
    Column(
        Modifier.fillMaxWidth()
            .focusRequester(f)
            .onPreviewKeyEvent { e ->
                if (e.key == Key.Back) return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown) vm.key(number(e))
                true
            }
            .focusable(),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterHorizontally,
    ) {
        Title(stringResource(Res.string.set_press_key))
        Icon(Icons.touch, null, Modifier.size(44.dp).padding(top = 4.dp), Look.colors.accent)
        Text(stringResource(Res.string.set_press_key_text), color = Look.colors.soft)
    }
    Close(vm::close)
}
