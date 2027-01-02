package io.github.wotevu.bookcradle.shelves

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.wotevu.bookcradle.book.Before
import io.github.wotevu.bookcradle.book.ManyUndo
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.core.Facets
import io.github.wotevu.bookcradle.core.OwnFacets
import io.github.wotevu.bookcradle.core.ServerFacets
import io.github.wotevu.bookcradle.json.JSONException
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.library.Entry
import io.github.wotevu.bookcradle.library.FileBook
import io.github.wotevu.bookcradle.library.FileBooks
import io.github.wotevu.bookcradle.library.LocalFiles
import io.github.wotevu.bookcradle.library.Shelf
import io.github.wotevu.bookcradle.library.Storage
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.BookItem
import io.github.wotevu.bookcradle.shell.Message
import io.github.wotevu.bookcradle.shell.ShellViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okio.Path

/** A shelf in the multi-book sheet, with how many of the books are on it. */
@Immutable data class Tick(val id: Long, val name: String, val on: Int)

/** Bottom sheets of the Library. The single-book menu belongs to the shell. */
sealed interface Over {
    /** The advanced search. */
    data object Filters : Over

    /** Display options: list or grid, and what covers show. */
    data object Layout : Over

    /** The same for the files of the device. */
    data object FilesLayout : Over

    data class Mark(val ids: List<Long>) : Over

    /** [ticks] is null while loading. */
    data class Shelves(val ids: List<Long>, val ticks: List<Tick>?) : Over

    data class NewShelf(val ids: List<Long>) : Over

    data class Rest(val ids: List<Long>, val shelf: String?) : Over

    data class Copy(val copy: CopyItem) : Over

    /** Confirmation before deleting downloads: only temporary ones, or [all]. */
    data class Clear(val all: Boolean) : Over

    data class Favorite(val shelves: List<Pair<String, Int>>) : Over

    data class OneFile(val entry: Entry, val known: Long?) : Over

    data class Delete(val files: List<Path>) : Over

    /** Confirmation before taking back the last change of several books. */
    data class Undo(val before: Before) : Over

    /** Confirmation before removing a file from the app's list. */
    data class Forget(val name: String, val book: Long) : Over

    data class Other(val entry: Entry) : Over

    data class Broken(val why: String?) : Over

    data class Storages(val all: List<Storage>, val now: Path?) : Over
}

/** View model of the Library tab. Shared concerns, mainly the server, are handled by [shell]. */
class ShelvesViewModel(private val shell: ShellViewModel) : ViewModel() {
    private var side = Side.of(S.librarySide())
    private var kind =
        kinds.firstOrNull { it.first.key == S.libraryKind() }?.first ?: Shelf.Kind.ALL
    private var finding = false
    private var find = ""
    private var covers = 0

    /** The books as they were when the filters were last asked for matches. */
    private var asked: List<Book> = Library.books
    val filter = Filtering(::facets, shell::problem) { fresh() }

    /** A search is about the page it was begun on. */
    private fun facets(): Facets? =
        when (shown(shell.home.value.alone)) {
            Side.SERVER -> shell.api?.let(::ServerFacets)
            Side.PHONE -> OwnFacets { stored.value.all.map { it.book.book } }
            Side.FILES ->
                OwnFacets {
                    LocalFiles.start(S.filesFolder())?.let(FileBooks::under).orEmpty().map {
                        it.book
                    }
                }
        }

    /** The downloaded books a search finds; all of them without one. */
    fun found(l: List<CopyItem>, f: FilterState): List<CopyItem> = l.filter {
        (f.found == null || it.id in f.found) &&
            (find.isBlank() || fits(find, it.book.title, it.book.author, it.book.series))
    }

    /** The files that the filters leave, here and in the folders below; null without filters. */
    fun files(f: FilterState): List<FileBook>? =
        if (f.any) FileBooks.of(f.found.orEmpty()) else null

    /** How many books the search finds. */
    fun count(f: FilterState): Int =
        when (here.value.side) {
            Side.SERVER -> here.value.books.size
            Side.PHONE -> found(stored.value.all, f).size
            Side.FILES -> LocalFiles.sorted(files(f)?.map { it.entry }.orEmpty(), 0, find).size
        }

    private val here = MutableStateFlow(make())
    val state: StateFlow<LibraryState> = here.asStateFlow()
    private val stored = MutableStateFlow(copies())
    val copies: StateFlow<CopiesState> = stored.asStateFlow()
    private val open = MutableStateFlow<Over?>(null)
    val over: StateFlow<Over?> = open.asStateFlow()
    val chosen: StateFlow<Set<Long>?> = shell.chosen.asStateFlow()

    /**
     * With no subscribers, for example while reading, changes are only flagged, because every page
     * turn causes one.
     */
    private var stale = false

    private fun again() {
        if (here.subscriptionCount.value == 0) stale = true else fresh()
    }

    private fun fresh() {
        stale = false
        // New or changed books can match differently.
        if (asked !== Library.books) {
            asked = Library.books
            filter.again()
        }
        here.value = make()
        stored.value = copies()
    }

