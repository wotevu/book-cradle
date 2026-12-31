package io.github.wotevu.bookcradle

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.reader.ReaderActivity
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowNetworkCapabilities

/**
 * Downloads, the cache of the books being read, and what still works while the server is away; with
 * a made-up server on this machine.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class DownloadsTest {
    @get:org.junit.Rule val screen = createEmptyComposeRule()
    private val p by lazy { Pressing(screen) }
    private val app
        get() = RuntimeEnvironment.getApplication()

    private val server = MockWebServer()
    private val paths = CopyOnWriteArrayList<String>()
    private val sessions = CopyOnWriteArrayList<JSONObject>()
    private val files = MadeEpub.novel("The Lantern Keeper", 5)
    private val epub = MadeEpub.zip(files)
    /** What the server answers instead, by the end of the path. */
    private val instead = java.util.concurrent.ConcurrentHashMap<String, () -> MockResponse>()
    private lateinit var api: Api
    /** The background work runs beside the screen, as on a phone. */
    private val threads = Executors.newCachedThreadPool()
    private val fetched
        get() =
            paths
                .filter { it.endsWith("/download") }
                .map { it.split('/').dropLast(1).last().toLong() }

    private val works
        get() = WorkManager.getInstance(app).getWorkInfosForUniqueWork(DOWNLOADS).get()

    @Before
    fun before() {
        // Library pages of other tests in this process still listen, and would ask this server for
        // covers.
        Library.listeners.clear()
        Keep.plain = true
        Work.start = { runBlocking { it() } }
        Work.toScreen = { it() }
        S.chaptersAtNew.set(false)
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val p = request.url.encodedPath
                    paths += p
                    instead.entries
                        .firstOrNull { p.endsWith(it.key) }
                        ?.let {
                            return it.value()
                        }
                    return when {
                        p.endsWith("/download") ->
                            MockResponse.Builder().body(Buffer().write(epub)).build()
                        p.endsWith("/info") ->
                            MockResponse(
                                body =
                                    MadeEpub.info(
                                            "",
                                            listOf(
                                                Triple("toc.ncx", "application/x-dtbncx+xml", 9)
                                            ) +
                                                List(5) {
                                                    Triple("t/c$it.xhtml", Epub.XHTML, 9000)
                                                },
                                            List(5) { "t/c$it.xhtml" to true },
                                        )
                                        .toString()
                            )
                        "/file/" in p ->
                            files[request.url.pathSegments.drop(5).joinToString("/")]?.let {
                                MockResponse.Builder()
                                    .body(
                                        Buffer()
                                            .write(it as? ByteArray ?: it.toString().toByteArray())
                                    )
                                    .build()
                            } ?: MockResponse(code = 404)
                        p.endsWith("/reading-sessions") -> {
                            sessions += JSONObject(request.body!!.utf8())
                            MockResponse(body = "{}")
                        }
                        p.endsWith("/books") ->
                            MockResponse(body = JSONArray(List(8) { Made.book(it) }).toString())
                        p.matches(Regex(".*/books/1\\d\\d")) ->
                            MockResponse(body = Made.book(p.takeLast(2).toInt()).toString())
                        "/annotations/" in p ||
                            "/bookmarks/" in p ||
                            p.endsWith("/shelves") ||
                            p.endsWith("/export") -> MockResponse(body = "[]")
                        else -> MockResponse(body = "{}")
                    }
                }
            }
        server.start()
        api = Api(server.url("/").toString())
        Keep.server = api.server
        Keep.user = "reader"
        Keep.access = "a"
        Keep.refresh = "b"
        Stores.library(List(8) { Made.book(it) })
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app,
            Configuration.Builder().setExecutor(threads).setTaskExecutor(threads).build(),
        )
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** What is left open would still be drawing when the next test begins. */
    private val opened = ArrayList<ActivityController<*>>()

    @After
    fun after() {
        opened.forEach { it.close() }
        idle()
        Session.open = null
        server.close()
        threads.shutdown()
        Keep.plain = false
    }

    /**
     * Android says that there is a network and that a pause between two tries is over; then this
     * waits for the work to end or to give up for now.
     */
    private fun go() {
        val d = WorkManagerTestInitHelper.getTestDriver(app)!!
        val w = works.single { !it.state.isFinished }
        d.setInitialDelayMet(w.id)
        d.setAllConstraintsMet(w.id)
        val end = System.nanoTime() + 20_000_000_000
        while (
            works.none {
                it.id == w.id &&
                    (it.state.isFinished ||
                        it.state == WorkInfo.State.ENQUEUED &&
                            it.runAttemptCount > w.runAttemptCount)
            }
        ) {
            assertTrue("The work does not end: $works", System.nanoTime() < end)
            Thread.sleep(10)
        }
    }

    private fun book(i: Int) = Library.find(100L + i)!!

    private fun all(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(all(v.getChildAt(i)))
    }

    /** The frame at its start: it asks the server for the books and sends what waits. */
    private fun frame() =
        Robolectric.buildActivity(io.github.wotevu.bookcradle.shell.ShellActivity::class.java)
            .setup()
            .also { opened += it }
            .get()
            .also { idle() }

    private fun idle(ms: Long = 600) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)

    private fun reader(id: Long) =
        Robolectric.buildActivity(
                ReaderActivity::class.java,
                Intent(app, ReaderActivity::class.java).putExtra("book", id),
            )
            .setup()
            .also {
                opened += it
                it.get().settle()
            }

    private fun network(vararg transports: Int) {
        val m = app.getSystemService(ConnectivityManager::class.java)
        val c = ShadowNetworkCapabilities.newInstance()
        for (t in transports) shadowOf(c).addTransportType(t)
        shadowOf(m).setNetworkCapabilities(m.activeNetwork, c)
    }

    // ---- Downloads

    @Test
    fun theServerIsAwayAndComesBack() =
        runBlocking<Unit> {
            instead["/download"] = { MockResponse(code = 503) }
            Fetcher.download(listOf(book(0), book(1)))
            go()
            assertEquals(WorkInfo.State.ENQUEUED, works.single().state)
            assertEquals(1, works.single().runAttemptCount)
            assertEquals(2, Copies.unfinished().size)
            assertEquals(2, fetched.size)
            instead.clear()
            go()
            assertEquals(WorkInfo.State.SUCCEEDED, works.single().state)
            assertTrue(Copies.has(100) && Copies.has(101))
        }

    @Test
    fun theLibraryAnsweringStartsWhatIsMissing() {
        Copies.ask(book(4))
        assertTrue(works.isEmpty())
        frame()
        assertEquals(1, works.size)
        go()
        assertTrue(Copies.has(104))
    }

    /** As after a restart of the phone: only what was written down is left. */
    @Test
    fun goesOnAfterARestart() {
        Copies.ask(book(4))
        Stores.restart()
        assertEquals(listOf(104L), Copies.unfinished().map { it.book })
        openDownloads(app)
        go()
        assertTrue(Copies.row(104)!!.kept)
    }

    @Test
    fun whatTheServerRefusesIsGivenUp() =
        runBlocking<Unit> {
            instead["/101/download"] = { MockResponse(code = 404) }
            instead["/102/download"] = { MockResponse(body = "<html>Hotel</html>") }
            Fetcher.download(listOf(book(1), book(2), book(3)))
            go()
            assertEquals(listOf(102L), Copies.unfinished().map { it.book })
            assertTrue(Copies.has(103))
            go()
            assertEquals(1, Copies.unfinished().size)
            go()
            assertTrue(Copies.unfinished().isEmpty())
            assertEquals(3, fetched.count { it == 102L })
            val told =
                shadowOf(app.getSystemService(NotificationManager::class.java))
                    .allNotifications
                    .map {
                        shadowOf(it).contentTitle.toString()
                    }
            assertEquals(
                setOf("Not downloaded: ${book(1).title}", "Not downloaded: ${book(2).title}"),
                told.toSet(),
            )
        }

    @Test
    fun canBeCanceledAndPaused() =
        runBlocking<Unit> {
            val pool = Executors.newSingleThreadExecutor()
            try {
                val slow = {
                    MockResponse.Builder()
                        .body(Buffer().write(epub))
                        .throttleBody(2_000, 100, TimeUnit.MILLISECONDS)
                        .build()
                }
                instead["/download"] = slow
                var stopped = false
                fun run() =
                    pool.submit<Boolean> {
                        runBlocking { Fetcher.run(0, { stopped }, { _, _, _ -> }, { _, _ -> }) }
                    }
                fun coming() {
                    while (Copies.fetching.value.values.none { it > 0 }) Thread.sleep(5)
                }
                Copies.ask(book(0))
                Copies.ask(book(1))
                // Android wants its time back: the books stay on the list.
                var f = run()
                coming()
                assertNotNull("it is coming", Copies.fetching.value[100L])
                stopped = true
                Fetcher.pause()
                assertFalse(f.get(10, TimeUnit.SECONDS))
                assertEquals(2, Copies.unfinished().size)
                // The reader does not want them any more.
                stopped = false
                f = run()
                coming()
                Fetcher.cancel()
                assertTrue(f.get(10, TimeUnit.SECONDS))
                assertTrue(Copies.flow.value.isEmpty())
                assertTrue(fetched.none { it == 101L })
            } finally {
                pool.shutdownNow()
            }
        }

    /** The reader taps "Download" while the same book is on its way to the cache. */
    @Test
    fun askedForWhileItIsCached() =
        runBlocking<Unit> {
            val pool = Executors.newSingleThreadExecutor()
            try {
                instead["/download"] = {
                    MockResponse.Builder()
                        .body(Buffer().write(epub))
                        .bodyDelay(400, TimeUnit.MILLISECONDS)
                        .build()
                }
                val f =
                    pool.submit<CopyRow> {
                        runBlocking { Copies.fetch(api, book(0), kept = false) }
                    }
                while (Copies.fetching.value.isEmpty()) Thread.sleep(5)
                Copies.ask(book(0))
                assertTrue(f.get(10, TimeUnit.SECONDS).kept)
                assertTrue(Copies.has(100))
                assertEquals(listOf("100.epub"), File(app.filesDir, "books").list()!!.toList())
                assertTrue(File(app.cacheDir, "books").list().orEmpty().isEmpty())
            } finally {
                pool.shutdownNow()
            }
        }

    // ---- The shelf

    // ---- The cache

    @Test
    fun aBookThatIsReadIsCached() {
        reader(100)
        idle(1000)
        assertTrue(fetched.isEmpty())
        assertTrue(paths.any { it.endsWith("/info") })
        idle(Fetcher.PAUSE)
        assertFalse(Copies.row(100)!!.kept)
        assertTrue(Copies.row(100)!!.opened > 0)
        assertEquals(listOf(100L), fetched)
        // From now on it is read from here, and not fetched again.
        Session.open = null
        paths.clear()
        reader(100)
        idle(Fetcher.PAUSE + 500)
        assertFalse(paths.any { it.endsWith("/info") || it.endsWith("/download") })
        // Another file on the server.
        val new = Made.book(0).also { it.getJSONObject("primaryFile").put("fileSizeKb", 7000) }
        instead["/books/100"] = { MockResponse(body = new.toString()) }
        Session.open = null
        paths.clear()
        reader(100)
        idle(Fetcher.PAUSE + 500)
        assertEquals(listOf(100L), fetched)
        assertEquals(7000L, Copies.row(100)!!.fileKb)
        assertFalse(Copies.row(100)!!.kept)
    }

    @Test
    fun onlyALookIsNotCached() {
        reader(100)
        idle(500)
        Session.open = null
        idle(Fetcher.PAUSE + 500)
        assertTrue(fetched.isEmpty())
    }

    @Test
    fun theCacheKeepsToItsSettings() =
        runBlocking<Unit> {
            S.cacheCount.set(2)
            for (i in 0..3) {
                Session.open = null
                reader(100L + i)
                idle(Fetcher.PAUSE + 500)
                Thread.sleep(3)
            }
            assertEquals(setOf(102L, 103L), Copies.list().map { it.book }.toSet())
            S.cacheSize.set(1)
            assertFalse(Fetcher.wanted(book(4))) // larger than the whole cache
            S.cacheSize.set(500)
            assertTrue(Fetcher.wanted(book(4)))
            S.cacheBooks.set(false)
            assertFalse(Fetcher.wanted(book(4)))
            // A download is kept up to date all the same.
            Copies.fetch(api, book(5), kept = true)
            assertFalse(Fetcher.wanted(book(5)))
            assertTrue(
                Fetcher.wanted(
                    Book(
                        Made.book(5).also {
                            it.getJSONObject("primaryFile").put("fileSizeKb", 7000)
                        }
                    )
                )
            )
            Session.open = null
            Fetcher.clear()
            assertEquals(listOf(105L), Copies.list().map { it.book })
        }

    @Test
    fun onlyOnWifi() =
        runBlocking<Unit> {
            network(NetworkCapabilities.TRANSPORT_CELLULAR)
            assertTrue(Fetcher.wanted(book(0)))
            S.cacheWifi.set(true)
            assertFalse(Fetcher.wanted(book(0)))
            reader(100)
            idle(Fetcher.PAUSE + 500)
            assertTrue(fetched.isEmpty())
            network(NetworkCapabilities.TRANSPORT_WIFI, NetworkCapabilities.TRANSPORT_VPN)
            assertTrue(Fetcher.wanted(book(0)))
            shadowOf(app.getSystemService(ConnectivityManager::class.java))
                .setActiveNetworkInfo(null)
            assertFalse(Fetcher.wanted(book(0)))
            // What the reader asks for does not wait for it.
            network(NetworkCapabilities.TRANSPORT_CELLULAR)
            Fetcher.download(listOf(book(1)))
            go()
            assertTrue(Copies.has(101))
        }

    // ---- Without the server

    @Test
    fun aBookThatIsNotHere() =
        runBlocking<Unit> {
            S.remindAt.set(false)
            Copies.fetch(api, book(0), kept = false)
            server.close()
            assertEquals(8, Library.books.size)
            val a = reader(101).get()
            idle()
            assertTrue(p.has("This book is not on this phone, and the server cannot be reached"))
            assertTrue(p.shows("Library") && p.shows("Try again"))
            p.press("Try again")
            assertTrue("still away", p.shows("Try again"))
            p.press("Library")
            assertTrue(a.isFinishing)
            // The other one opens as if nothing had happened.
            val b = reader(100).get()
            idle(Fetcher.PAUSE + 500)
            assertTrue(b.page.page!!.chapter.text.isNotEmpty())
            assertFalse(b.covered)
        }

    @Test
    fun nothingBehindTheProxy() =
        runBlocking<Unit> {
            for (p in listOf("/books/101", "/info")) instead[p] = { MockResponse(code = 502) }
            assertThrows(Away::class.java) { Opening.open(101, api) }
            instead["/books/101"] = { MockResponse(code = 404) }
            assertThrows(ServerError::class.java) { Opening.open(101, api) }
        }

    @Test
    fun readingTimeIsToldLater() =
        runBlocking<Unit> {
            Copies.fetch(api, book(0), kept = true)
            instead["/reading-sessions"] = { MockResponse(code = 503) }
            val s = Opening.open(100, api)
            val c = s.load(0)
            s.moved(c, 0, 1f)
            s.moved(c, 300, 2f)
            val now = System.currentTimeMillis()
            s.reported(now - 300_000, 0f)
            s.moved(c, 600, 3f)
            s.reported(now - 120_000, 2f)
            // Too short to tell, and one that was read without a sign-in.
            s.reported(now - 1000, 3f)
            Opening.open(100, null).let { x ->
                x.moved(c, 0, 3f)
                x.moved(c, 900, 4f)
                x.reported(now - 61_000, 3f)
                x.send()
            }
            assertEquals(3, Reports.waiting().size)
            assertEquals(100L, Places.unsent().keys.single())
            assertTrue(sessions.isEmpty())
            Stores.restart()
            instead.clear()
            frame()
            assertEquals(listOf(0.0, 2.0, 3.0), sessions.map { it.getDouble("startProgress") })
            assertEquals(listOf(300L, 120L, 61L), sessions.map { it.getLong("durationSeconds") })
            assertEquals("EPUB", sessions[0].getString("bookType"))
            assertTrue(Reports.waiting().isEmpty())
            assertTrue(Places.unsent().isEmpty())
        }

    /** Read here without the server on one day, and further on another device on the next. */
    @Test
    fun anOlderPlaceDoesNotReplaceANewerOne() =
        runBlocking<Unit> {
            val saved = CopyOnWriteArrayList<String>()
            instead["/books/progress"] = {
                saved += "place"
                MockResponse(body = "{}")
            }
            fun place(book: Long, time: Long) =
                Places.keep(
                    book,
                    Place(1, 5, 20f, "epubcfi(/6/4!/4/2:5)", "t/c1.xhtml", time, false),
                )
            val now = System.currentTimeMillis()
            fun lastRead(book: Int, time: Long) {
                val o =
                    Made.book(book).put("lastReadTime", "${java.time.Instant.ofEpochMilli(time)}")
                instead["/books/${100 + book}"] = { MockResponse(body = o.toString()) }
            }
            place(100, now - 86_400_000)
            lastRead(0, now - 3_600_000)
            place(101, now - 3_600_000)
            lastRead(1, now - 86_400_000)
            frame()
            assertEquals("only the newer one is sent", 1, saved.size)
            assertTrue(Places.unsent().isEmpty())
        }

    @Test
    fun aReportTheServerRefusesHoldsNothingUp() =
        runBlocking<Unit> {
            Reports.add(book(0), 0, 70_000, 0f, 1f)
            Reports.add(book(1), 80_000, 150_000, 0f, 1f)
            var n = 0
            instead["/reading-sessions"] = {
                MockResponse(code = if (n++ == 0) 404 else 200, body = "{}")
            }
            Reports.send(api)
            assertEquals(2, n)
            assertTrue(Reports.waiting().isEmpty())
        }
}
