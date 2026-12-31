package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.fixed
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Stage
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** An earlier reading position. */
class Before(val time: String, val label: String, val words: String, val go: () -> Unit)

/** Earlier positions. With [leave], for the Back button, the last row leaves the book. */
fun Stage.placesPanel(places: List<Before>, leave: (() -> Unit)? = null) = sheet {
    SheetBody(head = { SheetTitle(stringResource(Res.string.places)) }) {
        for (p in places) Column(
            Modifier.fillMaxWidth()
                .clip(Shapes.tag)
                .clickable(role = Role.Button) { then(p.go) }
                .padding(vertical = 8.dp),
            Arrangement.spacedBy(2.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(p.label, color = Look.colors.accent, style = Look.type.smallStrong)
                Text(p.time, color = Look.colors.soft, style = Look.type.small)
            }
            Text(p.words, style = Look.type.quote, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (leave != null) {
            Hairline()
            Further(stringResource(Res.string.act_shelf), icon = Icons.home) { then(leave) }
        }
    }
}

/**
 * Note editor for highlighted text. [every]: whether all occurrences in the chapter can be
 * highlighted too.
 */
fun Stage.notePanel(
    words: String,
    was: String,
    every: Boolean,
    cancelled: () -> Unit,
    done: (String, Boolean) -> Unit,
) = sheet {
    var t by rememberSaveable { mutableStateOf(was) }
    var all by rememberSaveable { mutableStateOf(false) }
    SheetBody(
        head = { SheetTitle(stringResource(Res.string.words_note)) },
        foot = {
            NoYes(
                stringResource(Res.string.cancel),
                { then(cancelled) },
                stringResource(Res.string.save),
                { then { done(t.trim(), all) } },
            )
        },
    ) {
        Text(
            words.trim(),
            Modifier.padding(bottom = 10.dp),
            Look.colors.soft,
            style = Look.type.quote,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Field(t, { t = it }, stringResource(Res.string.note_hint), Modifier.typeHere(), lines = 5)
        if (every)
            Switch(stringResource(Res.string.note_every, words.trim().take(24)), all) { all = it }
    }
}

fun Stage.bookmarkPanel(name: String, done: (String) -> Unit) = sheet {
    var t by rememberSaveable { mutableStateOf(name) }
    var ask by rememberSaveable { mutableStateOf(true) }
    SheetBody(
        head = { SheetTitle(stringResource(Res.string.bookmark_add)) },
        foot = {
            NoYes(
                stringResource(Res.string.cancel),
                ::close,
                stringResource(Res.string.save),
                {
                    then {
                        S.bookmarkAsk.set(ask)
                        done(t.ifBlank { name })
                    }
                },
            )
        },
    ) {
        Field(t, { t = it }, stringResource(Res.string.notes_name), lines = 3)
        Switch(stringResource(Res.string.bookmark_ask), ask) { ask = it }
    }
}

/** Font size control over the page, without a sheet. */
@Composable
fun SizeBar(onClose: () -> Unit) =
    Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp), Alignment.BottomCenter) {
        val c = Look.colors
        Row(
            Modifier.widthIn(max = WIDE)
                .solid()
                .clip(Shapes.card)
                .background(c.card)
                .border(1.dp, if (c.paper) c.line else c.rim, Shapes.card)
                .padding(start = 16.dp, end = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                Slide(
                    stringResource(Res.string.look_size),
                    (now(S.fontSize) * 10).roundToInt(),
                    60..600,
                    5,
                    { (it / 10f).fixed(1) },
                ) {
                    S.fontSize.set(it / 10f)
                }
            }
            IconTap(Icons.x, stringResource(Res.string.reader_close), onClose, tint = c.soft)
        }
    }

/** Shown instead of a book that could not be opened. */
@Composable
fun ColumnScope.NotOpened(why: String, onLibrary: () -> Unit, onAgain: () -> Unit) =
    Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
        QuietPage(stringResource(Res.string.not_opened), why) {
            Row(
                Modifier.widthIn(max = 360.dp).fillMaxWidth().padding(horizontal = 16.dp),
                Arrangement.spacedBy(10.dp),
            ) {
                NoYes(
                    stringResource(Res.string.tab_library),
                    onLibrary,
                    stringResource(Res.string.try_again),
                    onAgain,
                )
            }
        }
    }
