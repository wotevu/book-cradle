package io.github.wotevu.bookcradle

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.graphics.ColorUtils
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.library.*
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.look.DayNight
import io.github.wotevu.bookcradle.reader.ReaderActivity
import io.github.wotevu.bookcradle.reader.Speaker
import io.github.wotevu.bookcradle.reader.menu.sheet
import io.github.wotevu.bookcradle.reader.menu.tell
import io.github.wotevu.bookcradle.shell.ShellActivity
import io.github.wotevu.bookcradle.ui.Gate
import io.github.wotevu.bookcradle.ui.Screen
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * The small windows that can come up on any screen: sending, "Open with", the lock, and what lies
 * on the page of a book.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class WindowsTest {
    @get:Rule val screen = createEmptyComposeRule()
    private val p by lazy { Pressing(screen) }
    private val on by lazy { OpenReader(screen) }
    private val app
        get() = RuntimeEnvironment.getApplication()

    private val open = ArrayList<ActivityController<*>>()
    private var server: MockWebServer? = null
    private val asked = ArrayList<BiometricPrompt.AuthenticationCallback>()

    @Before
    fun before() {
        Shown.library()
        S.chaptersAtNew.set(false)
        S.remindAt.set(false)
        S.askBeforeSpeak.set(false)
        Gate.question = { _, answer -> asked += answer }
    }

    @After
    fun after() {
        S.askAtStart.set(false)
        Speaker.stop()
        Speaker.service = null
        Speaker.listeners.clear()
        on.close()
        open.asReversed().forEach { it.pause().stop().destroy() }
        server?.close()
        Gate.question = Gate::prompt
        Covers.source = null
        Session.open = null
        Keep.forget()
    }

    private fun <A : Activity> start(c: ActivityController<A>): A {
        open += c
        return c.setup().get().also { p.idle() }
    }

    private fun frame() = start(Robolectric.buildActivity(ShellActivity::class.java))

    private fun reader(): ReaderActivity =
        on.open(Shown.OPEN).also {
            on.goTo(4)
        }

    private fun back(a: Screen) {
        a.onBackPressedDispatcher.onBackPressed()
        p.idle()
    }

    private fun picture(a: Activity): Bitmap {
        val v = a.window.decorView
        return Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also {
            v.draw(Canvas(it))
        }
    }

    private fun shot(a: Activity, name: String) {
        p.idle(300)
        Made.save(picture(a), "app-$name")
    }

    private fun paper() {
        DayNight.choose(AppThemes.paper)
        Themes.apply(Themes.DAY)
        p.idle()
    }

    private fun intent(a: Activity) = shadowOf(a).nextStartedActivity

    private fun none(a: Activity) {
        while (intent(a) != null) Unit
    }

    private fun file(name: String) = File(app.cacheDir, name).apply { writeBytes(ByteArray(5000)) }

    private fun answering(answer: (Int) -> MockResponse): Api {
        var n = 0
        server =
            MockWebServer().apply {
                dispatcher =
                    object : Dispatcher() {
                        override fun dispatch(request: RecordedRequest): MockResponse = answer(n++)
                    }
                start()
            }
        Keep.server = server!!.url("/").toString().trimEnd('/')
        return Api(Keep.server)
    }

    // ---- Sending

    @Test
    fun sendingNeedsAServer() {
        val a = frame()
        none(a)
        Sending(a, null, listOf(file("One.epub"))) { fail() }.start()
        p.idle()
        shot(a, "need-server")
        p.press("Cancel")
        assertFalse(a.covered)
        assertNull(intent(a))
        Sending(a, null, listOf(file("One.epub"))) { fail() }.start()
        p.press("Sign in")
        assertFalse(a.covered)
        intent(a).let {
            assertEquals(ShellActivity::class.java.name, it.component!!.className)
            assertEquals("sign-in", it.getStringExtra("route"))
        }
        paper()
        Sending(a, null, listOf(file("One.epub"))) { fail() }.start()
        shot(a, "need-server-paper")
    }

    @Test
    fun onlyItsButtonStopsTheSending() {
        val a = frame()
        val there = CountDownLatch(1)
        val on = CountDownLatch(1)
        val over = CountDownLatch(1)
        val api = answering {
            there.countDown()
            on.await(20, TimeUnit.SECONDS)
            MockResponse(body = "{}")
        }
        val screenHandler = android.os.Handler(android.os.Looper.getMainLooper())
        Work.toScreen = { screenHandler.post(it) }
        Work.start = { r ->
            thread {
                runBlocking { r() }
                over.countDown()
            }
        }
        Sending(a, api, listOf(file("One.epub"), file("Two.epub"))) { fail("$it") }.start()
        assertTrue(there.await(20, TimeUnit.SECONDS))
        p.idle()
        assertTrue(p.shows("One.epub") && p.shows("1 of 2 · Waiting for the server"))
        back(a)
        assertTrue("Back leaves it alone", p.shows("One.epub"))
        a.root.getChildAt(a.root.childCount - 2).performClick()
        assertTrue("so does a touch beside it", p.shows("One.epub"))
        p.press("Cancel")
        assertFalse(a.covered)
        on.countDown()
        assertTrue(over.await(20, TimeUnit.SECONDS))
        p.idle()
        assertFalse(a.covered)
        assertEquals("Nothing was uploaded", ShadowToast.getTextOfLatestToast())
        assertEquals(1, server!!.requestCount)
    }

    @Test
    fun howTheSendingWent() {
        val a = frame()
        val api = answering {
            if (it == 1) MockResponse(code = 413, body = """{"message":"Too large"}""")
            else MockResponse(body = "{}")
        }
        Sending(a, api, listOf(file("One.epub"), file("Two.epub"), file("Three.epub"))) {
                fail("$it")
            }
            .start()
        assertTrue(p.has("2 files are in BookDrop"))
        assertTrue(p.has("“Two.epub” wasn’t uploaded: Too large"))
        shot(a, "sent")
        p.press("OK")
        assertFalse(a.covered)
        Sending(a, api, listOf(file("One.epub"))) { fail("$it") }.start()
        assertTrue(p.has("“One.epub” is in BookDrop"))
        back(a)
        assertFalse(a.covered)
        // Nobody answers: said once, and the rest is not tried.
        server!!.close()
        Sending(a, api, listOf(file("One.epub"), file("Two.epub"), file("Three.epub"))) {
                fail("$it")
            }
            .start()
        assertTrue(p.has("“One.epub” wasn’t uploaded: Can’t reach the server"))
        assertTrue(p.has("2 more weren’t uploaded."))
        paper()
        shot(a, "sent-paper")
    }

    @Test
    fun picturesOfTheSending() {
        val a = frame()
        val now =
            MutableStateFlow(
                SendState("Tales of the Harbor 03 - Salt and Starlight.epub", 2, 5, 40)
            )
        a.sheet(firm = true) { SendSheet(now) { close() } }
        shot(a, "sending")
        assertTrue(p.shows("2 of 5 · 40%"))
        now.value = SendState("One.epub", 1, 1, 7)
        assertTrue(p.shows("7%"))
        paper()
        shot(a, "sending-paper")
    }

    // ---- "Open with"

    @Test
    fun openWith() {
        Work.start = {} // the file never arrives
        val i =
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(Uri.parse("content://other.app/x"), "application/epub+zip")
        val w = start(Robolectric.buildActivity(OpenFile::class.java, i))
        assertTrue(p.shows("Opening the book…"))
        shot(w, "open-with")
        DayNight.choose(AppThemes.paper)
        shot(w, "open-with-paper")
        DayNight.choose(AppThemes.night)
        assertFalse(w.isFinishing)
        open.removeAt(open.size - 1).pause().stop().destroy()
        Work.start = { runBlocking { it() } }
        shadowOf(app.contentResolver).registerInputStreamSupplier(
            Uri.parse("content://other.app/x")
        ) {
            ByteArrayInputStream("only words".toByteArray())
        }
        val a = start(Robolectric.buildActivity(OpenFile::class.java, i))
        assertTrue(
            p.shows("Couldn’t open this book") && p.has("This is not a book the app can open")
        )
        assertNull(intent(a))
        shot(a, "open-failed")
        DayNight.choose(AppThemes.paper)
        shot(a, "open-failed-paper")
        assertFalse(a.isFinishing)
        p.press("Close")
        assertTrue(a.isFinishing)
    }

    // ---- The lock

    private fun locked() = p.shows("Book Cradle is locked")

    @Test
    fun whatUnlocks() {
        val a = frame()
        assertFalse(locked())
        assertTrue(asked.isEmpty())
        val c = open.last()
        fun away(ms: Long) {
            c.pause().stop()
            SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + ms)
            c.restart().resume()
            p.idle()
        }
        S.askAtStart.set(true)
        away(70_000)
        assertTrue(locked())
        assertEquals("asked at once", 1, asked.size)
        asked.last().onAuthenticationError(BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED, "")
        assertTrue("given up is not a yes", locked())
        asked.last().onAuthenticationFailed()
        assertTrue(locked())
        p.press("Unlock")
        assertEquals(2, asked.size)
        assertTrue(locked())
        asked.last().onAuthenticationSucceeded(null)
        assertFalse(locked())
        away(5_000)
        assertFalse("a short way out", locked())
        away(70_000)
        assertTrue(locked())
        assertEquals(3, asked.size)
        // Away and back while locked: asked anew. A phone without a lock has nothing to ask for.
        away(1_000)
        assertTrue(locked())
        assertEquals(4, asked.size)
        asked.last().onAuthenticationError(BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL, "")
        assertFalse(locked())
        assertFalse(a.isFinishing)
    }

    @Test
    fun theLockCoversEverythingInEveryTheme() {
        val a = frame()
        val c = open.last()
        a.tell("A title", "Words that nobody may see")
        p.idle()
        S.askAtStart.set(true)
        c.pause().stop()
        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 70_000)
        c.restart().resume()
        p.idle()
        a.tell("Another", "That came later")
        assertTrue(locked())
        for (t in AppThemes.all) {
            DayNight.choose(t)
            p.idle()
            val b = picture(a)
            val bg = AppThemes.palette().bg.toArgb()
            for (y in listOf(3, b.height / 8, b.height * 7 / 8, b.height - 4)) for (x in
                0 until b.width step 7) assertEquals("${t.id} at $x, $y", bg, b.getPixel(x, y))
            if (t === AppThemes.night) shot(a, "locked")
            if (t === AppThemes.paper) shot(a, "locked-paper")
        }
        S.eink.set(true)
        p.idle()
        assertEquals(AppThemes.palette().bg.toArgb(), picture(a).getPixel(3, 3))
        S.eink.set(false)
        // A touch on the lock never reaches what is under it.
        var hit = false
        a.root.getChildAt(0).setOnTouchListener { _, _ ->
            hit = true
            true
        }
        touch(a.root, a.root.width / 2f, a.root.height - 60f)
        assertFalse(hit)
        assertTrue(a.covered)
        // Back belongs to the screen below, as ever.
        back(a)
        back(a)
        assertFalse(a.covered)
        assertTrue(locked())
    }

    private fun touch(v: View, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        for (k in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) MotionEvent.obtain(
                t,
                t + 20,
                k,
                x,
                y,
                0,
            )
            .let {
                v.dispatchTouchEvent(it)
                it.recycle()
            }
        p.idle()
    }

    // ---- On the page of a book

    @Test
    fun theHint() {
        val a = reader()
        val r = on.r
        r.fontSize(1f)
        on.pass(100)
        assertTrue(p.shows("Size ${S.fontSize()}"))
        shot(a, "page-hint")
        on.pass(1500)
        assertFalse("it goes by itself", p.shows("Size ${S.fontSize()}"))
        r.fontSize(1f)
        r.brightness(.5f)
        on.pass(100)
        assertTrue(p.shows("Brightness ${S.brightness()}%"))
        // Touches go through it.
        on.tap(a.root.width / 2f, a.root.height / 2f)
        on.pass(300)
        assertNotNull(r.menu)
    }

    @Test
    fun backToTheResults() {
        val a = reader()
        val r = on.r
        r.search("lantern")
        p.idle()
        val f = r.results!!
        fun first() {
            f.open(f.hits.first())
            on.settle()
        }
        first()
        assertTrue(p.shows("Back to results"))
        assertNotNull(r.page.found)
        shot(a, "back-to-results")
        p.press("Close")
        assertFalse(p.shows("Back to results"))
        assertNull(r.page.found)
        assertFalse(a.covered)
        first()
        p.press("Back to results")
        assertTrue(a.covered)
        assertSame(f, r.results)
        assertNull(r.page.found)
    }

    @Test
    fun theVoiceButton() {
        val a = reader()
        a.act(Act.SPEAK)
        p.idle(200)
        assertTrue(p.shows("Speed"))
        p.idle(5000)
        assertTrue(p.shows("Show the read-aloud panel"))
        shot(a, "voice-button")
        paper()
        shot(a, "voice-button-paper")
        p.press("Show the read-aloud panel")
        assertTrue(p.shows("Speed"))
        assertFalse(p.shows("Show the read-aloud panel"))
    }

    /**
     * Whatever the page looks like and whichever theme the app has, the words on it can be read.
     */
    @Test
    fun colorsOnEveryPage() {
        for (t in AppThemes.all) for (page in Themes.list()) {
            val q =
                t.palette.onPage(
                    androidx.compose.ui.graphics.Color(page.back),
                    androidx.compose.ui.graphics.Color(page.text),
                )
            for (c in listOf(q.text, q.soft, q.accent)) assertTrue(
                "${t.id} on ${page.name}",
                ColorUtils.calculateContrast(c.toArgb(), q.card.toArgb()) >= 4.5,
            )
        }
    }

    // ---- Messages

    @Test
    fun whatADownloadSays() {
        val a = frame()
        val l = Library.books.take(3)
        fun said() = ShadowToast.getTextOfLatestToast()
        Work.start = {}
        Downloads.start(a, l.take(1))
        assertEquals("Downloading “${l[0].title}”", said())
        Downloads.start(a, l)
        assertEquals("Downloading 3 books", said())
        Downloads.start(a, emptyList())
        assertEquals("These books are already on this phone", said())
    }
}
