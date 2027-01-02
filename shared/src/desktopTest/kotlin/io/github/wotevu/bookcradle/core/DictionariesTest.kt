package io.github.wotevu.bookcradle.core

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.github.wotevu.bookcradle.core.Dictionaries.Trouble
import io.github.wotevu.bookcradle.desktop.DesktopFolders
import io.github.wotevu.bookcradle.desktop.openDesktop
import io.github.wotevu.bookcradle.res.*
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath

/** Dictionaries come from a small server in this program. */
class DictionariesTest {
    private val home = Files.createTempDirectory("cradle").toFile()
    private val offers = Dictionaries.offers
    private val address = Dictionaries.home
    private lateinit var data: ByteArray
    private lateinit var server: HttpServer
    /** What the server does with a request. */
    private var answer: (HttpExchange) -> Unit = ::send
    private val ranges = ArrayList<String?>()

    @BeforeTest
    fun before() {
        DesktopFolders.open(File(home, "files"), File(home, "cache"))
        openDesktop()
        val made = home.toOkioPath() / "made.zip"
        MadeDictionary.write(made)
        data = File(home, "made.zip").readBytes()
        val sum =
            MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        Dictionaries.offers =
            listOf("one", "two").map {
                Dictionaries.Offer(
                    it,
                    it.uppercase(),
                    Res.string.dictionary_wordnet,
                    Res.string.dictionary_by,
                    data.size.toLong(),
                    sum,
                )
            }
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { e ->
            ranges += e.requestHeaders.getFirst("Range")
            e.use { answer(it) }
        }
        server.start()
        Dictionaries.home = "http://127.0.0.1:${server.address.port}/"
        // The test runs the downloads itself.
        Fetcher.open({ true }) {}
    }

    @AfterTest
    fun after() {
        server.stop(0)
        Dictionaries.close()
        Dictionaries.offers = offers
        Dictionaries.home = address
        runBlocking { Db.close() }
        home.deleteRecursively()
    }

    private fun send(e: HttpExchange) {
        val from =
            e.requestHeaders.getFirst("Range")?.removeSurrounding("bytes=", "-")?.toInt() ?: 0
        e.sendResponseHeaders(if (from > 0) 206 else 200, (data.size - from).toLong())
        e.responseBody.write(data, from, data.size - from)
    }

    private fun run() = runBlocking { Fetcher.run(0, { false }, { _, _, _ -> }, { _, _ -> }) }

    private val state
        get() = Dictionaries.state.value

    private fun kept() = state.kept.map { it.id }

    private fun files() = File(home, "files/dictionaries").list().orEmpty().sorted()

    @Test
    fun oneIsDownloadedAndUsed() {
        assertEquals(emptyList(), Dictionaries.find("harbor"))
        Dictionaries.get("two")
        assertEquals(Dictionaries.Coming(0f), state.coming["two"])
        assertTrue(run())
        assertEquals(listOf("two"), kept())
        assertTrue(state.coming.isEmpty())
        assertEquals(listOf("TWO"), Dictionaries.find("harbors").map { it.name })
        // The other one stands before it, as in the list.
        Dictionaries.get("one")
        assertTrue(run())
        assertEquals(listOf("one", "two"), kept())
        Dictionaries.open()
        assertEquals("after a restart", listOf("one", "two"), kept())
        Dictionaries.remove("one")
        assertEquals(listOf("TWO"), Dictionaries.find("harbor").map { it.name })
        assertEquals(listOf("two.zip"), files())
    }

    private fun assertEquals(what: String, a: Any, b: Any) = kotlin.test.assertEquals(a, b, what)

    /** However it breaks off, it is no other trouble than that. */
    @Test
    fun aConnectionThatBreaksAtAnyMoment() {
        var n = 0
        answer = { e ->
            e.sendResponseHeaders(200, data.size.toLong())
            e.responseBody.write(data, 0, n++ * data.size / 40)
            e.responseBody.flush()
        }
        Dictionaries.get("one")
        repeat(40) {
            assertFalse(run(), "$it")
            assertEquals(Trouble.OFFLINE, state.coming["one"]!!.trouble)
        }
        answer = ::send
        assertTrue(run())
        assertEquals(listOf("one"), kept())
    }

