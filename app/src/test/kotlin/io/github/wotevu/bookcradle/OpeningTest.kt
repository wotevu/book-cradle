package io.github.wotevu.bookcradle

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.reader.ReaderActivity
import io.github.wotevu.bookcradle.shell.ShellActivity
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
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
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * Books opened from a file, from a stored copy and from the server, up to the page on the screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class OpeningTest {
    private val app
        get() = RuntimeEnvironment.getApplication()

    private val server = MockWebServer()
    private val paths = CopyOnWriteArrayList<String>()
    private val questions = CopyOnWriteArrayList<String?>()
    private var files = MadeEpub.novel("The Lantern Keeper", 5)
    private var said = Made.book(0)
    /** What the server sends as the file of a book, if not an EPUB of [files]. */
    @Volatile private var whole: ByteArray? = null
    @Volatile private var silent = false
    private lateinit var api: Api

    @Before
    fun before() {
        // Library pages of other tests in this process still listen, and would ask this server for
        // covers.
        Library.listeners.clear()
        Keep.plain = true
        Work.start = { runBlocking { it() } }
        Work.toScreen = { it() }
        S.chaptersAtNew.set(false)
        // Library pages that other tests left behind would draw their covers from the server of
        // this one.
        Library.listeners.clear()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val p = request.url.encodedPath
                    paths += p
                    questions += request.url.encodedQuery
                    if (silent) Thread.sleep(1500)
                    return when {
                        p.endsWith("/download") ->
                            MockResponse.Builder()
                                .body(Buffer().write(whole ?: MadeEpub.zip(files)))
                                .build()
                        p.endsWith("/info") ->
                            MockResponse(
                                body =
                                    MadeEpub.info(
                                            "",
                                            listOf(
                                                Triple("toc.ncx", "application/x-dtbncx+xml", 9)
                                            ) +
                                                List(5) {
                                                    Triple(
                                                        "t/c$it.xhtml",
                                                        Epub.XHTML,
                                                        files["t/c$it.xhtml"]
                                                            .toString()
                                                            .toByteArray()
                                                            .size,
                                                    )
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
                        p.endsWith("/books/100") -> MockResponse(body = said.toString())
                        "/annotations/" in p || "/bookmarks/" in p -> MockResponse(body = "[]")
                        else -> MockResponse(body = "{}")
                    }
                }
            }
        server.start()
        api = Api(server.url("/").toString())
        signIn()
        Stores.library(List(3) { Made.book(it) })
    }

    @After
    fun after() {
        Session.open = null
        Opening.patience = 3000
        server.close()
        Keep.plain = false
    }

    private fun signIn() {
        Keep.server = api.server
        Keep.access = "a"
        Keep.refresh = "b"
    }

    private fun mine(
        name: String = "Clockwork Harbor.epub",
        m: Map<String, Any> = MadeEpub.novel("Clockwork Harbor"),
    ) = MadeEpub.write(File(app.getExternalFilesDir(null), name), m)

    private fun reader(id: Long) =
        Robolectric.buildActivity(
                ReaderActivity::class.java,
                Intent(app, ReaderActivity::class.java).putExtra("book", id),
            )
            .setup()
            .also { it.get().settle() }

    private fun shot(a: ReaderActivity, name: String) {
        ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS)
        val v = a.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        Made.save(b, name)
    }

    @Test
    fun aFileOfThePhone() =
        runBlocking<Unit> {
            Keep.forget() // no server at all
            val b = Files.book(mine())
            assertEquals(-1L, b.id)
            assertEquals("Clockwork Harbor", b.title)
            assertEquals(listOf("Mira Holt"), b.authors)
            assertTrue(b.readable)
            assertArrayEquals(Made.picture(1), File(Files.row(b.id)!!.cover).readBytes())
            val c = reader(b.id)
            val a = c.get()
            shot(a, "open-file")
            assertEquals("t/c0.xhtml", Session.open!!.contents.spine[a.page.index].href)
            assertTrue(a.page.page!!.chapter.text.contains("The lamps along the harbor"))
            a.act(Act.NEXT_CHAPTER)
            ShadowLooper.idleMainLooper(6, TimeUnit.SECONDS)
            assertEquals(1, a.page.index)
            assertTrue(Session.open!!.picture("img/map.png").isNotEmpty())
            val at = Places.of(-1)!!
            assertEquals(1, at.spine)
            assertTrue(at.sent)
            assertEquals(at.percent, Files.row(-1)!!.percent, 0f)
            assertTrue(Files.row(-1)!!.lastRead > 0)
            c.pause().stop().destroy()
            Session.open = null
            // After a restart of the app the book is where it was.
            Stores.restart()
            assertEquals(1, reader(-1).get().page.index)
            assertEquals(at.percent, Files.row(-1)!!.toBook().percent, 0f)
            assertEquals(emptyList<String>(), paths.toList())
        }

    @Test
    fun aStoredBookWithTheServerSwitchedOff() =
        runBlocking<Unit> {
            Copies.fetch(api, Library.find(100)!!, kept = true)
            server.close()
            val a = reader(100).get()
            shot(a, "open-stored")
            assertEquals("The Lantern Keeper", Session.open!!.book.title)
            assertTrue(a.page.page!!.chapter.text.isNotEmpty())
            assertTrue(Copies.row(100)!!.opened > 0)
            // Reading goes on; the place waits on the phone until the server is back.
            val from = a.page.index
            a.act(Act.NEXT_CHAPTER)
            ShadowLooper.idleMainLooper(6, TimeUnit.SECONDS)
            assertEquals(from + 1, a.page.index)
            assertEquals(from + 1, Places.unsent()[100]!!.spine)
            Session.open = null
            assertEquals(from + 1, reader(100).get().page.index)
        }

    @Test
    fun aStoredBookWithoutASignIn() =
        runBlocking<Unit> {
            Copies.fetch(api, Library.find(100)!!, kept = false)
            Keep.forget()
            Library.clear()
            assertTrue(Opening.here(100))
            assertFalse(Opening.here(101))
            val s = Opening.open(100, null)
            assertEquals("The Lantern Keeper", s.book.title)
            assertTrue(s.load(0).text.isNotEmpty())
            assertThrows(SignedOut::class.java) { Opening.open(101, null) }
            // The reader has nothing to show for the other one.
            val a = reader(101).get()
            assertTrue(a.isFinishing)
            assertEquals(
                ShellActivity::class.java.name,
                shadowOf(a).nextStartedActivity.component!!.className,
            )
        }

    @Test
    fun anEpubBesideAnotherMainFile() =
        runBlocking<Unit> {
            val epub = said.getJSONObject("primaryFile")
            val main = JSONObject().put("id", 7).put("bookType", "MOBI").put("fileName", "a.mobi")
            val other = JSONObject().put("id", 9000).put("bookType", "EPUB")
            said.put("primaryFile", main).put("alternativeFormats", JSONArray(listOf(other, epub)))
            assertEquals(1, Library.read(JSONArray(listOf(said)).toString()).size)
            val alone = JSONObject(said.toString()).put("alternativeFormats", JSONArray())
            assertEquals(1, Library.read(JSONArray(listOf(alone)).toString()).size)
            alone.getJSONObject("primaryFile").put("bookType", "PDF")
            assertEquals(0, Library.read(JSONArray(listOf(alone)).toString()).size)
            // From the server: every question names the format, or it would open the main file.
            val s = Opening.open(100, api)
            assertEquals(epub.getLong("id"), s.book.fileId)
            assertTrue(s.load(0).text.isNotEmpty())
            val asked = paths.zip(questions).filter { "/epub/" in it.first }
            assertTrue(asked.size > 1)
            assertTrue(asked.toString(), asked.all { it.second == "bookType=EPUB" })
            // Downloaded: the file itself, not the main one.
            paths.clear()
            Copies.fetch(api, s.book, kept = true)
            assertEquals(
                listOf("/api/v1/books/100/files/${epub.getLong("id")}/download"),
                paths.filter { it.endsWith("/download") },
            )
            assertEquals("The Lantern Keeper", Opening.open(100, null).book.title)
        }

    /** The server hands out only EPUBs chapter by chapter; others come as a whole. */
    @Test
    fun aBookOfAnotherKind() =
        runBlocking<Unit> {
            val fb2 =
                "<FictionBook><description><title-info><book-title>x</book-title></title-info></description>" +
                    "<body><section><title><p>One</p></title><p>The lamps went out.</p></section>" +
                    "<section><p>A door opened.</p></section></body></FictionBook>"
            whole = fb2.toByteArray()
            said.getJSONObject("primaryFile").put("bookType", "FB2").put("fileName", "a.fb2")
            val s = Opening.open(100, api)
            assertEquals(2, s.contents.spine.size)
            assertTrue("The lamps went out." in s.load(0).text)
            assertFalse(paths.any { "/epub/" in it })
            // It is in the cache now and opens without the server, and is handed on as it came.
            val row = Copies.row(100)!!
            assertFalse(row.kept)
            assertEquals("100.fb2", row.name)
            assertEquals(fb2, File(Copies.original(100)!!.toString()).readText())
            paths.clear()
            Opening.open(100, null)
            assertEquals(emptyList<String>(), paths.toList())
            // Another format on the server now: the old file goes.
            whole = null
            said.getJSONObject("primaryFile").put("bookType", "EPUB").put("id", 77)
            Copies.fetch(api, Book(said), kept = false)
            assertEquals("100.epub", Copies.row(100)!!.name)
            assertEquals(
                listOf("100.epub"),
                File(Copies.original(100)!!.toString()).parentFile!!.list()!!.toList(),
            )
            // Damaged on the way: said, and not kept.
            Copies.drop(100)
            whole = "no book".toByteArray()
            said.getJSONObject("primaryFile").put("bookType", "MOBI").put("id", 78)
            assertThrows(BadBook::class.java) { runBlocking { Opening.open(100, api) } }
            assertFalse(Copies.has(100))
        }

    @Test
    fun theSamePlaceBothWays() =
        runBlocking<Unit> {
            val streamed = Opening.open(100, api)
            assertTrue(paths.any { it.endsWith("/info") })
            Copies.fetch(api, Library.find(100)!!, kept = true)
            val c = streamed.load(2)
            paths.clear()
            val stored = Opening.open(100, api)
            assertEquals(
                streamed.contents.spine.map { it.href to it.size },
                stored.contents.spine.map { it.href to it.size },
            )
            assertEquals(
                streamed.contents.toc.map { it.title },
                stored.contents.toc.map { it.title },
            )
            val (p, at) = c.toBook(700)
            val cfi = Cfi.write(2, c.paragraphs, p, at)
            assertEquals(p to at, Cfi.find(cfi, stored.load(2).paragraphs))
            assertEquals(c.text.toString(), stored.load(2).text.toString())
            assertEquals(streamed.percent(2, .5f), stored.percent(2, .5f), 0f)
            // Nothing but the book's record came from the server, and the place goes there.
            assertEquals(listOf("/api/v1/books/100"), paths.toList())
            stored.moved(c, 0, 40f)
            stored.moved(c, 700, 41f)
            stored.send()
            assertEquals("/api/v1/books/progress", paths.last())
            assertTrue(Places.of(100)!!.sent)
            assertThrows(ServerError::class.java) { stored.picture("img/none.png") }
        }

    @Test
    fun theNewestPlaceWins() =
        runBlocking<Unit> {
            Copies.fetch(api, Library.find(100)!!, kept = true)
            // Read and sent after the book list was last asked for.
            val c = Opening.open(100, null).load(3)
            val mine =
                Place(
                    3,
                    0,
                    70f,
                    Cfi.write(3, c.paragraphs, 0, 0),
                    "t/c3.xhtml",
                    Library.find(100)!!.lastRead + 1000,
                    true,
                )
            Places.keep(100, mine)
            assertEquals(3, Opening.open(100, null).start().first)
            // The server answers and knows of a later place from another device.
            said =
                Made.book(0)
                    .put("lastReadTime", "2026-12-30T20:00:00Z")
                    .put(
                        "epubProgress",
                        JSONObject()
                            .put("percentage", 30)
                            .put("cfi", Cfi.write(1, c.paragraphs, 0, 0))
                            .put("href", "t/c1.xhtml"),
                    )
            assertEquals(1, Opening.open(100, api).start().first)
        }

    /** The web reader counts a cover outside the run of the book too. */
    @Test
    fun aPageOutsideTheBookCountsInPlaces() =
        runBlocking<Unit> {
            files = files.mapValues { (name, x) ->
                if (name != "content.opf") x
                else "$x".replace("idref=\"c0\"", "idref=\"c0\" linear=\"no\"")
            }
            Copies.fetch(api, Library.find(100)!!, kept = true)
            val s = Opening.open(100, api)
            assertEquals("t/c1.xhtml", s.contents.spine[0].href)
            // Its second page, and the one after that.
            val c = s.load(0)
            assertTrue(s.cfi(c, 0, 0).startsWith("epubcfi(/6/4!"))
            assertEquals(1, s.contents.chapter("epubcfi(/6/6!/4/2/1:0)"))
            assertNull(s.contents.chapter("epubcfi(/6/2!/4/2/1:0)"))
            said =
                Made.book(0)
                    .put("lastReadTime", "2026-12-30T20:00:00Z")
                    .put(
                        "epubProgress",
                        JSONObject().put("percentage", 30).put("cfi", "epubcfi(/6/8!/4/2/1:0)"),
                    )
            assertEquals(2, Opening.open(100, api).start().first)
        }

    @Test
    fun aReplacedFileIsStreamed() =
        runBlocking<Unit> {
            Copies.fetch(api, Library.find(100)!!, kept = true)
            paths.clear()
            said = Made.book(0).also { it.getJSONObject("primaryFile").put("fileSizeKb", 1) }
            assertEquals(5, Opening.open(100, api).count)
            assertTrue(paths.any { it.endsWith("/info") })
            // Another book under the same number, as on another server, is not taken for this one.
            Library.replace(
                Book(Made.book(0).also { it.getJSONObject("primaryFile").put("id", 9) })
            )
            assertThrows(SignedOut::class.java) { Opening.open(100, null) }
        }

    @Test
    fun aServerThatDoesNotAnswerIsNotWaitedFor() =
        runBlocking<Unit> {
            Copies.fetch(api, Library.find(100)!!, kept = true)
            silent = true
            Opening.patience = 200
            val from = System.nanoTime()
            val s = Opening.open(100, api)
            assertTrue((System.nanoTime() - from) / 1_000_000 < 1200)
            assertEquals(5, s.count)
            Thread.sleep(1500)
            silent = false
        }

    @Test
    fun filesKeepTheirNumber() =
        runBlocking<Unit> {
            val f = mine()
            val b = Files.book(f)
            val cover = Files.row(b.id)!!.cover
            assertEquals(b.id, Files.book(f).id)
            assertEquals(1, Files.flow.value.size)
            Files.moved(b.id, 12f)
            Places.keep(b.id, Place(1, 5, 12f, "x", "t/c1.xhtml", 1, true))
            // Replaced by a new edition.
            MadeEpub.write(f, MadeEpub.novel("Clockwork Harbor, Second Edition", 6))
            f.setLastModified(5_000_000)
            val n = Files.book(f)
            assertEquals(b.id, n.id)
            assertEquals("Clockwork Harbor, Second Edition", n.title)
            assertEquals(12f, n.percent, 0f)
            assertFalse(File(cover).exists())
            assertTrue(File(Files.row(n.id)!!.cover).exists())
            val other = Files.book(mine("b.epub", MadeEpub.novel("Salt")))
            assertEquals(-2L, other.id)
            assertThrows(BadBook::class.java) { Files.book(mine("c.epub", mapOf("a" to "b"))) }
            Files.drop(other.id)
            Stores.restart()
            assertEquals(listOf(-1L), Files.flow.value.map { it.book })
            assertEquals(n.title, Files.row(-1)!!.title)
            assertEquals(-3L, Files.book(File(app.getExternalFilesDir(null), "b.epub")).id)
            f.delete()
            assertTrue(
                assertThrows(ServerError::class.java) { Opening.open(-1, null) }
                    .message!!
                    .startsWith("The file is no longer where it was")
            )
        }
}
