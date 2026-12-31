package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.time.millis
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/** Bookmarks, highlights and notes in books that are not on the server. */
object LocalMarks {
    private val lock = SynchronizedObject()
    private val rows = LinkedHashMap<Long, MarkRow>()
    private var last = 0L

    suspend fun open() {
        val kept = Db.ask { it.marks().all() }.orEmpty()
        val used = Db.ask { it.marks().last() } ?: 0
        synchronized(lock) {
            rows.clear()
            kept.associateByTo(rows) { it.id }
            last = maxOf(used, kept.maxOfOrNull { it.id } ?: 0)
        }
    }

    /** Oldest first. */
    fun all(): List<MarkRow> =
        synchronized(lock) { rows.values.sortedWith(compareBy({ it.time }, { it.id })) }

    fun of(book: Long): List<MarkRow> = all().filter { it.book == book }

    /** The new row's id, or null if the database cannot be used. */
    fun add(book: Long, kind: String, cfi: String, json: JSONObject): Long? {
        if (Db.failed) return null
        return synchronized(lock) {
            val row = MarkRow(++last, book, kind, cfi, json.toString(), millis())
            rows[row.id] = row
            Db.change { it.marks().add(row) }
            row.id
        }
    }

    /** Replaces the fields of [json]; the others stay. */
    fun change(id: Long, json: JSONObject) =
        synchronized(lock) {
            rows[id]?.let { r ->
                val all = JSONObject(r.json)
                for (k in json.keys()) all.put(k, json.get(k))
                val row = r.copy(json = all.toString())
                rows[id] = row
                Db.change { it.marks().change(row) }
            }
            Unit
        }

    fun drop(id: Long) =
        synchronized(lock) {
            rows.remove(id)
            Db.change { it.marks().drop(id) }
        }

    fun dropBook(book: Long) =
        synchronized(lock) {
            rows.values.removeAll { it.book == book }
            Db.change { it.marks().dropBook(book) }
        }
}
