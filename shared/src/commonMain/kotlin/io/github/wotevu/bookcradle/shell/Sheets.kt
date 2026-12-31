package io.github.wotevu.bookcradle.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wotevu.bookcradle.core.Copies
import io.github.wotevu.bookcradle.core.Files
import io.github.wotevu.bookcradle.core.disk
import io.github.wotevu.bookcradle.library.LocalFiles
import io.github.wotevu.bookcradle.look.AppMark
import io.github.wotevu.bookcradle.look.BottomSheet
import io.github.wotevu.bookcradle.look.ButtonKind
import io.github.wotevu.bookcradle.look.Cover
import io.github.wotevu.bookcradle.look.CradleButton
import io.github.wotevu.bookcradle.look.Field
import io.github.wotevu.bookcradle.look.Hairline
import io.github.wotevu.bookcradle.look.IconAction
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.ListRow
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Toggle
import io.github.wotevu.bookcradle.res.*
import okio.Path.Companion.toPath
import org.jetbrains.compose.resources.stringResource

/** Actions of the bottom sheets, so that the sheets know neither the server nor other screens. */
class SheetActions(private val vm: ShellViewModel, private val doors: Doors) {
    /** Most entries close the sheet first; the result appears on the screen or elsewhere. */
    private fun then(what: () -> Unit) {
        vm.close()
        what()
    }

    fun read(b: BookItem, aloud: Boolean = false) = read(b.id, aloud)

    fun read(book: Long, aloud: Boolean) = then { doors.read(book, aloud) }

    fun download(b: BookItem) = then { doors.download(listOf(b.book)) }

    fun shelves(b: BookItem) = vm.shelves(b)

    fun page(b: BookItem) = then { doors.page(b.id) }

    fun finish(b: BookItem) = then { vm.finish(b) }

    fun pin(b: BookItem) = then { vm.pin(b) }

    fun edit(b: BookItem) = then { doors.edit(b.id) }

    fun findOnline(b: BookItem) = then { doors.findOnline(b) }

    fun more(b: BookItem, shelf: String?) = vm.show(Sheet.More(b, shelf))

    fun askForget(b: BookItem) = vm.show(Sheet.Forget(b))

    fun forget(b: BookItem) = then { vm.forget(b) }

    fun send(b: BookItem) = then { doors.sendFile(b) }

    fun covers(b: BookItem) = then { doors.covers(b) }

    fun shortcut(b: BookItem) = then { doors.shortcut(b) }

    fun select(b: BookItem) = then { vm.select(b) }

    fun offShelf(b: BookItem, shelf: String) = then { vm.offShelf(b, shelf) }

    fun newShelf(b: BookItem?) = vm.show(Sheet.NewShelf(b))

    fun putOnShelves(b: BookItem, before: List<ShelfTick>, now: List<ShelfTick>) = then {
        vm.putOnShelves(b, before, now)
    }

    fun makeShelf(name: String, b: BookItem?) = then { vm.newShelf(name, b) }

    fun hold(b: BookItem) = vm.show(Sheet.Hold(b))

    fun close() = vm.close()

    fun showInFiles(b: BookItem) = then { doors.showInFiles(b) }

    fun sendToServer(b: BookItem) = then { doors.sendToServer(b) }

    fun share(b: BookItem) = then { doors.share(b) }

    fun askRemove(b: BookItem, file: Boolean) = vm.show(Sheet.Remove(b, file))

    fun remove(b: BookItem, file: Boolean) = then {
        if (file) doors.deleteFile(b) else vm.forgetFile(b)
    }

    fun dropCopy(b: BookItem) = then { vm.dropCopy(b) }
}

@Composable
fun OpenSheet(sheet: Sheet, home: HomeState, vm: ShellViewModel, doors: Doors) {
    val act = remember(vm, doors) { SheetActions(vm, doors) }
    BottomSheet(vm::close) { SheetContent(sheet, home, act, doors) }
}

