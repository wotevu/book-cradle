package io.github.wotevu.bookcradle.shelves

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wotevu.bookcradle.core.Copies
import io.github.wotevu.bookcradle.core.Pref
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.library.LocalFiles
import io.github.wotevu.bookcradle.look.AppMark
import io.github.wotevu.bookcradle.look.BottomSheet
import io.github.wotevu.bookcradle.look.Field
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.ListRow
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.OneOf
import io.github.wotevu.bookcradle.look.Segments
import io.github.wotevu.bookcradle.look.Stepper
import io.github.wotevu.bookcradle.look.TallSheet
import io.github.wotevu.bookcradle.look.Toggle
import io.github.wotevu.bookcradle.look.fromSettings
import io.github.wotevu.bookcradle.reader.menu.typeHere
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.Sheet
import io.github.wotevu.bookcradle.shell.Title
import io.github.wotevu.bookcradle.shell.TwoButtons
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Bottom sheets of the Library, for whichever screen requested one. */
@Composable
fun Overs(
    vm: ShelvesViewModel,
    files: FilesViewModel,
    doors: ShelfDoors,
    onSheet: (Sheet) -> Unit,
) {
    val over by vm.over.collectAsStateWithLifecycle()
    // Bottom sheets are separate windows and would show above the app lock.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (S.askAtStart()) vm.close() }
    over?.let { o ->
        if (o == Over.Filters) TallSheet(vm::close) { Filters(vm) }
        else BottomSheet(vm::close) { OverContent(o, vm, files, doors, onSheet) }
    }
}

@Composable
fun ColumnScope.Filters(vm: ShelvesViewModel) {
    val s by vm.filter.state.collectAsStateWithLifecycle()
    val library by vm.state.collectAsStateWithLifecycle()
    FilterContent(s, vm.filter, remember(s, library) { vm.count(s) }, vm::close)
}

