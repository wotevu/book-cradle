package io.github.wotevu.bookcradle.library

import io.github.wotevu.bookcradle.core.Book
import io.github.wotevu.bookcradle.core.Copies
import io.github.wotevu.bookcradle.core.Library
import io.github.wotevu.bookcradle.core.S

/** Which books a shelf page shows, and in which order. */
object Shelf {
    /** Group kinds of the title menu. A kind without a second list has no names. */
    enum class Kind(val key: String, val label: String) {
        ALL("all", "All Books"),
        FAVORITES("shelf", "My Favorites"),
        SERIES("series", "Series"),
        AUTHORS("author", "Authors"),
        TAGS("tag", "Tags"),
        GENRES("genre", "Genres"),
        FOLDER("folder", "Storage Folder"),
        RATINGS("rating", "My Ratings"),
    }

    val sorts = listOf("Book Title", "Author", "Import Time", "Storage Folder", "Recent list")

    fun names(b: Book, k: Kind): List<String> =
        when (k) {
            Kind.ALL -> emptyList()
            Kind.FAVORITES -> b.shelves
            Kind.SERIES -> listOf(b.series).filter { it.isNotEmpty() }
            Kind.AUTHORS -> b.authors
            Kind.TAGS -> b.tags
            Kind.GENRES -> b.genres
            Kind.FOLDER -> listOf(b.library)
            Kind.RATINGS -> listOf(if (b.rating == 0) "0" else "${(b.rating + 1) / 2}")
        }

    /** The name of a folder: its library, and on a second line its path there. */
    fun folder(library: String, path: String) = if (path.isEmpty()) library else "$library\n$path"

    /** Whether the book is in this group. A folder includes the folders in it. */
    private fun holds(b: Book, k: Kind, name: String): Boolean {
        if (k != Kind.FOLDER) return k == Kind.ALL || name in names(b, k)
        val path = name.substringAfter('\n', "")
        return b.library == name.substringBefore('\n') &&
            (path.isEmpty() || b.folder == path || b.folder.startsWith("$path/"))
    }

    /** Every name of a kind with its book count. */
    fun groups(
        k: Kind,
        books: List<Book> = Library.books,
        shelves: List<Pair<String, Int>> = Library.shelves,
    ): List<Pair<String, Int>> {
        val n = HashMap<String, Int>()
        for (b in books) for (x in names(b, k)) n[x] = (n[x] ?: 0) + 1
        // Include empty server shelves; counts only the books shown here.
        if (k == Kind.FAVORITES) for ((name, _) in shelves) if (name !in n) n[name] = 0
        return n.toList()
            .sortedWith(
                if (k == Kind.RATINGS) compareByDescending { it.first }
                else compareBy { it.first.lowercase() }
            )
    }

    fun label(k: Kind, name: String) =
        when {
            k == Kind.RATINGS -> if (name == "0") "No rating" else "★".repeat(name.toInt())
            k == Kind.FOLDER && '\n' in name -> name.substringAfter('\n').substringAfterLast('/')
            else -> name
        }

    fun kind(group: String) =
        Kind.entries.firstOrNull { it.key == group.substringBefore(':') } ?: Kind.ALL

    fun title(group: String): String =
        kind(group).let { if (it == Kind.ALL) it.label else label(it, group.substringAfter(':')) }

    /** [every]: also those the display options hide for being unread, open or finished. */
    fun books(
        group: String,
        find: String = "",
        books: List<Book> = Library.books,
        every: Boolean = false,
    ): List<Book> {
        val k = kind(group)
        val name = group.substringAfter(':', "")
        val words = find.lowercase().split(' ').filter { it.isNotEmpty() }
        val here = if (S.shelfHere()) Copies.list().map { it.book }.toSet() else null
        val l = books.filter { b ->
            (here == null || b.id in here) &&
                holds(b, k, name) &&
                (every ||
                    if (b.finished) S.shelfFinished()
                    else if (b.reading) S.shelfReading() else S.shelfUnread()) &&
                (words.isEmpty() ||
                    "${b.title} ${b.authors.joinToString(" ")} ${b.series} ${b.fileName}"
                        .lowercase()
                        .let { t -> words.all { it in t } })
        }
        val title = compareBy<Book>({ it.sortTitle }, { it.id })
        val order: Comparator<Book> =
            when {
                k == Kind.SERIES ->
                    compareBy<Book> { it.seriesNumber ?: Double.MAX_VALUE }.then(title)
                else ->
                    when (S.shelfSort()) {
                        0 -> title
                        1 ->
                            compareBy<Book>(
                                    { it.authors.firstOrNull()?.lowercase() ?: "\uFFFF" },
                                    { it.series.lowercase() },
                                    { it.seriesNumber ?: 0.0 },
                                )
                                .then(title)
                        2 -> compareByDescending<Book> { it.added }.then(title)
                        3 -> compareBy<Book> { it.library.lowercase() }.then(title)
                        else ->
                            compareByDescending<Book> { it.lastRead }
                                .thenByDescending { it.added }
                                .then(title)
                    }
            }
        val pins = S.strings(S.pinned)
        return l.sortedWith(if (S.shelfReverse()) order.reversed() else order).let { s ->
            val (a, b) = s.partition { "${it.id}" in pins }
            a + b
        }
    }

    fun pinned(b: Book) = "${b.id}" in S.strings(S.pinned)

    fun pin(b: Book, on: Boolean) =
        S.save(
            S.pinned,
            S.strings(S.pinned)
                .filter { it != "${b.id}" }
                .let { if (on) listOf("${b.id}") + it else it },
        )
}
