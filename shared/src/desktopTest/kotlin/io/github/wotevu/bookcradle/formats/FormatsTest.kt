package io.github.wotevu.bookcradle.formats

import io.github.wotevu.bookcradle.core.BadBook
import io.github.wotevu.bookcradle.core.Epub
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import okio.Path.Companion.toOkioPath

/** Books of other kinds, made by the test, read through the EPUB they are turned into. */
class FormatsTest {
    private val home = createTempDirectory("formats").toFile()
    /** One red dot. */
    private val dot =
        java.util.Base64.getDecoder()
            .decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
            )

    @AfterTest
    fun after() {
        home.deleteRecursively()
    }

    /** What came out: details, pages and table of contents. */
    private class Read(e: Epub) {
        val details = e.details
        private val c = e.contents(asServer = false)
        val pages = c.spine.map { e.file(it.href).decodeToString() }
        val texts = pages.map { it.substringAfter("<body").substringAfter('>').let(::words) }
        val places = c.toc.map { Triple(it.title, it.level, it.href) }
        val titles = c.toc.map { it.title }
        val cover = e.cover()

        fun file(e: Epub, name: String) = e.file(name)

        private fun words(s: String) =
            s.replace(Regex("</(p|h\\d|li|td)>"), " ")
                .replace(Regex("<[^>]*>"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
    }

    private fun read(name: String, b: ByteArray, look: (Epub) -> Unit = {}): Read {
        val f = File(home, name).apply { writeBytes(b) }.toOkioPath()
        val kind = Kind.look(name, b.copyOf(minOf(b.size, 1024)))!!
        val to = File(home, "out.epub").toOkioPath()
        Converted.make(f, kind, to)
        return Epub(to).use { e -> Read(e).also { look(e) } }
    }

    private fun read(name: String, s: String) = read(name, s.toByteArray())

    private val line = "The lamps along the harbor went out one by one, as if someone walked past. "

    // ---- Plain text

    @Test
    fun aTextWithLinesOfOneWidth() {
        fun cut(s: String) = s.chunked(70).joinToString("\n")
        val contents = (1..6).joinToString("\n") { "Chapter $it: Night $it" }
        val chapters =
            (1..6).joinToString("\n\n\n") {
                "CHAPTER $it: Night $it\n\n" + List(5) { cut(line.repeat(5)) }.joinToString("\n\n")
            }
        val r =
            read("The Harbor.txt", "Title: The Harbor\nAuthor: Ada Made\n\n$contents\n\n$chapters")
        assertEquals("The Harbor", r.details.title)
        assertEquals(listOf("Ada Made"), r.details.authors)
        // The list of contents in front is no chapter.
        assertEquals((1..6).map { "CHAPTER $it: Night $it" }, r.titles)
        assertEquals(7, r.pages.size)
        // The lines were put together again.
        assertEquals(5, r.pages[1].split("<p>").size - 1)
        assertTrue(line.trim() in r.texts[1])
    }

    @Test
    fun theFirstChapterRightAfterTheList() {
        val list = (1..5).joinToString("\n") { "Chapter $it" }
        val text = (1..5).joinToString("\n") { "Chapter $it\n${line.repeat(9)}\n${line.repeat(9)}" }
        val r = read("a.txt", "$list\n$text")
        assertEquals((1..5).map { "Chapter $it" }, r.titles)
        assertEquals(6, r.pages.size)
    }

    @Test
    fun partsAboveChapters() {
        val r =
            read(
                "a.txt",
                "Volume 1\n\nPrologue\n${line.repeat(9)}\nChapter 1\nThe Door\n${line.repeat(9)}\n* * *\n${line.repeat(9)}\n" +
                    "Volume 2\n${line.repeat(9)}\nChapter 2\n${line.repeat(9)}",
            )
        assertEquals(
            listOf(
                "Volume 1" to 0,
                "Prologue" to 1,
                "Chapter 1: The Door" to 1,
                "Volume 2" to 0,
                "Chapter 2" to 1,
            ),
            r.places.map { it.first to it.second },
        )
        assertTrue("class=\"break\"" in r.pages[2])
    }

    @Test
    fun aTextWithoutChapters() {
        val r = read("notes of_mine.txt", List(300) { line.repeat(3) }.joinToString("\n"))
        assertEquals("notes of mine", r.details.title)
        assertTrue(r.pages.size in 2..3)
        assertEquals(900, r.texts.sumOf { it.split("The lamps").size - 1 })
        // Markup in a text is text.
        assertTrue("&lt;b&gt; &amp;" in read("b.txt", "<b> & more").pages[0])
    }

    @Test
    fun theEncodingIsFoundOut() {
        val words =
            mapOf(
                "windows-1252" to "“It’s fine – really,” she said. Café, naïve, Übermut.",
                "windows-1251" to "Глава 1. Он вышел из дома и пошёл по улице к старому мосту.",
                "GB18030" to "第一章 他走出了家门，沿着街道向老桥走去。天上下着雨，他没有带伞。",
                "Shift_JIS" to "彼は家を出て、古い橋のほうへ歩いていった。雨が降っていたが、傘は持っていなかった。",
                "EUC-KR" to "그는 집을 나와 오래된 다리 쪽으로 걸어갔다. 비가 내리고 있었지만 우산은 없었다.",
                "Big5" to "他走出了家門，沿著街道向老橋走去。天上下著雨，他沒有帶傘。",
                "UTF-8" to "“It’s fine” 他走出了家门",
                "UTF-16LE" to "\uFEFFIt’s fine 他走出了家门",
            )
        for ((name, s) in words) assertEquals(
            s.removePrefix("\uFEFF"),
            Letters.read(s.toByteArray(charset(name))),
            name,
        )
    }

    // ---- Markdown and web pages

    @Test
    fun markdown() {
        val r =
            read(
                "a.md",
                """
                ---
                title: "The Harbor"
                author: Ada Made
                ---
                # One

                Text with *thin* and **bold**, and [more](#the-second).

                ## Inside

                | a | b |
                |---|---|
                | 1 | 2 |

                # The second

                ```
                code <b>
                ```
                """
                    .trimIndent(),
            )
        assertEquals("The Harbor", r.details.title)
        assertEquals(listOf("Ada Made"), r.details.authors)
        assertEquals(
            listOf("One" to 0, "Inside" to 1, "The second" to 0),
            r.places.map { it.first to it.second },
        )
        assertTrue("<em>thin</em> and <strong>bold</strong>" in r.pages[0])
        assertTrue("href=\"s0001.xhtml#the-second\"" in r.pages[0])
        assertTrue("<td>1</td>" in r.pages[0])
        assertTrue("code &lt;b&gt;" in r.pages[1])
    }

    @Test
    fun aWebPageWithWhatLiesBesideIt() {
        File(home, "img").mkdirs()
        File(home, "img/a dot.png").writeBytes(dot)
        File(home, "look.css").writeText("p { color: red }")
        val page =
            """<html lang="en"><head><title>The Harbor</title><meta name="author" content="Ada Made">
            <link rel="stylesheet" href="look.css"><style>h2 { color: blue }</style></head><body>
            <script>alert(1)</script><div class="all" id="all"><h1>The Harbor</h1><p>First.</p>
            <h2 id="a">One</h2><p>${line.repeat(3)} <a href="#b">on</a><br><img src="img/a%20dot.png"></p>
            <h2 id="b">Two</h2><p>${line.repeat(3)} <a href="#a">back</a> <img src="https://example.org/x.png"></p></div></body></html>"""
        val r =
            read("page.html", page.toByteArray()) { e ->
                assertContentEquals(dot, e.file("files/0001.png"))
                assertEquals("p { color: red }", e.file("files/style0.css").decodeToString())
            }
        assertEquals("The Harbor", r.details.title)
        assertEquals(listOf("Ada Made"), r.details.authors)
        assertEquals("en", r.details.language)
        assertEquals(listOf("The Harbor", "One", "Two"), r.titles)
        assertEquals(3, r.pages.size)
        assertTrue(r.pages.all { "<div class=\"all\"" in it && "alert" !in it })
        assertEquals(1, r.pages.count { "id=\"all\"" in it })
        assertTrue("href=\"s0002.xhtml#b\"" in r.pages[1] && "href=\"s0001.xhtml#a\"" in r.pages[2])
    }

    // ---- FB2

    private val fb2 =
        """<?xml version="1.0" encoding="utf-8"?>
        <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
        <description><title-info><genre>sf_space</genre><author><first-name>Ada</first-name><last-name>Made</last-name></author>
        <book-title>The Harbor</book-title><annotation><p>About it.</p><p>And more.</p></annotation><coverpage><image l:href="#c.png"/></coverpage>
        <lang>en</lang><sequence name="Lamps" number="3"/></title-info></description>
        <body><title><p>The Harbor</p></title><section id="s1"><title><p>One</p></title><p>First <strong>bold</strong> <emphasis>thin</emphasis><a l:href="#n1" type="note">[1]</a>.</p>
        <poem><stanza><v>A line</v></stanza></poem></section>
        <section><title><p>Two</p><p>The Door</p></title><section><title><p>Inside</p><p>of it</p></title><p>See <a l:href="#s1">one</a>.</p></section></section></body>
        <body name="notes"><section id="n1"><title><p>1</p></title><p>The note.</p></section></body>
        <binary id="c.png" content-type="image/png">${java.util.Base64.getEncoder().encodeToString(dot)}</binary></FictionBook>"""

    @Test
    fun fb2() {
        val r = read("a.fb2", fb2)
        assertEquals("The Harbor", r.details.title)
        assertEquals(listOf("Ada Made"), r.details.authors)
        assertEquals("Lamps", r.details.series)
        assertEquals("About it. And more.", r.details.description)
        assertContentEquals(dot, r.cover)
        assertEquals(
            listOf("The Harbor" to 0, "One" to 0, "Two The Door" to 0, "Inside of it" to 1),
            r.places.map { it.first to it.second }.take(4),
        )
        val one = r.pages.indexOfFirst { "First" in it }
        assertTrue(
            "<strong class=\"strong\">bold</strong>" in r.pages[one] || "<strong" in r.pages[one]
        )
        // Links between the files, to a note and back to a section.
        // The notes are a page of their own, outside the run of the book.
        val notes = r.pages.size
        assertTrue("href=\"${MadeBook.name(notes)}#n1\"" in r.pages[one], r.pages[one])
        assertTrue("href=\"${MadeBook.name(one)}#s1\"" in r.pages[one + 1])
        assertContentEquals(dot, Converted.cover(File(home, "a.fb2").toOkioPath()))
    }

    // ---- Kindle

    private val author = listOf(100 to "Ada Made".toByteArray(), 503 to "The Harbor".toByteArray())

    @Test
    fun theOlderKindle() {
        // Links name the byte they lead to: @one@ is the place of [one] here.
        val made =
            "<html><head><guide><reference type=\"toc\" title=\"Contents\" filepos=@toc@ /></guide></head>" +
                "<body><p>Front</p><mbp:pagebreak/>[toc]<p><a filepos=@one@>One</a></p>" +
                "<p><a filepos=@two@>Two</a></p><mbp:pagebreak/>[one]<h1>One</h1>" +
                "<p>$line</p>".repeat(99) +
                "<img recindex=\"00001\"/><mbp:pagebreak/>[two]<h1>Two</h1><p>“Café”</p></body></html>"
        val mark = Regex("\\[\\w+]")
        fun place(name: String) =
            made
                .substringBefore("[$name]")
                .replace(mark, "")
                .replace(Regex("@\\w+@"), "0".repeat(10))
                .toByteArray()
                .size
        val text =
            made
                .replace(Regex("@(\\w+)@")) { "${place(it.groupValues[1])}".padStart(10, '0') }
                .replace(mark, "")
        for (packing in listOf(1, 2, 17480)) {
            val b = MadeKindle.old(text, packing, listOf(dot), author + (201 to ByteArray(4)))
            val r = read("a.mobi", b) { e -> assertContentEquals(dot, e.file("files/0001.png")) }
            assertEquals("The Harbor", r.details.title, "$packing")
            assertEquals(listOf("Ada Made"), r.details.authors)
            assertEquals(4, r.pages.size, "$packing")
            assertEquals(listOf("One", "Two"), r.titles)
            assertEquals(99, r.texts[2].split(line.trim()).size - 1)
            assertTrue(r.texts[3].startsWith("Two “Café”"), r.texts[3])
            if (packing == 17480) assertTrue(r.texts[3].endsWith(MadeKindle.LAST), r.texts[3])
            // The links lead to the headings.
            assertEquals(
                listOf(2, 3).map(MadeBook::name),
                r.places.map { it.third.substringBefore('#') },
            )
            assertTrue(Regex("<a id=\"filepos\\d+\"></a><h1>One").containsMatchIn(r.pages[2]))
            assertContentEquals(dot, r.cover)
            assertContentEquals(dot, Converted.cover(File(home, "a.mobi").toOkioPath()))
        }
    }

    @Test
    fun theNewerKindle() {
        fun page(s: String) =
            "<html><head><link href=\"kindle:flow:0001?mime=text/css\"/></head><body>|</body></html>" to
                s
        val b =
            MadeKindle.new(
                listOf(
                    page(
                        "<h1 id=\"one\">One</h1><p>$line<a href=\"kindle:pos:fid:0001:off:0000000000\">on</a></p>"
                    ),
                    page(
                        "<h1 aid=\"7\">Two</h1><p>“Café”<img src=\"kindle:embed:0001?mime=image/png\"/></p>"
                    ),
                ),
                listOf(Triple("One", 0, "<h1"), Triple("Two", 1, "<h1")),
                "p { background: url(kindle:embed:0001?mime=image/png) }",
                listOf(dot),
                author,
            )
        val r =
            read("a.azw3", b) { e ->
                assertContentEquals(dot, e.file("files/0001.png"))
                assertEquals(
                    "p { background: url(0001.png) }",
                    e.file("files/flow1.css").decodeToString(),
                )
            }
        assertEquals("The Harbor", r.details.title)
        assertEquals(
            listOf("One" to "s0000.xhtml#one", "Two" to "s0001.xhtml#aid-7"),
            r.places.map { it.first to it.third },
        )
        assertTrue("href=\"s0001.xhtml#aid-7\"" in r.pages[0])
        assertTrue("id=\"aid-7\"" in r.pages[1] && "src=\"files/0001.png\"" in r.pages[1])
        assertEquals("Two “Café”", r.texts[1])
    }

    // ---- Packed and damaged files

    private fun zip(vararg files: Pair<String, ByteArray>) =
        ByteArrayOutputStream()
            .also { o ->
                ZipOutputStream(o).use { z ->
                    for ((n, b) in files) {
                        z.putNextEntry(ZipEntry(n))
                        z.write(b)
                    }
                }
            }
            .toByteArray()

    @Test
    fun aPackedBook() {
        val b = fb2.toByteArray()
        assertEquals("The Harbor", read("a.fb2.zip", zip("x/a.fb2" to b)).details.title)
        // A note beside the book does not count, two books do.
        assertEquals(
            "The Harbor",
            read("a.zip", zip("a.fb2" to b, "read me.txt" to b)).details.title,
        )
        val page = "<h1>A</h1><p>${line}<img src='img/a.png'></p>".toByteArray()
        read("p.zip", zip("b/p.html" to page, "b/img/a.png" to dot)) { e ->
            assertContentEquals(dot, e.file("files/0001.png"))
        }
        assertEquals(1, read("m.zip", zip("m.mobi" to MadeKindle.old("<p>A</p>"))).pages.size)
        assertFailsWith<BadBook> { read("a.zip", zip("a.fb2" to b, "b.fb2" to b)) }
        assertFailsWith<BadBook> { read("a.zip", zip("a.png" to dot)) }
        assertTrue(Kind.packed("A. Book.fb2.zip") && Kind.packed("a.fbz"))
        assertTrue(!Kind.packed("photos.zip") && !Kind.packed("a.zip.zip"))
    }

    @Test
    fun aFileSaysWhatItIs() {
        fun look(name: String, b: ByteArray) = Kind.look(name, b.copyOf(minOf(b.size, 1024)))
        val kindle = MadeKindle.old("<p>A</p>")
        assertEquals(Kind.MOBI, look("17.epub", kindle))
        assertEquals(Kind.AZW3, look("a.azw3", kindle))
        assertEquals(Kind.FB2, look("17", fb2.toByteArray()))
        assertEquals(Kind.TXT, look("A. Book.TXT", "x".toByteArray()))
        assertNull(look("a.pdf", "%PDF".toByteArray()))
    }

    @Test
    fun damagedBooksAreAnErrorAndNotACrash() {
        assertFailsWith<BadBook> { read("a.mobi", MadeKindle.old("<p>A</p>", locked = true)) }
            .let { assertTrue("DRM" in it.message!!) }
        val r = kotlin.random.Random(5)
        for (packing in listOf(1, 2, 17480)) {
            val b = MadeKindle.old("<p>$line</p>".repeat(60), packing, listOf(dot), author)
            assertFailsWith<BadBook> { read("a.mobi", b.copyOf(b.size / 3)) }
            repeat(150) {
                val broken = b.copyOf()
                repeat(4) { broken[r.nextInt(minOf(900, b.size))] = r.nextInt().toByte() }
                broken[60] = 'B'.code.toByte()
                try {
                    read("a.mobi", broken)
                } catch (_: BadBook) {}
            }
        }
        assertFailsWith<BadBook> { read("a.fb2", fb2.replace("FictionBook", "Something")) }
    }
}
