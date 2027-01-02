package io.github.wotevu.bookcradle.library

import io.github.wotevu.bookcradle.core.Book
import io.github.wotevu.bookcradle.core.FileRow
import io.github.wotevu.bookcradle.core.Files
import io.github.wotevu.bookcradle.core.toBook
import io.github.wotevu.bookcradle.formats.Converted
import io.github.wotevu.bookcradle.formats.Kind
import io.github.wotevu.bookcradle.json.JSONObject
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.IOException
import okio.Path

/**
 * A book file, with what it says about itself. [row]: what the app knows, if it was opened before.
 */
class FileBook(val entry: Entry, val book: Book, val row: FileRow?)

/**
 * The books in a folder and the folders below it, for the advanced search. Files that were never
 * opened are looked into once; they do not join the app's list by this.
 */
object FileBooks {
    /** More folders than this are not searched: nobody waits that long. */
    private const val FOLDERS = 2000

    private val lock = SynchronizedObject()
    private val read = HashMap<String, Book>()
    /** Ids of files that have none yet, far away from those the app gives out. */
    private var last = Long.MIN_VALUE
    private var found: List<FileBook> = emptyList()

    /** Reads files, so call it from [io.github.wotevu.bookcradle.core.Work]. */
    fun under(folder: Path): List<FileBook> {
        val known = Files.flow.value.associateBy { it.path }
        val out = ArrayList<FileBook>()
        val folders = ArrayDeque(listOf(folder))
        var n = 0
        while (folders.isNotEmpty() && n++ < FOLDERS) for (e in
            LocalFiles.list(folders.removeFirst()).orEmpty()) {
            if (e.folder) folders += e.file
            else if (e.readable) {
                val row = known[LocalFiles.real(e.file).toString()]
                out += FileBook(e, row?.toBook() ?: book(e), row)
            }
        }
        synchronized(lock) { found = out }
        return out
    }

    /** The files of these books, from the last time [under] looked. */
    fun of(ids: Set<Long>): List<FileBook> =
        synchronized(lock) { found }.filter { it.book.id in ids }

    private fun book(e: Entry): Book {
        val key = "${e.file}|${e.size}|${e.modified}"
        synchronized(lock) { read[key] }
            ?.let {
                return it
            }
        val about =
            try {
                Converted.details(e.file)
            } catch (_: IOException) {
                JSONObject()
            } catch (_: RuntimeException) {
                // Damaged; its name still counts.
                JSONObject()
            }
        return synchronized(lock) {
            read.getOrPut(key) {
                Book(
                    JSONObject()
                        .put("id", last++)
                        .put("metadata", about)
                        .put(
                            "primaryFile",
                            JSONObject()
                                .put("bookType", (Kind.of(e.name) ?: Kind.EPUB).name)
                                .put("fileName", e.name)
                                .put("fileSizeKb", e.size / 1024),
                        )
                )
            }
        }
    }
}
