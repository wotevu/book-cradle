package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.time.parseUtc

private fun time(s: String): Long = if (s.isEmpty()) 0 else parseUtc(s) ?: 0

/** A book from the server list. [json] keeps the full record, for the details page. */
class Book(val json: JSONObject) {
    val id = json.getLong("id")
    val details: JSONObject = json.optJSONObject("metadata") ?: JSONObject()
    private val main: JSONObject? = json.optJSONObject("primaryFile")
    /** The file that is read: of all formats the one the app reads best. */
    private val file: JSONObject? =
        // Asked for an EPUB, the server takes the main file or else the first one too.
        (listOfNotNull(main) +
                json.optJSONArray("alternativeFormats")?.objects().orEmpty().sortedBy {
                    it.optLong("id")
                })
            .let { all ->
                READ.firstNotNullOfOrNull { t -> all.firstOrNull { it.text("bookType") == t } }
            } ?: main
    val mainFileId = main?.optLong("id") ?: 0L
    /** Whether the main file has another format, so that the EPUB has to be asked for. */
    val beside = file !== main
    val fileId = file?.optLong("id") ?: 0L
    val fileType = file?.text("bookType") ?: ""
    val fileName = file?.text("fileName") ?: ""
    val fileKb = file?.optLong("fileSizeKb") ?: 0L
    /** The folder of the file inside its library: "Author/Series", or empty. */
    val folder = file?.text("fileSubPath")?.trim('/') ?: ""
    val title =
        details.text("title").ifEmpty {
            json.text("title").ifEmpty { fileName.substringBeforeLast('.') }
        }
    val authors = details.texts("authors")
    val series = details.text("seriesName")
    val seriesNumber = details.number("seriesNumber")
    val genres = details.texts("categories")
    val tags = details.texts("tags")
    val moods = details.texts("moods")
    val description = details.text("description")
    val added = time(json.text("addedOn"))
    var lastRead = time(json.text("lastReadTime"))
    val library = json.text("libraryName")
    val shelves: List<String> =
        json.optJSONArray("shelves")?.objects()?.map { it.text("name") } ?: emptyList()
    val rating = json.number("personalRating")?.toInt() ?: 0
    var status = json.text("readStatus").ifEmpty { "UNSET" }
    private val place: JSONObject? = json.optJSONObject("epubProgress")
    var cfi = place?.text("cfi") ?: ""
    var href = place?.text("href") ?: ""
    var percent = (place?.number("percentage") ?: 0.0).toFloat()
    val coverStamp = details.text("coverUpdatedOn")

    /** Files of the device are in the list only if they can be read. */
    val readable
        get() = id < 0 || fileType in READ

    /** Whether the server hands the book out chapter by chapter; others are downloaded first. */
    val inParts
        get() = fileType == EPUB

    val finished
        get() = status == "READ" || percent >= 99.5f

    val reading
        get() = !finished && (percent > 0f || status == "READING" || status == "RE_READING")

    val sortTitle = title.lowercase().removePrefix("the ").removePrefix("a ").removePrefix("an ")

    companion object {
        const val EPUB = "EPUB"
        /** The formats of the server that the app can read, the best one first. */
        val READ = listOf(EPUB, "AZW3", "MOBI", "FB2")
    }
}

/**
 * A chapter file. [number]: its place among all pages of the book. Pages outside the run of the
 * book, such as a cover, are left out here, but CFI positions count them.
 */
class SpineItem(val href: String, val size: Long, val number: Int)

class TocItem(val title: String, val href: String, val level: Int, val spine: Int)

/** The book's own table of contents: the EPUB 2 NCX file or the EPUB 3 nav document. */
object Toc {
    private val tag =
        Regex(
            "<(/?)(?:[a-zA-Z]+:)?(navPoint|text|content|nav|ol|a)\\b([^>]*)>",
            RegexOption.IGNORE_CASE,
        )

    private fun attr(s: String, name: String) =
        Regex("\\b$name\\s*=\\s*[\"']([^\"']*)[\"']").find(s)?.groupValues?.get(1)

