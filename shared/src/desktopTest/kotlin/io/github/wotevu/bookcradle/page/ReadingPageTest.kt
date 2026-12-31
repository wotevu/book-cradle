package io.github.wotevu.bookcradle.page

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import io.github.wotevu.bookcradle.AppWindow
import io.github.wotevu.bookcradle.MadeBook
import io.github.wotevu.bookcradle.MadeLibrary
import io.github.wotevu.bookcradle.core.Act
import io.github.wotevu.bookcradle.core.Db
import io.github.wotevu.bookcradle.core.Format
import io.github.wotevu.bookcradle.core.ReadingMode
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Session
import io.github.wotevu.bookcradle.core.Themes
import io.github.wotevu.bookcradle.desktop.DesktopFolders
import io.github.wotevu.bookcradle.desktop.openDesktop
import io.github.wotevu.bookcradle.onScreenThread
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** The page of an invented book, drawn in a window without a screen. */
class ReadingPageTest {
    private val home = Files.createTempDirectory("cradle").toFile()
    private lateinit var state: PageState
    private lateinit var window: AppWindow

    @BeforeTest
    fun before() {
        DesktopFolders.open(File(home, "files"), File(home, "cache"))
        openDesktop()
        runBlocking { MadeLibrary.put() }
    }

    @AfterTest
    fun after() {
        window.close()
        Session.open = null
        runBlocking { Db.close() }
        home.deleteRecursively()
    }

    private fun open(chapter: Int = 1, width: Int = 720, height: Int = 1280, density: Float = 2f) {
        val s = MadeBook.session()
        window =
            AppWindow(width, height, density) {
                state = rememberPageState()
                ReadingPage(state)
            }
        onScreenThread {
            state.open(s)
            state.show(chapter) { 0 }
        }
        window.settle()
    }

    /** Every letter of the chapter is on exactly one page, and no line is cut. */
    private fun wholePages() {
        val p = state.page!!
        val starts = p.pages.map { p.lineStart(p.lineAt(it)) }
        assertEquals(0, starts.first())
        assertEquals(starts.sorted().distinct(), starts)
        for (y in p.pages) assertEquals(y, p.lineTop(p.lineAt(y)))
    }

    @Test
    fun pages() {
        ReadingMode.now = ReadingMode.LEFT_TO_RIGHT
        S.justify.set(true)
        S.hyphenate.set(true)
        open()
        wholePages()
        window.picture("page-first")
        onScreenThread { state.down(0) }
        window.picture("page-second")
        assertTrue(state.y > 0)
        onScreenThread { state.up(0) }
        assertEquals(0, state.y)
    }

    @Test
    fun plain() {
        ReadingMode.now = ReadingMode.LEFT_TO_RIGHT
        open(chapter = 0)
        wholePages()
        window.picture("page-plain")
    }

    @Test
    fun twoColumns() {
        ReadingMode.now = ReadingMode.LEFT_TO_RIGHT
        S.dualPage.set(true)
        S.justify.set(true)
        S.hyphenate.set(true)
        open(width = 1600, height = 1000, density = 1.5f)
        wholePages()
        window.picture("page-columns")
    }

    private fun finger(from: Offset, to: Offset, up: Boolean = true) {
        window.send(PointerEventType.Press, from, PointerType.Touch, clock)
        for (i in 1..6) {
            clock += 16
            val at = from + (to - from) * (i / 6f)
            window.send(PointerEventType.Move, at, PointerType.Touch, clock)
            window.frame()
        }
        if (up) window.send(PointerEventType.Release, to, PointerType.Touch, clock)
        clock += 1000
    }

    private var clock = 1000L

    @Test
    fun aPageFollowsTheFinger() {
        ReadingMode.now = ReadingMode.LEFT_TO_RIGHT
        Themes.apply(Themes.DAY)
        open()
        finger(Offset(650f, 1000f), Offset(300f, 900f), up = false)
        window.shot("page-held")
        window.send(PointerEventType.Release, Offset(300f, 900f), PointerType.Touch, clock)
        window.settle()
        assertEquals(1, state.page!!.pageAt(state.y))
        // Back again.
        finger(Offset(100f, 1000f), Offset(500f, 1000f))
        window.settle()
        assertEquals(0, state.page!!.pageAt(state.y))
    }

    @Test
    fun scrollingGoesOnIntoTheNextChapter() {
        ReadingMode.now = ReadingMode.SCROLL
        open()
        onScreenThread { state.show(1) { it.height - 500 } }
        window.settle()
        window.picture("page-scroll")
        assertEquals(1, state.index)
        finger(Offset(300f, 1100f), Offset(300f, 300f))
        window.settle()
        assertTrue(state.index > 1)
    }

