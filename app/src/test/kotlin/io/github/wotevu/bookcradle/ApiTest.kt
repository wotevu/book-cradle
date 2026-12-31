package io.github.wotevu.bookcradle

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import java.net.InetSocketAddress
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ApiTest {
    private lateinit var server: HttpServer
    private val threads = Executors.newCachedThreadPool()
    private lateinit var api: Api
    @Volatile private var handle: (HttpExchange) -> Unit = {}
    private val refreshes = AtomicInteger()

    @Before
    fun start() {
        Keep.plain = true
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { x ->
            try {
                handle(x)
            } finally {
                x.close()
            }
        }
        server.executor = threads
        server.start()
        api = Api("http://127.0.0.1:${server.address.port}/")
        Keep.access = "old"
        Keep.refresh = "r1"
        Keep.server = api.server
    }

    @After
    fun stop() {
        server.stop(0)
        threads.shutdownNow()
        Keep.plain = false
    }

    private fun HttpExchange.reply(code: Int, body: String = "") {
        val b = body.toByteArray()
        sendResponseHeaders(code, if (b.isEmpty()) -1 else b.size.toLong())
        if (b.isNotEmpty()) responseBody.write(b)
    }

    private val auth: HttpExchange.() -> String
        get() = { requestHeaders.getFirst("Authorization") ?: "" }

    private fun HttpExchange.body() = requestBody.readBytes().toString(Charsets.UTF_8)

    private fun HttpExchange.refresh(code: Int = 200) {
        body()
        refreshes.incrementAndGet()
        reply(
            code,
            if (code == 200) """{"accessToken":"new","refreshToken":"r2"}"""
            else """{"message":"no"}""",
        )
    }

    @Test
    fun signInStoresTokens() =
        runBlocking<Unit> {
            var sent = ""
            var header = "x"
            handle = { x ->
                header = x.auth()
                sent = x.body()
                x.reply(200, """{"accessToken":"a","refreshToken":"b"}""")
            }
            api.signIn("reader", "made\"up")
            assertEquals("", header)
            assertEquals("made\"up", JSONObject(sent).getString("password"))
            assertEquals(listOf("a", "b", "reader"), listOf(Keep.access, Keep.refresh, Keep.user))
            assertTrue(Keep.signedIn)
            assertFalse(Keep.server.endsWith("/"))
        }

    @Test
    fun wrongPasswordAndWrongServer() =
        runBlocking<Unit> {
            handle = { x ->
                x.body()
                x.reply(401)
            }
            assertEquals(
                "Wrong name or password",
                assertThrows(ServerError::class.java) { api.signIn("a", "b") }.message,
            )
            handle = { x ->
                x.body()
                x.reply(200, "<html>router</html>")
            }
            assertEquals(
                "This address is not a Grimmory server",
                assertThrows(ServerError::class.java) { api.signIn("a", "b") }.message,
            )
        }

    @Test
    fun refreshOnceAndRepeat() =
        runBlocking<Unit> {
            val gets = AtomicInteger()
            handle = { x ->
                if (x.requestURI.path.endsWith("refresh")) x.refresh()
                else {
                    gets.incrementAndGet()
                    if (x.auth() == "Bearer new") x.reply(200, "ok") else x.reply(401)
                }
            }
            assertEquals("ok", api.get("/a"))
            assertEquals(1, refreshes.get())
            assertEquals(2, gets.get())
            assertEquals("r2", Keep.refresh)
        }

    /**
     * The old token has ended with the answer, so the answer counts even if nobody waits for it.
     */
    @Test
    fun aRequestGivenUpDoesNotLoseTheRenewal() =
        runBlocking<Unit> {
            val slow = CountDownLatch(1)
            handle = { x ->
                if (x.requestURI.path.endsWith("refresh")) {
                    slow.await()
                    x.refresh()
                } else if (x.auth() == "Bearer new") x.reply(200, "ok") else x.reply(401)
            }
            assertNull(withTimeoutOrNull(500) { api.get("/a") })
            slow.countDown()
            assertEquals("ok", api.get("/a"))
            assertEquals(1, refreshes.get())
            assertEquals("r2", Keep.refresh)
        }

    @Test
    fun aBusyServerDoesNotEndTheSignIn() =
        runBlocking<Unit> {
            handle = { x ->
                if (x.requestURI.path.endsWith("refresh")) x.refresh(429) else x.reply(401)
            }
            assertThrows(ServerError::class.java) { runBlocking { api.get("/a") } }
            assertTrue(Keep.signedIn)
            handle = { x ->
                if (x.requestURI.path.endsWith("refresh")) x.refresh(401) else x.reply(401)
            }
            assertThrows(SignedOut::class.java) { runBlocking { api.get("/a") } }
            assertFalse(Keep.signedIn)
        }

    @Test
    fun refreshAlsoForPost() =
        runBlocking<Unit> {
            var got = ""
            handle = { x ->
                if (x.requestURI.path.endsWith("refresh")) x.refresh()
                else {
                    val b = x.body()
                    if (x.auth() == "Bearer new") {
                        got = b
                        x.reply(204)
                    } else x.reply(401)
                }
            }
            api.send("POST", "/a", JSONObject().put("k", 1))
            assertEquals("""{"k":1}""", got)
        }

    @Test
    fun fiveAtOnceOneRefresh() =
        runBlocking<Unit> {
            val together = CyclicBarrier(5)
            handle = { x ->
                if (x.requestURI.path.endsWith("refresh")) {
                    Thread.sleep(200)
                    x.refresh()
                } else if (x.auth() == "Bearer new") x.reply(200, "ok")
                else {
                    together.await(10, TimeUnit.SECONDS)
                    x.reply(401)
                }
            }
            val l =
                (1..5)
                    .map { threads.submit(Callable { runBlocking { api.get("/a$it") } }) }
                    .map { it.get(30, TimeUnit.SECONDS) }
            assertEquals(List(5) { "ok" }, l)
            assertEquals(1, refreshes.get())
        }

    @Test
    fun refusedRefresh() =
        runBlocking<Unit> {
            val gets = AtomicInteger()
            handle = { x ->
                if (x.requestURI.path.endsWith("refresh")) x.refresh(401)
                else {
                    gets.incrementAndGet()
                    x.reply(401)
                }
            }
            assertThrows(SignedOut::class.java) { api.get("/a") }
            assertFalse(Keep.signedIn)
            assertEquals(1, refreshes.get())
            assertEquals(1, gets.get())
        }

    @Test
    fun refusedRefreshIsAskedOnceForAll() =
        runBlocking<Unit> {
            val together = CyclicBarrier(5)
            handle = { x ->
                if (x.requestURI.path.endsWith("refresh")) x.refresh(401)
                else {
                    together.await(10, TimeUnit.SECONDS)
                    x.reply(401)
                }
            }
            val l =
                (1..5)
                    .map {
                        threads.submit(
                            Callable {
                                runBlocking { runCatching { api.get("/a$it") }.exceptionOrNull() }
                            }
                        )
                    }
                    .map { it.get(30, TimeUnit.SECONDS) }
            assertTrue(l.all { it is SignedOut })
            assertEquals(1, refreshes.get())
        }

    @Test
    fun stillRefusedAfterRefreshSignsOut() =
        runBlocking<Unit> {
            val gets = AtomicInteger()
            handle = { x ->
                if (x.requestURI.path.endsWith("refresh")) x.refresh()
                else {
                    gets.incrementAndGet()
                    x.reply(401)
                }
            }
            assertThrows(SignedOut::class.java) { api.get("/a") }
            assertEquals(1, refreshes.get())
            assertEquals(2, gets.get())
        }

    @Test
    fun signInIsOnlyForTheOwnServer() =
        runBlocking<Unit> {
            var header = "x"
            handle = { x ->
                header = x.auth()
                x.reply(if (header.isEmpty()) 401 else 200)
            }
            Keep.server = "http://books.example.org"
            assertThrows(SignedOut::class.java) { api.get("/a") }
            assertEquals("", header)
            assertEquals(0, refreshes.get())
            assertEquals("old", Keep.access)
        }

    /** The screens tell "cannot be reached" apart by these kinds. */
    @Test
    fun noConnection() =
        runBlocking<Unit> {
            server.stop(0)
            assertThrows(Unreached::class.java) { api.get("/a") }
            assertThrows(Unreached::class.java) {
                Api("http://nowhere.invalid").get("/a")
            }
            assertThrows(okio.IOException::class.java) {
                Api("http://not a server").signIn("a", "b")
            }
        }

    @Test
    fun serverDownDuringRefreshKeepsSignIn() =
        runBlocking<Unit> {
            handle = { x ->
                if (x.requestURI.path.endsWith("refresh")) x.refresh(502) else x.reply(401)
            }
            assertEquals(502, assertThrows(ServerError::class.java) { api.get("/a") }.code)
            assertEquals("r1", Keep.refresh)
        }

    @Test
    fun errorText() =
        runBlocking<Unit> {
            handle = { x ->
                x.body()
                x.reply(409, """{"message":"Shelf is there already"}""")
            }
            val e = assertThrows(ServerError::class.java) { api.addShelf("x") }
            assertEquals("Shelf is there already", e.message)
            assertEquals(409, e.code)
            handle = { x -> x.reply(500, "oops") }
            assertEquals(
                "The server answered 500",
                assertThrows(ServerError::class.java) { api.get("/a") }.message,
            )
        }

    @Test
    fun addresses() {
        fun both(s: String) = listOf("https://$s", "http://$s")
        assertEquals(listOf("https://books.example.org"), addresses(" books.example.org/ "))
        assertEquals(listOf("https://nas.example:6060"), addresses("nas.example:6060"))
        for (home in
            listOf(
                "192.168.1.2:6060",
                "localhost:6060/x",
                "nas",
                "nas:6060",
                "nas.local",
                "Books.Home.Arpa",
                "books.lan/shelf",
                "[fd00::5]:6060",
            )) assertEquals(both(home), addresses(home))
        assertEquals(listOf("http://a.example"), addresses("http://a.example/"))
        assertEquals(emptyList<String>(), addresses("  "))
    }

    @Test
    fun whichServerIsTooOld() {
        assertTrue(older("3.5.1", "3.6"))
        assertTrue(older("2.12.0", "3.6"))
        assertFalse(older("3.6.0", "3.6"))
        assertFalse(older("3.10", "3.6"))
        assertFalse(older("4.0.0-beta", "3.6"))
        assertFalse("one that does not say", older(null, "3.6"))
    }

    @Test
    fun filePaths() =
        runBlocking<Unit> {
            var raw = ""
            handle = { x ->
                raw = x.requestURI.rawPath
                x.reply(200, "f")
            }
            api.file(4, "OEBPS/Te xt/a+b #1?%é.xhtml")
            assertEquals("/api/v1/epub/4/file/OEBPS/Te%20xt/a%2Bb%20%231%3F%25%C3%A9.xhtml", raw)
        }

    @Test
    fun saveKeepsOtherDetails() =
        runBlocking<Unit> {
            var put = ""
            var query = ""
            val was =
                """{"title":"Old","subtitle":"Sub","authors":["A B"],"seriesNumber":2.5,"description":null,"titleLocked":true}"""
            handle = { x ->
                if (x.requestMethod == "PUT") {
                    put = x.body()
                    query = x.requestURI.query
                    x.reply(200, "{}")
                } else x.reply(200, """{"id":9,"metadata":$was}""")
            }
            api.saveDetails(
                9,
                mapOf(
                    "title" to "New",
                    "subtitle" to JSONObject.NULL,
                    "categories" to JSONArray(listOf("g")),
                ),
            )
            val m = JSONObject(put).getJSONObject("metadata")
            assertEquals("replaceMode=REPLACE_ALL", query)
            assertEquals("New", m.getString("title"))
            assertTrue(m.has("subtitle") && m.isNull("subtitle"))
            assertEquals("g", m.getJSONArray("categories").getString(0))
            assertEquals("A B", m.getJSONArray("authors").getString(0))
            assertEquals(2.5, m.getDouble("seriesNumber"), 0.0)
            assertTrue(m.has("description") && m.isNull("description"))
            assertTrue(m.getBoolean("titleLocked"))
        }

    private val events =
        "data:{\"n\":1}\n\ndata: {\"n\":\ndata:2}\n\n: ping\n\ndata:not json\n\ndata:{\"n\":3}\n\ndata:{\"n\":4}"

    @Test
    fun streamAll() =
        runBlocking<Unit> {
            handle = { x ->
                x.body()
                x.reply(200, events)
            }
            val got = ArrayList<Int>()
            api.stream("/s", JSONObject()) {
                got += it.getInt("n")
                true
            }
            assertEquals(listOf(1, 2, 3, 4), got)
        }

    @Test
    fun streamOneByOneAndStops() =
        runBlocking<Unit> {
            val first = CountDownLatch(1)
            var waited = false
            handle = { x ->
                x.body()
                x.sendResponseHeaders(200, 0)
                x.responseBody.write("data:{\"n\":1}\n\n".toByteArray())
                x.responseBody.flush()
                waited = first.await(10, TimeUnit.SECONDS)
                x.responseBody.write("data:{\"n\":2}\n\ndata:{\"n\":3}\n\n".toByteArray())
            }
            val got = ArrayList<Int>()
            api.stream("/s", JSONObject()) {
                got += it.getInt("n")
                first.countDown()
                got.size < 2
            }
            assertTrue(waited)
            assertEquals(listOf(1, 2), got)
        }

    @Test
    fun upload() =
        runBlocking<Unit> {
            var sent = ""
            var type = ""
            handle = { x ->
                type = x.requestHeaders.getFirst("Content-Type")
                sent = x.body()
                x.reply(204)
            }
            api.addBook("a \"new\"\nbook.epub", "PK-data".toByteArray())
            assertTrue(type.startsWith("multipart/form-data; boundary="))
            assertTrue(sent.contains("form-data; name=\"file\"; filename=\"a 'new' book.epub\""))
            assertTrue(sent.contains("application/octet-stream"))
            assertTrue(sent.contains("\r\n\r\nPK-data\r\n--"))
        }

    @Test
    fun streamRefreshes() =
        runBlocking<Unit> {
            handle = { x ->
                if (x.requestURI.path.endsWith("refresh")) x.refresh()
                else {
                    x.body()
                    if (x.auth() == "Bearer new") x.reply(200, "data:{\"n\":1}\n\n")
                    else x.reply(401)
                }
            }
            var n = 0
            api.stream("/s", JSONObject()) {
                n++
                true
            }
            assertEquals(1, n)
            assertEquals(1, refreshes.get())
        }
}
