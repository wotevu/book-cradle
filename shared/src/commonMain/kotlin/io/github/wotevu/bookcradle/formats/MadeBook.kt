package io.github.wotevu.bookcradle.formats

import io.github.wotevu.bookcradle.core.Epub
import io.github.wotevu.bookcradle.core.EpubDetails
import io.github.wotevu.bookcradle.core.ZipOut
import io.github.wotevu.bookcradle.core.disk
import io.github.wotevu.bookcradle.json.JSONObject
import okio.Path
import okio.buffer
import okio.use

// The rest of the app knows one kind of book, the EPUB. Books of other kinds are read into a
// [MadeBook], which is then written down as an EPUB.

/** One file of the text. [html] is a whole page in XHTML, made when it is its turn. */
internal class Section(val name: String, val linear: Boolean = true, val html: () -> String)

/** A picture, style sheet or font that the text uses. */
internal class Extra(val name: String, val type: String, val read: () -> ByteArray)

/** A line of the table of contents. [href]: a section, with the id of an element after a "#". */
internal class Place(val label: String, val href: String, val level: Int = 0)

internal class MadeBook(
    val about: About,
    val sections: List<Section>,
    val places: List<Place> = emptyList(),
    /** Asked for after all sections were made, since these may say what they need. */
    val extras: () -> List<Extra> = { emptyList() },
    /** The name of the [Extra] that is the cover. */
    val cover: String? = null,
) {
    class About(
        val title: String,
        val authors: List<String> = emptyList(),
        val language: String = "",
        val description: String = "",
        val publisher: String = "",
        val date: String = "",
        val isbn: String = "",
        val subjects: List<String> = emptyList(),
        val series: String = "",
        val number: String = "",
    ) {
        /** In the words of the server, as [io.github.wotevu.bookcradle.core.EpubDetails.json]. */
        fun json(): JSONObject =
            EpubDetails(
                    title,
                    authors,
                    description,
                    language,
                    publisher,
                    date,
                    subjects,
                    listOf(isbn),
                    series,
                    number.toDoubleOrNull(),
                )
                .json()
    }

    fun write(to: Path) =
        disk.sink(to).buffer().use { out ->
            val zip = ZipOut(out)
            fun put(name: String, text: String) = zip.put(name, text.encodeToByteArray())
            put("mimetype", "application/epub+zip")
            put("META-INF/container.xml", CONTAINER)
            for (s in sections) put(s.name, s.html())
            val extras = extras().distinctBy { it.name }
            for (e in extras) zip.put(e.name, e.read())
            put("toc.ncx", contents())
            put("content.opf", list(extras))
            zip.finish()
        }

    private fun list(extras: List<Extra>) = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        append("<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"2.0\">")
        append("<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">")
        fun tag(name: String, text: String) {
            if (text.isNotBlank()) append("<dc:$name>${safe(text.trim())}</dc:$name>")
        }
        fun meta(name: String, text: String) {
            if (text.isNotBlank()) append("<meta name=\"$name\" content=\"${safe(text.trim())}\"/>")
        }
        about.run {
            tag("title", title)
            authors.forEach { tag("creator", it) }
            tag("language", language)
            tag("description", description)
            tag("publisher", publisher)
            tag("date", date)
            if (isbn.isNotBlank()) tag("identifier", "urn:isbn:${isbn.trim()}")
            subjects.forEach { tag("subject", it) }
            meta("calibre:series", series)
            if (series.isNotBlank()) meta("calibre:series_index", number)
        }
        val cover = extras.indexOfFirst { it.name == cover }
        if (cover >= 0) meta("cover", "x$cover")
        append("</metadata><manifest>")
        append("<item id=\"toc\" href=\"toc.ncx\" media-type=\"application/x-dtbncx+xml\"/>")
        fun item(id: String, name: String, type: String) =
            append("<item id=\"$id\" href=\"${safe(name)}\" media-type=\"$type\"/>")
        sections.forEachIndexed { i, s -> item("s$i", s.name, Epub.XHTML) }
        extras.forEachIndexed { i, e -> item("x$i", e.name, e.type) }
        append("</manifest><spine toc=\"toc\">")
        sections.forEachIndexed { i, s ->
            append("<itemref idref=\"s$i\"${if (s.linear) "" else " linear=\"no\""}/>")
        }
        append("</spine></package>")
    }

    private fun contents() = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        append("<ncx xmlns=\"http://www.daisy.org/z3986/2005/ncx/\" version=\"2005-1\"><navMap>")
        var open = 0
        for ((i, p) in places.withIndex()) {
            // A line cannot be more than one step below the one before.
            val level = minOf(p.level, open)
            while (open > level) {
                append("</navPoint>")
                open--
            }
            append("<navPoint id=\"n$i\" playOrder=\"${i + 1}\"><navLabel><text>")
            append(safe(p.label)).append("</text></navLabel>")
            append("<content src=\"${safe(p.href)}\"/>")
            open++
        }
        repeat(open) { append("</navPoint>") }
        append("</navMap></ncx>")
    }

    companion object {
        private const val CONTAINER =
            "<?xml version=\"1.0\"?><container version=\"1.0\" " +
                "xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\"><rootfiles>" +
                "<rootfile full-path=\"content.opf\" " +
                "media-type=\"application/oebps-package+xml\"/></rootfiles></container>"

        /** A text as it may stand in XML. */
        fun safe(s: String): String =
            buildString(s.length + 16) {
                for (c in s) when {
                    c == '&' -> append("&amp;")
                    c == '<' -> append("&lt;")
                    c == '>' -> append("&gt;")
                    c == '"' -> append("&quot;")
                    c < ' ' && c != '\n' && c != '\t' && c != '\r' -> {}
                    else -> append(c)
                }
            }

        fun name(i: Int) = "s${"$i".padStart(4, '0')}.xhtml"

        /** A whole page around the [body]. */
        fun page(body: String, head: String = "") =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
                "<html xmlns=\"http://www.w3.org/1999/xhtml\" " +
                "xmlns:epub=\"http://www.idpf.org/2007/ops\">" +
                "<head>$head</head><body>$body</body></html>"
    }
}

/** What a picture or font is, by its first bytes: the type and the ending of its name. */
internal fun sniff(b: ByteArray): Pair<String, String>? {
    fun at(i: Int, s: String) =
        b.size >= i + s.length && s.indices.all { b[i + it] == s[it].code.toByte() }
    return when {
        b.size > 2 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() -> "image/jpeg" to "jpg"
        at(1, "PNG") -> "image/png" to "png"
        at(0, "GIF8") -> "image/gif" to "gif"
        at(0, "BM") -> "image/bmp" to "bmp"
        at(0, "RIFF") && at(8, "WEBP") -> "image/webp" to "webp"
        at(0, "OTTO") -> "font/otf" to "otf"
        at(0, "wOFF") -> "font/woff" to "woff"
        at(0, "wOF2") -> "font/woff2" to "woff2"
        at(0, "true") || at(0, "\u0000\u0001\u0000\u0000") -> "font/ttf" to "ttf"
        else -> null
    }
}
