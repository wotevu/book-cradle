package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.*
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EpubTest {
    @get:Rule val folder = TemporaryFolder()

    private fun epub(files: Map<String, Any>, name: String = "x.epub") =
        Epub(MadeEpub.write(File(folder.root, name), files))

    private fun size(files: Map<String, Any>, name: String) =
        files[name]!!.let { if (it is ByteArray) it.size else it.toString().toByteArray().size }

    /** The same book from a server that answers like Grimmory. */
    private suspend fun fromServer(info: String, files: Map<String, Any>): Contents {
        val server = MockWebServer()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    if (request.url.encodedPath.endsWith("/info")) MockResponse(body = info)
                    else
                        request.url.pathSegments.drop(5).joinToString("/").let { n ->
                            files[n]?.let {
                                MockResponse.Builder()
                                    .body(
                                        Buffer()
                                            .write(
                                                if (it is ByteArray) it
                                                else it.toString().toByteArray()
                                            )
                                    )
                                    .build()
                            } ?: MockResponse(code = 404)
                        }
            }
        server.start()
        Keep.plain = true
        try {
            Keep.refresh = "b"
            return Api(server.url("/").toString()).contents(7)
        } finally {
            server.close()
            Keep.plain = false
        }
    }

    private fun same(a: Contents, b: Contents) {
        assertEquals(a.spine.map { it.href to it.size }, b.spine.map { it.href to it.size })
        assertEquals(
            a.toc.map { listOf(it.title, it.href, it.level, it.spine) },
            b.toc.map { listOf(it.title, it.href, it.level, it.spine) },
        )
        assertEquals(a.sizes, b.sizes)
        assertEquals(a.styles, b.styles)
        assertEquals(a.images, b.images)
    }

    @Test
    fun epub2IsReadLikeFromTheServer() =
        runBlocking<Unit> {
            val m = MadeEpub.two
            val page = Epub.XHTML
            val info =
                MadeEpub.info(
                    "OEBPS/",
                    listOf(
                            Triple("toc.ncx", "application/x-dtbncx+xml", 0),
                            Triple("s.css", "text/css", 0),
                            Triple("img/front.png", "image/png", 0),
                            Triple("text/one é.xhtml", page, 0),
                            Triple("text/notes.xhtml", page, 0),
                            Triple("text/two.html", page, 0),
                        )
                        .map { (n, t) -> Triple(n, t, size(m, "OEBPS/$n")) },
                    listOf(
                        "text/one é.xhtml" to true,
                        "text/notes.xhtml" to false,
                        "text/two.html" to true,
                    ),
                )
            epub(m).use { e ->
                assertEquals("OEBPS/content.opf", e.packagePath)
                val c = e.contents(asServer = true)
                same(fromServer(info.toString(), m), c)
                // The server does not find "Three.xhtml", which is "three.xhtml" in the zip, and
                // counts
                // on without it.
                assertEquals(
                    listOf("OEBPS/text/one é.xhtml", "OEBPS/text/two.html"),
                    c.spine.map { it.href },
                )
                assertEquals(listOf("First", "Last"), c.toc.map { it.title })
                assertEquals(listOf(0, 1), c.toc.map { it.spine })
                // For a book of the phone it is there.
                val own = e.contents(asServer = false)
                assertEquals(
                    listOf(
                        "OEBPS/text/one é.xhtml",
                        "OEBPS/text/Three.xhtml",
                        "OEBPS/text/two.html",
                    ),
                    own.spine.map { it.href },
                )
                assertEquals(2, own.toc[1].spine)
                assertTrue(String(e.file(own.spine[1].href)).contains("<h2>Three"))
                assertEquals(size(m, "OEBPS/text/three.xhtml").toLong(), own.spine[1].size)
            }
        }

    @Test
    fun epub3IsReadLikeFromTheServer() =
        runBlocking<Unit> {
            val m = MadeEpub.three
            val page = Epub.XHTML
            val info =
                MadeEpub.info(
                    "",
                    listOf(
                            Triple("nav.xhtml", page, 0),
                            Triple("art.jpg", "image/jpeg", 0),
                            Triple("a.xhtml", page, 0),
                            Triple("b.xhtml", page, 0),
                        )
                        .map { (n, t) -> Triple(n, t, size(m, n)) },
                    listOf("a.xhtml" to true, "b.xhtml" to true),
                    nav = "nav.xhtml",
                )
            epub(m).use { e ->
                val c = e.contents(asServer = true)
                same(fromServer(info.toString(), m), c)
                assertEquals(listOf("Start", "Middle", "End"), c.toc.map { it.title })
                assertEquals(listOf(0, 1, 0), c.toc.map { it.level })
            }
        }

    @Test
    fun details() {
        epub(MadeEpub.two).use { e ->
            val d = e.details
            assertEquals("The Lantern Keeper", d.title)
            assertEquals(listOf("Mira Holt"), d.authors)
            assertEquals("<p>Lamps &amp; rain.</p>", d.description)
            assertEquals("en", d.language)
            assertEquals("Harbor Press", d.publisher)
            assertEquals("2024-02-03", d.date)
            assertEquals(listOf("Fantasy", "Sea"), d.subjects)
            assertEquals("Tales of the Harbor", d.series)
            assertEquals(2.5, d.seriesNumber!!, 0.0)
            assertEquals("9780000000002", d.json().getString("isbn13"))
            assertFalse(d.json().has("isbn10"))
            assertArrayEquals(byteArrayOf(1, 2, 3), e.cover())
        }
        // With a "&nbsp;" that XML does not know and a bare "&".
        epub(MadeEpub.three).use { e ->
            val d = e.details
            assertEquals("Brass and Rain", d.title.replace('\u00a0', ' ').replace("  ", " "))
            assertEquals(listOf("Teo Brandt"), d.authors)
            assertEquals("Clockwork & Co", d.series)
            assertEquals(3.0, d.seriesNumber!!, 0.0)
            assertEquals("", d.date)
            assertEquals("art.jpg", e.coverPath)
        }
    }

    private fun opf(manifest: String, spine: String, meta: String = "") =
        """<package xmlns="http://www.idpf.org/2007/opf"><metadata>$meta</metadata><manifest>$manifest</manifest><spine>$spine</spine></package>"""

    private fun small(opf: String, vararg more: Pair<String, Any>) =
        linkedMapOf<String, Any>(
            "META-INF/container.xml" to MadeEpub.CONTAINER.format("b.opf"),
            "b.opf" to opf,
            "a.xhtml" to MadeEpub.page("A"),
        ) + more

    private val one = """<item id="a" href="a.xhtml" media-type="application/xhtml+xml"/>"""

    @Test
    fun covers() {
        assertNull(epub(small(opf(one, """<itemref idref="a"/>"""))).coverPath)
        val picture = """<item id="p" href="i/p.jpg" media-type="image/jpeg"/>"""
        // Only the first page shows it.
        assertEquals(
            "i/p.jpg",
            epub(
                    small(
                        opf(one + picture, """<itemref idref="a"/>"""),
                        "i/p.jpg" to byteArrayOf(1),
                        "a.xhtml" to
                            """<html><body><svg xmlns:xlink="x"><image xlink:href="i/p.jpg"/></svg></body></html>""",
                    )
                )
                .coverPath,
        )
        // Named "cover", and nothing says so.
        assertEquals(
            "i/Cover1.png",
            epub(
                    small(
                        opf(
                            "$one$picture<item id=\"q\" href=\"i/Cover1.png\" media-type=\"image/png\"/>",
                            """<itemref idref="a"/>""",
                        ),
                        "i/p.jpg" to byteArrayOf(1),
                        "i/Cover1.png" to byteArrayOf(2),
                    )
                )
                .coverPath,
        )
        // A meta line that names a file that is not there.
        assertNull(
            epub(
                    small(
                        opf(
                            one + picture,
                            """<itemref idref="a"/>""",
                            """<meta name="cover" content="p"/>""",
                        )
                    )
                )
                .coverPath
        )
    }

    @Test
    fun fileNamesAreForgiven() {
        epub(
                small(
                    opf(one, """<itemref idref="a"/>"""),
                    "T/Ab c.css" to "1",
                    "t/x%20y.css" to "2",
                    "t/a+b.css" to "3",
                )
            )
            .use { e ->
                for ((name, text) in
                    listOf(
                        "T/Ab c.css" to "1",
                        "./T/Ab c.css" to "1",
                        "/T/x/../Ab%20c.css" to "1",
                        "t/ab C.css" to "1",
                        "t/x y.css" to "2",
                        "t/a+b.css" to "3",
                    )) assertEquals(name, text, String(e.file(name)))
                assertThrows(FileNotFoundException::class.java) { e.file("t/none.css") }
            }
    }

    @Test
    fun sloppyBooks() {
        // No name for the prefix, a tag that is never closed, the wrong case, rubbish at the end.
        val e =
            epub(
                small(
                    "\uFEFF<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<OPF:Package><Metadata><dc:Title>So & so</dc:Title><br></Metadata><Manifest>$one</Manifest><Spine><ItemRef idref=\"a\"/></Spine></OPF:Package></x>"
                )
            )
        assertEquals("So & so", e.details.title)
        assertEquals(listOf("a.xhtml"), e.contents(true).spine.map { it.href })
        // No contents list at all, no container, no reading order: the pages by name.
        val c =
            epub(
                    mapOf(
                        "deep/b.opf" to
                            "<package><manifest>$one<item id=\"b\" href=\"B.html\" media-type=\"text/html\"/></manifest></package>",
                        "deep/a.xhtml" to "x",
                        "deep/B.html" to "y",
                    )
                )
                .contents(true)
        assertEquals(listOf("deep/a.xhtml", "deep/B.html"), c.spine.map { it.href })
        assertEquals(listOf("Part 1", "Part 2"), c.toc.map { it.title })
        // A file without a title is called by its name.
        assertEquals(
            "My Story",
            epub(small(opf(one, """<itemref idref="a"/>""")), "My Story.epub").details.title,
        )
    }

    @Test
    fun brokenBooksSayWhy() {
        fun said(files: Map<String, Any>) =
            assertThrows(BadBook::class.java) { epub(files) }.message
        assertEquals(
            "This book is damaged: its list of files cannot be read",
            said(
                small("<package><manifest>$one</manifest><spine><itemref idref=\"a\"/><itemref idr")
            ),
        )
        assertEquals("This book is damaged: its list of files cannot be read", said(small("")))
        assertEquals(
            "This book is damaged: it names no files",
            said(small("<package><spine/></package>")),
        )
        assertEquals(
            "This file is not an EPUB: it has no package file",
            said(mapOf("a.txt" to "x")),
        )
        val f =
            File(folder.root, "no.epub").apply {
                writeText("just some words, long enough to be looked at")
            }
        assertEquals(
            "This is not a book the app can open, or it is damaged",
            assertThrows(BadBook::class.java) { Epub(f) }.message,
        )
        val whole = MadeEpub.zip(MadeEpub.two)
        f.writeBytes(whole.copyOf(whole.size / 2))
        assertThrows(BadBook::class.java) { Epub(f) }
        assertThrows(FileNotFoundException::class.java) { Epub(File(folder.root, "gone.epub")) }
    }

    @Test
    fun manyReadersAndAClose() {
        val files = MadeEpub.novel("Made Up", 12)
        val e = epub(files)
        val pool = Executors.newFixedThreadPool(8)
        try {
            val l =
                List(400) { k ->
                    pool.submit(
                        Callable {
                            if (k % 20 == 7) e.close()
                            String(e.file("t/c${k % 12}.xhtml")) == files["t/c${k % 12}.xhtml"]
                        }
                    )
                }
            assertTrue(l.all { it.get(30, TimeUnit.SECONDS) })
        } finally {
            pool.shutdownNow()
            e.close()
        }
        assertTrue(e.file("s.css").isNotEmpty())
        e.close()
    }
}
