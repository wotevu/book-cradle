package io.github.wotevu.bookcradle.core

import java.nio.file.Files
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipFile
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import okio.Path.Companion.toOkioPath

class DictionaryTest {
    private val home = Files.createTempDirectory("words").toFile()
    private val file = home.toOkioPath() / "made.zip"
    private var open: Dictionary? = null

    @BeforeTest
    fun before() {
        Folders.cache = home.toOkioPath() / "cache"
        MadeDictionary.write(file)
        open = Dictionary(file)
    }

    @AfterTest
    fun after() {
        open?.close()
        home.deleteRecursively()
    }

    /** What is found, as "leave v": the word and the parts of speech of its meanings. */
    private fun find(s: String) =
        open!!.find(s).map { e ->
            e.word +
                " " +
                e.meanings.map { it.part }.distinct().joinToString("") { it.name.take(1) }
        }

    @Test
    fun aWordAsItStandsInTheText() {
        assertEquals(listOf("harbor NV"), find("harbor"))
        for (s in listOf(" “Harbor,” ", "harbor’s", "HARBOR", "har\u00ADbor")) assertEquals(
            find("harbor"),
            find(s),
            s,
        )
        assertEquals(listOf("café N"), find("Cafe"))
        val e = open!!.find("harbor").first()
        assertEquals("ˈhɑɹbɚ", e.said)
        assertEquals("The ship is in the harbor.", e.meanings[0].example)
        assertEquals(listOf("haven", "port"), e.meanings[0].same)
        assertEquals(emptyList(), e.meanings[1].same)
    }

    @Test
    fun formsLeadToTheWordTheyComeFrom() {
        assertEquals(listOf("go V"), find("went"))
        assertEquals(listOf("berry NV"), find("berries"))
        assertEquals(listOf("stop V"), find("stopped"))
        assertEquals(listOf("dark A"), find("darkest"))
        assertEquals(listOf("carry V"), find("carried"))
        assertEquals(listOf("be V"), find("was"))
        assertEquals(listOf("ad N"), find("ads"))
        assertEquals(
            "its own meanings come first",
            listOf("left A", "leave V").toString(),
            find("left").toString(),
        )
    }

    private fun assertEquals(what: String, a: String, b: String) =
        kotlin.test.assertEquals(a, b, what)

    @Test
    fun theOneWrittenLikeThisComesFirst() {
        assertEquals(listOf("Turkey N", "turkey N"), find("Turkey"))
        assertEquals(listOf("turkey N", "Turkey N"), find("turkey"))
        assertEquals(listOf("wow I", "WoW O"), find("Wow"))
    }

    @Test
    fun shortAndSeveralWords() {
        assertEquals(listOf("in P"), find("In"))
        assertEquals(listOf("give up V"), find("give up"))
        for (s in listOf("", "…", "Xyzzyqq", "a word that is no word at all", "漢字")) assertEquals(
            emptyList(),
            find(s),
            s,
        )
    }

    /** Other programs can open what the app packs. */
    @Test
    fun theZipIsAnOrdinaryOne() =
        ZipFile(file.toFile()).use { z ->
            val l = MadeDictionary.lines()
            assertEquals(l.keys, z.entries().toList().map { it.name }.toSet())
            for ((n, t) in l) assertEquals(
                t,
                z.getInputStream(z.getEntry(n)).readBytes().decodeToString(),
            )
        }

    // ---- Files of the user

    private fun added(data: ByteArray): Dictionary {
        open?.close()
        val to = home.toOkioPath() / "own.zip"
        assertEquals("Sea words", StarDict.convert(data, "file", to))
        return Dictionary(to).also { open = it }
    }

    private fun texts(d: Dictionary, s: String) =
        d.find(s).flatMap { e -> e.meanings.map { it.text } }

    private val words = mapOf("Anchor" to "holds a ship\nin its place", "wave" to "moving water")

    @Test
    fun aStarDictInAZip() {
        val d = added(MadeDictionary.bytes(MadeDictionary.starDict(words)))
        assertEquals(listOf("holds a ship", "in its place"), texts(d, "anchor"))
        assertEquals(listOf("moving water"), texts(d, "waves"))
        assertEquals(Dictionary.Part.OTHER, d.find("wave")[0].meanings[0].part)
    }

