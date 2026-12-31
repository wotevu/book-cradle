package io.github.wotevu.bookcradle.book

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.BackHandler
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Edits the same details in several books. Fields left empty are not changed. */
@Composable
fun ManyPage(vm: ManyViewModel, ways: Ways) {
    val s by vm.state.collectAsStateWithLifecycle()
    val n = s.changes.size
    var leaving by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val leave = { if (n > 0) leaving = true else ways.back() }
    BackHandler(n > 0) { leaving = true }
    LifecycleStartEffect(vm) {
        onStopOrDispose {
            if (S.askAtStart()) {
                leaving = false
                asking = false
            }
        }
    }
    PageFrame {
        Column {
            TopBar(
                stringResource(Res.string.edit_details),
                about = pluralStringResource(Res.plurals.books, s.books.size, s.books.size),
                onBack = leave,
            )
            if (NotNow(s.loaded, s.may, vm::load, ways)) return@PageFrame
            Column(
                Modifier.weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(start = EDGE, end = EDGE, top = 2.dp, bottom = FOOT)
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Text(
                    stringResource(Res.string.many_about),
                    Modifier.padding(bottom = 8.dp),
                    Look.colors.soft,
                    style = Look.type.small,
                )
                for (d in Many.details) Wished(d, s, vm)
            }
        }
        if (s.loaded is Part.Here && s.may)
            Foot(
                stringResource(Res.string.cancel),
                leave,
                pluralStringResource(Res.plurals.many_change, s.books.size, s.books.size),
                { if (vm.fits()) asking = true },
                n > 0 && !s.saving,
            )
    }
    if (asking)
        BottomSheet({ asking = false }) {
            SheetTitle(pluralStringResource(Res.plurals.many_ask, s.books.size, s.books.size))
            for (d in s.changes) Text(says(d, s.wishes.getValue(d)), Modifier.padding(top = 4.dp))
            Text(
                stringResource(Res.string.many_ask_about),
                Modifier.padding(top = 12.dp),
                Look.colors.soft,
                style = Look.type.small,
            )
            SheetButtons(
                pluralStringResource(Res.plurals.many_change, s.books.size, s.books.size),
                {
                    asking = false
                    vm.save(ways::back)
                },
                { asking = false },
            )
        }
    if (leaving)
        BottomSheet({ leaving = false }) {
            SheetTitle(pluralStringResource(Res.plurals.edit_give_up, n, n))
            SheetButtons(
                stringResource(Res.string.edit_give_up_yes),
                {
                    leaving = false
                    ways.back()
                },
                { leaving = false },
            )
        }
}

@Composable
private fun name(d: Detail) =
    stringResource(if (d == Detail.TOTAL) Res.string.many_total else d.label)

/** One change in words: "Genres: add Fantasy". */
@Composable
private fun says(d: Detail, w: Wish): String =
    when (w.how) {
        How.EMPTY -> stringResource(Res.string.many_says_empty, name(d))
        How.ADD -> stringResource(Res.string.many_says_add, name(d), w.held.text)
        How.SET -> stringResource(Res.string.many_says_set, name(d), w.held.text)
    }

@Composable
private fun Wished(d: Detail, s: ManyState, vm: ManyViewModel) {
    val name = name(d)
    val w = s.wishes.getValue(d)
    val list = d.kind == Detail.Kind.LIST
    val common = remember(s.books) { Many.common(s.books, d) }
    val now =
        when {
            w.how == How.EMPTY -> stringResource(Res.string.many_will_be_empty)
            // The server's book list leaves this one out.
            d == Detail.TOTAL -> stringResource(Res.string.many_unknown)
            common == null -> stringResource(Res.string.many_differs)
            common.empty -> stringResource(Res.string.many_none_yet)
            list -> stringResource(Res.string.many_all_have, common.text)
            else -> common.text
        }
    Labelled(name, end = { HowButton(name, w.how, list) { vm.wish(d, w.copy(how = it)) } }) {
        // Typing after "Empty" means that something is wanted after all.
        fun type(h: Held) =
            vm.wish(d, Wish(h, if (w.how == How.EMPTY) Many.start(d).how else w.how))
        val held = if (w.how == How.EMPTY) Many.start(d).held else w.held
        if (list) {
            Pills(name, held.all) { type(Held(it)) }
            Text(
                now,
                Modifier.padding(top = 4.dp),
                Look.colors.faint,
                style = Look.type.small,
            )
        } else
            Field(
                held.text,
                { type(Held(it)) },
                now,
                name = name,
                keyboard =
                    if (d.kind == Detail.Kind.NUMBER) KeyboardType.Number else KeyboardType.Text,
                wrong = s.wrong == d,
            )
        if (s.wrong == d && d == Detail.PUBLISHED)
            Text(
                stringResource(Res.string.edit_date_hint),
                Modifier.padding(top = 4.dp),
                Look.colors.soft,
                style = Look.type.small,
            )
    }
}

/** What to do with a field, with a small menu to change it. */
@Composable
private fun HowButton(name: String, now: How, list: Boolean, onChoose: (How) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    val says = stringResource(Res.string.many_how, name)
    Row(
        Modifier.clip(Shapes.tag)
            .clickable(role = Role.Button) { open = true }
            .semantics { contentDescription = says }
            .padding(vertical = 8.dp),
        Arrangement.spacedBy(4.dp),
        Alignment.CenterVertically,
    ) {
        Text(word(now, list), color = Look.colors.soft, style = Look.type.chipSmall)
        Icon(Icons.down, null, Modifier.size(12.dp), Look.colors.soft)
    }
    DropMenu(open, { open = false }) {
        for (h in How.entries) if (list || h != How.ADD)
            DropItem(
                word(h, list),
                {
                    open = false
                    onChoose(h)
                },
                about =
                    when (h) {
                        How.ADD -> stringResource(Res.string.many_add_about)
                        How.SET -> stringResource(Res.string.many_replace_about)
                        How.EMPTY -> stringResource(Res.string.many_empty_about)
                    },
                chosen = h == now,
            )
    }
}

@Composable
private fun word(h: How, list: Boolean) =
    stringResource(
        when (h) {
            How.ADD -> Res.string.many_add
            How.SET -> if (list) Res.string.many_replace else Res.string.many_set
            How.EMPTY -> Res.string.many_empty
        }
    )
