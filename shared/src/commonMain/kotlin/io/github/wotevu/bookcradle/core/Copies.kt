package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.formats.Converted
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.time.millis
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.IOException
import okio.Path
import okio.buffer
import okio.use

/** [Copies.stop] was called. */
class Stopped : IOException("The download was stopped")

/**
 * Server books stored on the device. Downloaded books stay until the user removes them; the rest
 * are a cache that [trim] limits and that the system may clear at any time, so a missing file just
 * means the book is not stored.
 *
 * The index is held in memory. [fetch], [keep], [unkeep], [drop] and [trim] do file I/O and may
 * wait for a running download of the same book: call them through [Work.run].
 */
object Copies {
    private val lock = SynchronizedObject()
    private val rows = HashMap<Long, CopyRow>()
    private val state = MutableStateFlow<List<CopyRow>>(emptyList())
    /** All rows, including incomplete downloads, for observers. */
    val flow: StateFlow<List<CopyRow>> = state.asStateFlow()
    private val running = MutableStateFlow<Map<Long, Float>>(emptyMap())
    /**
     * Books being downloaded, each with its progress (0 to 1; -1 if the server does not send the
     * size).
     */
    val fetching: StateFlow<Map<Long, Float>> = running.asStateFlow()

    private val stay
        get() = Folders.files / "books"

    private val cache
        get() = Folders.cache / "books"

    /** One at a time works on a book's file. */
    private val turns = HashMap<Long, Mutex>()

    private fun turn(book: Long) = synchronized(lock) { turns.getOrPut(book) { Mutex() } }

    private fun known(book: Long) = synchronized(lock) { rows[book] }

    private fun all() = synchronized(lock) { rows.values.toList() }

    private class Run {
        @Volatile var call: Transfer? = null
        @Volatile var stopped = false
        @Volatile var forget = true
    }

    private val runs = HashMap<Long, Run>()

    /** Loads the index and repairs what an abrupt app exit left behind. */
    suspend fun open() {
        val kept = Db.ask { it.copies().all() }
        synchronized(lock) {
            rows.clear()
            for (r in kept.orEmpty()) rows[r.book] = r
        }
        // Without the database rows we cannot tell which files are wanted, so delete nothing.
        if (kept != null) {
            for (r in kept) {
                // The folder a file is in is authoritative: the app may have died between moving it
                // and saving that.
                val there = listOf(r.kept, !r.kept).firstOrNull { (folder(it) / r.name).isFile }
                when {
                    there != null && r.complete -> if (there != r.kept) put(r.copy(kept = there))
                    there != null ->
                        put(
                            r.copy(
                                kept = there,
                                complete = true,
                                bytes = (folder(there) / r.name).length,
                                fetched = millis(),
                            )
                        )
                    r.complete || !r.kept -> forget(r.book)
                }
            }
            val wanted = all().filter { it.complete }.map(::file)
            for (k in listOf(true, false)) disk
                .listOrNull(folder(k))
                ?.filter { it !in wanted }
                ?.forEach { disk.deleteRecursively(it) }
        }
        tell()
    }

    private fun folder(kept: Boolean) = if (kept) stay else cache

    private fun file(r: CopyRow) = folder(r.kept) / r.name

    private fun tell() {
        state.value = all().sortedByDescending { it.used }
    }

    private fun put(r: CopyRow): CopyRow =
        synchronized(lock) {
            rows[r.book] = r
            Db.change { it.copies().put(r) }
            tell()
            r
        }

    private fun forget(book: Long) =
        synchronized(lock) {
            if (rows.remove(book) != null) {
                Db.change { it.copies().drop(book) }
                tell()
            }
        }

    // ---- Stored books

    /** The row of a completely stored book. Also null if the system has deleted its file. */
    fun row(book: Long): CopyRow? {
        val r = known(book)?.takeIf { it.complete } ?: return null
        if (file(r).isFile) return r
        forget(book)
        return null
    }

    fun has(book: Long) = row(book) != null

    /**
     * Opens the stored book; the caller closes it. Null if not stored or unreadable. A damaged file
     * is deleted.
     */
    fun of(book: Long): Epub? {
        val r = row(book) ?: return null
        return try {
            epub(file(r), r.name, r.fileId)
        } catch (e: IOException) {
            if (e is BadBook) {
                file(r).delete()
                forget(book)
            }
            null
        }
    }

