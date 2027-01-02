package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.FileNotFoundException
import okio.IOException
import okio.Path

/** The file is no book or is too damaged to read. The message is shown to the user. */
class BadBook(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * A local EPUB file. Entries are read on demand, and several threads may read at once.
 *
 * Opening reads only the file list and package, and throws [BadBook] if the file is not a usable
 * book. A read after [close] reopens the file, so a page still loading while the book is closed
 * does no harm.
 */
class Epub(val file: Path) : AutoCloseable {
    /**
     * A manifest item. [path] is the full path from the zip root; [entry] is the actual zip entry
     * name, or null if missing.
     */
    private class Item(
        val id: String,
        val path: String,
        val entry: String?,
        val type: String,
        val properties: List<String>,
    ) {
        /** The server only finds files whose path matches the zip entry name exactly. */
        val exact = entry != null && entry == path
        val picture
            get() = type.startsWith("image/") && "svg" !in type

        val page
            get() = type == XHTML
    }

    private class Opened(val zip: Zip) {
        var users = 0
        var over = false
    }

    private val lock = SynchronizedObject()
    private var opened: Opened? = null
    private val names = LinkedHashMap<String, Long>()
    /** Lenient name lookup: ignores case, "./" and percent encoding. */
    private val near: Map<String, String> by lazy {
        HashMap<String, String>().apply { for (n in names.keys) getOrPut(nearly(n)) { n } }
    }

    /** Path of the OPF package file; other paths are relative to it. */
    val packagePath: String
    private val root: Tag
    private val items: List<Item>
    val details: EpubDetails

    init {
        try {
            names += use { it.sizes }
            if (names.isEmpty()) throw BadBook("This file is empty")
            packagePath = findPackage()
            root =
                Tag.read(readText(file(packagePath)), "spine")
                    ?: throw BadBook("This book is damaged: its list of files cannot be read")
            items =
                root
                    .all("item")
                    .mapNotNull { t -> t["href"].takeIf { it.isNotEmpty() }?.let { item(t, it) } }
                    .toList()
            if (items.isEmpty()) throw BadBook("This book is damaged: it names no files")
            details = EpubDetails.read(root, file)
        } catch (e: Exception) {
            close()
            throw when (e) {
                is BadBook -> e
                is BadZip,
                is IllegalArgumentException ->
                    BadBook("This is not a book the app can open, or it is damaged", e)
                else -> e
            }
        }
    }

    private fun findPackage(): String {
        val container = find("META-INF/container.xml")?.let { Tag.read(readText(file(it))) }
        val named =
            container?.all("rootfile")?.map { it["full-path"] }?.firstOrNull { it.isNotEmpty() }
        return named?.let(::find)
            ?: names.keys.firstOrNull { it.endsWith(".opf", true) }
            ?: throw BadBook("This file is not an EPUB: it has no package file")
    }

    private fun item(t: Tag, href: String): Item {
        // First the server's way: form-decode the href and prefix the package folder, nothing else.
        val plain = folder() + decodeAddress(href.replace('+', ' '))
        val exact = plain in names && ".." !in plain.split('/')
        val path = if (exact) plain else resolve(packagePath, href)
        return Item(
            t["id"],
            path,
            if (exact) plain else find(path),
            type(t["media-type"], path),
            t["properties"].split(' ', '\n', '\t').filter { it.isNotEmpty() },
        )
    }

    private fun folder() =
        packagePath.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }

    // ---- Files

    /** The file is only closed when nobody reads from it any more. */
    private fun <T> use(read: (Zip) -> T): T {
        val o =
            synchronized(lock) {
                (opened ?: Opened(open()).also { opened = it }).also { it.users++ }
            }
        try {
            return read(o.zip)
        } finally {
            synchronized(lock) { if (--o.users == 0 && o.over) o.zip.close() }
        }
    }

    private fun open(): Zip {
        if (disk.metadataOrNull(file)?.isRegularFile != true)
            throw FileNotFoundException("The file is not there any more: ${file.name}")
        return Zip(disk, file)
    }

    /**
     * The actual entry name; tolerates "./", different case and percent encoding. Null if there is
     * none.
     */
    fun find(path: String): String? = if (path in names) path else near[nearly(path)]

    /** The bytes of one entry. Throws [FileNotFoundException] if the book has no such file. */
    fun file(path: String): ByteArray {
        val name = find(path) ?: throw FileNotFoundException("The book has no file \"$path\"")
        return use { it.read(name) }
            ?: throw FileNotFoundException("The book has no file \"$path\"")
    }

    /** What is being read just now, no more than one chapter, is still read to its end. */
    override fun close() =
        synchronized(lock) {
            opened?.let {
                it.over = true
                if (it.users == 0) it.zip.close()
            }
            opened = null
        }

    // Contents

    /**
     * Spine and table of contents, with the same names and sizes as [Api.contents] returns for this
     * book.
     *
     * [asServer] also leaves out what Grimmory (checked in 3.6.0) leaves out: files whose manifest
     * path differs from the zip entry name, for example in case. A saved position counts chapters,
     * so both ways of reading a server book must count the same ones. For a local-only book, false
     * includes those chapters too.
     */
    fun contents(asServer: Boolean): Contents {
        val seen = HashSet<String>()
        val known = items.filter {
            if (asServer) it.exact && seen.add(it.path) else it.entry != null
        }
        val spine = spine(known)
        val manifest =
            known
                .distinctBy { it.path }
                .map {
                    JSONObject()
                        .put("id", it.id)
                        .put("href", it.path)
                        .put("mediaType", it.type)
                        .put("size", names[it.entry])
                        .put("properties", JSONArray(it.properties))
                }
        val info =
            JSONObject()
                .put("manifest", JSONArray(manifest))
                .put(
                    "spine",
                    JSONArray(
                        spine.map { (i, linear) ->
                            JSONObject().put("href", i.path).put("linear", linear)
                        }
                    ),
                )
        // Use the same parser for both, so both show the same table of contents.
        val place =
            spine.filter { it.second }.withIndex().associate { it.value.first.path to it.index }
        val toc = root.first("spine")?.get("toc")
        val lists =
            known.filter { "nav" in it.properties } +
                known.filter { it.id == toc && !it.page } +
                known.filter { "ncx" in it.type || it.path.endsWith(".ncx", true) }
        for (l in lists.distinctBy { it.path }) {
            val text =
                try {
                    readText(file(l.path))
                } catch (_: IOException) {
                    continue
                }
            if (
                try {
                    Toc.parse(text, l.path, place).isNotEmpty()
                } catch (_: RuntimeException) {
                    false
                }
            )
                return Contents(info, text, l.path)
        }
        return Contents(info)
    }

    /** The spine, each item with whether it is linear (main text). */
    private fun spine(known: List<Item>): List<Pair<Item, Boolean>> {
        val order =
            root.first("spine")
                ?: return known
                    .filter { it.page }
                    .distinctBy { it.path }
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.path })
                    .map { it to true }
        val ids = known.associateBy { it.id }
        val paths = known.associateBy { it.path }
        return order
            .all("itemref")
            .mapNotNull { r ->
                (ids[r["idref"]] ?: paths[folder() + r["idref"]])?.let {
                    it to !r["linear"].equals("no", true)
                }
            }
            .toList()
    }

    /**
     * Path of the cover image, or null. SVG is excluded because it cannot be decoded as a bitmap.
     */
    val coverPath: String? by lazy {
        val known = items.filter { it.entry != null }
        fun picture(i: Item?): String? =
            when {
                i == null -> null
                i.picture -> i.entry
                i.page -> pictureOn(i.path)
                else -> null
            }
        val named =
            root
                .all("meta")
                .firstOrNull { it["name"].equals("cover", true) }
                ?.get("content")
                .orEmpty()
        val guide =
            root
                .all("reference")
                .firstOrNull { it["type"].equals("cover", true) }
                ?.get("href")
                .orEmpty()
                .substringBefore('#')
        known.firstOrNull { "cover-image" in it.properties && it.picture }?.entry
            ?: named
                .takeIf { it.isNotEmpty() }
                ?.let { n ->
                    picture(
                        known.firstOrNull { it.id == n }
                            ?: known.firstOrNull { it.path == resolve(packagePath, n) }
                    )
                }
            ?: guide
                .takeIf { it.isNotEmpty() }
                ?.let { g ->
                    resolve(packagePath, g).let { p ->
                        picture(known.firstOrNull { it.path == p })
                    }
                }
            ?: known
                .firstOrNull {
                    it.picture &&
                        ("cover" in it.id.lowercase() ||
                            "cover" in it.path.substringAfterLast('/').lowercase())
                }
                ?.entry
            ?: spine(known).firstOrNull()?.first?.let { picture(it) }
    }

    fun cover(): ByteArray? = coverPath?.let {
        try {
            file(it)
        } catch (_: IOException) {
            null
        }
    }

    /** The first image on a page. */
    private fun pictureOn(page: String): String? {
        val t =
            try {
                Tag.read(readText(file(page)))
            } catch (_: IOException) {
                null
            } ?: return null
        val at =
            t.all("img", "image")
                .map { it["src"].ifEmpty { it["href"] } }
                .firstOrNull { it.isNotEmpty() } ?: return null
        return find(resolve(page, at))?.takeIf {
            type("", it).let { k -> k.startsWith("image/") && "svg" !in k }
        }
    }

    companion object {
        const val XHTML = "application/xhtml+xml"

        private fun nearly(name: String) = resolve("", name.replace('\\', '/')).lowercase()

        /**
         * The media types the server knows, by file extension. A wrong declared type is guessed
         * from the file name.
         */
        private val ends =
            mapOf(
                "xhtml" to XHTML,
                "html" to XHTML,
                "htm" to XHTML,
                "ncx" to "application/x-dtbncx+xml",
                "css" to "text/css",
                "js" to "text/javascript",
                "jpg" to "image/jpeg",
                "jpeg" to "image/jpeg",
                "png" to "image/png",
                "gif" to "image/gif",
                "svg" to "image/svg+xml",
                "webp" to "image/webp",
                "avif" to "image/avif",
                "ttf" to "font/ttf",
                "otf" to "font/otf",
                "woff" to "font/woff",
                "woff2" to "font/woff2",
                "smil" to "application/smil+xml",
                "mp3" to "audio/mpeg",
                "mp4" to "video/mp4",
                "m4a" to "audio/mp4",
            )
        private val kinds = ends.values.toSet()

        private fun type(said: String, path: String) =
            if (said in kinds) said
            else ends[path.substringAfterLast('.', "").lowercase()] ?: "application/octet-stream"
    }
}