@Composable
fun ColumnScope.SheetContent(sheet: Sheet, home: HomeState, act: SheetActions, doors: Doors) =
    when (sheet) {
        is Sheet.Hold ->
            if (sheet.book.own) FileMenu(sheet.book, act)
            else if (home.alone) CopyMenu(sheet.book, act)
            else HoldMenu(sheet.book, sheet.shelf, act)
        is Sheet.More -> MoreMenu(sheet.book, sheet.shelf, act)
        is Sheet.Forget -> ForgetQuestion(sheet.book, act)
        is Sheet.Shelves -> ShelfTicks(sheet.book, sheet.shelves, act)
        is Sheet.NewShelf -> NewShelf(sheet.book, act)
        is Sheet.OnPhone -> OnPhone(home.onPhone, doors, act)
        is Sheet.Remove -> RemoveQuestion(sheet.book, sheet.file, act)
    }

@Composable
private fun BookHead(b: BookItem) =
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Cover(b.book, 58.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            seriesLine(b)?.let { Over(it) }
            Text(
                b.title,
                Modifier.semantics { heading() },
                style = Look.type.title.copy(fontSize = 18.sp, lineHeight = 24.sp),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (b.author.isNotEmpty())
                Text(
                    b.author,
                    color = Look.colors.soft,
                    style = Look.type.small,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            Progress(b, Modifier.padding(top = 4.dp), strong = false)
        }
    }

/** Long-press menu of a book. */
@Composable
private fun HoldMenu(b: BookItem, shelf: String?, act: SheetActions) {
    val copy = Copies.flow.collectAsState().value.firstOrNull { it.book == b.id && it.kept }
    BookHead(b)
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(4.dp)) {
        IconAction(
            Icons.play,
            stringResource(Res.string.read),
            { act.read(b) },
            Modifier.weight(1f),
            chosen = true,
        )
        IconAction(
            Icons.listen,
            stringResource(Res.string.read_aloud),
            { act.read(b, aloud = true) },
            Modifier.weight(1f),
        )
        if (copy == null)
            IconAction(
                Icons.download,
                stringResource(Res.string.download),
                { act.download(b) },
                Modifier.weight(1f),
            )
        else
            IconAction(
                if (copy.complete) Icons.trash else Icons.x,
                stringResource(
                    if (copy.complete) Res.string.remove_copy else Res.string.lib_cancel_download
                ),
                { act.dropCopy(b) },
                Modifier.weight(1f),
            )
        IconAction(
            Icons.shelf,
            stringResource(Res.string.shelves),
            { act.shelves(b) },
            Modifier.weight(1f),
        )
    }
    Hairline()
    ListRow(
        stringResource(Res.string.book_page),
        icon = Icons.info,
        about = stringResource(Res.string.book_page_about),
        warm = true,
        onClick = { act.page(b) },
    )
    ListRow(
        stringResource(if (b.finished) Res.string.mark_unread else Res.string.mark_finished),
        icon = Icons.check,
        onClick = { act.finish(b) },
    )
    ListRow(
        stringResource(if (b.pinned) Res.string.unpin else Res.string.pin),
        icon = Icons.pin,
        onClick = { act.pin(b) },
    )
    ListRow(
        stringResource(Res.string.edit_details),
        icon = Icons.edit,
        about = stringResource(Res.string.edit_details_about),
        onClick = { act.edit(b) },
    )
    ListRow(
        stringResource(Res.string.find_online),
        icon = Icons.globe,
        about = stringResource(Res.string.find_online_about),
        onClick = { act.findOnline(b) },
    )
    ListRow(
        stringResource(Res.string.more),
        icon = Icons.dots,
        about = stringResource(Res.string.more_about),
        onClick = { act.more(b, shelf) },
    )
}

@Composable
private fun ReadIt(b: BookItem, act: SheetActions) =
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(4.dp)) {
        IconAction(
            Icons.play,
            stringResource(Res.string.read),
            { act.read(b) },
            Modifier.weight(1f),
            chosen = true,
        )
        IconAction(
            Icons.listen,
            stringResource(Res.string.read_aloud),
            { act.read(b, aloud = true) },
            Modifier.weight(1f),
        )
    }

