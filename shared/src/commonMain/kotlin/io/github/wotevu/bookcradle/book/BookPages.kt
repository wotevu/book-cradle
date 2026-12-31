package io.github.wotevu.bookcradle.book

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.library.Downloads
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.BookItem
import io.github.wotevu.bookcradle.shell.Doors
import io.github.wotevu.bookcradle.shell.Message
import io.github.wotevu.bookcradle.shell.ShellViewModel
import io.github.wotevu.bookcradle.shell.long
import io.github.wotevu.bookcradle.shell.page
import io.github.wotevu.bookcradle.shell.text
import io.github.wotevu.bookcradle.stage.LocalStage
import io.github.wotevu.bookcradle.stage.Stage
import io.github.wotevu.bookcradle.stage.rememberBack
import io.ktor.http.encodeURLParameter

private const val BOOK = "book/{id}"
private const val SESSIONS = "sessions/{id}"
private const val SERIES = "series/{name}"
private const val EDIT = "edit/{id}"
private const val MANY = "many/{ids}"
private const val FIND = "find/{id}"
private const val COMPARE = "compare/{id}"

/**
 * [Doors] implementation for the shell, plus navigation between the book screens. [a] is null only
 * when a screen is composed on its own, as in a test.
 */
class Ways(
    private val out: Doors,
    private val nav: NavHostController,
    private val a: Stage?,
    private val shell: ShellViewModel,
    private val leave: () -> Unit,
) : Doors by out {
    /** Ignores a second tap made before the destination has appeared. */
    private fun go(pattern: String, route: String, there: (NavBackStackEntry) -> Boolean) {
        if (nav.currentBackStackEntry?.let { it.destination.route == pattern && there(it) } != true)
            nav.navigate(route)
    }

    private fun go(pattern: String, book: Long) =
        go(pattern, pattern.replace("{id}", "$book")) { it.long("id") == book }

    override fun page(book: Long) = go(BOOK, book)

    /** Shows a group on its own Library screen, where books can be multi-selected. */
    fun pile(group: String) {
        (out as? io.github.wotevu.bookcradle.shelves.ShelfDoors)?.pile(group)
            ?: out.shelf(group, null)
    }

    override fun edit(book: Long) = go(EDIT, book)

    /** The same details of several books; for a single one, its own edit screen. */
    fun editMany(books: List<Long>) {
        val ids = books.joinToString(",")
        if (books.size == 1) edit(books[0]) else go(MANY, "many/$ids") { it.text("ids") == ids }
    }

    override fun findOnline(b: BookItem) = go(FIND, b.id)

    /** Covers are changed at the top of the edit screen. */
    override fun covers(b: BookItem) = go(EDIT, b.id)

    override fun notebook(book: Long) = go(io.github.wotevu.bookcradle.notes.NOTEBOOK, book)

    fun sessions(book: Long) = go(SESSIONS, book)

    fun compare(book: Long) = go(COMPARE, book)

    fun series(name: String) =
        go(SERIES, "series/${name.encodeURLParameter()}") { it.text("name") == name }

    /** Out of this screen; where it is the only one of its window, out of the window. */
    fun back() {
        if (nav.previousBackStackEntry == null) leave() else nav.popBackStack()
    }

    /** Pops back to where the search started. */
    fun leaveFind() {
        nav.popBackStack(FIND, inclusive = true)
    }

    /** Back stack entry of the screen below, whose view model a screen on top of it shares. */
    fun below(sessions: Boolean, book: Long): NavBackStackEntry =
        nav.getBackStackEntry((if (sessions) BOOK else FIND).replace("{id}", "$book"))

    fun readAt(book: Long, cfi: String) {
        a?.read(book, cfi = cfi)
    }

    override fun download(books: List<Book>) {
        a?.let { Downloads.start(it, books) }
    }

    /** System file picker; [done] receives the image and its MIME type. */
    fun pickPicture(done: (ByteArray, String) -> Unit) {
        a?.pick("image/*") { done(it.bytes, it.type) }
    }

    /**
     * Saves one of the book's other files to a location the user chooses. It is streamed, so size
     * does not matter.
     */
    fun save(book: Book, file: BookFile) {
        val api = shell.api ?: return
        a?.saveLarge(
            file.name ?: "${book.title}.${file.extension ?: "bin"}",
            { shell.tell(Message(Res.string.fetching_file)) },
            { api.downloadFile(book, file.id, it) },
            shell::problem,
        ) {
            shell.tell(Message(Res.string.book_file_saved))
        }
    }
}

@Composable
fun rememberWays(vm: ShellViewModel, out: Doors, nav: NavHostController): Ways {
    val a = LocalStage.current
    val leave by rememberUpdatedState(rememberBack())
    return remember(vm, out, nav, a) { Ways(out, nav, a, vm) { leave() } }
}

private val NavBackStackEntry.book
    get() = long("id")!!

private fun NavGraphBuilder.ofBook(
    route: String,
    sky: Boolean = false,
    page: @Composable (Long, NavBackStackEntry) -> Unit,
) = page(route, listOf(navArgument("id") { type = NavType.LongType }), sky) { page(it.book, it) }

/**
 * Destinations for one book or series. Those with their own header background (cover colour or
 * night sky) draw behind the status bar.
 */
fun NavGraphBuilder.bookPages(shell: ShellViewModel, ways: Ways) {
    ofBook(BOOK, sky = true) { id, _ ->
        BookPage(viewModel { BookViewModel(id, shell) }, ways, shell::show)
    }
    ofBook(SESSIONS) { id, e ->
        SessionsPage(
            viewModel(remember(e) { ways.below(true, id) }) { BookViewModel(id, shell) },
            ways,
        )
    }
    page(SERIES, listOf(navArgument("name") { type = NavType.StringType }), sky = true) { e ->
        SeriesPage(
            viewModel { SeriesViewModel(e.text("name")!!, shell) },
            ways,
            shell::show,
        )
    }
    ofBook(EDIT) { id, _ -> EditPage(viewModel { EditViewModel(id, shell) }, ways) }
    page(MANY, listOf(navArgument("ids") { type = NavType.StringType })) { e ->
        val ids = e.text("ids")!!.split(',').map { it.toLong() }
        ManyPage(viewModel { ManyViewModel(ids, shell) }, ways)
    }
    ofBook(FIND) { id, _ -> FindPage(viewModel { FindViewModel(id, shell) }, ways) }
    ofBook(COMPARE) { id, e ->
        ComparePage(
            viewModel(remember(e) { ways.below(false, id) }) { FindViewModel(id, shell) },
            ways,
        )
    }
}
