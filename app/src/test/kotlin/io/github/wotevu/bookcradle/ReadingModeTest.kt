package io.github.wotevu.bookcradle

import android.graphics.Bitmap
import android.view.MotionEvent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import io.github.wotevu.bookcradle.OpenReader.Companion.time
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.page.PageState
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Pages that follow the finger, in each reading mode, on the shared reading screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class ReadingModeTest {
    @get:Rule val screen = createEmptyComposeRule()
    private val on by lazy { OpenReader(screen) }
    private val v: PageState
        get() = on.page

    private fun idle(ms: Long = 900) = on.settle(ms)

    @Before
    fun before() {
        Shown.library()
        S.chaptersAtNew.set(false)
        S.remindAt.set(false)
        // A page on its way is looked at in between, so time only passes when a test says so.
        screen.mainClock.autoAdvance = false
        on.open(Shown.OPEN)
        on.goTo(4)
    }

    @After
    fun after() {
        on.close()
        Session.open = null
        Covers.source = null
        Keep.forget()
    }

    private fun send(act: Int, x: Float, y: Float) = on.send(act, x, y)

    /**
     * A finger from the middle, by these parts of the page, in ten steps of [step] ms. With [lift]
     * false it stays down.
     */
    private fun drag(dx: Float, dy: Float, step: Long = 16, lift: Boolean = true) {
        val x = v.width / 2f
        val y = v.height / 2f
        send(MotionEvent.ACTION_DOWN, x, y)
        for (i in 1..10) {
            time += step
            send(MotionEvent.ACTION_MOVE, x + dx * v.width * i / 10, y + dy * v.height * i / 10)
        }
        if (lift) {
            time += step
            send(MotionEvent.ACTION_UP, x + dx * v.width, y + dy * v.height)
            idle()
            time += 1000
        }
    }

    private fun seen() = on.shot()

    private fun differs(a: Bitmap, b: Bitmap): Boolean {
        for (y in 0 until a.height step 9) for (x in 0 until a.width step 7) if (
            abs((a.getPixel(x, y) and 255) - (b.getPixel(x, y) and 255)) > 24
        )
            return true
        return false
    }

    @Test
    fun eachModeTurnsItsOwnWay() {
        for ((m, dx) in
            listOf(ReadingMode.LEFT_TO_RIGHT to -.4f, ReadingMode.RIGHT_TO_LEFT to .4f)) for (k in
            ReadingMode.flips) {
            ReadingMode.now = m
            ReadingMode.flip = k
            idle()
            assertEquals(0, v.y)
            drag(dx, 0f)
            assertTrue("$m $k goes on", v.y > 0)
            drag(-dx, 0f)
            assertEquals("$m $k goes back", 0, v.y)
            drag(0f, -.4f)
            assertEquals("$m $k has no scrolling", 0, v.y)
        }
    }

    @Test
    fun thePageFollowsTheFinger() {
        for (m in listOf(ReadingMode.LEFT_TO_RIGHT, ReadingMode.RIGHT_TO_LEFT)) for (k in
            ReadingMode.flips - 0) {
            ReadingMode.now = m
            ReadingMode.flip = k
            idle()
            val rest = seen()
            val s = if (m == ReadingMode.LEFT_TO_RIGHT) -.25f else .25f
            drag(s, 0f, 60, lift = false)
            val level = seen()
            assertTrue("$m $k", differs(rest, level))
            assertEquals("nothing is turned yet", 0, v.y)
            time += 60
            send(MotionEvent.ACTION_MOVE, v.width * (.5f + s), v.height * .3f)
            val raised = seen()
            assertEquals(
                "only the curl goes up with the finger: $m $k",
                k == 1,
                differs(level, raised),
            )
            if (k == 1) Made.save(raised, "shared-curl-${m.name.lowercase()}")
            // Held still and let go before a third of the way: not meant.
            repeat(3) {
                time += 100
                send(MotionEvent.ACTION_MOVE, v.width * (.5f + s), v.height * .3f)
            }
            send(MotionEvent.ACTION_UP, v.width * (.5f + s), v.height * .3f)
            idle()
            time += 1000
            assertEquals("$m $k back again", 0, v.y)
            assertFalse(differs(rest, seen()))
        }
    }

    @Test
    fun aPageOnItsWayCanBeCaught() {
        ReadingMode.now = ReadingMode.LEFT_TO_RIGHT
        idle()
        val x = v.width * .5f
        val h = v.height * .6f
        send(MotionEvent.ACTION_DOWN, x, h)
        for (i in 1..5) {
            time += 16
            send(MotionEvent.ACTION_MOVE, x - v.width * .06f * i, h)
        }
        time += 16
        send(MotionEvent.ACTION_UP, x - v.width * .33f, h)
        on.pass(32)
        val far = v.y
        assertTrue("it goes on by itself", far > 0)
        time += 40
        send(MotionEvent.ACTION_DOWN, x, h)
        val held = seen()
        on.pass(300)
        assertFalse("it stands still under the finger", differs(held, seen()))
        for (i in 1..10) {
            time += 30
            send(MotionEvent.ACTION_MOVE, x + v.width * .03f * i, h)
        }
        assertTrue(differs(held, seen()))
        send(MotionEvent.ACTION_UP, x + v.width * .3f, h)
        idle()
        assertEquals("and was taken back", 0, v.y)
    }

    @Test
    fun overTheEdgeOfAChapter() {
        ReadingMode.now = ReadingMode.LEFT_TO_RIGHT
        idle()
        val i = v.index
        drag(.4f, 0f)
        assertEquals("the end of the chapter before", i - 1, v.index)
        assertTrue(v.y > 0)
        drag(-.4f, 0f)
        assertEquals(i, v.index)
        assertEquals(0, v.y)
    }

    /**
     * Whatever was [d] further down before is here now, for the middle of the page where only text
     * stands.
     */
    private fun moved(a: Bitmap, b: Bitmap, d: Int): Boolean {
        for (y in v.height / 6 until v.height * 3 / 4 step 5) for (x in
            40 until v.width - 40 step 6) if (
            abs((a.getPixel(x, y + d) and 255) - (b.getPixel(x, y) and 255)) > 24
        )
            return false
        return true
    }

    @Test
    fun theTextIsEndless() {
        S.texture.set("")
        idle()
        assertEquals(ReadingMode.SCROLL, ReadingMode.now)
        val first = v.index
        val x = v.width / 2f
        var chapters = 0
        for ((way, steps) in listOf(1 to 110, -1 to 110)) {
            var y = v.height / 2f
            send(MotionEvent.ACTION_DOWN, x, y)
            y -= way * 60
            time += 16
            send(MotionEvent.ACTION_MOVE, x, y)
            var was = seen()
            var i = v.index
            repeat(steps) {
                y -= way * 100
                time += 16
                send(MotionEvent.ACTION_MOVE, x, y)
                on.await { on.beside() }
                val now = seen()
                assertTrue(
                    "no jump at chapter ${v.index}, ${v.y}",
                    if (way > 0) moved(was, now, 100) else moved(now, was, 100),
                )
                was = now
                if (v.index != i) {
                    chapters++
                    i = v.index
                }
            }
            time += 500
            send(MotionEvent.ACTION_MOVE, x, y)
            send(MotionEvent.ACTION_UP, x, y)
            idle()
            time += 1000
            if (way > 0) {
                assertTrue("into the next chapter", v.index > first)
                Made.save(was, "shared-endless")
            }
        }
        assertEquals(first, v.index)
        assertTrue(chapters >= 2)
        drag(-.4f, 0f)
        assertEquals("a swipe sideways does nothing", first, v.index)
    }

    /**
     * Each chapter by itself: the end holds the text, and only a pull that closes the ring leads
     * on.
     */
    @Test
    fun chapterByChapter() {
        S.endless.set(false)
        idle()
        val i = v.index
        v.show(i) { it.end }
        idle()
        val low = v.y
        assertTrue(low > 0)
        fun pull(dp: Int, back: Int = 0, look: String? = null) {
            val d = on.a.resources.displayMetrics.density
            val x = v.width / 2f
            var y = v.height / 2f
            val s = if (dp > 0) -1 else 1
            send(MotionEvent.ACTION_DOWN, x, y)
            repeat(abs(dp) / 5 + 6) {
                time += 30
                y += s * 5 * d
                send(MotionEvent.ACTION_MOVE, x, y)
            }
            look?.let { Made.save(seen(), it) }
            repeat(back / 5) {
                time += 30
                y -= s * 5 * d
                send(MotionEvent.ACTION_MOVE, x, y)
            }
            time += 300
            send(MotionEvent.ACTION_MOVE, x, y)
            send(MotionEvent.ACTION_UP, x, y)
            idle()
            time += 1000
        }
        pull(80)
        assertEquals("not far enough", i, v.index)
        pull(150, back = 60)
        assertEquals("taken back", i, v.index)
        assertEquals(low, v.y)
        pull(150, look = "shared-ring")
        assertEquals(i + 1, v.index)
        assertEquals("from its first line", 0, v.y)
        pull(-150)
        assertEquals(i, v.index)
        assertTrue("to its last lines", v.y > 0)
    }

    @Test
    fun theBookHasTwoEnds() {
        v.show(0) { 0 }
        idle()
        repeat(3) { drag(0f, .4f) }
        assertEquals(0, v.index)
        assertEquals(0, v.y)
        val last = v.session!!.count - 1
        v.show(last) { 0 }
        idle()
        repeat(4) { drag(0f, -.4f) }
        assertEquals(100f, v.percent(), .5f)
    }
}