/** Menu for a local file: only "send to server" needs the server, and says so. */
@Composable
private fun FileMenu(b: BookItem, act: SheetActions) {
    val file = remember(b.id) { Files.row(b.id)?.path?.toPath() }
    val there = remember(file) { file != null && disk.exists(file) }
    val copy = remember(file) { file != null && LocalFiles.copied(file) }
    BookHead(b)
    if (there) {
        ReadIt(b, act)
        Hairline()
    } else
        Text(
            stringResource(Res.string.file_gone),
            Modifier.padding(vertical = 12.dp),
            Look.colors.soft,
            style = Look.type.small,
        )
    ListRow(
        stringResource(Res.string.about_book),
        icon = Icons.info,
        warm = true,
        onClick = { act.page(b) },
    )
    if (there)
        ListRow(
            stringResource(Res.string.send_to_server),
            icon = Icons.server,
            about = stringResource(Res.string.send_to_server_about),
            onClick = { act.sendToServer(b) },
        )
    if (there)
        ListRow(
            stringResource(Res.string.send_file),
            icon = Icons.share,
            about = stringResource(Res.string.send_file_about),
            onClick = { act.share(b) },
        )
    // A file received from another app is not in any visible folder, so there is no folder to show
    // it in.
    if (there && !copy)
        ListRow(
            stringResource(Res.string.show_in_files),
            icon = Icons.folder,
            onClick = { act.showInFiles(b) },
        )
    if (!copy)
        ListRow(
            stringResource(Res.string.remove_from_list),
            icon = Icons.x,
            about = stringResource(Res.string.remove_from_list_about),
            onClick = { act.askRemove(b, false) },
        )
    if (there)
        ListRow(
            stringResource(Res.string.delete_file),
            icon = Icons.trash,
            onClick = { act.askRemove(b, true) },
        )
}

/** Menu for a downloaded server book while signed out. */
@Composable
private fun CopyMenu(b: BookItem, act: SheetActions) {
    BookHead(b)
    ReadIt(b, act)
    Hairline()
    ListRow(
        stringResource(Res.string.about_book),
        icon = Icons.info,
        warm = true,
        onClick = { act.page(b) },
    )
    ListRow(stringResource(Res.string.shortcut), icon = Icons.phone, onClick = { act.shortcut(b) })
    ListRow(
        stringResource(Res.string.remove_copy),
        icon = Icons.trash,
        about = stringResource(Res.string.remove_copy_about),
        onClick = { act.dropCopy(b) },
    )
}

@Composable
private fun RemoveQuestion(b: BookItem, file: Boolean, act: SheetActions) {
    Title(stringResource(if (file) Res.string.delete_file else Res.string.remove_from_list))
    Text(
        stringResource(
            if (file) Res.string.delete_question else Res.string.remove_question,
            b.title,
        ),
        color = Look.colors.soft,
    )
    TwoButtons(
        stringResource(if (file) Res.string.delete else Res.string.remove),
        { act.remove(b, file) },
        act::close,
    )
}

@Composable
private fun MoreMenu(b: BookItem, shelf: String?, act: SheetActions) {
    BookHead(b)
    Hairline(Modifier.padding(top = 8.dp))
    if (shelf != null)
        ListRow(
            stringResource(Res.string.lib_off_shelf),
            icon = Icons.shelf,
            about = shelf,
            onClick = { act.offShelf(b, shelf) },
        )
    // Automatically cached copies have no button in the first menu, which offers a download there.
    if (b.onPhone && !b.own)
        ListRow(
            stringResource(Res.string.remove_copy),
            icon = Icons.trash,
            about = stringResource(Res.string.remove_copy_about),
            onClick = { act.dropCopy(b) },
        )
    if (b.begun)
        ListRow(
            stringResource(Res.string.forget_place),
            icon = Icons.x,
            about = stringResource(Res.string.forget_place_about),
            onClick = { act.askForget(b) },
        )
    ListRow(
        stringResource(Res.string.send_file),
        icon = Icons.share,
        about = stringResource(Res.string.send_file_about),
        onClick = { act.send(b) },
    )
    ListRow(
        stringResource(Res.string.other_covers),
        icon = Icons.image,
        about = stringResource(Res.string.other_covers_about),
        onClick = { act.covers(b) },
    )
    ListRow(stringResource(Res.string.shortcut), icon = Icons.phone, onClick = { act.shortcut(b) })
    ListRow(stringResource(Res.string.select_more), icon = Icons.list, onClick = { act.select(b) })
}