    /** The stored file as the server has it, to hand it on. */
    fun original(book: Long): Path? = row(book)?.let(::file)

    /** A file of another kind is turned into an EPUB first. */
    private fun epub(file: Path, name: String, id: Long) =
        Epub(Converted.epub(file, name, "file $id"))

    /** All completely stored books, most recently used first. */
    fun list(): List<CopyRow> = all().mapNotNull { row(it.book) }.sortedByDescending { it.used }

    /** Requested downloads that are incomplete: interrupted, or running now (see [fetching]). */
    fun unfinished(): List<CopyRow> = all().filter { !it.complete && it.kept }

    /** Bytes used by downloaded books (true) or by the cache (false). */
    fun bytes(kept: Boolean): Long = list().filter { it.kept == kept }.sumOf { it.bytes }

    /**
     * Whether the server's file differs from the stored one. [book] must be fresh from the server
     * or its list. The server gives no checksum or modification time, only the file id and size in
     * KB. The file name is ignored because reorganizing the library changes it.
     */
    fun stale(book: Book): Boolean =
        known(book.id)?.let {
            it.complete && (it.fileId != book.fileId || it.fileKb != book.fileKb)
        } ?: false

    /** Records that the book was opened. [book]: fresh server data, if it was requested. */
    fun touch(id: Long, book: Book? = null) =
        synchronized(lock) {
            rows[id]?.let {
                put(it.copy(opened = millis(), json = book?.json?.toString() ?: it.json))
            }
            Unit
        }

    // Downloading

    private fun name(book: Book) =
        "${book.id}." + if (book.readable) book.fileType.lowercase() else "epub"

    /** The row of a book that is not here yet. */
    private fun new(book: Book, kept: Boolean) =
        CopyRow(
            book.id,
            name(book),
            0,
            kept,
            false,
            0,
            0,
            book.fileId,
            book.fileKb,
            book.json.toString(),
        )

    /**
     * Records that the user wants this book downloaded: it is in [unfinished], also after a
     * restart, until [finish] has downloaded it or [drop] has removed it.
     */
    fun ask(book: Book) =
        synchronized(lock) {
            val r = rows[book.id]
            if (r?.complete != true) put(r?.copy(kept = true) ?: new(book, true))
        }

    /**
     * [fetch] for a book in [unfinished]. Null if it is no longer wanted: removed or already
     * complete.
     */
    suspend fun finish(
        api: Api,
        book: Long,
        progress: (Long, Long) -> Unit = { _, _ -> },
    ): CopyRow? =
        turn(book).withLock {
            val r = known(book)?.takeIf { it.kept && !it.complete } ?: return null
            load(api, Book(JSONObject(r.json)), true, progress)
        }

    /**
     * Downloads a book. Does nothing if it is stored and the server's file is unchanged. A second
     * call for the same book waits for the first. [progress] gets bytes so far and total (-1 if
     * unknown).
     *
     * On failure an older stored file stays, and a book requested with [kept] is listed in
     * [unfinished]. After [stop] it throws [Stopped].
     */
    suspend fun fetch(
        api: Api,
        book: Book,
        kept: Boolean,
        progress: (Long, Long) -> Unit = { _, _ -> },
    ): CopyRow = turn(book.id).withLock { load(api, book, kept, progress) }

