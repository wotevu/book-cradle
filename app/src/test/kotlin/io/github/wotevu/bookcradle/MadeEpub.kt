package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Made-up EPUB files. */
object MadeEpub {
    const val CONTAINER =
        """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="%s" media-type="application/oebps-package+xml"/></rootfiles></container>"""

    fun page(title: String, words: String = "Rain on the harbor.") =
        """<?xml version="1.0" encoding="utf-8"?><html xmlns="http://www.w3.org/1999/xhtml"><head><title>$title</title></head><body><h2>$title</h2><p>$words</p></body></html>"""

    /** A zip with these files; a text or bytes each. */
    fun zip(files: Map<String, Any>): ByteArray =
        ByteArrayOutputStream()
            .also { b ->
                ZipOutputStream(b).use { z ->
                    for ((n, c) in files) {
                        z.putNextEntry(ZipEntry(n))
                        z.write(if (c is ByteArray) c else c.toString().toByteArray())
                        z.closeEntry()
                    }
                }
            }
            .toByteArray()

    fun write(f: File, files: Map<String, Any>): File = f.apply {
        parentFile!!.mkdirs()
        writeBytes(zip(files))
    }

    /**
     * EPUB 2 with the package file in a folder, an NCX, a cover named by a meta line, names with
     * percent signs and a page outside the reading order.
     */
    val two: Map<String, Any> =
        linkedMapOf(
            "mimetype" to "application/epub+zip",
            "META-INF/container.xml" to CONTAINER.format("OEBPS/content.opf"),
            "OEBPS/content.opf" to
                """<?xml version='1.0' encoding='utf-8'?>
            <opf:package xmlns:opf="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="id"><opf:metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>The Lantern
              Keeper</dc:title><dc:creator opf:role="ill">Pen Brush</dc:creator><dc:creator opf:role="aut" opf:file-as="Holt, Mira">Mira Holt</dc:creator>
            <dc:description>&lt;p&gt;Lamps &amp;amp; rain.&lt;/p&gt;</dc:description><dc:language>en</dc:language><dc:publisher>Harbor Press</dc:publisher>
            <dc:date opf:event="modification">2026-05-05</dc:date><dc:date opf:event="publication">2024-02-03T00:00:00+00:00</dc:date><dc:subject>Fantasy</dc:subject><dc:subject>Sea</dc:subject>
            <dc:identifier id="id" opf:scheme="ISBN">urn:isbn:978-0-00-000000-2</dc:identifier>
            <opf:meta name="calibre:series" content="Tales of the Harbor"/><opf:meta name="calibre:series_index" content="2.5"/><opf:meta name="cover" content="pic"/></opf:metadata>
            <opf:manifest><opf:item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/><opf:item id="css" href="s.css" media-type="text/css"/>
            <opf:item id="pic" href="img/front.png" media-type="image/png"/><opf:item id="c0" href="text/one%20%C3%A9.xhtml" media-type="application/xhtml+xml"/>
            <opf:item id="n" href="text/notes.xhtml" media-type="application/xhtml+xml"/><opf:item id="c1" href="text/two.html" media-type="application/xhtml+xml"/>
            <opf:item id="c2" href="text/Three.xhtml" media-type="application/xhtml+xml"/><opf:item id="gone" href="text/gone.xhtml" media-type="application/xhtml+xml"/></opf:manifest>
            <opf:spine toc="ncx"><opf:itemref idref="c0"/><opf:itemref idref="n" linear="no"/><opf:itemref idref="gone"/><opf:itemref idref="c2"/><opf:itemref idref="c1"/></opf:spine></opf:package>""",
            "OEBPS/toc.ncx" to
                """<?xml version="1.0"?><ncx xmlns="http://www.daisy.org/z3986/2005/ncx/"><navMap><navPoint id="a"><navLabel><text>First</text></navLabel><content src="text/one%20%C3%A9.xhtml"/></navPoint>
            <navPoint id="b"><navLabel><text>Last</text></navLabel><content src="text/two.html#x"/></navPoint></navMap></ncx>""",
            "OEBPS/s.css" to "p{text-indent:1em}",
            "OEBPS/img/front.png" to byteArrayOf(1, 2, 3),
            "OEBPS/text/one é.xhtml" to page("One"),
            "OEBPS/text/notes.xhtml" to page("Notes"),
            "OEBPS/text/two.html" to
                page("Two", "A longer page than the others, so that sizes can be told apart."),
            "OEBPS/text/three.xhtml" to page("Three"),
        )

