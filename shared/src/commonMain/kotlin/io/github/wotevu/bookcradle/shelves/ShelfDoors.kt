package io.github.wotevu.bookcradle.shelves

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import io.github.wotevu.bookcradle.core.Files
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.library.Shelf
import io.github.wotevu.bookcradle.shell.BookItem
import io.github.wotevu.bookcradle.shell.Doors
import io.github.wotevu.bookcradle.shell.ShellViewModel
import io.github.wotevu.bookcradle.shell.Tab
import io.github.wotevu.bookcradle.shell.Tabs
import io.github.wotevu.bookcradle.shell.text
import io.ktor.http.encodeURLParameter
import okio.Path.Companion.toPath

/** Screen for one group; [GROUP] is its [Shelf] id. */
const val GROUP = "group"

/** The library whose books are shown there, if not all. */
const val LIBRARY = "library"
const val PILE = "pile/{$GROUP}?$LIBRARY={$LIBRARY}"

/**
 * [Doors] implementation that routes shelf, search and file destinations to the Library. [old]
 * handles the rest.
 */
class ShelfDoors(
    val old: Doors,
    private val nav: NavHostController,
    private val tabs: Tabs,
    private val vm: ShelvesViewModel,
    private val files: FilesViewModel,
) : Doors by old {
    private fun to(side: Side) {
        vm.go(side)
        tabs.go(Tab.LIBRARY)
    }

    /**
     * Navigation to the book screen. That navigation wraps this class, so it is assigned after both
     * exist.
     */
    var onPage: ((Long) -> Unit)? = null

    override fun page(book: Long) {
        onPage?.invoke(book) ?: old.page(book)
    }

    /** A series has its own screen, assigned like [onPage]. */
    var onSeries: ((String) -> Unit)? = null

    /** Editing several books has its own screen, assigned like [onPage]. */
    var onEdit: ((List<Long>) -> Unit)? = null

    override fun shelf(group: String, sort: Int?, library: String) {
        if (sort != null) {
            S.shelfSort.set(sort)
            S.shelfReverse.set(false)
        }
        // During multi-select a series opens as a group here, so the selection is kept.
        val series = onSeries
        if (
            series != null &&
                sort == null &&
                Shelf.kind(group) == Shelf.Kind.SERIES &&
                vm.chosen.value == null
        )
            series(group.substringAfter(':'))
        else pile(group, library)
    }

    /** A group of books on a Library screen, with sorting, filtering and multi-select. */
    fun pile(group: String, library: String = "") {
        if (Shelf.kind(group) == Shelf.Kind.ALL) {
            vm.endSearch()
            vm.library(library)
            vm.go(Spot(Side.SERVER))
            tabs.go(Tab.LIBRARY)
        }
        // Not twice for a double tap; a folder inside a folder is a new screen.
        else if (
            nav.currentBackStackEntry.let {
                it?.destination?.route != PILE || it.text(GROUP) != group
            }
        )
            nav.navigate(
                "pile/${group.encodeURLParameter()}?$LIBRARY=${library.encodeURLParameter()}"
            )
    }

    override fun search() {
        to(Side.SERVER)
        vm.search()
    }

    override fun files() = to(Side.FILES)

    override fun showInFiles(b: BookItem) {
        Files.row(b.id)?.let { r -> r.path.toPath().parent?.let { files.go(it) } }
        files()
    }
}

@Composable
fun rememberShelfDoors(
    shell: ShellViewModel,
    out: Doors,
    nav: NavHostController,
    tabs: Tabs,
    vm: ShelvesViewModel,
    files: FilesViewModel,
): ShelfDoors {
    val chosen by shell.chosen.collectAsStateWithLifecycle()
    val choosing = chosen != null
    // "Select more books" can be started anywhere; selection happens in the Library.
    LaunchedEffect(choosing) {
        if (
            choosing &&
                nav.currentDestination?.route.let { it != null && it != PILE } &&
                !tabs.at(Tab.LIBRARY)
        ) {
            vm.go(Side.SERVER)
            tabs.go(Tab.LIBRARY)
        }
    }
    return remember(out, nav, tabs, vm, files) { ShelfDoors(out, nav, tabs, vm, files) }
}
