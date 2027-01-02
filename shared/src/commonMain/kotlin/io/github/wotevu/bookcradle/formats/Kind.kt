package io.github.wotevu.bookcradle.formats

import io.github.wotevu.bookcradle.core.BadBook
import io.github.wotevu.bookcradle.core.BadZip
import io.github.wotevu.bookcradle.core.Epub
import io.github.wotevu.bookcradle.core.Folders
import io.github.wotevu.bookcradle.core.Zip
import io.github.wotevu.bookcradle.core.delete
import io.github.wotevu.bookcradle.core.disk
import io.github.wotevu.bookcradle.core.isFile
import io.github.wotevu.bookcradle.core.length
import io.github.wotevu.bookcradle.core.resolve
import io.github.wotevu.bookcradle.json.JSONObject
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.ByteString.Companion.encodeUtf8
import okio.IOException
import okio.Path
import okio.use

/** The kinds of books the app can read, by the ending of the file name. */
enum class Kind(
    /** The MIME type. */
    val type: String,
    vararg val ends: String,
) {
    EPUB("application/epub+zip", "epub"),
    /** The newer Kindle format. Grimmory calls these two by the same names. */
    AZW3("application/vnd.amazon.ebook", "azw3", "azw"),
    MOBI("application/x-mobipocket-ebook", "mobi", "prc"),
    FB2("application/x-fictionbook+xml", "fb2"),
    HTML("text/html", "html", "htm", "xhtml"),
    MARKDOWN("text/markdown", "md", "markdown"),
    TXT("text/plain", "txt"),
    /** One book of another kind, packed. */
    ZIP("application/zip", "zip", "fbz");

    companion object {
        fun of(name: String): Kind? {
            val end = name.substringAfterLast('.', "").lowercase()
            return entries.firstOrNull { end in it.ends }
        }

        fun typed(type: String?): Kind? = entries.firstOrNull { it.type == type }

        /** A packed book says what it is before the last ending: "Title.fb2.zip". */
        fun packed(name: String) =
            name.endsWith(".fbz", true) ||
                name.endsWith(".zip", true) && of(name.dropLast(4)).let { it != null && it != ZIP }

        /** By what is in the file; the name decides where that says nothing. */
        internal fun look(name: String, head: ByteArray): Kind? {
            val start = head.ascii(0, 1024)
            return when {
                head.ascii(60, 8) == "BOOKMOBI" -> if (of(name) == AZW3) AZW3 else MOBI
                start.startsWith("PK") ->
                    if (start.startsWith("mimetypeapplication/epub", 30)) EPUB
                    else of(name).takeIf { it == EPUB } ?: ZIP
                "<FictionBook" in start -> FB2
                else -> of(name)
            }
        }
    }
}

/**
 * Books of other kinds, kept as EPUB files in the cache. They are made when a book is opened and
 * can be thrown away at any time.
 */
object Converted {
    /**
     * Goes up when books come out differently than before, so that they are made again. Places and
     * highlights count letters and elements: changes should leave these as they are.
     */
    private const val MADE = 1
    /** How many are kept, and how much they may take. */
    private const val MOST = 30
    private const val MOST_BYTES = 300L * 1024 * 1024

    private val lock = SynchronizedObject()
    private val folder
        get() = Folders.cache / "made"

    /**
     * The file to read this book from: the file itself if it is an EPUB, or anything unknown. Takes
     * a while for a long book. Throws [BadBook] if it cannot be read.
     *
     * [name]: what the file is called, if not by its own name. [id] tells it from others, also
     * after it was moved.
     */
    fun epub(file: Path, name: String = file.name, id: String = "$file"): Path {
        val about = disk.metadataOrNull(file)
        if (about?.isRegularFile != true) return file
        val kind = kind(file, name)
        if (kind == null || kind == Kind.EPUB) return file
        val key = "$id|${about.size}|${about.lastModifiedAtMillis}|$MADE"
        val to = folder / "${key.encodeUtf8().sha256().hex().take(32)}.epub"
        return synchronized(lock) {
            if (!to.isFile) {
                make(file, kind, to)
                tidy(to)
            }
            to
        }
    }

    /** The cover of a book that may never be opened, so nothing is kept. Null if it has none. */
    fun cover(file: Path): ByteArray? =
        when (Kind.of(file.name)) {
            Kind.EPUB -> Epub(file).use { it.cover() }
            Kind.MOBI,
            Kind.AZW3 -> disk.openReadOnly(file).use { Mobi(it).cover() }
            Kind.FB2 -> Fb2(disk.read(file) { readByteArray() }).cover()
            else -> null
        }

