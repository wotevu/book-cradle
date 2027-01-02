package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.formats.Converted
import io.github.wotevu.bookcradle.json.JSONObject
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Decides when books and dictionaries are downloaded; [Copies] and [Dictionaries] do the
 * downloading and storage.
 *
 * Requested downloads are recorded by [Copies.ask]. One background job downloads them one after
 * another and continues after the app is closed or the device restarts. The cache of opened books
 * is filled while the app is open; failures are ignored.
 */
object Fetcher {
    /**
     * Delay in milliseconds between opening a book and caching it, so the first pages load first.
     */
    const val PAUSE = 4000L
    /**
     * Attempts to download an unreadable file before giving up: a captive portal page can be
     * returned in place of a book once.
     */
    private const val TRIES = 3

    /**
     * Starts the background job of this system, which calls [run] until it returns true. True: now,
     * even if it is waiting to try again.
     */
    private var job: (Boolean) -> Unit = {}
    /** Whether the device is in a network that costs nothing. */
    private var free: () -> Boolean = { true }
    private val lock = SynchronizedObject()
    /** A run is processing the list and will also pick up new entries. */
    private var busy = false
    private val turn = Mutex()

    fun open(wifi: () -> Boolean, start: (Boolean) -> Unit) {
        free = wifi
        job = start
        start(false)
    }

    // ---- Downloads

    /** Requests downloads of these books. */
    suspend fun download(books: List<Book>) {
        for (b in books) if (b.id > 0 && (!Copies.has(b.id) || Copies.keep(b.id) == null))
            Copies.ask(b)
        resume()
    }

    /** Retries missing downloads immediately, for example because the server has just answered. */
    fun resume() = start(true)

    /** Removes all incomplete downloads. Waits for a running download to end. */
    suspend fun cancel() {
        val now = Copies.fetching.value.keys
        for (r in Copies.unfinished().sortedBy { it.book in now }) Copies.drop(r.book)
    }

    /** Pauses the running download; it stays in the list. */
    fun pause() = Copies.unfinished().forEach { Copies.stop(it.book, forget = false) }

    private fun start(now: Boolean) {
        val books = Keep.known && Copies.unfinished().isNotEmpty()
        if ((books || Dictionaries.wanted().isNotEmpty()) && !synchronized(lock) { busy }) job(now)
    }

    /**
     * Downloads what was requested until nothing is left. [round] is the attempt number from 0;
     * [tell] gets the title, its progress (-1 if unknown) and the number left including it; [lost]
     * gets books that are given up. Returns false if some should be retried later.
     */
    suspend fun run(
        round: Int,
        stopped: () -> Boolean,
        tell: (String, Float, Int) -> Unit,
        lost: (Book, Exception) -> Unit,
    ): Boolean = turn.withLock {
        val later = HashSet<Long>()
        val away = HashSet<String>()
        var out = false
        synchronized(lock) { busy = true }
        try {
            while (true) {
                if (stopped()) return false
                val (words, left) =
                    synchronized(lock) {
                        val words = Dictionaries.wanted().filter { it.id !in away }
                        // The list of books is kept until the next sign-in.
                        val books =
                            if (Keep.signedIn && !out)
                                Copies.unfinished().filter { it.book !in later }
                            else emptyList()
                        if (words.isEmpty() && books.isEmpty()) busy = false
                        words to books
                    }
                words.firstOrNull()?.let { o ->
                    val all = words.size + left.size
                    tell(o.name, 0f, all)
                    if (!Dictionaries.load(o) { tell(o.name, it, all) }) away += o.id
                }
                if (words.isNotEmpty()) continue
                val b =
                    Book(
                        JSONObject(
                            (left.firstOrNull() ?: return later.isEmpty() && away.isEmpty()).json
                        )
                    )
                tell(b.title, 0f, left.size)
                try {
                    Copies.finish(Api(Keep.server), b.id) { have, all ->
                        tell(b.title, if (all > 0) have.toFloat() / all else -1f, left.size)
                    }
                } catch (e: Exception) {
                    when {
                        e is CancellationException -> throw e
                        e is Stopped -> {}
                        e is SignedOut -> out = true
                        e is ServerError && e.final || e is BadBook && round >= TRIES - 1 -> {
                            Copies.drop(b.id)
                            lost(b, e)
                        }
                        e is ServerError || e is BadBook -> later += b.id
                        // The server is unreachable, so the other books would fail too.
                        else -> return false
                    }
                }
            }
            @Suppress("UNREACHABLE_CODE") true
        } finally {
            synchronized(lock) { busy = false }
        }
    }

    // ---- The cache

    /** A book was opened: cache a copy shortly after, if wanted. */
    fun opened(book: Book) {
        if (wanted(book))
            Work.later(PAUSE) {
                if (Session.open?.book?.id == book.id && wanted(book))
                    Work.run({
                        Copies.fetch(Api(Keep.server), book, kept = false)
                        Copies.touch(book.id)
                        trim()
                    })
            }
        else if (book.id > 0 && !book.inParts)
            // It was downloaded to be opened, whatever the limits are.
            Work.later(PAUSE) { if (Session.open?.book?.id == book.id) Work.run({ trim() }) }
    }

    /** Whether opening this book should cache it: not stored yet, or replaced on the server. */
    fun wanted(book: Book): Boolean {
        if (book.id < 0 || !Keep.signedIn || S.cacheWifi() && !free()) return false
        val r = Copies.row(book.id) ?: return S.cacheBooks() && book.fileKb <= S.cacheSize() * 1024L
        return Copies.stale(book) && (r.kept || S.cacheBooks())
    }

    /** Trims the cache to the configured limits. */
    fun trim() = Copies.trim(S.cacheCount(), S.cacheSize() * 1024L * 1024)

    /** Clears the cache except the open book. */
    fun clear() {
        Copies.trim(0, 0)
        Converted.clear()
    }
}