    @Test
    fun aFootnoteIsHitBesideItsMark() {
        ReadingMode.now = ReadingMode.LEFT_TO_RIGHT
        open(chapter = 0)
        var hit = ""
        state.host =
            object : PageState.Host {
                override fun link(href: String) {
                    hit = href
                }
            }
        val mark = state.chapter!!.text.spans.first { it.format is Format.Link }
        val box = state.box(mark.from..<mark.to)!!
        assertTrue(box.width < 20, "${box.width}")
        for ((away, there) in listOf(0f to true, 14f to true, 60f to false)) {
            hit = ""
            val at = box.center + Offset(box.width / 2 + away, 0f)
            window.send(PointerEventType.Press, at, PointerType.Touch, clock)
            window.send(PointerEventType.Release, at, PointerType.Touch, clock + 20)
            clock += 1000
            assertEquals(there, hit.isNotEmpty(), "$away px beside")
        }
    }

    /** The sides turn pages; a text that scrolls has none, so any tap opens the menu there. */
    @Test
    fun theSidesAreForPages() {
        fun taps(): List<Act> {
            val done = ArrayList<Act>()
            state.host =
                object : PageState.Host {
                    override fun act(a: Act) {
                        done += a
                    }
                }
            for (x in listOf(40f, 360f, 680f)) {
                tap(Offset(x, 640f))
                window.settle()
            }
            return done
        }
        ReadingMode.now = ReadingMode.LEFT_TO_RIGHT
        open()
        assertEquals(listOf(Act.PAGE_UP, Act.MENU, Act.PAGE_DOWN), taps())
        ReadingMode.now = ReadingMode.RIGHT_TO_LEFT
        assertEquals(listOf(Act.PAGE_DOWN, Act.MENU, Act.PAGE_UP), taps())
        ReadingMode.now = ReadingMode.SCROLL
        assertEquals(List(3) { Act.MENU }, taps())
        S.save(S.grid, List(9) { Act.SEARCH.name })
        assertEquals(List(3) { Act.SEARCH }, taps(), "nine squares count in every mode")
    }

    private fun tap(at: Offset) {
        window.send(PointerEventType.Press, at, PointerType.Touch, clock)
        window.send(PointerEventType.Release, at, PointerType.Touch, clock + 20)
        clock += 100
    }

    /** One finger from here to there, in small steps. */
    private fun drag(from: Offset, to: Offset) {
        window.send(PointerEventType.Press, from, PointerType.Touch, clock)
        for (i in 1..10) {
            clock += 16
            window.send(
                PointerEventType.Move,
                from + (to - from) * (i / 10f),
                PointerType.Touch,
                clock,
            )
        }
        window.send(PointerEventType.Release, to, PointerType.Touch, clock + 16)
        clock += 400
        window.settle()
    }

    /** A tap does its work at once: nothing waits for a second one. */
    @Test
    fun aTapActsAtOnce() {
        val done = ArrayList<Act>()
        for (mode in listOf(ReadingMode.SCROLL, ReadingMode.LEFT_TO_RIGHT)) {
            ReadingMode.now = mode
            open()
            state.host =
                object : PageState.Host {
                    override fun act(a: Act) {
                        done += a
                    }
                }
            if (mode.pages) S.save(S.grid, List(9) { Act.MENU.name })
            tap(Offset(360f, 640f))
            assertEquals(listOf(Act.MENU), done, "$mode")
            tap(Offset(360f, 640f))
            assertEquals(listOf(Act.MENU, Act.MENU), done, "$mode, and the second one too")
            assertEquals(null, state.selection)
            done.clear()
            S.grid.reset()
            window.close()
        }
        open()
    }

    /** Only a long swipe, clearly to the side, ends what runs by itself. */
    @Test
    fun aShortSwipeDoesNotEndReadAloud() {
        ReadingMode.now = ReadingMode.SCROLL
        open()
        val done = ArrayList<PageState.Gesture>()
        val out = ArrayList<Boolean>()
        state.host =
            object : PageState.Host {
                override fun special(gesture: PageState.Gesture): Boolean {
                    done += gesture
                    return true
                }

                override fun leaving(on: Boolean) {
                    if (out.lastOrNull() != on) out += on
                }
            }
        onScreenThread { state.autoRunning = true }
        val at = Offset(360f, 640f)
        val wide = state.width.toFloat()
        drag(at, at + Offset(wide * .2f, 0f))
        drag(at, at + Offset(wide * .3f, wide * .25f))
        assertEquals(emptyList(), done.filter { it.name in setOf("LEFT", "RIGHT") })
        assertEquals(listOf(false), out)
        drag(at, at + Offset(-wide * .3f, 20f))
        assertEquals(
            listOf(PageState.Gesture.LEFT),
            done.filter { it.name in setOf("LEFT", "RIGHT") },
        )
        assertEquals(listOf(false, true, false), out)
        onScreenThread { state.autoRunning = false }
    }

