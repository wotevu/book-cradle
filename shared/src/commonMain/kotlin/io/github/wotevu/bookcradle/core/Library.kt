package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.time.millis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The book list as last received from the server. Downloaded books themselves are in [Copies]. */
object Library {
    private val state = MutableStateFlow<List<Book>>(emptyList())
    /**
     * [books] as a flow of list changes. Changes inside a book are only reported to [listeners].
     */
    val flow: StateFlow<List<Book>> = state.asStateFlow()
    var books: List<Book> = emptyList()
        private set(v) {
            field = v
            state.value = v
        }

    /** All server shelves with their book counts, including empty ones. */
    var shelves: List<Pair<String, Int>> = emptyList()
        private set

    var loaded = 0L
        private set

    val listeners = LinkedHashSet<() -> Unit>()

    suspend fun open() {
        loaded = 0
        books =
            Db.ask { it.tables().books() }
                .orEmpty()
                .mapNotNull {
                    try {
                        Book(JSONObject(it.json))
                    } catch (_: Exception) {
                        null
                    }
                }
        shelves = Db.ask { it.tables().shelves() }.orEmpty().map { it.name to it.bookCount }
    }

    fun read(text: String): List<Book> =
        JSONArray(text)
            .objects()
            .filter { it.optString("libraryName") != "" || it.has("id") }
            .map { Book(it) }
            .filter { it.readable }

    internal fun named(l: List<JSONObject>) = l.map { it.text("name") to it.optInt("bookCount") }

    private class Answer(
        val books: List<Book>,
        val rows: List<BookRow>,
        val shelves: List<Pair<String, Int>>?,
    )

    fun refresh(api: Api, fail: (Exception) -> Unit = {}, done: () -> Unit = {}) =
        Work.run(
            {
                val l = read(api.books())
                // The books are still useful without the shelves.
                val s =
                    try {
                        api.shelves()
                    } catch (_: Exception) {
                        null
                    }
                // Build the rows off the main thread, from the server data.
                Answer(l, l.mapIndexed { i, b -> BookRow.of(b, i) }, s?.let(::named))
            },
            fail,
        ) { a ->
            a.shelves?.let { shelves = it }
            // A position not yet sent to the server is newer than the server's.
            for (b in a.books) Places.of(b.id)?.let { p ->
                if (!p.sent && p.time >= b.lastRead) {
                    b.percent = p.percent
                    b.lastRead = p.time
                }
            }
            books = a.books
            loaded = millis()
            val shelfRows = a.shelves?.mapIndexed { i, s -> ShelfRow(i, s.first, s.second) }
            Db.write { t ->
                t.noBooks()
                t.addBooks(a.rows)
                shelfRows?.let {
                    t.noShelves()
                    t.addShelves(it)
                }
            }
            tell()
            done()
        }

    fun find(id: Long) = books.firstOrNull { it.id == id }

    fun replace(b: Book) {
        books = books.map { if (it.id == b.id) b else it }
        val i = books.indexOfFirst { it.id == b.id }
        if (i >= 0) BookRow.of(b, i).let { row -> Db.write { it.changeBook(row) } }
        tell()
    }

    fun tell() = listeners.toList().forEach { it() }

    fun recent(): List<Book> = books.filter { it.lastRead > 0 }.sortedByDescending { it.lastRead }

    fun clear() {
        books = emptyList()
        shelves = emptyList()
        Db.write {
            it.noBooks()
            it.noShelves()
        }
        tell()
    }
}
