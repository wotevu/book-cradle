package io.github.wotevu.bookcradle.shelves

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wotevu.bookcradle.book.ManyUndo
import io.github.wotevu.bookcradle.core.Keep
import io.github.wotevu.bookcradle.core.Pref
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.DropHead
import io.github.wotevu.bookcradle.look.DropItem
import io.github.wotevu.bookcradle.look.DropLine
import io.github.wotevu.bookcradle.look.DropMenu
import io.github.wotevu.bookcradle.look.IconTap
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.fromSettings
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.Doors
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

// Drop-down menus of the Library, each anchored to its button.

/** An icon button with a drop-down menu. [rows] receive a close callback. */
@Composable
internal fun DropButton(
    icon: ImageVector,
    name: String,
    rows: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) = Box {
    var open by remember { mutableStateOf(false) }
    IconTap(icon, name, { open = true })
    DropMenu(open, { open = false }) { rows { open = false } }
}

/** The overflow menu in every tab header. */
@Composable
internal fun MenuButton(vm: ShelvesViewModel, files: FilesViewModel, doors: Doors) =
    DropButton(Icons.more, stringResource(Res.string.lib_menu)) { MenuRows(vm, files, doors, it) }

/** Sort order of server books. Tapping the selected one reverses it. */
@Composable
fun ColumnScope.SortRows(close: () -> Unit) {
    val s = fromSettings { Showing.now() }
    DropHead(stringResource(Res.string.lib_sort_by))
    sorts.forEachIndexed { i, n ->
        val on = i == s.sort
        DropItem(
            stringResource(n.first),
            {
                if (on) S.shelfReverse.set(!s.reverse)
                else {
                    S.shelfSort.set(i)
                    S.shelfReverse.set(false)
                    close()
                }
            },
            about =
                if (on)
                    stringResource(
                        Res.string.lib_sort_turn,
                        stringResource(if (s.reverse) n.third else n.second),
                    )
                else null,
            chosen = on,
            end =
                if (on)
                    ({
                        Icon(
                            if (s.reverse) Icons.up else Icons.down,
                            null,
                            Modifier.size(18.dp),
                            Look.colors.accent,
                        )
                    })
                else null,
        )
    }
}

/** Book filter. Multiple choice, so the menu stays open. */
@Composable
fun ColumnScope.FilterRows() {
    val s = fromSettings { Showing.now() }
    @Composable
    fun tick(name: StringResource, p: Pref<Boolean>, on: Boolean) =
        DropItem(stringResource(name), { p.set(!on) }, chosen = on)
    DropHead(stringResource(Res.string.lib_filter))
    tick(Res.string.lib_unread, S.shelfUnread, s.unread)
    tick(Res.string.lib_reading, S.shelfReading, s.reading)
    tick(Res.string.lib_finished, S.shelfFinished, s.finished)
    tick(Res.string.lib_only_here, S.shelfHere, s.here)
}

/** Leads to the layout, which has a sheet of its own. */
@Composable
fun ColumnScope.LayoutRow(onClick: () -> Unit) =
    DropItem(stringResource(Res.string.lib_layout), onClick, icon = Icons.library) {
        Icon(Icons.next, null, Modifier.size(18.dp), Look.colors.faint)
    }

/** Sort order of downloaded books. */
@Composable
fun ColumnScope.CopySortRows(close: () -> Unit) {
    val now = fromSettings { S.libraryCopies() }
    DropHead(stringResource(Res.string.lib_sort_by))
    copySorts.forEachIndexed { i, n ->
        DropItem(
            stringResource(n),
            {
                S.libraryCopies.set(i)
                close()
            },
            chosen = i == now,
        )
    }
}

/** Sort order of local files. */
@Composable
fun ColumnScope.FileSortRows(close: () -> Unit) {
    val now = fromSettings { S.filesSort() }
    DropHead(stringResource(Res.string.lib_sort_by))
    fileSorts.forEachIndexed { i, n ->
        DropItem(
            stringResource(n),
            {
                S.filesSort.set(i)
                close()
            },
            chosen = i == now,
        )
    }
}

/** Occasional Library actions. */
@Composable
fun ColumnScope.MenuRows(
    vm: ShelvesViewModel,
    files: FilesViewModel,
    doors: Doors,
    close: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val folder by files.state.collectAsStateWithLifecycle()
    fun then(what: () -> Unit) {
        close()
        what()
    }
    if (state.signedIn && state.side == Side.SERVER) {
        DropItem(
            stringResource(Res.string.lib_select_books),
            { then(vm::choose) },
            icon = Icons.check,
        )
        val before by ManyUndo.last.collectAsStateWithLifecycle()
        before
            ?.takeIf { it.server == Keep.server }
            ?.let { b ->
                DropItem(
                    stringResource(Res.string.many_undo),
                    { then { vm.show(Over.Undo(b)) } },
                    about = pluralStringResource(Res.plurals.books, b.old.size, b.old.size),
                    icon = Icons.back,
                )
            }
        if (state.books.isNotEmpty())
            DropItem(
                stringResource(Res.string.lib_random),
                {
                    val b = state.books.random()
                    then { doors.read(b.id) }
                },
                icon = Icons.shuffle,
            )
        DropItem(
            stringResource(Res.string.lib_add_book),
            { then(doors::importBook) },
            icon = Icons.send,
        )
        DropItem(
            stringResource(Res.string.lib_read_again),
            { then(vm::refresh) },
            icon = Icons.refresh,
        )
        DropItem(
            stringResource(Res.string.lib_new_covers),
            { then(vm::newCovers) },
            icon = Icons.image,
        )
        DropLine()
    }
    if (state.side == Side.FILES && (state.signedIn || state.alone) && folder.allowed) {
        DropItem(
            stringResource(Res.string.lib_select),
            { then { files.choose() } },
            icon = Icons.check,
        )
        DropItem(stringResource(Res.string.look_again), { then(files::load) }, icon = Icons.refresh)
        DropLine()
    }
    DropItem(stringResource(Res.string.settings), { then(doors::options) }, icon = Icons.tune)
    DropItem(stringResource(Res.string.about_app), { then(doors::about) }, icon = Icons.info)
    DropItem(stringResource(Res.string.exit), { then(doors::exit) }, icon = Icons.x)
}