@Composable
fun ColumnScope.OverContent(
    o: Over,
    vm: ShelvesViewModel,
    files: FilesViewModel,
    doors: ShelfDoors,
    onSheet: (Sheet) -> Unit,
) {
    /** Most entries close the sheet. */
    fun then(what: () -> Unit) {
        vm.close()
        what()
    }
    when (o) {
        // Has a sheet of its own kind.
        Over.Filters -> Unit
        Over.Layout -> Layout()
        Over.FilesLayout -> FilesLayout()
        is Over.Mark -> {
            Title(stringResource(Res.string.lib_mark_as))
            Books(o.ids)
            for ((s, icon, name) in statuses) ListRow(
                stringResource(name),
                icon = icon,
                onClick = { then { vm.mark(o.ids, s) } },
            )
        }
        is Over.Shelves -> ShelfTicks(o, vm, ::then)
        is Over.NewShelf -> {
            var name by rememberSaveable { mutableStateOf("") }
            val make = { if (name.isNotBlank()) then { vm.newShelf(o.ids, name) } }
            Title(stringResource(Res.string.new_shelf))
            Books(o.ids)
            Field(
                name,
                { name = it },
                stringResource(Res.string.shelf_name),
                Modifier.typeHere(),
                onAction = make,
            )
            TwoButtons(stringResource(Res.string.make_shelf), make, vm::close, name.isNotBlank())
        }
        is Over.Rest -> Rest(o, vm, doors, ::then)
        is Over.Copy -> {
            val c = o.copy
            Title(c.book.title)
            if (!c.complete)
                ListRow(
                    stringResource(Res.string.lib_cancel_download),
                    icon = Icons.x,
                    onClick = { then { vm.drop(listOf(c.id)) } },
                )
            else {
                ListRow(
                    stringResource(Res.string.read),
                    icon = Icons.play,
                    warm = true,
                    onClick = { then { doors.read(c.id) } },
                )
                if (c.kept)
                    ListRow(
                        stringResource(Res.string.lib_unkeep),
                        icon = Icons.clock,
                        about = stringResource(Res.string.lib_unkeep_about),
                        onClick = { then { vm.unkeep(c) } },
                    )
                else
                    ListRow(
                        stringResource(Res.string.lib_keep_long),
                        icon = Icons.download,
                        about = stringResource(Res.string.lib_keep_long_about),
                        onClick = { then { vm.keep(c) } },
                    )
                ListRow(
                    stringResource(Res.string.remove_copy),
                    icon = Icons.trash,
                    about = stringResource(Res.string.remove_copy_about),
                    onClick = { then { vm.drop(listOf(c.id)) } },
                )
            }
            ListRow(
                stringResource(Res.string.lib_book_menu),
                icon = Icons.dots,
                onClick = { then { onSheet(Sheet.Hold(c.book)) } },
            )
        }
        is Over.Clear -> {
            val alone = vm.state.collectAsStateWithLifecycle().value.alone
            Title(
                stringResource(if (o.all) Res.string.lib_clear_all else Res.string.lib_clear_kept)
            )
            Quiet(
                stringResource(
                    if (!o.all) Res.string.lib_clear_kept_question
                    else if (alone) Res.string.lib_clear_all_alone
                    else Res.string.lib_clear_all_question
                )
            )
            TwoButtons(stringResource(Res.string.remove), { then { vm.clear(o.all) } }, vm::close)
        }
        is Over.Favorite -> {
            Title(stringResource(Res.string.lib_favorite))
            Quiet(
                stringResource(
                    if (o.shelves.isEmpty()) Res.string.lib_no_shelves
                    else Res.string.lib_favorite_about
                )
            )
            val now = fromSettings { S.favorite() }
            for ((n, count) in o.shelves) ListRow(
                n,
                Modifier.semantics { selected = n == now },
                if (n == now) Icons.heart else Icons.shelf,
                warm = n == now,
                onClick = { then { S.favorite.set(n) } },
            ) {
                Text("$count", color = Look.colors.soft)
            }
        }
        is Over.OneFile -> FileMenu(o, vm, files, doors, ::then)
        is Over.Delete -> {
            val n = o.files.size
            Title(
                if (n == 1) stringResource(Res.string.delete_file)
                else pluralStringResource(Res.plurals.lib_delete_files, n, n)
            )
            Quiet(
                if (n == 1) stringResource(Res.string.delete_question, o.files[0].name)
                else stringResource(Res.string.lib_delete_files_question, n)
            )
            TwoButtons(
                stringResource(Res.string.delete),
                {
                    then {
                        files.delete(o.files) { gone, stayed ->
                            if (stayed > 0) say(Res.plurals.lib_not_deleted, stayed, stayed)
                            else say(Res.plurals.lib_deleted, gone, gone)
                        }
                    }
                },
                vm::close,
            )
        }
        is Over.Undo -> {
            val n = o.before.old.size
            Title(pluralStringResource(Res.plurals.many_undo_ask, n, n))
            Quiet(
                stringResource(
                    Res.string.many_undo_about,
                    o.before.details.map { stringResource(it.label) }.joinToString(),
                )
            )
            TwoButtons(stringResource(Res.string.undo), { then(vm::undo) }, vm::close)
        }
        is Over.Forget -> {
            Title(stringResource(Res.string.remove_from_list))
            Quiet(stringResource(Res.string.remove_question, o.name))
            TwoButtons(
                stringResource(Res.string.remove),
                { then { files.forget(o.book) } },
                vm::close,
            )
        }
        is Over.Other -> {
            Title(o.entry.name)
            Quiet(stringResource(Res.string.lib_not_opened))
            TwoButtons(
                stringResource(Res.string.lib_open_with),
                { then { doors.outside(o.entry.file, share = false) } },
                vm::close,
            )
        }
        is Over.Broken -> {
            Title(stringResource(Res.string.lib_cannot_open))
            Quiet(o.why ?: stringResource(Res.string.lib_cannot_read))
            io.github.wotevu.bookcradle.look.CradleButton(
                stringResource(Res.string.lib_close),
                vm::close,
                Modifier.padding(top = 18.dp).align(Alignment.End),
            )
        }
        is Over.Storages -> {
            Title(stringResource(Res.string.lib_storages))
            for (s in o.all) ListRow(
                s.name,
                icon = Icons.phone,
                warm = o.now?.let { LocalFiles.storage(it) }?.root == s.root,
                onClick = { then { files.go(s.root) } },
            )
        }
    }
}

/** Server reading statuses, the two most used first. */
private val statuses: List<Triple<String, ImageVector, StringResource>>
    get() =
        listOf(
            Triple("READ", Icons.check, Res.string.lib_status_read),
            Triple("UNREAD", Icons.moon, Res.string.lib_status_unread),
            Triple("READING", Icons.play, Res.string.lib_status_reading),
            Triple("RE_READING", Icons.refresh, Res.string.lib_status_again),
            Triple("PARTIALLY_READ", Icons.chart, Res.string.lib_status_partly),
            Triple("PAUSED", Icons.pause, Res.string.lib_status_paused),
            Triple("WONT_READ", Icons.eye, Res.string.lib_status_wont),
            Triple("ABANDONED", Icons.x, Res.string.lib_status_abandoned),
            Triple("UNSET", Icons.auto, Res.string.lib_status_auto),
        )