    /**
     * [file] is the path of the list in the book; [place] maps each chapter file to its spine
     * index.
     */
    fun parse(xml: String, file: String, place: Map<String, Int>): List<TocItem> {
        val out = ArrayList<TocItem>()
        val ncx = xml.contains("<navMap", true) || xml.contains(":navMap", true)
        var level = 0
        var label = ""
        var inToc = ncx
        var navs = 0
        fun add(name: String, src: String) {
            val href = resolve(file, src)
            place[href.substringBefore('#')]?.let {
                out += TocItem(name.ifEmpty { "…" }, href, (level - 1).coerceAtLeast(0), it)
            }
        }
        for (m in tag.findAll(xml)) {
            val close = m.groupValues[1] == "/"
            val name = m.groupValues[2].lowercase()
            val rest = m.groupValues[3]
            when {
                ncx && name == "navpoint" -> if (close) level-- else level++
                ncx && name == "text" && !close && level > 0 ->
                    label =
                        plainLine(
                            xml.substring(
                                m.range.last + 1,
                                xml.indexOf('<', m.range.last + 1).let {
                                    if (it < 0) xml.length else it
                                },
                            )
                        )
                ncx && name == "content" && !close && level > 0 ->
                    attr(rest, "src")?.let { add(label, it) }
                !ncx && name == "nav" ->
                    if (close) {
                        inToc = false
                    } else {
                        navs++
                        inToc =
                            rest.contains("toc") || navs == 1 && !xml.contains("epub:type=\"toc\"")
                        level = 0
                    }
                !ncx && inToc && name == "ol" -> if (close) level-- else level++
                !ncx && inToc && name == "a" && !close ->
                    attr(rest, "href")?.let { h ->
                        val end =
                            xml.indexOf("</a", m.range.last, true).let {
                                if (it < 0) xml.length else it
                            }
                        add(plainLine(xml.substring(m.range.last + 1, end)), h)
                    }
            }
        }
        return out
    }
}

/**
 * Contents of an EPUB: files, spine and table of contents. [own]: the book's own TOC (at
 * [ownFile]), preferred over the server's, because servers often return page titles that read
 * "Unknown" for every chapter.
 */
class Contents(json: JSONObject, own: String? = null, ownFile: String = "") {
    val spine: List<SpineItem>
    val toc: List<TocItem>
    val styles: List<String>
    val images: List<String>
    val sizes: Map<String, Long>

    init {
        val files = json.optJSONArray("manifest")?.objects() ?: emptyList()
        sizes = files.associate { it.text("href") to it.optLong("size") }
        styles = files.filter { it.text("mediaType") == "text/css" }.map { it.text("href") }
        images =
            files
                .filter {
                    it.text("mediaType").startsWith("image/") &&
                        !it.text("mediaType").contains("svg")
                }
                .map { it.text("href") }
        spine =
            (json.optJSONArray("spine")?.objects() ?: emptyList())
                .withIndex()
                .filter { (_, o) -> o.optBoolean("linear", true) }
                .map { (i, o) ->
                    SpineItem(o.text("href"), maxOf(1L, sizes[o.text("href")] ?: 1L), i)
                }
        val place = spine.withIndex().associate { it.value.href to it.index }
        val out = ArrayList<TocItem>()
        fun walk(o: JSONObject, level: Int) {
            val href = o.text("href")
            place[href.substringBefore('#')]?.let {
                out += TocItem(o.text("label").trim().ifEmpty { "…" }, href, level, it)
            }
            o.optJSONArray("children")?.objects()?.forEach { walk(it, level + 1) }
        }
        val mine =
            own?.let {
                    try {
                        Toc.parse(it, ownFile, place)
                    } catch (_: RuntimeException) {
                        null
                    }
                }
                .orEmpty()
        if (mine.isNotEmpty()) out += mine
        else json.optJSONObject("toc")?.optJSONArray("children")?.objects()?.forEach { walk(it, 0) }
        toc = out.ifEmpty { spine.mapIndexed { i, s -> TocItem("Part ${i + 1}", s.href, 0, i) } }
    }

    private val chapters = spine.withIndex().associate { it.value.number to it.index }

    /** The chapter a CFI position is in, if it is one that is read. */
    fun chapter(cfi: String): Int? = Cfi.spine(cfi)?.let(chapters::get)
}