/**
 * Metadata from the book. Everything may be empty except [title], which falls back to the file
 * name.
 */
class EpubDetails(
    val title: String,
    val authors: List<String>,
    val description: String,
    val language: String,
    val publisher: String,
    val date: String,
    val subjects: List<String>,
    val identifiers: List<String>,
    val series: String,
    val seriesNumber: Double?,
) {
    private fun isbn(length: Int) =
        identifiers
            .map { it.substringAfterLast(':').filter { c -> c.isLetterOrDigit() } }
            .firstOrNull {
                it.length == length &&
                    it.dropLast(1).all { c -> c.isDigit() } &&
                    (length != 13 || it.startsWith("97"))
            }

    /**
     * Uses the server's field names, so [Book] and the details page can read it like any other
     * book.
     */
    fun json(): JSONObject =
        JSONObject()
            .put("title", title)
            .put("authors", JSONArray(authors))
            .put("categories", JSONArray(subjects))
            .apply {
                for ((k, v) in
                    listOf(
                        "description" to description,
                        "language" to language,
                        "publisher" to publisher,
                        "publishedDate" to date,
                        "seriesName" to series,
                        "isbn13" to isbn(13),
                        "isbn10" to isbn(10),
                    )) if (!v.isNullOrEmpty()) put(k, v)
                seriesNumber?.let { put("seriesNumber", it) }
            }

    companion object {
        internal fun read(root: Tag, file: Path): EpubDetails {
            val top = root.first("metadata") ?: root
            val metas = top.all("meta").toList()
            fun texts(name: String) =
                top.all(name).map { it.text() }.filter { it.isNotEmpty() }.toList()
            /** The EPUB 3 "refines" value for another element, found by its id. */
            fun about(t: Tag, property: String) =
                t["id"]
                    .takeIf { it.isNotEmpty() }
                    ?.let { id ->
                        metas
                            .firstOrNull { it["refines"] == "#$id" && it["property"] == property }
                            ?.text()
                    }
                    .orEmpty()
            fun old(name: String) =
                metas.firstOrNull { it["name"] == name }?.get("content").orEmpty().trim()

            val people = top.all("creator").filter { it.text().isNotEmpty() }.toList()
            val writers =
                people
                    .filter { p ->
                        p["role"].ifEmpty { about(p, "role") }.let { it.isEmpty() || it == "aut" }
                    }
                    .ifEmpty { people }
            val group =
                metas
                    .filter { it["property"] == "belongs-to-collection" && it.text().isNotEmpty() }
                    .let { l ->
                        l.firstOrNull { about(it, "collection-type") == "series" }
                            ?: l.firstOrNull { about(it, "collection-type").isEmpty() }
                    }
            val series = old("calibre:series").ifEmpty { group?.text().orEmpty() }
            val number =
                if (old("calibre:series").isNotEmpty()) old("calibre:series_index")
                else group?.let { about(it, "group-position") }.orEmpty()
            val days = top.all("date").toList()
            val day =
                (days.firstOrNull { it["event"].equals("publication", true) }
                        ?: days.firstOrNull { it["event"].isEmpty() }
                        ?: days.firstOrNull())
                    ?.text()
                    .orEmpty()
            return EpubDetails(
                texts("title").firstOrNull() ?: file.name.substringBeforeLast('.'),
                writers.map { it.text() }.distinct(),
                texts("description").firstOrNull().orEmpty(),
                texts("language").firstOrNull().orEmpty(),
                texts("publisher").firstOrNull().orEmpty(),
                // Calibre writes year 101 for an unknown date.
                Regex("^[12]\\d{3}(-\\d\\d(-\\d\\d)?)?").find(day)?.value.orEmpty(),
                texts("subject").distinct(),
                texts("identifier"),
                series,
                if (series.isEmpty()) null else number.toDoubleOrNull()?.takeIf { it.isFinite() },
            )
        }
    }
}

