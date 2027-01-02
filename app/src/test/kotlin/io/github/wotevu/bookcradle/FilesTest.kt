package io.github.wotevu.bookcradle

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.FileProvider
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.library.*
import io.github.wotevu.bookcradle.reader.ReaderActivity
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Path.Companion.toOkioPath
import okio.source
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

/**
 * "My Files" and everything a book of this phone needs elsewhere: the page, the reader, marks,
 * statistics, "Open with", sending and deleting.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class FilesTest {
    @get:org.junit.Rule val screen = androidx.compose.ui.test.junit4.createEmptyComposeRule()
    private val p by lazy { Pressing(screen) }
    private val app
        get() = RuntimeEnvironment.getApplication()

    private val server = MockWebServer()
    private val paths = CopyOnWriteArrayList<String>()
    private val sent = CopyOnWriteArrayList<RecordedRequest>()
    @Volatile private var full = false
    private lateinit var root: File
    private val storages = LocalFiles.storages
    private val open = ArrayList<ActivityController<*>>()

    @Before
    fun before() {
        Keep.plain = true
        Work.start = { runBlocking { it() } }
        Work.toScreen = { it() }
        S.chaptersAtNew.set(false)
        S.eink.set(true)
        Library.listeners.clear()
        Stats.clear()
        // The provider remembers the folders of the test before.
        (FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.get(null)
                as MutableMap<*, *>)
            .clear()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val p = request.url.encodedPath
                    paths += p
                    return when {
                        p.endsWith("/bookdrop") -> {
                            sent += request
                            if (full && sent.size == 1)
                                MockResponse(code = 413, body = """{"message":"Too large"}""")
                            else MockResponse(body = "{}")
                        }
                        p.endsWith("/export") || p.endsWith("/shelves") -> MockResponse(body = "[]")
                        p.endsWith("/books") ->
                            MockResponse(body = JSONArray(List(3) { Made.book(it) }).toString())
                        else -> MockResponse(code = 404)
                    }
                }
            }
        server.start()
        Keep.server = server.url("/").toString().trimEnd('/')
        Keep.user = "reader"
        Keep.access = "a"
        Keep.refresh = "b"
        Stores.library(List(3) { Made.book(it) })
        LocalFiles.allowed = { true }
        @Suppress("DEPRECATION") run { root = android.os.Environment.getExternalStorageDirectory() }
        root.listFiles()?.forEach { it.deleteRecursively() }
        epub("Download/Clockwork Harbor.epub", MadeEpub.novel("Clockwork Harbor"), 5_000_000_000)
        text("Download/Volume 10.txt", 40, 3_000_000_000)
        text("Download/Volume 2.pdf", 90, 4_000_000_000)
        text("Download/.secret.epub", 5, 1)
        text("Download/picture.jpg", 5, 1)
        text("Download/Old/one.md", 5, 1)
        text("Books/Salt.epub", 300, 1)
        text(".cache/x.epub", 3, 1)
        text("Download/.hidden/y.epub", 3, 1)
    }

    @After
    fun after() {
        open.forEach { it.pause().stop().destroy() }
        Session.open = null
        LocalFiles.allowed = { false }
        LocalFiles.storages = storages
        server.close()
        Keep.forget()
        Keep.server = ""
        Keep.plain = false
        // Whatever this test did: a book of the phone is none of the server's business.
        assertEquals(emptyList<String>(), paths.filter { Regex("/-\\d+(/|$)").containsMatchIn(it) })
    }

    private fun epub(path: String, m: Map<String, Any>, time: Long = 9_000_000_000) =
        MadeEpub.write(File(root, path), m).also { it.setLastModified(time) }

    private fun text(path: String, size: Int, time: Long) =
        File(root, path).apply {
            parentFile!!.mkdirs()
            writeText("x".repeat(size))
            setLastModified(time)
        }

    private val book
        get() = File(root, "Download/Clockwork Harbor.epub")

    private fun idle() = ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS)

    private fun <A : Activity> start(c: ActivityController<A>): A {
        open += c
        return c.setup().get().also { idle() }
    }

    private fun reader(id: Long) =
        start(
            Robolectric.buildActivity(
                ReaderActivity::class.java,
                Intent(app, ReaderActivity::class.java).putExtra("book", id),
            )
        )

    private fun close() {
        open.removeAt(open.size - 1).pause().stop().destroy()
        Session.open = null
    }

    private fun all(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(all(v.getChildAt(i)))
    }

    private fun seen(v: View): Sequence<View> = sequence {
        if (v.visibility != View.VISIBLE) return@sequence
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(seen(v.getChildAt(i)))
    }

    private fun shown(a: Activity) = seen(a.window.decorView)

    private fun texts(a: Activity) =
        shown(a).filterIsInstance<TextView>().map { it.text.toString() }.toList()

    private fun find(from: Sequence<View>, name: String) =
        generateSequence(
                from.first {
                    it.contentDescription?.toString() == name ||
                        (it as? TextView)?.text?.toString() == name
                }
            ) {
                it.parent as? View
            }
            .first { it.hasOnClickListeners() }

    private fun tap(a: Activity, name: String) {
        find(shown(a), name).performClick()
        idle()
    }

    private fun hold(a: Activity, name: String) {
        find(shown(a), name).performLongClick()
        idle()
    }

    private val popup
        get() = shadowOf(app).latestPopupWindow.contentView

    private fun choose(name: String) {
        find(all(popup), name).performClick()
        idle()
    }

    private fun menu() = all(popup).filterIsInstance<TextView>().map { it.text.toString() }.toList()

    private val dialog
        get() = ShadowDialog.getLatestDialog().window!!.decorView

    private fun dialogText() =
        all(dialog).filterIsInstance<TextView>().joinToString("\n") { it.text }

    private fun press(name: String) {
        find(all(dialog).toList().asReversed().asSequence(), name).performClick()
        idle()
    }

    private val files =
        setOf(
            "Clockwork Harbor.epub",
            "Volume 10.txt",
            "Volume 2.pdf",
            "Old",
            "one.md",
            "Salt.epub",
            "Books",
            "Download",
            ".secret.epub",
            "picture.jpg",
            ".cache",
            ".hidden",
        )

    // ---- Folders

    private fun path(name: String) = File(root, name).toOkioPath()

    @Test
    fun whatIsListedAndInWhichOrder() {
        val l = LocalFiles.list(path("Download"))!!
        fun order(sort: Int, find: String = "") = LocalFiles.sorted(l, sort, find).map { it.name }
        assertEquals(
            listOf("Old", "Clockwork Harbor.epub", "Volume 2.pdf", "Volume 10.txt"),
            order(0),
        )
        assertEquals(
            listOf("Old", "Volume 10.txt", "Volume 2.pdf", "Clockwork Harbor.epub"),
            order(1),
        )
        assertEquals(
            listOf("Old", "Volume 10.txt", "Volume 2.pdf", "Clockwork Harbor.epub"),
            order(2),
        )
        assertEquals(
            listOf("Old", "Clockwork Harbor.epub", "Volume 2.pdf", "Volume 10.txt"),
            order(3),
        )
        assertEquals(
            listOf("Old", "Volume 10.txt", "Volume 2.pdf", "Clockwork Harbor.epub"),
            order(4),
        )
        assertEquals(
            listOf("Old", "Clockwork Harbor.epub", "Volume 2.pdf", "Volume 10.txt"),
            order(5),
        )
        assertEquals(listOf("Volume 2.pdf"), order(0, "volume PDF"))
        assertEquals(listOf("Old"), order(0, "old"))
        assertNull(LocalFiles.list(path("nowhere")))
        assertEquals(
            listOf(root.toOkioPath(), path("Download"), path("Download/Old")),
            LocalFiles.path(root.toOkioPath(), path("Download/Old")),
        )
    }

    // ---- Opening

    private fun handIn(u: Uri) =
        start(
            Robolectric.buildActivity(
                OpenFile::class.java,
                Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/epub+zip"),
            )
        )

    private fun address(name: String, bytes: ByteArray) =
        Uri.parse("content://other.app/$name").also { u ->
            shadowOf(app.contentResolver).registerInputStreamSupplier(u) {
                ByteArrayInputStream(bytes)
            }
        }

    @Test
    fun openWith() {
        val whole = MadeEpub.zip(MadeEpub.novel("Paper Dragons"))
        val a = handIn(address("downloads/17", whole))
        val i = shadowOf(a).nextStartedActivity
        assertTrue(a.isFinishing)
        assertEquals(ReaderActivity::class.java.name, i.component!!.className)
        assertTrue(i.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        val id = i.getLongExtra("book", 0)
        val f = File(Files.row(id)!!.path)
        assertTrue(LocalFiles.copied(f.toOkioPath()))
        assertEquals("17.epub", f.name)
        assertArrayEquals(whole, f.readBytes())
        assertEquals("Paper Dragons", Files.row(id)!!.title)
        // Handed in again under another address it is still the same book.
        assertEquals(
            id,
            shadowOf(handIn(address("mail/3", whole))).nextStartedActivity.getLongExtra("book", 0),
        )
        assertEquals(1, Files.flow.value.size)
        // A plain file is opened where it lies.
        val plain = shadowOf(handIn(Uri.fromFile(book))).nextStartedActivity.getLongExtra("book", 0)
        assertEquals(book.canonicalPath, Files.row(plain)!!.path)
        assertEquals(0, app.cacheDir.listFiles().orEmpty().count { it.name.startsWith("open") })
    }

    @Test
    fun openWithAnotherKind() {
        fun id(u: Uri, type: String) =
            Intent(Intent.ACTION_VIEW).setDataAndType(u, type).let { i ->
                shadowOf(start(Robolectric.buildActivity(OpenFile::class.java, i)))
                    .nextStartedActivity
                    .getLongExtra("book", 0)
            }
        val text = "Chapter 1\nThe lamps went out.\nChapter 2\nA door opened."
        val b = Files.row(id(address("Night Harbor.txt", text.toByteArray()), "text/plain"))!!
        assertEquals("Night Harbor", b.title)
        // Kept and handed on as it came; what is read is made from it.
        assertEquals(text, File(b.path).readText())
        assertEquals("TXT", b.toBook().fileType)
        assertTrue(b.toBook().readable)
        runBlocking {
            val s = Opening.open(b.book, null)
            assertEquals(listOf("Chapter 1", "Chapter 2"), s.contents.toc.map { it.title })
            assertTrue("The lamps went out." in s.load(0).text)
        }
        // A name that says nothing, and a type that does.
        val page = "<h1>A</h1><p>One.</p>".toByteArray()
        val row = Files.row(id(address("mail/4", page), "text/html"))!!
        assertEquals("4.html", File(row.path).name)
    }

    @Test
    fun openWithSomethingBad() {
        val a = handIn(address("x.epub", "no book at all, just words".toByteArray()))
        assertNull(shadowOf(a).nextStartedActivity)
        assertTrue(p.has("This is not a book the app can open, or it is damaged"))
        assertEquals(0, File(app.filesDir, "opened").listFiles().orEmpty().size)
        assertTrue(Files.flow.value.isEmpty())
        p.press("Close")
        assertTrue(a.isFinishing)
        close()
        shadowOf(app.contentResolver).registerInputStreamSupplier(
            Uri.parse("content://other.app/shut")
        ) {
            throw SecurityException("no")
        }
        handIn(Uri.parse("content://other.app/shut"))
        assertTrue(p.has("The other app didn’t allow access"))
        assertTrue(
            start(Robolectric.buildActivity(OpenFile::class.java, Intent(Intent.ACTION_VIEW)))
                .isFinishing
        )
    }

    @Test
    fun otherAppsFindUs() {
        fun ours(u: String, type: String?) =
            app.packageManager
                .queryIntentActivities(
                    Intent(Intent.ACTION_VIEW).addCategory(Intent.CATEGORY_DEFAULT).apply {
                        if (type == null) data = Uri.parse(u)
                        else setDataAndType(Uri.parse(u), type)
                    },
                    0,
                )
                .any { it.activityInfo.name == OpenFile::class.java.name }
        assertTrue(ours("content://downloads/all/12", "application/epub+zip"))
        assertTrue(
            ours("content://files/storage/My. Book. Vol. 2.epub", "application/octet-stream")
        )
        assertTrue(ours("content://files/a.epub", "application/zip"))
        for (n in listOf("mobi", "azw3", "prc", "fb2", "fb2.zip", "md")) assertTrue(
            n,
            ours("content://files/storage/My. Book.$n", "application/octet-stream"),
        )
        assertTrue(ours("content://downloads/all/12", "text/plain"))
        assertFalse(ours("content://files/a.zip", "application/zip"))
        assertFalse(ours("content://files/a.pdf", "application/pdf"))
        assertFalse(ours("content://downloads/all/12", "application/octet-stream"))
        assertFalse(ours("https://example.org/a.epub", "application/epub+zip"))
    }

    // ---- Like any other book

    @Test
    fun trialReadingKeepsNoMarks() =
        runBlocking<Unit> {
            val id = Files.book(book).id
            val s = Opening.open(id, null, trial = true)
            s.marks.addBookmark("epubcfi(/6/4!/4/2/1:0)", "Only a try") { throw it }
            assertEquals(1, s.marks.bookmarks.size)
            assertTrue(Marks.ofPhone().isEmpty())
        }

    // ---- The menu

    @Test
    fun progressOfSending() =
        runBlocking<Unit> {
            val f = File(root, "big.epub").apply { writeBytes(ByteArray(300_000)) }
            val heard = ArrayList<Long>()
            Api(Keep.server).addBook("a \"b\".epub", f.length(), { f.source() }) { have, all ->
                assertEquals(300_000L, all)
                heard += have
            }
            assertEquals(300_000L, heard.last())
            assertTrue(heard.size > 3)
            assertEquals(heard.sorted(), heard)
            assertTrue(
                String(sent.single().body!!.toByteArray(), Charsets.ISO_8859_1)
                    .contains("filename=\"a 'b'.epub\"")
            )
        }
}
