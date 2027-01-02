package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.formats.Converted
import io.github.wotevu.bookcradle.formats.Kind
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.time.millis
import io.github.wotevu.bookcradle.time.utc
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

/**
 * Book files in device storage that the app has seen. They belong to the user: nothing here moves,
 * changes or deletes them. Each book has a negative id (see [FileRow.book]).
 */
object Files {
    private val lock = SynchronizedObject()
    private val rows = HashMap<Long, FileRow>()
    private val state = MutableStateFlow<List<FileRow>>(emptyList())
    /** All rows in insertion order, for observers. */
    val flow: StateFlow<List<FileRow>> = state.asStateFlow()
    private val covers
        get() = Folders.files / "file-covers"

    /** The highest id ever given; an id is never used twice, because the statistics keep it. */
    private var last = 0L

    suspend fun open() {
        val kept = Db.ask { it.files().all() }.orEmpty()
        val used = Db.ask { it.files().last() } ?: 0
        synchronized(lock) {
            rows.clear()
            kept.associateByTo(rows) { it.book }
            last = maxOf(used, kept.maxOfOrNull { it.id } ?: 0)
        }
        fill()
    }

    private fun all() = synchronized(lock) { rows.values.sortedBy { it.id } }

    private fun fill() {
        state.value = all()
    }

    /** Also notifies [Library] listeners, so book lists redraw. */
    private fun tell() {
        fill()
        Work.toScreen { Library.tell() }
    }

    /** Row for a (negative) book id. */
    fun row(book: Long): FileRow? = synchronized(lock) { rows[book] }

    /** Row for a file, if known. It may be out of date, see [book]. */
    fun row(file: Path): FileRow? {
        val path = real(file).toString()
        return all().firstOrNull { it.path == path }
    }

    /** One name for each file, whatever link it was reached by. */
    private fun real(file: Path) =
        try {
            disk.canonicalize(file)
        } catch (_: IOException) {
            file
        }

    /**
     * The book in this file. On first sight, or if the file was replaced, reads metadata and cover,
     * which takes a moment: call it from [Work]. A replaced file keeps its id, and so its position,
     * statistics and replacement lists. Throws [BadBook] if it cannot be read.
     */
    fun book(file: Path): Book {
        val f = real(file)
        val about = disk.metadataOrNull(f)
        val size = about?.size ?: 0
        val modified = about?.lastModifiedAtMillis ?: 0
        row(f)?.let { if (it.size == size && it.modified == modified) return it.toBook() }
        val (json, picture) =
            Epub(Converted.epub(f)).use { e ->
                if (e.contents(asServer = false).spine.isEmpty())
                    throw BadBook("This book has no readable chapters")
                details(e, f) to e.cover()
            }
        val b = Book(JSONObject(json.toString()).put("id", 0))
        if (Db.failed) throw IOException("The book could not be added to the list")
        return synchronized(lock) {
            val old = row(f)
            val id = old?.id ?: ++last
            val row =
                FileRow(
                    id,
                    f.toString(),
                    size,
                    modified,
                    b.title,
                    b.authors.firstOrNull() ?: "",
                    json.toString(),
                    old?.added ?: millis(),
                    old?.lastRead ?: 0,
                    old?.percent ?: 0f,
                    keepCover(id, picture),
                )
            rows[row.book] = row
            Db.change { if (old == null) it.files().add(row) else it.files().change(row) }
            tell()
            row.toBook()
        }
    }

    private fun details(e: Epub, f: Path) =
        JSONObject()
            .put("libraryName", "")
            .put("addedOn", utc(millis()))
            .put("metadata", e.details.json())
            .put(
                "primaryFile",
                JSONObject()
                    .put("bookType", (Converted.kind(f) ?: Kind.EPUB).name)
                    .put("fileName", f.name)
                    .put("fileSizeKb", f.length / 1024),
            )

    /** A new cover gets a new file name, so image caches keyed by name do not show the old one. */
    private fun keepCover(id: Long, picture: ByteArray?): String {
        disk
            .listOrNull(covers)
            ?.filter { it.name.substringBefore('-') == "$id" }
            ?.forEach { it.delete() }
        if (picture == null || picture.isEmpty()) return ""
        return try {
            disk.createDirectories(covers)
            val to = covers / "$id-${millis()}"
            disk.write(to) { write(picture) }
            to.toString()
        } catch (_: IOException) {
            ""
        }
    }

    /** Saves new reading progress. */
    fun moved(book: Long, percent: Float) {
        val r =
            synchronized(lock) {
                (rows[book] ?: return).copy(percent = percent, lastRead = millis()).also {
                    rows[book] = it
                }
            }
        Db.change { it.files().change(r) }
        tell()
    }

    /**
     * Removes a book from the list with its position and marks. The file and the statistics stay.
     */
    fun drop(book: Long) {
        val r = synchronized(lock) { rows.remove(book) } ?: return
        keepCover(r.id, null)
        Places.drop(book)
        LocalMarks.dropBook(book)
        Db.change { it.files().drop(r.id) }
        tell()
    }

    /**
     * Removes books whose files are gone, as [drop] does. [sure] is asked last: whether a missing
     * file is really gone for good.
     */
    fun tidy(sure: (Path) -> Boolean): List<Long> {
        // An open book stays readable even without its file.
        val gone =
            all()
                .filter { it.book != Session.open?.book?.id && !disk.exists(it.path.toPath()) }
                .filter { sure(it.path.toPath()) }
                .map { it.book }
        gone.forEach { drop(it) }
        return gone
    }

    /** The [Source] these books report to: the local list instead of a server. */
    val places =
        object : Source {
            override suspend fun contents(id: Long) = throw UnsupportedOperationException()

            override suspend fun file(id: Long, path: String) =
                throw UnsupportedOperationException()

            override suspend fun savePlace(book: Book, cfi: String, href: String, percent: Float) =
                moved(book.id, percent)
        }
}