/** An XML element. Names are lowercased and stripped of prefixes, because books vary in both. */
internal class Tag(val name: String, private val attributes: Map<String, String>) {
    private val inside = ArrayList<Any>()

    operator fun get(attribute: String) = attributes[attribute].orEmpty()

    /** All descendants with these names, in document order. */
    fun all(vararg names: String): Sequence<Tag> = sequence {
        for (t in inside) if (t is Tag) {
            if (t.name in names) yield(t)
            yieldAll(t.all(*names))
        }
    }

    fun first(name: String) = all(name).firstOrNull()

    fun text(): String =
        StringBuilder().also { write(it) }.toString().replace(Regex("\\s+"), " ").trim()

    private fun write(out: StringBuilder) {
        for (t in inside) if (t is Tag) t.write(out) else out.append(t)
    }

    companion object {
        /**
         * Reads XML the way books come: also with small errors such as a bare "&" or tags that do
         * not match. Null if there is nothing in it, or if it is damaged and [needed] is not
         * complete: a truncated spine would put every saved position in the wrong chapter.
         */
        fun read(xml: String, needed: String? = null): Tag? {
            val r = Reader(xml)
            val top = r.read()
            if (top.inside.none { it is Tag }) return null
            if (r.damaged && needed != null && needed !in r.closed) return null
            return top
        }
    }