    /** [fetch] for a caller that has the book's lock. */
    private suspend fun load(
        api: Api,
        book: Book,
        kept: Boolean,
        progress: (Long, Long) -> Unit,
    ): CopyRow {
        val id = book.id
        val old = row(id)?.let { if (kept) shift(id, true) ?: it else it }
        if (old != null && !stale(book)) return old
        val run = Run()
        synchronized(lock) { runs[id] = run }
        running.update { it + (id to 0f) }
        val row = old ?: put(new(book, kept || known(id)?.kept == true))
        val part = folder(row.kept) / "$id.part"
        return try {
            disk.createDirectories(part.parent!!)
            part.delete()
            disk.openReadWrite(part).use { f ->
                f.sink().buffer().use { out ->
                    api.downloadFile(
                        book,
                        book.fileId,
                        out,
                        { c ->
                            run.call = c
                            if (run.stopped) c.cancel()
                        },
                    ) { have, all ->
                        if (run.stopped) throw Stopped()
                        running.update {
                            it + (id to if (all > 0) have.toFloat() / all else -1f)
                        }
                        progress(have, all)
                    }
                }
                // Sync to disk before replacing anything: a power cut must not leave an empty
                // file under the final name.
                f.flush()
            }
            epub(part, name(book), book.fileId).use {
                if (it.contents(asServer = true).spine.isEmpty())
                    throw BadBook("This book has no readable chapters")
            }
            if (run.stopped) throw Stopped()
            val new = row.copy(name = name(book))
            move(part, file(new))
            // The server has the book in another format now.
            if (new.name != row.name) file(row).delete()
            synchronized(lock) {
                val now = (rows[id] ?: row).copy(name = new.name)
                // The user requested the download while it was being cached.
                if (now.kept != row.kept) move(file(new), file(now))
                put(
                    now.copy(
                        bytes = file(now).length,
                        complete = true,
                        fetched = millis(),
                        fileId = book.fileId,
                        fileKb = book.fileKb,
                        json = book.json.toString(),
                    )
                )
            }
        } catch (e: Exception) {
            part.delete()
            synchronized(lock) {
                if (old == null && (run.stopped && run.forget || rows[id]?.kept != true)) forget(id)
            }
            throw if (run.stopped) Stopped() else e
        } finally {
            synchronized(lock) { runs.remove(id) }
            running.update { it - id }
        }
    }

    /**
     * Cancels a running [fetch] of this book. Does not block. With [forget] false it is only
     * paused: a requested book stays in [unfinished].
     */
    fun stop(book: Long, forget: Boolean = true) {
        synchronized(lock) { runs[book] }
            ?.let {
                it.forget = forget
                it.stopped = true
                it.call?.cancel()
            }
    }

    private fun move(from: Path, to: Path) {
        disk.createDirectories(to.parent!!)
        try {
            disk.atomicMove(from, to)
            return
        } catch (_: IOException) {}
        // The two folders can be on different volumes: copy under a temporary name first, so the
        // final name never holds a partial file.
        val part = to.parent!! / "${to.name}.part"
        try {
            disk.copy(from, part)
            disk.atomicMove(part, to)
        } finally {
            part.delete()
        }
        from.delete()
    }

    // Keeping and removing

    /** The caller has the book's lock. */
    private fun shift(book: Long, kept: Boolean): CopyRow? {
        val r = row(book) ?: return null
        if (r.kept == kept) return r
        move(file(r), file(r.copy(kept = kept)))
        return synchronized(lock) { put((rows[book] ?: r).copy(kept = kept)) }
    }

    /** Turns a cached book into a downloaded one. Null if it is not stored. */
    suspend fun keep(book: Long): CopyRow? = turn(book).withLock { shift(book, true) }

    /** The reverse: the book stays readable but may be evicted. */
    suspend fun unkeep(book: Long): CopyRow? = turn(book).withLock { shift(book, false) }

    /**
     * Removes a book from the device, also while downloading. An open book stays readable until
     * closed.
     */
    suspend fun drop(book: Long) {
        stop(book)
        turn(book).withLock {
            known(book)?.let {
                file(it).delete()
                forget(book)
            }
        }
    }

    /**
     * Evicts least recently opened cached books until the cache is within the limits. Never evicts
     * downloaded books or the open one.
     */
    fun trim(maxBooks: Int, maxBytes: Long) {
        val open = Session.open?.book?.id
        var books = 0
        var bytes = 0L
        // The open book is counted first: it takes space whatever the limits are.
        for (r in list().filter { !it.kept }.sortedByDescending { it.book == open }) {
            if (r.book != open && (books + 1 > maxBooks || bytes + r.bytes > maxBytes)) {
                val l = turn(r.book)
                // A locked book is being downloaded again, so it is in use.
                if (l.tryLock())
                    try {
                        if (known(r.book)?.kept == false && Session.open?.book?.id != r.book) {
                            file(r).delete()
                            forget(r.book)
                        }
                    } finally {
                        l.unlock()
                    }
            } else {
                books++
                bytes += r.bytes
            }
        }
    }
}
