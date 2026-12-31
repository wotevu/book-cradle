package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.time.localTime
import io.github.wotevu.bookcradle.time.now
import okio.IOException

/** A highlight, with or without a note. */
class Mark(
    var id: Long,
    val cfi: String,
    val text: String,
    var color: Int,
    var style: String,
    var note: String,
    val chapter: String,
    val time: String,
) {
    val spine = Cfi.spine(cfi) ?: 0

    companion object {
        const val FILLED = "highlight"
        const val UNDER = "underline"
        const val STRIKE = "strikethrough"
        const val WAVE = "squiggly"
        val styles = listOf(FILLED, UNDER, STRIKE, WAVE)
        val colors =
            intArrayOf(
                0xFF8BC34A.toInt(),
                0xFFFFA726.toInt(),
                0xFFF06292.toInt(),
                0xFF9E9E9E.toInt(),
                0xFF42A5F5.toInt(),
            )

        fun hex(c: Int) = "#" + (c and 0xFFFFFF).hex(6)

        fun color(s: String): Int = readColor(s) ?: colors[0]
    }
}

class Bookmark(val id: Long, val cfi: String, val title: String, val time: String) {
    val spine = Cfi.spine(cfi) ?: 0
}

/**
 * Highlights, notes and bookmarks of one book. They are stored on the server, so other devices see
 * them; those of a local-only book ([here]) are stored in the device database. With neither, they
 * are lost when the book is closed.
 */
class Marks(
    private val book: Long,
    private val api: Api?,
    private val here: Boolean = false,
    /** A server book while signed out: marks cannot be added. */
    val away: Boolean = false,
) {
    val marks = ArrayList<Mark>()
    val bookmarks = ArrayList<Bookmark>()
    var changed: () -> Unit = {}
    private var made = -1L

    fun load(fail: (Exception) -> Unit = {}) {
        if (api == null && !here) return
        Work.run(
            {
                if (api == null)
                    LocalMarks.of(book).map(::read).let { l ->
                        l.filterIsInstance<Mark>() to l.filterIsInstance<Bookmark>()
                    }
                else
                    api.marks(book).map { read(it) } to
                        api.bookmarks(book).filter { it.text("cfi").isNotEmpty() }.map { mark(it) }
            },
            fail,
        ) { (m, b) ->
            marks.clear()
            marks += m
            bookmarks.clear()
            bookmarks += b
            changed()
        }
    }

    private fun noServer() =
        IOException("Marks in this book are kept on your server. Sign in to add one.")

    private fun lost() = IOException("Not saved: the app's database cannot be used")

    fun add(
        cfi: String,
        text: String,
        color: Int,
        style: String,
        note: String,
        chapter: String,
        fail: (Exception) -> Unit,
    ): Mark {
        val m = Mark(made--, cfi, text, color, style, note, chapter, now().toString())
        if (away) {
            fail(noServer())
            return m
        }
        marks += m
        changed()
        val o =
            JSONObject()
                .put("text", text.take(5000).ifBlank { "…" })
                .put("color", Mark.hex(color))
                .put("style", style)
                .put("chapterTitle", chapter.take(500))
        if (note.isNotEmpty()) o.put("note", note)
        if (here)
            LocalMarks.add(book, MarkRow.MARK, cfi, o)?.let { m.id = it }
                ?: run {
                    marks -= m
                    changed()
                    fail(lost())
                }
        api?.let { a ->
            o.put("bookId", book).put("cfi", cfi)
            Work.run(
                { a.addMark(o) },
                {
                    marks -= m
                    changed()
                    fail(it)
                },
            ) {
                m.id = it.getLong("id")
            }
        }
        return m
    }

    fun change(m: Mark, fail: (Exception) -> Unit) {
        changed()
        val o =
            JSONObject().put("color", Mark.hex(m.color)).put("style", m.style).put("note", m.note)
        if (here) LocalMarks.change(m.id, o)
        api?.let { a -> Work.run({ a.changeMark(m.id, o) }, fail) }
    }

    fun drop(m: Mark, fail: (Exception) -> Unit) {
        marks -= m
        changed()
        if (here) LocalMarks.drop(m.id)
        api?.let { a ->
            Work.run(
                { a.dropMark(m.id) },
                {
                    marks += m
                    changed()
                    fail(it)
                },
            )
        }
    }

    fun addBookmark(cfi: String, title: String, fail: (Exception) -> Unit) {
        if (away) return fail(noServer())
        val a =
            api
                ?: run {
                    val id =
                        if (here)
                            LocalMarks.add(
                                book,
                                MarkRow.BOOKMARK,
                                cfi,
                                JSONObject().put("title", title.take(255)),
                            ) ?: return fail(lost())
                        else made--
                    bookmarks += Bookmark(id, cfi, title, now().toString())
                    changed()
                    return
                }
        Work.run({ mark(a.addBookmark(book, cfi, title.take(255))) }, fail) {
            bookmarks += it
            changed()
        }
    }

    fun rename(b: Bookmark, title: String, fail: (Exception) -> Unit) {
        val i = bookmarks.indexOf(b)
        if (i < 0) return
        bookmarks[i] = Bookmark(b.id, b.cfi, title, b.time)
        changed()
        val o = JSONObject().put("title", title.take(255))
        if (here) LocalMarks.change(b.id, o)
        api?.let { a -> Work.run({ a.changeBookmark(b.id, o) }, fail) }
    }

    fun drop(b: Bookmark, fail: (Exception) -> Unit) {
        bookmarks -= b
        changed()
        if (here) LocalMarks.drop(b.id)
        api?.let { a ->
            Work.run(
                { a.dropBookmark(b.id) },
                {
                    bookmarks += b
                    changed()
                    fail(it)
                },
            )
        }
    }

    companion object {
        private fun read(o: JSONObject) =
            Mark(
                o.getLong("id"),
                o.text("cfi"),
                o.text("text"),
                Mark.color(o.text("color")),
                o.text("style").ifEmpty { Mark.FILLED },
                o.text("note"),
                o.text("chapterTitle"),
                o.text("createdAt"),
            )

        private fun mark(o: JSONObject) =
            Bookmark(o.getLong("id"), o.text("cfi"), o.text("title"), o.text("createdAt"))

        /** A [Mark] or a [Bookmark] from the server-format JSON in the row. */
        private fun read(r: MarkRow): Any {
            val time = localTime(r.time).toString()
            val o = JSONObject(r.json).put("id", r.id).put("cfi", r.cfi).put("createdAt", time)
            return if (r.kind == MarkRow.BOOKMARK) mark(o) else read(o)
        }

        /** All marks of local books, each with its book id. */
        fun ofPhone(): List<Pair<Long, Any>> =
            LocalMarks.all().filter { it.book < 0 }.map { it.book to read(it) }
    }
}