@Composable
private fun ForgetQuestion(b: BookItem, act: SheetActions) {
    Title(stringResource(Res.string.forget_place))
    Text(stringResource(Res.string.forget_question, b.title), color = Look.colors.soft)
    TwoButtons(stringResource(Res.string.forget), { act.forget(b) }, act::close)
}

@Composable
private fun ColumnScope.ShelfTicks(b: BookItem, before: List<ShelfTick>?, act: SheetActions) {
    Title(stringResource(Res.string.shelves))
    Text(
        b.title,
        color = Look.colors.soft,
        style = Look.type.small,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    if (before == null) {
        AppMark(
            72.dp,
            Modifier.padding(vertical = 18.dp).align(Alignment.CenterHorizontally),
            rocking = true,
        )
        return
    }
    var now by remember(before) { mutableStateOf(before) }
    Column(Modifier.padding(top = 8.dp)) {
        for (s in now) ListRow(
            s.name,
            Modifier.toggleable(s.on, role = Role.Switch) { on ->
                now = now.map { if (it.id == s.id) it.copy(on = on) else it }
            },
            Icons.shelf,
        ) {
            Toggle(s.on, null)
        }
        ListRow(
            stringResource(Res.string.new_shelf),
            icon = Icons.plus,
            onClick = { act.newShelf(b) },
        )
    }
    TwoButtons(stringResource(Res.string.save), { act.putOnShelves(b, before, now) }, act::close)
}

@Composable
private fun NewShelf(b: BookItem?, act: SheetActions) {
    var name by rememberSaveable { mutableStateOf("") }
    val make = { if (name.isNotBlank()) act.makeShelf(name, b) }
    Title(stringResource(Res.string.new_shelf))
    if (b != null)
        Text(
            stringResource(Res.string.new_shelf_for, b.title),
            Modifier.padding(bottom = 8.dp),
            Look.colors.soft,
            style = Look.type.small,
        )
    Field(name, { name = it }, stringResource(Res.string.shelf_name), onAction = make)
    TwoButtons(stringResource(Res.string.make_shelf), make, act::close, name.isNotBlank())
}

/** Books readable without the server. */
@Composable
private fun OnPhone(books: List<BookItem>, doors: Doors, act: SheetActions) {
    Title(stringResource(Res.string.lib_downloaded))
    if (books.isEmpty()) {
        Text(
            stringResource(Res.string.none_on_phone),
            Modifier.padding(bottom = 20.dp),
            Look.colors.soft,
        )
        return
    }
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(16.dp)) {
        for (b in books) BookTile(
            b,
            96.dp,
            ClosingDoors(doors, act),
            { s -> if (s is Sheet.Hold) act.hold(s.book) },
        )
    }
}

/** Opening a book from a sheet also closes the sheet. */
private class ClosingDoors(doors: Doors, private val act: SheetActions) : Doors by doors {
    override fun read(book: Long, aloud: Boolean) = act.read(book, aloud)
}

@Composable
internal fun Title(text: String) =
    Text(text, Modifier.padding(bottom = 6.dp).semantics { heading() }, style = Look.type.title)

@Composable
internal fun TwoButtons(yes: String, onYes: () -> Unit, onNo: () -> Unit, enabled: Boolean = true) =
    Row(
        Modifier.fillMaxWidth().padding(top = 18.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        CradleButton(stringResource(Res.string.cancel), onNo, Modifier.weight(1f), ButtonKind.TONAL)
        CradleButton(yes, onYes, Modifier.weight(1f), enabled = enabled)
    }
