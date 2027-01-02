package io.github.wotevu.bookcradle.shelves

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.wotevu.bookcradle.core.Book
import io.github.wotevu.bookcradle.core.CopyRow
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.library.Shelf
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.BookItem
import org.jetbrains.compose.resources.StringResource

/**
 * Where the books of a Library page are. [SERVER] and [PHONE], what is downloaded from there,
 * belong to the server; [FILES] are the files of the phone. [key] is stored in the settings.
 */
enum class Side(val key: String, val label: StringResource, val icon: ImageVector) {
    SERVER("server", Res.string.lib_server, Icons.server),
    PHONE("phone", Res.string.lib_downloaded, Icons.download),
    FILES("files", Res.string.lib_files, Icons.folder);

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: SERVER
    }
}

/** Group types in display order, with their labels. */
val kinds: List<Pair<Shelf.Kind, StringResource>> =
    listOf(
        Shelf.Kind.ALL to Res.string.all,
        Shelf.Kind.SERIES to Res.string.lib_series_chip,
        Shelf.Kind.AUTHORS to Res.string.lib_authors,
        Shelf.Kind.FAVORITES to Res.string.lib_shelves,
        Shelf.Kind.GENRES to Res.string.lib_genres,
        Shelf.Kind.TAGS to Res.string.lib_tags,
        Shelf.Kind.RATINGS to Res.string.lib_ratings,
    )

/** One page of the Library: the server's books in one grouping, or one of the phone's sides. */
@Immutable
data class Spot(val side: Side, val kind: Shelf.Kind = Shelf.Kind.ALL) {
    val key
        get() = if (side == Side.SERVER) "${side.key}:${kind.key}" else side.key

    /** Its word in the row of groupings. */
    val label
        get() = if (side == Side.SERVER) kinds.first { it.first == kind }.second else side.label
}

/** The grid of each grouping, built when it is first shown. */
class Cells(private val build: (Shelf.Kind) -> List<Place>) {
    private val built = HashMap<Shelf.Kind, List<Place>>()

    operator fun get(kind: Shelf.Kind) = built.getOrPut(kind) { build(kind) }
}

/** Sort orders of [Shelf.sorts]: each with its name and descriptions of both directions. */
val sorts =
    listOf(
        Triple(Res.string.lib_by_title, Res.string.lib_title_down, Res.string.lib_title_up),
        Triple(Res.string.lib_by_author, Res.string.lib_author_down, Res.string.lib_author_up),
        Triple(Res.string.lib_by_added, Res.string.lib_added_down, Res.string.lib_added_up),
        Triple(Res.string.lib_by_library, Res.string.lib_library_down, Res.string.lib_library_up),
        Triple(Res.string.lib_by_read, Res.string.lib_read_down, Res.string.lib_read_up),
    )

/** A stack of related books. */
@Immutable
data class Pile(val kind: Shelf.Kind, val name: String, val books: List<BookItem>) {
    /** The [Shelf] group id: "series:Tales of the Harbor". */
    val group
        get() = "${kind.key}:$name"

    val finished
        get() = books.count { it.finished }
}

/** A grid cell: a book or a stack. */
@Immutable
sealed interface Place {
    val key: String

    data class One(val book: BookItem) : Place {
        override val key
            get() = "${book.id}"
    }

    data class Many(val pile: Pile) : Place {
        override val key
            get() = pile.group
    }
}

/**
 * Display options for books. The shelf screen uses the same settings, except [names] and [piles].
 */
@Immutable
data class Showing(
    val sort: Int,
    val reverse: Boolean,
    val unread: Boolean,
    val reading: Boolean,
    val finished: Boolean,
    val here: Boolean,
    val layout: Int,
    val perRow: Int,
    val names: Boolean,
    val progress: Boolean,
    val rating: Boolean,
    val piles: Boolean,
) {
    companion object {
        const val LIST = 0
        const val GRID = 1
        const val LARGE = 2

        fun now() =
            Showing(
                S.shelfSort().coerceIn(sorts.indices),
                S.shelfReverse(),
                S.shelfUnread(),
                S.shelfReading(),
                S.shelfFinished(),
                S.shelfHere(),
                S.shelfLayout().coerceIn(LIST, LARGE),
                S.coversPerRow2() + 2,
                S.libraryNames(),
                S.coverProgress(),
                S.coverRating(),
                S.libraryPiles(),
            )
    }
}

