package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.json.JSONObject
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/** A reading position. */
data class Place(
    val spine: Int,
    val letter: Int,
    val percent: Float,
    val cfi: String,
    val href: String,
    val time: Long,
    val sent: Boolean,
) {
    fun write() =
        JSONObject()
            .put("spine", spine)
            .put("letter", letter)
            .put("percent", percent.toDouble())
            .put("cfi", cfi)
            .put("href", href)
            .put("time", time)
            .put("sent", sent)
            .toString()

    companion object {
        fun read(s: String) =
            JSONObject(s).run {
                Place(
                    getInt("spine"),
                    getInt("letter"),
                    getDouble("percent").toFloat(),
                    getString("cfi"),
                    getString("href"),
                    getLong("time"),
                    getBoolean("sent"),
                )
            }
    }
}

/** Reading positions stored on the device, so reading continues while the server is unreachable. */
object Places {
    private val lock = SynchronizedObject()
    private val places = HashMap<Long, Place>()

    suspend fun open() {
        val rows = Db.ask { it.tables().places() }.orEmpty()
        synchronized(lock) {
            places.clear()
            for (r in rows) places[r.book] = r.place()
        }
    }

    fun of(book: Long): Place? = synchronized(lock) { places[book] }

    fun drop(book: Long) =
        synchronized(lock) {
            places.remove(book)
            Db.write { it.dropPlace(book) }
        }

    fun keep(book: Long, p: Place) =
        synchronized(lock) {
            places[book] = p
            val row = PlaceRow.of(book, p)
            Db.write { it.putPlaces(listOf(row)) }
        }

    fun unsent(): Map<Long, Place> = synchronized(lock) { places.filterValues { !it.sent } }

    /** The newest position wins: the local one or one from another device on the server. */
    fun start(book: Book): Place? {
        val mine = of(book.id)
        // A local file is read nowhere else.
        if (book.id < 0) return mine
        return if (
            mine != null &&
                (mine.cfi == book.cfi && mine.cfi.isNotEmpty() ||
                    !mine.sent && mine.time >= book.lastRead ||
                    book.cfi.isEmpty() && book.percent == 0f)
        )
            mine
        else null
    }
}

/** The server operations a book needs; tests use a fake. */
interface Source {
    suspend fun contents(id: Long): Contents

    suspend fun file(id: Long, path: String): ByteArray

    suspend fun savePlace(book: Book, cfi: String, href: String, percent: Float)

    suspend fun session(book: Book, from: Long, to: Long, start: Float, end: Float) {}

    /** The book was closed. Late calls may still arrive and are served as before. */
    fun close() {}
}

/** [beside]: see [Book.beside]. */
class ServerSource(private val api: Api, private val beside: Boolean = false) : Source {
    override suspend fun contents(id: Long) = api.contents(id, beside)

    override suspend fun file(id: Long, path: String) = api.file(id, path, beside)

    override suspend fun savePlace(book: Book, cfi: String, href: String, percent: Float) =
        api.savePlace(book, cfi, href, percent)

    override suspend fun session(book: Book, from: Long, to: Long, start: Float, end: Float) {
        Reports.add(book, from, to, start, end)
        Reports.send(api)
    }
}

/**
 * [Source] for a server book while signed out: reading time is queued on the device, see
 * [Places.unsent] and [Reports].
 */
object Unsent : Source {
    override suspend fun contents(id: Long) = throw SignedOut()

    override suspend fun file(id: Long, path: String) = throw SignedOut()

    override suspend fun savePlace(book: Book, cfi: String, href: String, percent: Float) =
        throw SignedOut()

    override suspend fun session(book: Book, from: Long, to: Long, start: Float, end: Float) =
        Reports.add(book, from, to, start, end)
}
