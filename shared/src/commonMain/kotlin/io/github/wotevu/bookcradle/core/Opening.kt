package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.formats.Converted
import io.github.wotevu.bookcradle.json.JSONObject
import okio.FileNotFoundException
import okio.IOException
import okio.Path.Companion.toPath

/**
 * A local book read chapter by chapter, like a server book. Only position and reading time are
 * passed to [reports]: the server for a server book ([Unsent] when signed out), [Files.places] for
 * a local file, or nothing. If that fails, the caller is told; reading is unaffected.
 */
class FileSource(private val epub: Epub, private val reports: Source?) : Source {
    override suspend fun contents(id: Long) = epub.contents(asServer = id > 0)

    /**
     * A missing entry raises the same [ServerError] as the server, so a page with a missing image
     * or stylesheet still renders.
     */
    override suspend fun file(id: Long, path: String): ByteArray =
        try {
            epub.file(path)
        } catch (e: FileNotFoundException) {
            throw if (disk.exists(epub.file)) ServerError(404, e.message ?: "") else e
        }

    override suspend fun savePlace(book: Book, cfi: String, href: String, percent: Float) {
        reports?.savePlace(book, cfi, href, percent)
    }

    override suspend fun session(book: Book, from: Long, to: Long, start: Float, end: Float) {
        reports?.session(book, from, to, start, end)
    }

    override fun close() = epub.close()
}

/** Opens a book from a local file, a stored copy or the server. */
object Opening {
    /**
     * Timeout in milliseconds for fetching data of a stored book; away from home the server does
     * not answer.
     */
    var patience = 3000L

    /** Whether the book can be opened without a server. */
    fun here(id: Long) = if (id < 0) Files.row(id) != null else Copies.has(id)

    /**
     * Reads files or asks the server; call it from [Work]. When signed out [api] is null and only
     * books that are [here] can be opened.
     */
    suspend fun open(id: Long, api: Api?, trial: Boolean = false): Session {
        if (id < 0) return own(id, trial)
        val fresh =
            if (api != null && Copies.has(id))
                try {
                    api.book(id, patience)
                } catch (_: Exception) {
                    null
                }
            else null
        val replaced = fresh != null && Copies.stale(fresh)
        if (!replaced)
            stored(id, fresh, api, trial)?.let {
                return it
            }
        val a = api ?: throw SignedOut()
        return try {
            val b = fresh ?: a.book(id)
            if (b.readable && !b.inParts) {
                Copies.fetch(a, b, kept = false)
                stored(id, b, a, trial)?.let {
                    return it
                }
            }
            val source = ServerSource(a, b.beside)
            Session(b, some(source.contents(id)), source, Marks(id, if (trial) null else a), trial)
        } catch (e: IOException) {
            // The old file is better than nothing.
            (if (replaced) stored(id, fresh, api, trial) else null)
                ?: throw if (unreachable(e)) Away(e) else e
        }
    }

    private fun some(c: Contents) = c.also {
        if (it.spine.isEmpty()) throw ServerError(0, "This book has no readable chapters")
    }

    private suspend fun own(id: Long, trial: Boolean): Session {
        val row = Files.row(id) ?: throw ServerError(0, "This book is no longer in the list")
        val file = row.path.toPath()
        if (!file.isFile) throw ServerError(0, "The file is no longer where it was:\n${row.path}")
        return session(
            row.toBook(),
            Epub(Converted.epub(file)),
            Files.places,
            Marks(id, null, here = !trial),
            trial,
        )
    }

    /**
     * Null if the copy cannot be used. [fresh] is the server record of the book, null if the server
     * did not answer.
     */
    private suspend fun stored(id: Long, fresh: Book?, api: Api?, trial: Boolean): Session? {
        val row = Copies.row(id) ?: return null
        val listed = Library.find(id)
        val book = fresh ?: Book(JSONObject(listed?.json?.toString() ?: row.json))
        // A different file, e.g. the same id on another server.
        if (book.fileId != row.fileId) return null
        // The list dates from the last server contact; anything read on this device since is newer,
        // sent or not.
        if (fresh == null)
            Places.of(id)?.let { p ->
                if (p.time >= book.lastRead) {
                    book.cfi = p.cfi
                    book.href = p.href
                    book.percent = p.percent
                    book.lastRead = p.time
                }
            }
        val epub = Copies.of(id) ?: return null
        return session(
                book,
                epub,
                api?.let { ServerSource(it) } ?: Unsent,
                Marks(id, if (trial) null else api, away = api == null && !trial),
                trial,
            )
            .also { Copies.touch(id, fresh) }
    }

    private suspend fun session(
        book: Book,
        epub: Epub,
        reports: Source?,
        marks: Marks,
        trial: Boolean,
    ): Session {
        val source = FileSource(epub, reports)
        try {
            return Session(book, some(source.contents(book.id)), source, marks, trial)
        } catch (e: Exception) {
            source.close()
            throw e
        }
    }
}