/** Display options for the files of the device; [layout] is one of those of [Showing]. */
@Immutable
data class FilesShowing(
    val layout: Int,
    val perRow: Int,
    val names: Boolean,
    val details: Boolean,
    val progress: Boolean,
    val foldersFirst: Boolean,
) {
    companion object {
        fun now() =
            FilesShowing(
                S.filesLayout().coerceIn(Showing.LIST, Showing.LARGE),
                S.filesPerRow().coerceIn(2, 8),
                S.filesNames(),
                S.filesDetails(),
                S.filesProgress(),
                S.filesFoldersFirst(),
            )
    }
}

/** Builds the grid. [Shelf] decides which books and in what order, as for the shelf screen. */
object Piles {
    /**
     * All books. With [piles], books of a series are stacked where the first one would be; a pinned
     * book also appears alone at the front, since that is the purpose of pinning. A series with one
     * book is not stacked.
     */
    fun all(piles: Boolean, books: List<Book>, item: (Book) -> BookItem): List<Place> {
        val l = Shelf.books("all", "", books).map(item)
        if (!piles) return l.map { Place.One(it) }
        val series = l.filter { it.series.isNotEmpty() }.groupBy { it.series }
        val seen = HashSet<String>()
        return l.mapNotNull { b ->
            val s = series[b.series]
            if (b.pinned || s == null || s.size == 1) Place.One(b)
            else if (seen.add(b.series)) Place.Many(Pile(Shelf.Kind.SERIES, b.series, inOrder(s)))
            else null
        }
    }

    /**
     * One stack per name of a group type. Stacks with all books filtered out are hidden, but really
     * empty shelves are shown.
     */
    fun piles(
        kind: Shelf.Kind,
        books: List<Book>,
        shelves: List<Pair<String, Int>>,
        item: (Book) -> BookItem,
    ): List<Place> {
        val on = HashMap<String, ArrayList<BookItem>>()
        for (b in Shelf.books("all", "", books)) {
            val i = item(b)
            for (n in Shelf.names(b, kind).distinct()) on.getOrPut(n) { ArrayList() } += i
        }
        return Shelf.groups(kind, books, shelves).mapNotNull { (n, all) ->
            val l = on[n].orEmpty()
            if (l.isEmpty() && all > 0) null
            else Place.Many(Pile(kind, n, if (kind == Shelf.Kind.SERIES) inOrder(l) else l))
        }
    }

    /**
     * A folder of a library: the folders in it as stacks, by name, then the books. A folder with
     * one book is shown as that book.
     */
    fun folder(
        name: String,
        find: String,
        books: List<Book>,
        item: (Book) -> BookItem,
    ): List<Place> {
        val l = Shelf.books("${Shelf.Kind.FOLDER.key}:$name", find, books).map(item)
        if (find.isNotBlank()) return l.map { Place.One(it) }
        val library = name.substringBefore('\n')
        val path = name.substringAfter('\n', "")
        val start = if (path.isEmpty()) "" else "$path/"
        /** The folder right below this one that holds the book; null if the book is not deeper. */
        fun below(b: Book) =
            if (b.library != library || b.folder == path || !b.folder.startsWith(start)) null
            else start + b.folder.removePrefix(start).substringBefore('/')
        // Hidden books count as well, so that a filter does not turn folders into books.
        val many = books.mapNotNull(::below).groupingBy { it }.eachCount().filter { it.value > 1 }
        val (deep, here) = l.partition { below(it.book) in many }
        return deep
            .groupBy { below(it.book)!! }
            .toList()
            .sortedBy { it.first.lowercase() }
            .map { (p, b) -> Place.Many(Pile(Shelf.Kind.FOLDER, Shelf.folder(library, p), b)) } +
            here.map { Place.One(it) }
    }