    private class Reader(private val xml: String) {
        private val top = Tag("", emptyMap())
        private val open = arrayListOf(top)
        /** The text ended inside of something. */
        var damaged = false
            private set

        /** The names of all elements that were ended properly. */
        val closed = HashSet<String>()

        private fun text(s: String) {
            if (s.isNotEmpty()) open.last().inside += s
        }

        /** The place after [end], or the end of the text. */
        private fun after(end: String, from: Int): Int {
            val k = xml.indexOf(end, from)
            if (k < 0) damaged = true
            return if (k < 0) xml.length else k + end.length
        }

        fun read(): Tag {
            var i = 0
            while (i < xml.length) {
                val lt = xml.indexOf('<', i)
                if (lt < 0) {
                    text(unescape(xml.substring(i)))
                    break
                }
                text(unescape(xml.substring(i, lt)))
                i =
                    when {
                        xml.startsWith("<!--", lt) -> after("-->", lt + 4)
                        xml.startsWith("<![CDATA[", lt) ->
                            after("]]>", lt + 9).also {
                                text(xml.substring(lt + 9, maxOf(lt + 9, it - 3)))
                            }
                        xml.startsWith("<?", lt) -> after("?>", lt + 2)
                        xml.startsWith("<!", lt) -> doctype(lt + 2)
                        xml.startsWith("</", lt) -> {
                            val end = after(">", lt + 2)
                            close(plain(xml.substring(lt + 2, end).trimEnd('>').trim()))
                            end
                        }
                        lt + 1 < xml.length && (xml[lt + 1].isLetter() || xml[lt + 1] == '_') ->
                            tag(lt + 1)
                        else -> {
                            text("<")
                            lt + 1
                        }
                    }
            }
            if (open.size > 1) damaged = true
            return top
        }

