package io.github.wotevu.bookcradle.shelves

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.library.Shelf
import io.github.wotevu.bookcradle.look.DropItem
import io.github.wotevu.bookcradle.look.DropLine
import io.github.wotevu.bookcradle.look.DropMenu
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.PageHead
import io.github.wotevu.bookcradle.look.Shapes
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.Doors
import io.github.wotevu.bookcradle.shell.joined
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The heading of a Library page: where its books are, as a menu to go elsewhere, and below it what
 * is there ([about]).
 */
@Composable
internal fun SourceHead(
    state: LibraryState,
    vm: ShelvesViewModel,
    doors: Doors,
    about: @Composable () -> Unit,
    buttons: @Composable RowScope.() -> Unit,
) =
    PageHead(
        {
            MenuWord(
                stringResource(
                    if (state.side == Side.FILES) Side.FILES.label else Side.SERVER.label
                ),
                stringResource(Res.string.lib_source),
                Look.type.page,
                20.dp,
                Look.colors.text,
                Modifier.semantics { heading() },
            ) {
                Sources(state, vm, doors, it)
            }
            about()
        },
        buttons = buttons,
    )

/** A word with an arrow that opens a menu. */
@Composable
private fun MenuWord(
    text: String,
    label: String,
    style: TextStyle,
    sign: Dp,
    ink: Color,
    modifier: Modifier = Modifier,
    rows: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) = Box {
    var open by remember { mutableStateOf(false) }
    Row(
        modifier.clip(Shapes.tag).clickable(onClickLabel = label) { open = true },
        Arrangement.spacedBy(sign * .4f),
        Alignment.CenterVertically,
    ) {
        Text(
            text,
            Modifier.weight(1f, fill = false),
            ink,
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(Icons.down, null, Modifier.size(sign), Look.colors.accent)
    }
    DropMenu(open, { open = false }) { rows { open = false } }
}

@Composable
private fun ColumnScope.Sources(
    state: LibraryState,
    vm: ShelvesViewModel,
    doors: Doors,
    close: () -> Unit,
) {
    val n = state.libraries.sumOf { it.second }
    DropItem(
        stringResource(Side.SERVER.label),
        {
            close()
            if (state.served.isEmpty()) doors.signIn()
            else if (state.side == Side.FILES) vm.go(if (state.alone) Side.PHONE else Side.SERVER)
        },
        icon = Side.SERVER.icon,
        about =
            when {
                !state.alone -> pluralStringResource(Res.plurals.books, n, n)
                state.served.isEmpty() -> stringResource(Res.string.lib_server_sign_in)
                else -> stringResource(Side.PHONE.label)
            },
        chosen = state.side != Side.FILES,
    )
    DropItem(
        stringResource(Side.FILES.label),
        {
            close()
            vm.go(Side.FILES)
        },
        icon = Side.FILES.icon,
        about = stringResource(Res.string.my_files_about),
        chosen = state.side == Side.FILES,
    )
}

/** "Novels · 170 books". With several libraries the name is a menu to choose one. */
@Composable
internal fun LibraryLine(state: LibraryState, vm: ShelvesViewModel, doors: Doors) {
    val books = pluralStringResource(Res.plurals.books, state.total, state.total)
    val only = state.library.ifEmpty { state.libraries.singleOrNull()?.first ?: "" }
    val folders = state.folders && only.isNotEmpty()
    if (state.libraries.size < 2 && !folders) {
        Soft(
            if (state.series == 0) books
            else
                joined(
                    books,
                    pluralStringResource(Res.plurals.lib_series, state.series, state.series),
                )
        )
        return
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MenuWord(
            only.ifEmpty { stringResource(Res.string.lib_all_libraries) },
            stringResource(Res.string.lib_library),
            Look.type.smallStrong,
            12.dp,
            Look.colors.accent,
            Modifier.weight(1f, fill = false),
        ) { close ->
            @Composable
            fun one(library: String, name: String, n: Int) =
                DropItem(
                    name,
                    {
                        close()
                        vm.library(library)
                    },
                    about = pluralStringResource(Res.plurals.books, n, n),
                    chosen = library == state.library,
                )
            if (state.libraries.size > 1) {
                one(
                    "",
                    stringResource(Res.string.lib_all_libraries),
                    state.libraries.sumOf { it.second },
                )
                for ((name, n) in state.libraries) one(name, name, n)
            }
            if (folders) {
                if (state.libraries.size > 1) DropLine()
                DropItem(
                    stringResource(Res.string.lib_browse_folders),
                    {
                        close()
                        doors.shelf("${Shelf.Kind.FOLDER.key}:$only")
                    },
                    icon = Icons.folder,
                    about = only,
                )
            }
        }
        Soft("· $books")
    }
}

@Composable
internal fun Soft(text: String) =
    Text(
        text,
        color = Look.colors.soft,
        style = Look.type.small,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