@Composable private fun Quiet(text: String) = Text(text, color = Look.colors.soft)

@Composable
private fun Part(name: StringResource) =
    Text(
        stringResource(name),
        Modifier.padding(top = 16.dp, bottom = 8.dp),
        style = Look.type.section,
    )

@Composable
private fun Books(ids: List<Long>) =
    Text(
        pluralStringResource(Res.plurals.books, ids.size, ids.size),
        Modifier.padding(bottom = 6.dp),
        Look.colors.soft,
        style = Look.type.small,
    )

@Composable
private fun Switch(name: String, p: Pref<Boolean>, about: String? = null) {
    val on = fromSettings { p() }
    ListRow(name, Modifier.toggleable(on, role = Role.Switch) { p.set(it) }, about = about) {
        Toggle(on, null)
    }
}

/** Display options for server books. Changes apply immediately behind the sheet. */
@Composable
private fun Layout() {
    val s = fromSettings { Showing.now() }
    Title(stringResource(Res.string.lib_layout))
    Layouts(s.layout) { S.shelfLayout.set(it) }
    OneOf(
        s.layout,
        {},
        {
            val row = stringResource(Res.string.lib_per_row)
            ListRow(row) { Stepper(s.perRow, { S.coversPerRow2.set(it - 2) }, row, range = 2..8) }
            Switch(stringResource(Res.string.lib_names), S.libraryNames)
            OnCovers()
        },
        { OnCovers() },
    )
    Switch(
        stringResource(Res.string.lib_piles),
        S.libraryPiles,
        stringResource(Res.string.lib_piles_about),
    )
}

/** The same for the files of the device. */
@Composable
private fun FilesLayout() {
    val s = fromSettings { FilesShowing.now() }
    Title(stringResource(Res.string.lib_layout))
    Layouts(s.layout) { S.filesLayout.set(it) }
    OneOf(
        s.layout,
        {},
        {
            val row = stringResource(Res.string.lib_per_row)
            ListRow(row) { Stepper(s.perRow, { S.filesPerRow.set(it) }, row, range = 2..8) }
            Switch(stringResource(Res.string.lib_file_names), S.filesNames)
        },
        {},
    )
    Switch(stringResource(Res.string.lib_file_details), S.filesDetails)
    Switch(stringResource(Res.string.lib_progress), S.filesProgress)
    Switch(stringResource(Res.string.lib_folders_first), S.filesFoldersFirst)
}

@Composable
private fun Layouts(now: Int, onChange: (Int) -> Unit) =
    Segments(
        listOf(Showing.LIST, Showing.GRID, Showing.LARGE),
        now,
        onChange,
        icon = { listOf(Icons.list, Icons.library, Icons.image)[it] },
    ) {
        stringResource(listOf(Res.string.lib_list, Res.string.lib_grid, Res.string.lib_large)[it])
    }

@Composable
private fun OnCovers() {
    Switch(
        stringResource(Res.string.lib_progress),
        S.coverProgress,
        stringResource(Res.string.lib_progress_about),
    )
    Switch(stringResource(Res.string.lib_rating), S.coverRating)
}

/** Shelves of the selected books. A partially checked shelf changes only if touched. */
@Composable
private fun ColumnScope.ShelfTicks(
    o: Over.Shelves,
    vm: ShelvesViewModel,
    then: (() -> Unit) -> Unit,
) {
    Title(stringResource(Res.string.shelves))
    Books(o.ids)
    val l =
        o.ticks
            ?: return AppMark(
                72.dp,
                Modifier.padding(vertical = 18.dp).align(Alignment.CenterHorizontally),
                rocking = true,
            )
    var touched by remember(l) { mutableStateOf(emptyMap<Long, Boolean>()) }
    Column {
        for (t in l) {
            val on = touched[t.id] ?: (t.on == o.ids.size)
            ListRow(
                t.name,
                Modifier.toggleable(on, role = Role.Checkbox) { touched = touched + (t.id to it) },
                Icons.shelf,
                about =
                    if (t.id !in touched && t.on in 1 until o.ids.size)
                        stringResource(Res.string.lib_some_of, t.on, o.ids.size)
                    else null,
            ) {
                Mark(on, onPage = true)
            }
        }
        ListRow(
            stringResource(Res.string.new_shelf),
            icon = Icons.plus,
            onClick = { vm.show(Over.NewShelf(o.ids)) },
        )
    }
    TwoButtons(
        stringResource(Res.string.save),
        {
            then {
                vm.putOnShelves(
                    o.ids,
                    touched.filterValues { it }.keys.toList(),
                    touched.filterValues { !it }.keys.toList(),
                )
            }
        },
        vm::close,
    )
}