        /** It can have a part in square brackets with more tags in it. */
        private fun doctype(from: Int): Int {
            val end = after(">", from)
            val inner = xml.indexOf('[', from)
            return if (inner in from until end) after(">", after("]", inner)) else end
        }

        private fun close(name: String) {
            val k = open.indexOfLast { it.name == name }
            if (k < 1) return
            closed += name
            while (open.size > k) open.removeAt(open.size - 1)
        }

        private fun tag(from: Int): Int {
            var i = from
            fun until(stop: (Char) -> Boolean): String {
                val a = i
                while (i < xml.length && !stop(xml[i])) i++
                return xml.substring(a, i)
            }
            val name = plain(until { it.isWhitespace() || it == '>' || it == '/' })
            val attributes = HashMap<String, String>()
            var alone = false
            while (true) {
                until { !it.isWhitespace() }
                if (i >= xml.length) {
                    damaged = true
                    break
                }
                if (xml[i] == '>') {
                    i++
                    break
                }
                if (xml[i] == '/') {
                    i++
                    alone = i < xml.length && xml[i] == '>'
                    continue
                }
                val key = until { it.isWhitespace() || it == '=' || it == '>' || it == '/' }
                until { !it.isWhitespace() }
                if (i >= xml.length || xml[i] != '=') {
                    if (key.isEmpty()) i++ else attributes[plain(key)] = ""
                    continue
                }
                i++
                until { !it.isWhitespace() }
                val quote = xml.getOrNull(i)?.takeIf { it == '"' || it == '\'' }
                val value =
                    if (quote == null) until { it.isWhitespace() || it == '>' }
                    else {
                        i++
                        until { it == quote }.also { i++ }
                    }
                attributes[plain(key)] = unescape(value).trim()
            }
            val t = Tag(name, attributes)
            open.last().inside += t
            if (alone) closed += name else open += t
            return minOf(i, xml.length)
        }

        private fun plain(name: String) = name.substringAfterLast(':').lowercase()
    }
}