    /** A finger seldom hits the letters themselves. */
    @Test
    fun theSpaceBesideAWordSelectsIt() {
        ReadingMode.now = ReadingMode.SCROLL
        open()
        val text = state.chapter!!.text
        val i = state.letterAt(Offset(360f, 640f))!!
        val space = (i..i + 60).first { text[it] == ' ' && state.box(it - 1..it + 1)!!.height < 60 }
        val a = state.box(space - 1..<space)!!
        val b = state.box(space + 1..<space + 2)!!
        val at = Offset((a.right + b.left) / 2, a.center.y)
        onScreenThread { assertTrue(state.selectWord(at)) }
        val r = state.selection!!
        assertTrue(r.last == space - 1 || r.first == space + 1, "$r beside $space")
    }

    /** Two fingers change the speed step by step while they move, and it counts when they lift. */
    @Test
    fun twoFingersChangeTheSpeed() {
        ReadingMode.now = ReadingMode.SCROLL
        open()
        var all = 0
        var ends = 0
        state.host =
            object : PageState.Host {
                override fun faster(steps: Int) {
                    all += steps
                }

                override fun fasterDone() {
                    ends++
                }
            }
        state.autoRunning = true
        fun both(y: Float) = listOf(Offset(250f, y), Offset(450f, y))
        window.fingers(PointerEventType.Press, both(900f).take(1), clock)
        window.fingers(PointerEventType.Press, both(900f), clock + 5)
        for (i in 1..10) window.fingers(
            PointerEventType.Move,
            both(900f - i * 44),
            clock + 5 + i * 16,
        )
        // 220 dp up: ten steps of 22.
        assertEquals(10, all)
        for (i in 9 downTo 4) window.fingers(
            PointerEventType.Move,
            both(900f - i * 44),
            clock + 400,
        )
        assertEquals(4, all, "and back")
        assertEquals(0, ends)
        window.fingers(PointerEventType.Release, both(724f), clock + 500, down = false)
        assertEquals(1, ends)
    }

    /** Without extra space all lines are drawn in one go; the pictures must not be left out. */
    @Test
    fun picturesWithAnyLineSpacing() {
        ReadingMode.now = ReadingMode.SCROLL
        Themes.apply(Themes.DAY)
        open()
        /** How many dots have the colour of the made-up picture. */
        fun seen(): Int {
            val b = ImageIO.read(window.picture("page-picture").inputStream())
            return (0 until b.height).sumOf { y ->
                (0 until b.width).count { x -> b.getRGB(x, y) and 0xFFFFFF == 0x35506B }
            }
        }
        for (space in listOf(1, 0, -2)) {
            S.lineSpace.set(space)
            window.settle()
            assertTrue(seen() > 10_000, "${seen()} dots with a line spacing of $space")
        }
    }

    /** Switched off, there are no indents, also where the book has its own. */
    @Test
    fun withoutIndents() {
        ReadingMode.now = ReadingMode.SCROLL
        // The book asks for one and a half letters; the text is 36 pixels high.
        fun indented() =
            state.page!!.let { p -> p.chapter.starts.count { p.x(it, false) in 50f..60f } }
        open(chapter = 2)
        assertTrue(indented() > 3, "${indented()}")
        S.indent.set(false)
        window.settle()
        assertEquals(0, indented())
        S.keepIndents.set(true)
        window.settle()
        assertTrue(indented() > 3, "kept from the book")
    }

    /** Pages begin with a whole line, also when the text was scrolled before. */
    @Test
    fun fromScrollingToPages() {
        ReadingMode.now = ReadingMode.SCROLL
        open()
        onScreenThread { state.drag(100f) }
        window.settle()
        val p = state.page!!
        onScreenThread { state.drag(p.lineTop(p.lineAt(state.y)) + 7f - state.y) }
        assertTrue(state.y != p.lineTop(p.lineAt(state.y)))
        ReadingMode.now = ReadingMode.LEFT_TO_RIGHT
        window.settle()
        assertEquals(state.y, state.page!!.lineTop(state.page!!.lineAt(state.y)))
    }

    @Test
    fun selecting() {
        ReadingMode.now = ReadingMode.LEFT_TO_RIGHT
        S.fontSize.set(24f)
        S.justify.set(true)
        S.hyphenate.set(true)
        open(chapter = 2)
        val text = state.chapter!!.text.toString()
        val from = text.indexOf("Mr. Alder")
        val to = text.indexOf("the wick")
        onScreenThread { state.select(from..<to) }
        window.picture("page-selected")
        for (at in listOf(from, from + 9, to)) {
            val p = state.page!!
            assertEquals(at, p.letterAt(p.x(at, false) + 1, p.top(at) + 2))
            assertEquals(at, p.letterUnder(p.x(at, false) + 1, p.top(at) + 2))
        }
        assertEquals("Alder", text.substring(state.page!!.wordAt(from + 6)!!))
    }
}