    /**
     * What a book says about itself, in the words of the server, without turning it into an EPUB.
     * Kinds that say little have only a title.
     */
    fun details(file: Path): JSONObject {
        val name = file.name.substringBeforeLast('.')
        return when (kind(file)) {
            Kind.EPUB -> Epub(file).use { it.details.json() }
            Kind.MOBI,
            Kind.AZW3 -> disk.openReadOnly(file).use { Mobi(it).about(name).json() }
            Kind.FB2 -> Fb2(disk.read(file) { readByteArray() }).about(name).json()
            else -> MadeBook.About(name).json()
        }
    }

    fun clear() = synchronized(lock) { disk.listOrNull(folder).orEmpty().forEach { it.delete() } }

    /** Turns the book in [file] into an EPUB at [to]. */
    internal fun make(file: Path, kind: Kind, to: Path) {
        val part = to.parent!! / "${to.name}.part"
        disk.createDirectories(to.parent!!)
        try {
            read(file, kind, part)
            disk.atomicMove(part, to)
        } catch (e: BadBook) {
            part.delete()
            throw e
        } catch (e: IOException) {
            part.delete()
            throw e
        } catch (e: RuntimeException) {
            // Damaged files are wrong in more ways than one can think of.
            part.delete()
            throw BadBook("This book is damaged and cannot be read", e)
        }
    }

    private fun read(file: Path, kind: Kind, to: Path) {
        val name = file.name.substringBeforeLast('.')
        when (kind) {
            Kind.EPUB -> disk.copy(file, to)
            Kind.MOBI,
            Kind.AZW3 -> disk.openReadOnly(file).use { Mobi(it).book(name).write(to) }
            Kind.ZIP -> unpack(file, to)
            else ->
                small(name, kind, disk.read(file) { readByteArray() }) { path ->
                        val at = file.parent?.resolve(path, normalize = true)
                        if (at != null && at.isFile) disk.read(at) { readByteArray() } else null
                    }
                    .write(to)
        }
    }

    /** What is in this file, if the app can read it. */
    fun kind(file: Path, name: String = file.name): Kind? =
        disk.openReadOnly(file).use { f ->
            val head = ByteArray(1024)
            Kind.look(name, head.copyOf(maxOf(0, f.read(0, head, 0, head.size))))
        }

    /** [beside] reads a file that lies next to this one, such as a picture. */
    private fun small(
        name: String,
        kind: Kind,
        b: ByteArray,
        beside: (String) -> ByteArray?,
    ): MadeBook =
        when (kind) {
            Kind.FB2 -> Fb2(b).book(name)
            Kind.HTML -> HtmlBook(htmlText(b), beside).book(name)
            Kind.MARKDOWN -> markdown(Letters.read(b), name, beside)
            else -> PlainText(b).book(name)
        }

    private fun unpack(file: Path, to: Path) {
        val zip =
            try {
                Zip(disk, file)
            } catch (e: BadZip) {
                throw BadBook("This ZIP file is damaged", e)
            }
        try {
            val books =
                zip.sizes.keys.filter {
                    !it.startsWith("__MACOSX/") && !it.endsWith("/") && Kind.of(it) != null
                }
            // A page with its pictures is packed this way too; a text beside it is a note.
            val (kind, names) =
                books.groupBy { Kind.of(it)!! }.minByOrNull { it.key }
                    ?: throw BadBook("There is no book in this ZIP file")
            val name =
                names.singleOrNull()
                    ?: throw BadBook(
                        "There are ${names.size} books in this ZIP file. Unpack it first, then open them one by one."
                    )
            if (kind == Kind.ZIP) throw BadBook("There is no book in this ZIP file")
            val b = zip.read(name) ?: throw BadBook("This ZIP file is damaged")
            val title = name.substringAfterLast('/').substringBeforeLast('.')
            when (kind) {
                Kind.EPUB -> disk.write(to) { write(b) }
                Kind.MOBI,
                Kind.AZW3 -> {
                    // These are read piece by piece, from a file of their own.
                    val at = to.parent!! / "${to.name}.whole"
                    try {
                        disk.write(at) { write(b) }
                        disk.openReadOnly(at).use { Mobi(it).book(title).write(to) }
                    } finally {
                        at.delete()
                    }
                }
                else -> small(title, kind, b) { zip.read(resolve(name, it)) }.write(to)
            }
        } finally {
            zip.close()
        }
    }

    private fun tidy(newest: Path) {
        var bytes = newest.length
        disk
            .listOrNull(folder)
            .orEmpty()
            .filter { it != newest }
            .sortedByDescending { disk.metadataOrNull(it)?.lastModifiedAtMillis ?: 0 }
            .forEachIndexed { i, f ->
                bytes += f.length
                if (i + 2 > MOST || bytes > MOST_BYTES) f.delete()
            }
    }
}
