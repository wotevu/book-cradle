package io.github.wotevu.bookcradle.core

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.IOException

/**
 * Queue of reading sessions for the server. Each is stored first and deleted once the server has
 * it, so sessions read offline are sent later, oldest first. Local statistics ([Stats]) do not
 * depend on this.
 */
object Reports {
    private val sending = Mutex()

    fun add(book: Book, from: Long, to: Long, start: Float, end: Float) {
        val row = ReportRow(0, book.id, book.fileType, from, to, start, end)
        Db.change { it.reports().add(row) }
    }

    suspend fun waiting(): List<ReportRow> = Db.ask { it.reports().all() }.orEmpty()

    /** Sends all queued sessions. Stops at the first failure and throws it. */
    suspend fun send(api: Api) = sending.withLock {
        for (r in waiting()) {
            try {
                api.session(r.book, r.type, r.started, r.ended, r.startPercent, r.endPercent)
            } catch (e: IOException) {
                // A book the server no longer has must not block the others forever.
                if (e !is ServerError || !e.final) throw e
            }
            Db.change { it.reports().drop(r.id) }
        }
    }
}