    /**
     * What a search finds: books with these words, and only [matching] ones if filters are chosen.
     * [every]: see [Shelf.books].
     */
    fun found(
        find: String,
        matching: Set<Long>?,
        every: Boolean,
        books: List<Book>,
        item: (Book) -> BookItem,
    ): List<Place> =
        Shelf.books("all", find, books, every)
            .filter { matching == null || it.id in matching }
            .map { Place.One(item(it)) }

    private fun inOrder(l: List<BookItem>) =
        l.sortedWith(
            compareBy<BookItem> { it.book.seriesNumber ?: Double.MAX_VALUE }
                .thenBy { it.book.sortTitle }
                .thenBy { it.id }
        )
}

/** State of the Library, with [side] and [kind] of the page in front. Rebuilt on every change. */
@Immutable
data class LibraryState(
    val signedIn: Boolean,
    val alone: Boolean,
    /** Some books of the server are on the phone. */
    val stored: Boolean,
    val asking: Boolean,
    val away: Boolean,
    val side: Side,
    /** The libraries of the server with the number of books in each. */
    val libraries: List<Pair<String, Int>>,
    /** The one whose books are shown; empty for all of them. */
    val library: String,
    /** Some of these books lie in folders. */
    val folders: Boolean,
    /** Books in [library]. */
    val total: Int,
    val series: Int,
    val kind: Shelf.Kind,
    val finding: Boolean,
    val find: String,
    /** Filters of the advanced search are chosen. */
    val filtered: Boolean,
    /** One of them is the read status, so the display options do not hide any. */
    val every: Boolean,
    private val cells: Cells,
    val showing: Showing,
    val coming: Set<Long>,
    /** Incremented when covers must be refetched. */
    val covers: Int,
) {
    val spot = if (side == Side.SERVER) Spot(side, kind) else Spot(side)

    /** The pages of the server; without one only what is downloaded from there. */
    val served: List<Spot> =
        if (!alone) kinds.map { Spot(Side.SERVER, it.first) } + Spot(Side.PHONE)
        else if (stored || side == Side.PHONE) listOf(Spot(Side.PHONE)) else emptyList()

    /**
     * The pages to swipe through. The files of the phone are a place of their own, and a search
     * covers all groupings, so each has only one.
     */
    val spots: List<Spot> =
        if (side == Side.FILES || finding || !signedIn && !alone) listOf(spot) else served

    /** The same for another page. */
    fun at(s: Spot) = if (s == spot) this else copy(side = s.side, kind = s.kind)

    val places
        get() = cells[kind]

    /** The books shown are the result of a search. */
    val searched
        get() = find.isNotBlank() || filtered

    /** Whether the sort order matters here: always for all books, and in a folder with books. */
    val sorted
        get() = kind == Shelf.Kind.ALL || places.any { it is Place.One }

    val books
        get() = places.books()
}

/** All books in these places, including stacked ones, each once. */
fun List<Place>.books(): List<BookItem> = flatMap { p ->
    when (p) {
        is Place.One -> listOf(p.book)
        is Place.Many -> p.pile.books
    }
}
    .distinctBy { it.id }

/** A downloaded or downloading server book. */
@Immutable
data class CopyItem(
    val book: BookItem,
    val bytes: Long,
    val kept: Boolean,
    val complete: Boolean,
    val opened: Long,
) {
    val id
        get() = book.id

    companion object {
        fun of(r: CopyRow, book: BookItem) = CopyItem(book, r.bytes, r.kept, r.complete, r.opened)
    }
}

/** Books stored on this phone. */
@Immutable
data class CopiesState(
    val coming: List<CopyItem>,
    val downloaded: List<CopyItem>,
    val kept: List<CopyItem>,
    val sort: Int,
) {
    val count
        get() = downloaded.size + kept.size

    val all
        get() = coming + downloaded + kept

    fun bytes(l: List<CopyItem>) = l.sumOf { it.bytes }
}

/** Sort orders of downloaded books. The first is the store's own order. */
val copySorts =
    listOf(Res.string.lib_copy_by_opened, Res.string.lib_title_down, Res.string.lib_copy_by_size)