    /** EPUB 3 with the package file at the top, a nav page and what EPUB 3 calls a collection. */
    val three: Map<String, Any> =
        linkedMapOf(
            "META-INF/container.xml" to CONTAINER.format("book.opf"),
            "book.opf" to
                """<?xml version="1.0" encoding="UTF-8"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>Brass &nbsp;and Rain</dc:title><dc:creator id="w">Teo Brandt</dc:creator><meta refines="#w" property="role">aut</meta><dc:creator id="t">Ada Word</dc:creator><meta refines="#t" property="role">trl</meta>
            <meta property="belongs-to-collection" id="s">Clockwork & Co</meta><meta refines="#s" property="collection-type">series</meta><meta refines="#s" property="group-position">3</meta><dc:date>0101-01-01</dc:date></metadata>
            <manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="art" href="art.jpg" media-type="image/jpg" properties="cover-image"/>
            <item id="a" href="a.xhtml" media-type="application/xhtml+xml"/><item id="b" href="b.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="a"/><itemref idref="b"/></spine></package>""",
            "nav.xhtml" to
                """<html xmlns:epub="http://www.idpf.org/2007/ops"><body><nav epub:type="toc"><ol><li><a href="a.xhtml">Start</a><ol><li><a href="a.xhtml#m">Middle</a></li></ol></li><li><a href="b.xhtml">End</a></li></ol></nav></body></html>""",
            "art.jpg" to byteArrayOf(9, 9),
            "a.xhtml" to page("A"),
            "b.xhtml" to page("B"),
        )

    /** The made-up novel of [Made] as a file, with [chapters] chapters. */
    fun novel(title: String, chapters: Int = 4, extra: Int = 0): Map<String, Any> =
        LinkedHashMap<String, Any>().apply {
            put("mimetype", "application/epub+zip")
            put("META-INF/container.xml", CONTAINER.format("content.opf"))
            put(
                "content.opf",
                """<package xmlns="http://www.idpf.org/2007/opf" version="2.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>$title</dc:title><dc:creator>Mira Holt</dc:creator><meta name="cover" content="cov"/></metadata><manifest>
            <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/><item id="css" href="s.css" media-type="text/css"/><item id="map" href="img/map.png" media-type="image/png"/><item id="cov" href="img/cover.png" media-type="image/png"/><item id="notes" href="t/notes.xhtml" media-type="application/xhtml+xml"/>
            ${List(chapters) { """<item id="c$it" href="t/c$it.xhtml" media-type="application/xhtml+xml"/>""" }.joinToString("")}</manifest><spine toc="ncx">${List(chapters) { """<itemref idref="c$it"/>""" }.joinToString("")}<itemref idref="notes" linear="no"/></spine></package>""",
            )
            put(
                "toc.ncx",
                "<ncx><navMap>" +
                    List(chapters) {
                            """<navPoint><navLabel><text>Chapter ${it + 1}</text></navLabel><content src="t/c$it.xhtml"/></navPoint>"""
                        }
                        .joinToString("") +
                    "</navMap></ncx>",
            )
            put("s.css", "p{text-indent:1.5em}h2{text-align:center}")
            put("img/map.png", Made.picture(0))
            put("img/cover.png", Made.picture(1))
            put("t/notes.xhtml", page("Notes"))
            repeat(chapters) { put("t/c$it.xhtml", Made.chapter(it)) }
            if (extra > 0)
                put(
                    "more.bin",
                    java.util.Random(1).let { r -> ByteArray(extra).also(r::nextBytes) },
                )
        }

    /**
     * What Grimmory answers for a file at `/epub/{id}/info`, written by hand from its behaviour:
     * names as in the zip, files it does not find left out.
     */
    fun info(
        folder: String,
        files: List<Triple<String, String, Int>>,
        spine: List<Pair<String, Boolean>>,
        nav: String = "",
    ) =
        JSONObject()
            .put(
                "manifest",
                JSONArray(
                    files.map { (n, t, s) ->
                        JSONObject()
                            .put("href", folder + n)
                            .put("mediaType", t)
                            .put("size", s)
                            .apply { if (n == nav) put("properties", JSONArray(listOf("nav"))) }
                    }
                ),
            )
            .put(
                "spine",
                JSONArray(
                    spine.map { (n, l) -> JSONObject().put("href", folder + n).put("linear", l) }
                ),
            )
}