    private val changed: () -> Unit = { again() }
    private val set: (Pref<*>) -> Unit = {
        // Which page is in front changes nothing on it.
        if (it !== S.librarySide && it !== S.libraryKind) again()
    }

    init {
        Library.listeners += changed
        S.listeners += set
        viewModelScope.launch {
            here.subscriptionCount
                .map { it > 0 }
                .distinctUntilChanged()
                .filter { it }
                .collect { if (stale) fresh() }
        }
        viewModelScope.launch { Copies.flow.drop(1).collect { again() } }
        viewModelScope.launch { shell.home.drop(1).collect { again() } }
    }

    override fun onCleared() {
        Library.listeners -= changed
        S.listeners -= set
    }

    private fun make(): LibraryState {
        val h = shell.home.value
        val showing = Showing.now()
        val item = items()
        val f = filter.state.value
        val every = "read_status" in f.picks
        val libraries =
            Library.books
                .groupingBy { it.library }
                .eachCount()
                .toList()
                .filter { it.first.isNotEmpty() }
                .sortedBy { it.first.lowercase() }
        val library = S.library().takeIf { l -> libraries.any { it.first == l } } ?: ""
        val books = of(library)
        // Shelves that are empty only because of the library are left out.
        val shelves = if (library.isEmpty()) Library.shelves else emptyList()
        val cells =
            if (!h.signedIn) Cells { emptyList() }
            else if (f.any || find.isNotBlank()) {
                val matching = if (f.failed != null) emptySet() else f.found
                // A search looks everywhere; the library is one of its filters.
                val l = Piles.found(find, matching, every, Library.books, item)
                Cells { l }
            } else
                Cells { kind ->
                    when (kind) {
                        Shelf.Kind.ALL -> Piles.all(showing.piles, books, item)
                        else -> Piles.piles(kind, books, shelves, item)
                    }
                }
        return LibraryState(
            h.signedIn,
            h.alone,
            stored(),
            h.asking,
            h.away,
            shown(h.alone),
            libraries,
            library,
            books.any { it.folder.isNotEmpty() },
            books.size,
            books.mapNotNullTo(HashSet()) { b -> b.series.ifEmpty { null } }.size,
            kind,
            finding,
            find,
            f.any,
            every,
            cells,
            showing,
            Copies.unfinished().mapTo(HashSet()) { it.book },
            covers,
        )
    }

    /** Without a server, one of the phone's sides takes the place of its books. */
    private fun shown(alone: Boolean) =
        if (!alone || side != Side.SERVER) side else if (stored()) Side.PHONE else Side.FILES

    private fun stored() = Copies.flow.value.any { it.complete }

    /** The books of one library; of all without a name. */
    private fun of(library: String) =
        if (library.isEmpty()) Library.books else Library.books.filter { it.library == library }

    private fun items(): (Book) -> BookItem {
        val pins = S.strings(S.pinned).toSet()
        val here = Copies.flow.value.filter { it.complete }.mapTo(HashSet()) { it.book }
        return { BookItem.of(it, here, pins) }
    }

    private fun copies(): CopiesState {
        val item = items()
        val sort = S.libraryCopies().coerceIn(copySorts.indices)
        val l =
            Copies.flow.value
                .mapNotNull { r ->
                    try {
                        CopyItem.of(r, item(Books.find(r.book) ?: Book(JSONObject(r.json))))
                    } catch (_: JSONException) {
                        null
                    }
                }
                .let { l ->
                    when (sort) {
                        0 -> l
                        1 -> l.sortedWith(compareBy({ it.book.book.sortTitle }, { it.id }))
                        else -> l.sortedByDescending { it.bytes }
                    }
                }
        return CopiesState(
            l.filter { !it.complete },
            l.filter { it.complete && it.kept },
            l.filter { it.complete && !it.kept },
            sort,
        )
    }

    /**
     * A group opened as its own screen: its books, and for a folder also the folders in it. With a
     * [library], only the books there.
     */
    fun places(group: String, find: String = "", library: String = ""): List<Place> =
        if (shell.api == null) emptyList()
        else if (Shelf.kind(group) == Shelf.Kind.FOLDER)
            Piles.folder(group.substringAfter(':'), find, Library.books, items())
        else Shelf.books(group, find, of(library)).map(items()).map { Place.One(it) }

    // ---- Navigation

    private val asks = MutableStateFlow<Spot?>(null)

    /** A page that is to come to the front; the pager answers with [at]. */
    val wanted: StateFlow<Spot?> = asks.asStateFlow()

    fun go(to: Spot) {
        if (to.side != side) endSearch()
        at(to)
        asks.value = here.value.spot
    }

    /** Goes to one of the sides; to the server's books in the grouping they were left in. */
    fun go(to: Side) = go(Spot(to, kind))

    /** Shows only the books of this library; all of them without a name. */
    fun library(name: String) = S.library.set(name)