/** Less frequent actions for several books. */
@Composable
private fun Rest(
    o: Over.Rest,
    vm: ShelvesViewModel,
    doors: ShelfDoors,
    then: (() -> Unit) -> Unit,
) {
    Title(stringResource(Res.string.more))
    Books(o.ids)
    if (o.shelf != null)
        ListRow(
            stringResource(Res.string.lib_off_shelf),
            icon = Icons.shelf,
            about = o.shelf,
            onClick = { then { vm.offShelf(o.ids, o.shelf) } },
        )
    val here =
        Copies.flow.collectAsStateWithLifecycle().value.map { it.book }.filter { it in o.ids }
    if (here.isNotEmpty())
        ListRow(
            stringResource(Res.string.remove_copy),
            icon = Icons.trash,
            about = pluralStringResource(Res.plurals.books, here.size, here.size),
            onClick = { then { vm.drop(here) } },
        )
    ListRow(
        stringResource(Res.string.edit_details),
        icon = Icons.edit,
        about = stringResource(Res.string.many_edit_about),
        onClick = { then { doors.onEdit?.invoke(o.ids) } },
    )
    val says = pluralStringResource(Res.plurals.lib_looking_up, o.ids.size, o.ids.size)
    ListRow(
        stringResource(Res.string.book_server_fetch),
        icon = Icons.fetch,
        about = stringResource(Res.string.lib_fetch_details_about),
        onClick = { then { vm.lookUp(o.ids, says) } },
    )
    ListRow(
        stringResource(Res.string.lib_lock),
        icon = Icons.lock,
        about = stringResource(Res.string.lib_lock_about),
        onClick = { then { vm.lock(o.ids, true) } },
    )
    ListRow(
        stringResource(Res.string.lib_unlock),
        icon = Icons.unlock,
        onClick = { then { vm.lock(o.ids, false) } },
    )
}

/** Menu of one file. */
@Composable
private fun FileMenu(
    o: Over.OneFile,
    vm: ShelvesViewModel,
    files: FilesViewModel,
    doors: ShelfDoors,
    then: (() -> Unit) -> Unit,
) {
    val e = o.entry
    Title(e.name)
    if (e.readable) {
        ListRow(
            stringResource(Res.string.lib_open),
            icon = Icons.play,
            warm = true,
            onClick = { then { files.book(e.file) { doors.read(it.id) } } },
        )
        ListRow(
            stringResource(Res.string.about_book),
            icon = Icons.info,
            onClick = { then { files.book(e.file) { doors.page(it.id) } } },
        )
    } else
        ListRow(
            stringResource(Res.string.lib_open_with),
            icon = Icons.play,
            about = stringResource(Res.string.lib_not_opened),
            onClick = { then { doors.outside(e.file, share = false) } },
        )
    ListRow(
        stringResource(Res.string.send_to_server),
        icon = Icons.server,
        about = stringResource(Res.string.send_to_server_about),
        onClick = { then { doors.sendFiles(listOf(e.file)) } },
    )
    ListRow(
        stringResource(Res.string.send_file),
        icon = Icons.share,
        onClick = { then { doors.outside(e.file, share = true) } },
    )
    if (o.known != null)
        ListRow(
            stringResource(Res.string.remove_from_list),
            icon = Icons.x,
            about = stringResource(Res.string.remove_from_list_about),
            onClick = { vm.show(Over.Forget(e.name, o.known)) },
        )
    ListRow(
        stringResource(Res.string.lib_select),
        icon = Icons.check,
        onClick = { then { files.choose(e.file) } },
    )
    ListRow(
        stringResource(Res.string.delete_file),
        icon = Icons.trash,
        onClick = { vm.show(Over.Delete(listOf(e.file))) },
    )
}