    /** As most are offered: .tar.gz, with the text packed as .dict.dz. */
    @Test
    fun aStarDictInATar() {
        val files = MadeDictionary.starDict(words).toMutableMap()
        files["sea/sea.dict.dz"] = dz(files.remove("sea/sea.dict")!!)
        files["sea/sea.syn"] = "grapnel".encodeToByteArray() + byteArrayOf(0, 0, 0, 0, 0)
        val d = added(gz(tar(files)))
        assertEquals(listOf("holds a ship", "in its place"), texts(d, "anchor"))
        assertEquals(listOf("Anchor"), d.find("grapnel").map { it.word })
    }

    @Test
    fun aStarDictWithMarkup() {
        val html =
            "<b>anchor</b><br/>a <i>heavy</i> thing &amp; a chain<ul><li>one</li><li>two</li></ul>"
        assertEquals(
            listOf("anchor", "a heavy thing & a chain", "one", "two"),
            texts(
                added(MadeDictionary.bytes(MadeDictionary.starDict(mapOf("anchor" to html), "h"))),
                "anchor",
            ),
        )
        // Each entry says what its pieces are.
        val pieces = "tˈæŋkɚ\u0000mholds a ship\u0000"
        assertEquals(
            listOf("/ˈæŋkɚ/", "holds a ship"),
            texts(
                added(
                    MadeDictionary.bytes(MadeDictionary.starDict(mapOf("anchor" to pieces), null))
                ),
                "anchor",
            ),
        )
    }

    @Test
    fun whatIsNoDictionaryIsRefused() {
        val whole = MadeDictionary.starDict(words)
        for (data in
            listOf(
                byteArrayOf(),
                "Just a text".encodeToByteArray(),
                ByteArray(2000) { 7 },
                MadeDictionary.bytes(mapOf("a.txt" to byteArrayOf(1))),
                MadeDictionary.bytes(whole - "sea/sea.dict"),
                MadeDictionary.bytes(whole + ("sea/sea.idx" to byteArrayOf(65, 66))),
                gz("no tar".encodeToByteArray()),
                gz(tar(whole)).copyOf(60),
            )) assertFailsWith<BadDictionary> {
            StarDict.convert(data, "x", home.toOkioPath() / "bad.zip")
        }
    }

    private fun gz(b: ByteArray) =
        java.io
            .ByteArrayOutputStream()
            .also { o -> GZIPOutputStream(o).use { it.write(b) } }
            .toByteArray()

    /** Gzip with a list of places in its head, which only programs that jump in the text need. */
    private fun dz(b: ByteArray): ByteArray {
        val g = gz(b)
        g[3] = 4
        return g.copyOf(10) +
            byteArrayOf(6, 0, 'R'.code.toByte(), 'A'.code.toByte(), 2, 0, 1, 0) +
            g.drop(10)
    }

    private fun tar(files: Map<String, ByteArray>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        for ((n, b) in files) {
            val head = ByteArray(512)
            n.encodeToByteArray().copyInto(head)
            "%011o".format(b.size).encodeToByteArray().copyInto(head, 124)
            head[156] = '0'.code.toByte()
            out.write(head)
            out.write(b)
            out.write(ByteArray((512 - b.size % 512) % 512))
        }
        out.write(ByteArray(1024))
        return out.toByteArray()
    }

    @Test
    fun aLargeOneIsFoundAtOnce() {
        // As large as the largest file of the real ones.
        val many = StringBuilder("=concord\nn\tpeace\n")
        for (i in 0 until 9000) many.append(
            "=con$i\nn\tsomething that is number $i and has a text of a usual length\n"
        )
        open?.close()
        MadeDictionary.write(file, mapOf("con.txt" to many.toString()))
        open = Dictionary(file)
        val t = kotlin.time.measureTime { assertEquals(listOf("concord N"), find("concord")) }
        assertTrue(t.inWholeMilliseconds < 400, "$t")
    }
}