    @Test
    fun anInterruptedOneGoesOnWhereItEnded() {
        val half = data.size / 2
        answer = { e ->
            e.sendResponseHeaders(200, data.size.toLong())
            e.responseBody.write(data, 0, half)
            e.responseBody.flush()
            // What was not read yet when a connection breaks is lost.
            for (i in 1..1000) if (state.coming["one"]!!.part == 0f) Thread.sleep(5)
        }
        Dictionaries.get("one")
        assertFalse(run(), "again later")
        assertEquals(Trouble.OFFLINE, state.coming["one"]!!.trouble)
        val there = File(home, "files/dictionaries/one.part").length()
        assertTrue(there in 1..half)
        // Also after the app was closed.
        Dictionaries.open()
        assertTrue(state.coming["one"]!!.part > 0)
        answer = ::send
        assertTrue(run())
        assertEquals(listOf(null, "bytes=$there-"), ranges)
        assertEquals(listOf("one"), kept())
    }

    @Test
    fun aServerThatCannotBeginInTheMiddle() {
        Dictionaries.get("one")
        File(home, "files/dictionaries/one.part").writeBytes(ByteArray(40) { 1 })
        answer = { e ->
            e.sendResponseHeaders(200, data.size.toLong())
            e.responseBody.write(data)
        }
        assertTrue(run())
        assertEquals(listOf("one"), kept())
    }

    @Test
    fun whatDoesNotWork() {
        answer = { it.sendResponseHeaders(404, -1) }
        Dictionaries.get("one")
        assertTrue(run(), "nothing to try again by itself")
        assertEquals(Trouble.GONE, state.coming["one"]!!.trouble)
        assertEquals(emptyList(), files())
        answer = { e ->
            e.sendResponseHeaders(200, data.size.toLong())
            e.responseBody.write(ByteArray(data.size))
        }
        Dictionaries.get("one")
        assertNull(state.coming["one"]!!.trouble)
        assertTrue(run())
        assertEquals(Trouble.DAMAGED, state.coming["one"]!!.trouble)
        server.stop(0)
        Dictionaries.get("one")
        assertFalse(run())
        assertEquals(Trouble.OFFLINE, state.coming["one"]!!.trouble)
        assertEquals(emptyList(), kept())
    }

    @Test
    fun givingUp() {
        Dictionaries.get("one")
        Dictionaries.stop("one")
        assertEquals(emptyList(), files())
        assertTrue(run())
        assertTrue(ranges.isEmpty(), "nobody was asked")
        // In the middle of it.
        answer = { e ->
            e.sendResponseHeaders(200, data.size.toLong())
            e.responseBody.write(data, 0, 100)
            e.responseBody.flush()
            Dictionaries.stop("one")
            Thread.sleep(300)
        }
        Dictionaries.get("one")
        assertTrue(run())
        assertTrue(state.coming.isEmpty())
        assertEquals(emptyList(), files())
    }

    @Test
    fun oneOfTheUser() {
        val sea =
            MadeDictionary.bytes(MadeDictionary.starDict(mapOf("harbor" to "where ships rest")))
        assertEquals("Sea words", Dictionaries.add(sea, "sea.zip"))
        Dictionaries.add(sea, "sea.zip")
        Dictionaries.get("two")
        assertTrue(run())
        Dictionaries.open()
        assertEquals(listOf("two", "own-1", "own-2"), kept())
        assertEquals(
            listOf("TWO", "Sea words", "Sea words"),
            Dictionaries.find("harbor").map { it.name },
        )
        assertTrue(runCatching { Dictionaries.add(byteArrayOf(1), "x") }.isFailure)
        Dictionaries.remove("own-1")
        assertEquals(listOf("own-2.zip", "two.zip"), files())
    }

    @Test
    fun theOffersAreComplete() {
        for (o in offers) {
            assertTrue(o.bytes > 1_000_000 && Regex("[0-9a-f]{64}").matches(o.sum), o.id)
            assertTrue(
                File("src/commonMain/composeResources/files/dictionaries/${o.id}.txt").isFile,
                o.id,
            )
        }
    }
}
