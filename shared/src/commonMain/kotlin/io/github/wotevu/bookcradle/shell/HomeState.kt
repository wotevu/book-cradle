package io.github.wotevu.bookcradle.shell

import androidx.compose.runtime.Immutable
import io.github.wotevu.bookcradle.core.Book
import io.github.wotevu.bookcradle.core.Books
import io.github.wotevu.bookcradle.core.Copies
import io.github.wotevu.bookcradle.core.Files
import io.github.wotevu.bookcradle.core.Library
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Stops
import io.github.wotevu.bookcradle.core.disk
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.library.Shelf
import kotlin.math.floor
import okio.Path.Companion.toPath

/**
 * A book as shown on screen. [Book] is mutable; this is a snapshot, so that changes can be
 * detected.
 */
@Immutable
data class BookItem(
    val book: Book,
    val percent: Float,
    val finished: Boolean,
    val onPhone: Boolean,
    val pinned: Boolean,
    val chapter: String,
    val minutesLeft: Int?,
) {
    val id
        get() = book.id

    val title
        get() = book.title

    val author
        get() = book.authors.joinToString()

    val series
        get() = book.series

    /** "3", or "3.5" for a story between two books. */
    val number: String?
        get() =
            book.seriesNumber?.let {
                if (it == floor(it)) it.toLong().toString() else it.toString()
            }

    /** Moon fill. Null for an unstarted book. */
    val part: Float?
        get() = if (finished) 1f else if (percent > 0f) percent / 100 else null

    /** A local file, unknown to the server. */
    val own
        get() = book.id < 0

    val begun
        get() = percent > 0f || book.lastRead > 0

    companion object {
        fun of(b: Book, here: Set<Long>, pins: Set<String>): BookItem {
            val stop = Stops.of(b)
            return BookItem(
                b,
                b.percent,
                b.finished,
                b.id < 0 || b.id in here,
                "${b.id}" in pins,
                stop?.chapter ?: "",
                stop?.takeIf { !b.finished && b.percent > 0f }?.minutes(),
            )
        }
    }
}

/** The current series, in reading order. */
@Immutable
data class SeriesState(
    val name: String,
    val author: String,
    val books: List<BookItem>,
    val finished: Int,
    val total: Int,
    val openId: Long,
    val openNumber: String?,
)

@Immutable data class ShelfItem(val name: String, val count: Int, val favorite: Boolean)

/**
 * State of the Home tab. [alone]: used without a server, so only local content is shown. Neither
 * [signedIn] nor [alone]: the user has not chosen yet. [count]: server books; [files]: previously
 * opened local files that still exist.
 */
@Immutable
data class HomeState(
    val signedIn: Boolean,
    val asking: Boolean,
    val away: Boolean,
    val count: Int,
    val last: BookItem?,
    val series: SeriesState?,
    val recent: List<BookItem>,
    val shelves: List<ShelfItem>,
    val onPhone: List<BookItem>,
    val fresh: List<BookItem>,
    val alone: Boolean,
    val files: Int,
) {
    /** No books at all. */
    val empty
        get() = count == 0 && files == 0 && onPhone.isEmpty() && last == null

    companion object {
        private const val ROW = 24

        /**
         * Built from the app's stores, which keep all of this in memory. [asking]: the list is
         * being requested; [away]: the last request got no answer.
         */
        fun now(
            signedIn: Boolean,
            asking: Boolean,
            away: Boolean,
        ): HomeState {
            val books = Library.books
            val pins = S.strings(S.pinned).toSet()
            val rows = Copies.flow.value.filter { it.complete }
            val here = rows.mapTo(HashSet()) { it.book }
            fun item(b: Book) = BookItem.of(b, here, pins)
            val alone = !signedIn && S.noServer()
            val recent = Books.recent()
            val last = Books.last()
            return HomeState(
                signedIn,
                asking,
                away,
                books.size,
                last?.let(::item),
                last?.let { series(it, ::item) },
                recent.filter { it.id != last?.id }.take(ROW).map(::item),
                Shelf.groups(Shelf.Kind.FAVORITES)
                    .map { (n, c) -> ShelfItem(n, c, n == S.favorite()) }
                    .sortedByDescending { it.favorite },
                // Downloaded books can be read without the server, so they are shown even if
                // missing from the list.
                if (alone) Books.stored().map(::item)
                else
                    rows
                        .mapNotNull { r ->
                            Library.find(r.book)
                                ?: try {
                                    Book(JSONObject(r.json))
                                } catch (_: io.github.wotevu.bookcradle.json.JSONException) {
                                    null
                                }
                        }
                        .map(::item),
                books.sortedByDescending { it.added }.take(ROW).map(::item),
                alone,
                Files.flow.value.count { disk.exists(it.path.toPath()) },
            )
        }

        private fun series(last: Book, item: (Book) -> BookItem): SeriesState? {
            // A local file may name a series too, but its other books are unknown.
            if (last.series.isEmpty() || Library.find(last.id) == null) return null
            val l =
                Library.books
                    .filter { it.series == last.series }
                    .sortedWith(
                        compareBy<Book> { it.seriesNumber ?: Double.MAX_VALUE }
                            .thenBy { it.sortTitle }
                            .thenBy { it.id }
                    )
                    .map(item)
            // The series may have more books than the library holds.
            val total = maxOf(l.size, last.details.optInt("seriesTotal"))
            return SeriesState(
                last.series,
                last.authors.firstOrNull() ?: "",
                l,
                l.count { it.finished },
                total,
                last.id,
                l.first { it.id == last.id }.number,
            )
        }
    }
}
