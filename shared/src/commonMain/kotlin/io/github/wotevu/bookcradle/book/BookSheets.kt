package io.github.wotevu.bookcradle.book

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.time.atStartOfDay
import io.github.wotevu.bookcradle.time.localTime
import io.github.wotevu.bookcradle.time.millis
import io.github.wotevu.bookcradle.time.today
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.stringResource

@Composable
fun OpenBookSheet(sheet: BookSheet, s: BookPageState, vm: BookViewModel, ways: Ways) {
    if (sheet == BookSheet.Finished) FinishedDay(s, vm)
    else BottomSheet(vm::close) { BookSheetContent(sheet, s, vm, ways) }
}

@Composable
fun ColumnScope.BookSheetContent(
    sheet: BookSheet,
    s: BookPageState,
    vm: BookViewModel,
    ways: Ways,
) =
    when (sheet) {
        BookSheet.Menu -> Menu(s, vm, ways)
        BookSheet.Status -> Statuses(s, vm)
        is BookSheet.Note -> NoteSheet(sheet, s, vm)
        is BookSheet.DropNote -> {
            SheetTitle(stringResource(Res.string.book_drop_note))
            Text(stringResource(Res.string.book_drop_note_question), color = Look.colors.soft)
            SheetButtons(
                stringResource(Res.string.book_delete),
                { vm.dropNote(sheet.note) },
                vm::close,
            )
        }
        BookSheet.Fetch -> {
            SheetTitle(stringResource(Res.string.fetch_question))
            Text(stringResource(Res.string.fetch_text), color = Look.colors.soft)
            SheetButtons(
                stringResource(Res.string.fetch_yes),
                vm::fetchDetails,
                {
                    vm.close()
                    s.item?.let(ways::findOnline)
                },
                no = stringResource(Res.string.fetch_no),
            )
        }
        BookSheet.Finished -> {}
    }

@Composable
private fun Menu(s: BookPageState, vm: BookViewModel, ways: Ways) {
    val b = s.item ?: return
    fun then(what: () -> Unit): () -> Unit = {
        vm.close()
        what()
    }
    SheetTitle(b.title)
    if (s.signedIn) {
        ListRow(
            stringResource(Res.string.book_state),
            icon = Icons.check,
            about = statusName(s.status),
            onClick = { vm.show(BookSheet.Status) },
        )
        ListRow(
            stringResource(if (b.pinned) Res.string.unpin else Res.string.pin),
            icon = Icons.pin,
            onClick = vm::pin,
        )
        if (s.may.mayEditDetails) {
            ListRow(
                stringResource(Res.string.edit_details),
                icon = Icons.edit,
                about = stringResource(Res.string.edit_details_about),
                onClick = then { ways.edit(b.id) },
            )
            ListRow(
                stringResource(Res.string.find_online),
                icon = Icons.globe,
                about = stringResource(Res.string.find_online_about),
                onClick = then { ways.findOnline(b) },
            )
            ListRow(
                stringResource(Res.string.book_server_fetch),
                icon = Icons.fetch,
                about = stringResource(Res.string.book_server_fetch_about),
                onClick = { vm.show(BookSheet.Fetch) },
            )
        }
        if (b.begun)
            ListRow(
                stringResource(Res.string.forget_place),
                icon = Icons.x,
                about = stringResource(Res.string.forget_place_about),
                onClick = vm::forgetPlace,
            )
    }
    ListRow(
        stringResource(Res.string.send_file),
        icon = Icons.share,
        about = stringResource(Res.string.send_file_about),
        onClick = then { ways.sendFile(b) },
    )
    ListRow(
        stringResource(Res.string.shortcut),
        icon = Icons.phone,
        onClick = then { ways.shortcut(b) },
    )
}

@Composable
private fun Statuses(s: BookPageState, vm: BookViewModel) {
    SheetTitle(stringResource(Res.string.book_state))
    for (x in STATUSES) ListRow(
        statusName(x),
        about = if (x == "UNSET") stringResource(Res.string.status_auto_about) else null,
        onClick = { vm.status(x) },
    ) {
        if (x == s.status) Icon(Icons.check, null, Modifier.size(20.dp), Look.colors.accent)
    }
}

@Composable
private fun NoteSheet(sheet: BookSheet.Note, s: BookPageState, vm: BookViewModel) {
    var text by remember(sheet) { mutableStateOf(vm.draft) }
    SheetTitle(
        stringResource(
            if (sheet.note == null) Res.string.book_write_note else Res.string.book_change_note
        )
    )
    Field(
        text,
        {
            text = it
            vm.draft = it
        },
        stringResource(Res.string.book_note_hint),
        lines = 6,
    )
    SheetButtons(
        stringResource(Res.string.save),
        { vm.saveNote(text, sheet.note) },
        vm::giveUp,
        text.isNotBlank() && !s.saving,
    )
}

/** Date the book was finished. The server cannot clear it; changing the status does that. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinishedDay(s: BookPageState, vm: BookViewModel) {
    val today = today()
    val state =
        rememberDatePickerState(
            (s.reading.finished ?: today).atStartOfDay().millis(TimeZone.UTC),
            selectableDates =
                object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long) =
                        localTime(utcTimeMillis, TimeZone.UTC).date <= today
                },
        )
    DatePickerDialog(
        vm::close,
        {
            CradleButton(
                stringResource(Res.string.save),
                {
                    state.selectedDateMillis?.let {
                        vm.finishedOn(localTime(it, TimeZone.UTC).date)
                    }
                },
                Modifier.padding(end = 12.dp, bottom = 12.dp),
                small = true,
                enabled = state.selectedDateMillis != null,
            )
        },
        dismissButton = {
            CradleButton(
                stringResource(Res.string.cancel),
                vm::close,
                Modifier.padding(end = 8.dp),
                ButtonKind.TONAL,
                small = true,
            )
        },
        shape = Shapes.card,
    ) {
        DatePicker(
            state,
            title = {
                Text(
                    stringResource(Res.string.book_set_finished),
                    Modifier.padding(start = 24.dp, top = 16.dp),
                    Look.colors.soft,
                )
            },
        )
    }
}
