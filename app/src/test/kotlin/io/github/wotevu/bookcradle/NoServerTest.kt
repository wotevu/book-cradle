package io.github.wotevu.bookcradle

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.library.*
import io.github.wotevu.bookcradle.reader.ReaderActivity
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
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

/**
 * The app without a server: the way past the sign-in, what is left then, and that nobody is asked
 * anything. Also what becomes of files that are gone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class NoServerTest {
    @get:org.junit.Rule val screen = androidx.compose.ui.test.junit4.createEmptyComposeRule()
    private val p by lazy { Pressing(screen) }
    private val app
        get() = RuntimeEnvironment.getApplication()

    private val server = MockWebServer()
    private val paths = CopyOnWriteArrayList<String>()
    @Volatile private var refuse = false
    private lateinit var api: Api
    private lateinit var root: File
    private val storages = LocalFiles.storages
    private val allowed = LocalFiles.allowed
    private val open = ArrayList<ActivityController<*>>()

    @Before
    fun before() {
        Keep.plain = true
        Work.start = { runBlocking { it() } }
        Work.toScreen = { it() }
        S.chaptersAtNew.set(false)
        Library.listeners.clear()
        Stats.clear()
        val epub = MadeEpub.zip(MadeEpub.novel("The Lantern Keeper", 5))
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val p = request.url.encodedPath
                    paths += p
                    return when {
                        refuse -> MockResponse(code = 401)
                        p.endsWith("/login") ->
                            MockResponse(body = """{"accessToken":"a2","refreshToken":"b2"}""")
                        p.endsWith("/download") ->
                            MockResponse.Builder().body(Buffer().write(epub)).build()
                        p.endsWith("/books") ->
                            MockResponse(body = JSONArray(List(6) { Made.book(it) }).toString())
                        p.matches(Regex(".*/books/1\\d\\d")) ->
                            MockResponse(body = Made.book(p.takeLast(2).toInt()).toString())
                        p.endsWith("/shelves") ||
                            p.endsWith("/export") ||
                            "/annotations/" in p ||
                            "/bookmarks/" in p -> MockResponse(body = "[]")
                        "/media/" in p -> MockResponse(code = 404)
                        else -> MockResponse(body = "{}")
                    }
                }
            }
        server.start()
        api = Api(server.url("/").toString())
        // The address of a server that was used before is still known; the sign-in is not.
        Keep.server = api.server.trimEnd('/')
        Keep.user = "reader"
        LocalFiles.allowed = { true }
        @Suppress("DEPRECATION") run { root = android.os.Environment.getExternalStorageDirectory() }
        LocalFiles.storages = { listOf(Storage("Phone storage", root)) }
    }

    @After
    fun after() {
        open.forEach { it.pause().stop().destroy() }
        Session.open = null
        LocalFiles.storages = storages
        LocalFiles.allowed = allowed
        server.close()
        Keep.forget()
        Keep.server = ""
        Keep.plain = false
    }

    private fun signedIn() {
        Keep.access = "a"
        Keep.refresh = "b"
        Stores.library(List(6) { Made.book(it) })
    }

    private fun epub(path: String, title: String = "Clockwork Harbor") =
        MadeEpub.write(File(root, path), MadeEpub.novel(title))

    private fun idle(ms: Long = 600) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)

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

    private fun press(from: Sequence<View>, name: String) {
        generateSequence(
                from.toList().last {
                    it.contentDescription?.toString() == name ||
                        (it as? TextView)?.text?.toString() == name
                }
            ) {
                it.parent as? View
            }
            .first { it.hasOnClickListeners() }
            .performClick()
        idle()
    }

    private fun tap(a: Activity, name: String) = press(shown(a), name)

    private val popup
        get() = shadowOf(app).latestPopupWindow.contentView

    private fun menu() = all(popup).filterIsInstance<TextView>().map { it.text.toString() }.toList()

    private val dialog
        get() = ShadowDialog.getLatestDialog().window!!.decorView

    private fun dialogText() =
        all(dialog).filterIsInstance<TextView>().joinToString("\n") { it.text }

    private fun shot(a: Activity, name: String) {
        idle()
        val v = a.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        Made.save(b, name)
    }

    private val servers =
        listOf(
            "My Shelf",
            "My Favorites",
            "Folders",
            "Shelves",
            "Books On Shelf",
            "No shelves yet",
        )

    // ---- The way past the sign-in

    // ---- In and out

    // ---- Files that are gone

    @Test
    fun anOpenBookIsNotTakenAway() =
        runBlocking<Unit> {
            val f = epub("Download/a.epub")
            epub("Download/other.epub")
            val id = Files.book(f).id
            Session.open = Opening.open(id, null)
            f.delete()
            assertEquals(emptyList<Long>(), LocalFiles.tidy())
            Session.open = null
            assertEquals(listOf(id), LocalFiles.tidy())
        }
}