    /** This page is in front now. */
    fun at(spot: Spot) {
        asks.value = null
        if (stale) fresh()
        val s = here.value
        if (spot == s.spot) return
        side = spot.side
        S.librarySide.set(side.key)
        if (side == Side.SERVER) {
            kind = spot.kind
            S.libraryKind.set(kind.key)
        }
        here.value = s.copy(side = shown(s.alone), kind = kind)
    }

    fun search() {
        finding = true
        fresh()
    }

    fun find(words: String) {
        find = words
        fresh()
    }

    fun filters() {
        filter.begin()
        show(Over.Filters)
    }

    fun endSearch() {
        finding = false
        find = ""
        filter.clear()
        fresh()
    }

    fun showAll() {
        S.shelfUnread.set(true)
        S.shelfReading.set(true)
        S.shelfFinished.set(true)
        S.shelfHere.set(false)
    }

    fun refresh() = shell.refresh()

    fun newCovers() =
        Work.run({ (Library.books + Books.stored()).forEach { Covers.forget(it) } }) {
            covers++
            fresh()
        }

    fun show(o: Over?) {
        open.value = o
    }

    fun close() = show(null)

    // ---- Multi-select

    fun choose() {
        shell.chosen.value = emptySet()
    }

    fun stop() {
        shell.chosen.value = null
    }

    /** Selects these books, or deselects them if all are selected. */
    fun toggle(books: List<BookItem>) {
        val now = shell.chosen.value ?: return
        val ids = books.map { it.id }.toSet()
        shell.chosen.value = if (now.containsAll(ids)) now - ids else now + ids
    }

    /** The selection. If empty, shows a message and returns null. */
    fun picked(): List<Long>? {
        val l = shell.chosen.value.orEmpty().filter { Library.find(it) != null }
        if (l.isEmpty()) shell.tell(Message(Res.string.lib_choose_first))
        return l.ifEmpty { null }
    }

    /**
     * A server change on books. The server's reply is shown; on failure the list is reloaded to
     * match the server.
     */
    private fun change(work: suspend (Api) -> Unit, done: () -> Unit = {}) {
        val a = shell.api ?: return
        Work.run(
            { work(a) },
            { e ->
                shell.problem(e)
                if (e is ServerError) shell.refresh()
            },
        ) {
            stop()
            done()
            shell.refresh()
        }
    }

    fun mark(ids: List<Long>, status: String) = change({ it.setStatus(ids, status) })

    fun lock(ids: List<Long>, on: Boolean) =
        change({ it.lockAll(ids, on) }) {
            shell.tell(Message(if (on) Res.string.lib_locked else Res.string.lib_unlocked))
        }

    fun lookUp(ids: List<Long>, says: String) =
        change({ it.fetchDetails(ids) }) { shell.tell(Message(Res.string.did_not_work, says)) }

    fun undo() = ManyUndo.run(shell)

    fun offShelf(ids: List<Long>, name: String) =
        change({ a ->
            a.shelves()
                .firstOrNull { it.text("name") == name }
                ?.let { a.putOnShelves(ids, emptyList(), listOf(it.getLong("id"))) }
        })

    fun newShelf(ids: List<Long>, name: String) =
        change({ a ->
            a.putOnShelves(ids, listOf(a.addShelf(name.trim()).getLong("id")), emptyList())
        })

    fun putOnShelves(ids: List<Long>, on: List<Long>, off: List<Long>) {
        if (on.isNotEmpty() || off.isNotEmpty()) change({ it.putOnShelves(ids, on, off) })
    }

    fun shelves(ids: List<Long>) {
        val a = shell.api ?: return
        val asked = Over.Shelves(ids, null)
        show(asked)
        val books = ids.mapNotNull { Library.find(it) }
        Work.run(
            {
                a.shelves().map { s ->
                    s.text("name").let { n ->
                        Tick(s.getLong("id"), n, books.count { n in it.shelves })
                    }
                }
            },
            { e ->
                if (open.value === asked) close()
                shell.problem(e)
            },
        ) { l ->
            if (open.value === asked) show(Over.Shelves(ids, l))
        }
    }

    fun favorites() {
        if (shell.api != null) show(Over.Favorite(Shelf.groups(Shelf.Kind.FAVORITES)))
    }

    // ---- Stored books

    fun drop(ids: List<Long>) {
        // Without a server a removed book can no longer be read.
        if (shell.api == null) ids.forEach { shell.closed(it) }
        Work.run({ ids.forEach { Copies.drop(it) } }, shell::problem) {
            stop()
            shell.tell(Message(Res.string.lib_copies_removed))
        }
    }

    fun keep(c: CopyItem) = Work.run({ Copies.keep(c.id) }, shell::problem)

    fun unkeep(c: CopyItem) =
        Work.run(
            {
                Copies.unkeep(c.id)
                Fetcher.trim()
            },
            shell::problem,
        )

    fun clear(all: Boolean) {
        if (all) drop(Copies.flow.value.map { it.book })
        else Work.run({ Fetcher.clear() }, shell::problem)
    }
}
