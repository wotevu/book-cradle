package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.*
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The store of server books on the phone, with a made-up server on this machine. */
@RunWith(RobolectricTestRunner::class)
class CopiesTest {
    private val app
        get() = RuntimeEnvironment.getApplication()

    private val server = MockWebServer()
    private val asked = AtomicInteger()
    private val renewed = AtomicInteger()
    @Volatile private var data = MadeEpub.zip(MadeEpub.novel("Made Up", extra = 300_000))
    @Volatile private var answer: (() -> MockResponse)? = null
    @Volatile private var wanted = ""
    private val pool = Executors.newCachedThreadPool()
    private lateinit var api: Api
    private val stay
        get() = File(app.filesDir, "books")

    private val cache
        get() = File(app.cacheDir, "books")

    private fun files(f: File) = f.list().orEmpty().sorted()

    private fun body() = MockResponse.Builder().body(Buffer().write(data))

    @Before
    fun start() {
        Keep.plain = true
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (request.url.encodedPath.endsWith("refresh")) {
                        renewed.incrementAndGet()
                        return MockResponse(body = """{"accessToken":"new","refreshToken":"r2"}""")
                    }
                    if (wanted.isNotEmpty() && request.headers["Authorization"] != "Bearer $wanted")
                        return MockResponse(code = 401)
                    asked.incrementAndGet()
                    return if (request.url.encodedPath.endsWith("/download"))
                        answer?.invoke() ?: body().build()
                    else MockResponse(code = 404)
                }
            }
        server.start()
        api = Api(server.url("/").toString())
        Keep.server = api.server
        Keep.access = "old"
        Keep.refresh = "r1"
    }

    @After
    fun stop() {
        Session.open = null
        pool.shutdownNow()
        server.close()
        Keep.plain = false
    }

    private fun restart() {
        Stores.restart()
    }

    private fun book(i: Int, kb: Int = 6287) =
        Book(Made.book(i).also { it.getJSONObject("primaryFile").put("fileSizeKb", kb) })

    @Test
    fun fetchesAndRemembers() =
        runBlocking<Unit> {
            val heard = ArrayList<Pair<Long, Long>>()
            val r = Copies.fetch(api, book(0), kept = true) { a, b -> heard += a to b }
            assertEquals(data.size.toLong(), r.bytes)
            assertTrue(r.kept && r.complete && r.fetched > 0)
            assertEquals(500L, r.fileId)
            assertTrue(heard.size > 1)
            assertEquals(data.size.toLong() to data.size.toLong(), heard.last())
            assertTrue(Copies.fetching.value.isEmpty())
            assertEquals(listOf("100.epub"), files(stay))
            assertTrue(Copies.has(100))
            assertFalse(Copies.has(101))
            Copies.of(100)!!.use { assertEquals("Made Up", it.details.title) }
            restart()
            assertEquals(r, Copies.row(100))
            assertEquals(data.size.toLong(), Copies.bytes(true))
            assertEquals(0L, Copies.bytes(false))
            assertEquals(listOf(r), Copies.flow.value)
            // Here already, and the same on the server.
            Copies.fetch(api, book(0), kept = false)
            assertEquals(1, asked.get())
            assertTrue(Copies.row(100)!!.kept)
        }

    @Test
    fun renewsTheSignIn() =
        runBlocking<Unit> {
            wanted = "new"
            Copies.fetch(api, book(0), kept = true)
            assertEquals(1, renewed.get())
            assertTrue(Copies.has(100))
        }

    @Test
    fun aReplacedFileIsNoticedAndFetchedAgain() =
        runBlocking<Unit> {
            Copies.fetch(api, book(0), kept = true)
            assertFalse(Copies.stale(book(0)))
            assertTrue(Copies.stale(book(0, kb = 7000)))
            assertFalse(Copies.stale(book(1)))
            assertFalse(
                Copies.stale(
                    Book(
                        Made.book(0).also {
                            it.getJSONObject("primaryFile").put("fileName", "tidied up.epub")
                        }
                    )
                )
            )
            val open = Copies.of(100)!!
            data = MadeEpub.zip(MadeEpub.novel("Second Edition"))
            // The old file stays while the new one cannot be had.
            answer = { MockResponse(code = 500) }
            assertThrows(ServerError::class.java) {
                Copies.fetch(api, book(0, kb = 7000), kept = false)
            }
            assertTrue(Copies.stale(book(0, kb = 7000)))
            Copies.of(100)!!.use { assertEquals("Made Up", it.details.title) }
            answer = null
            assertTrue(Copies.fetch(api, book(0, kb = 7000), kept = false).kept)
            assertFalse(Copies.stale(book(0, kb = 7000)))
            Copies.of(100)!!.use { assertEquals("Second Edition", it.details.title) }
            // Whoever was reading the old file goes on with it.
            assertTrue(open.file("more.bin").size == 300_000)
            open.close()
        }

    @Test
    fun failuresLeaveNothingHalf() =
        runBlocking<Unit> {
            for (bad in
                listOf<() -> MockResponse>(
                    { MockResponse(code = 404) },
                    { MockResponse(body = "<html>router</html>") },
                    {
                        MockResponse.Builder()
                            .body(Buffer().write(MadeEpub.zip(mapOf("a" to "b"))))
                            .build()
                    },
                    { body().onResponseBody(SocketEffect.CloseSocket()).build() },
                    {
                        MockResponse.Builder()
                            .chunkedBody(Buffer().write(data.copyOf(data.size / 2)), 1000)
                            .build()
                    },
                )) {
                answer = bad
                assertThrows(java.io.IOException::class.java) {
                    Copies.fetch(api, book(1), kept = false)
                }
                assertEquals(emptyList<String>(), files(cache))
                assertFalse(Copies.has(101))
                assertTrue(Copies.flow.value.isEmpty())
                assertTrue(Copies.fetching.value.isEmpty())
            }
            // One the reader asked for is remembered, so that it can be tried again, also after a
            // restart.
            answer = { MockResponse(code = 503) }
            assertThrows(ServerError::class.java) { Copies.fetch(api, book(0), kept = true) }
            restart()
            assertEquals(listOf(100L), Copies.unfinished().map { it.book })
            assertFalse(Copies.has(100))
            assertNull(Copies.of(100))
            assertTrue(Copies.list().isEmpty())
            answer = null
            Copies.fetch(
                api,
                Book(
                    io.github.wotevu.bookcradle.json.JSONObject(Copies.unfinished().single().json)
                ),
                kept = false,
            )
            assertTrue(Copies.row(100)!!.kept)
            assertTrue(Copies.unfinished().isEmpty())
            // What the server cannot be reached for is an error like any other.
            server.close()
            assertThrows(java.io.IOException::class.java) {
                Copies.fetch(api, book(2), kept = false)
            }
        }

    @Test
    fun twoAtOnceFetchOnce() =
        runBlocking<Unit> {
            val go = CountDownLatch(1)
            answer = {
                go.await(10, TimeUnit.SECONDS)
                body().build()
            }
            val a =
                pool.submit(Callable { runBlocking { Copies.fetch(api, book(0), kept = false) } })
            while (Copies.fetching.value.isEmpty()) Thread.sleep(5)
            val b =
                pool.submit(Callable { runBlocking { Copies.fetch(api, book(0), kept = true) } })
            Thread.sleep(100)
            go.countDown()
            a.get(20, TimeUnit.SECONDS)
            assertTrue(b.get(20, TimeUnit.SECONDS).kept)
            assertEquals(1, asked.get())
            assertEquals(listOf("100.epub"), files(stay))
            assertEquals(emptyList<String>(), files(cache))
        }

    @Test
    fun canBeStopped() =
        runBlocking<Unit> {
            answer = { body().throttleBody(20_000, 200, TimeUnit.MILLISECONDS).build() }
            val f =
                pool.submit(
                    Callable {
                        runBlocking {
                            runCatching { Copies.fetch(api, book(0), kept = true) }
                                .exceptionOrNull()
                        }
                    }
                )
            while ((Copies.fetching.value[100] ?: 0f) <= 0f) Thread.sleep(5)
            Copies.stop(100)
            assertTrue(f.get(10, TimeUnit.SECONDS) is Stopped)
            assertEquals(emptyList<String>(), files(stay))
            assertTrue(Copies.flow.value.isEmpty())
            // Dropping a book on its way does the same.
            val g =
                pool.submit(
                    Callable {
                        runBlocking {
                            runCatching { Copies.fetch(api, book(0), kept = true) }
                                .exceptionOrNull()
                        }
                    }
                )
            while (Copies.fetching.value.isEmpty()) Thread.sleep(5)
            Copies.drop(100)
            assertTrue(g.get(10, TimeUnit.SECONDS) is Stopped)
            assertTrue(Copies.flow.value.isEmpty())
        }

    @Test
    fun keepAndDrop() =
        runBlocking<Unit> {
            Copies.fetch(api, book(0), kept = false)
            assertEquals(listOf("100.epub"), files(cache))
            assertTrue(Copies.keep(100)!!.kept)
            assertEquals(emptyList<String>(), files(cache))
            assertEquals(listOf("100.epub"), files(stay))
            Copies.of(100)!!.close()
            restart()
            assertTrue(Copies.row(100)!!.kept)
            assertFalse(Copies.unkeep(100)!!.kept)
            assertEquals(listOf("100.epub"), files(cache))
            assertNull(Copies.keep(101))
            Copies.drop(100)
            assertEquals(emptyList<String>(), files(cache))
            restart()
            assertFalse(Copies.has(100))
        }

    @Test
    fun androidMayEmptyTheCache() =
        runBlocking<Unit> {
            Copies.fetch(api, book(0), kept = false)
            Copies.fetch(api, book(1), kept = false)
            cache.deleteRecursively()
            assertNull(Copies.of(100))
            assertEquals(emptyList<CopyRow>(), Copies.list())
            assertTrue(Copies.flow.value.isEmpty())
            assertNull(Copies.keep(101))
            Copies.fetch(api, book(0), kept = false)
            assertTrue(Copies.has(100))
            // A damaged file is as good as none.
            File(cache, "100.epub").writeText("oh no")
            assertNull(Copies.of(100))
            assertFalse(Copies.has(100))
            assertEquals(emptyList<String>(), files(cache))
        }

    @Test
    fun trimsTheOldestOfTheCache() =
        runBlocking<Unit> {
            for (i in 0..4) {
                Copies.fetch(api, book(i), kept = i == 0)
                Thread.sleep(3)
            }
            Copies.touch(101)
            Session.open = Session(book(2), Made.contents, Made.source)
            Copies.trim(3, Long.MAX_VALUE)
            assertEquals(setOf(100L, 101L, 102L, 104L), Copies.list().map { it.book }.toSet())
            // The open book counts, so there is room for one more.
            Copies.trim(10, data.size * 2L + 10)
            assertEquals(setOf(100L, 101L, 102L), Copies.list().map { it.book }.toSet())
            Copies.trim(0, 0)
            assertEquals(setOf(100L, 102L), Copies.list().map { it.book }.toSet())
            assertEquals(listOf("102.epub"), files(cache))
            restart()
            assertEquals(setOf(100L, 102L), Copies.list().map { it.book }.toSet())
        }

    @Test
    fun aSuddenEndIsPutRight() =
        runBlocking<Unit> {
            Copies.fetch(api, book(0), kept = true)
            Copies.fetch(api, book(1), kept = false)
            // Moved, but not written down; a rest of a download; a file nobody knows.
            cache.mkdirs()
            File(stay, "100.epub").renameTo(File(cache, "100.epub"))
            File(stay, "103.part").writeText("half")
            File(cache, "104.epub").writeText("?")
            // Put into its place, but not written down.
            Db.change {
                it.copies()
                    .put(
                        CopyRow(
                            102,
                            "102.epub",
                            0,
                            true,
                            false,
                            0,
                            0,
                            502,
                            6287,
                            book(2).json.toString(),
                        )
                    )
            }
            File(stay, "102.epub").writeBytes(data)
            restart()
            assertFalse(Copies.row(100)!!.kept)
            assertTrue(Copies.has(101))
            assertEquals(data.size.toLong(), Copies.row(102)!!.bytes)
            assertEquals(listOf("102.epub"), files(stay))
            assertEquals(listOf("100.epub", "101.epub"), files(cache))
            restart()
            assertEquals(3, Copies.list().size)
        }
}
