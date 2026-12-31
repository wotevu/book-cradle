package io.github.wotevu.bookcradle

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The panel at the left of the shared reading screen, moved about with a finger. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class DrawerTest {
    @get:org.junit.Rule val screen = createEmptyComposeRule()
    private val p = Pressing(screen)
    private val on = OpenReader(screen)
    private val r
        get() = on.r

    @Before
    fun before() {
        Keep.plain = true
        Work.start = { runBlocking { it() } }
        Work.toScreen = { it() }
        Stores.library(listOf(Made.book(0)))
        S.chaptersAtNew.set(false)
        S.remindAt.set(false)
    }

    @After
    fun after() {
        on.close()
        Session.open = null
    }

    /** A book long enough for its chapter list to scroll. */
    private fun long(chapters: Int = 60) =
        Contents(
            JSONObject()
                .put(
                    "manifest",
                    JSONArray(
                        List(chapters) {
                            JSONObject()
                                .put("href", "t/c$it.xhtml")
                                .put("mediaType", "application/xhtml+xml")
                                .put("size", 9000)
                        } +
                            JSONObject()
                                .put("href", "img/map.png")
                                .put("mediaType", "image/png")
                                .put("size", 4000)
                    ),
                )
                .put(
                    "spine",
                    JSONArray(
                        List(chapters) {
                            JSONObject().put("href", "t/c$it.xhtml").put("linear", true)
                        }
                    ),
                )
                .put(
                    "toc",
                    JSONObject()
                        .put(
                            "children",
                            JSONArray(
                                List(chapters) {
                                    JSONObject()
                                        .put("label", "Chapter ${it + 1}")
                                        .put("href", "t/c$it.xhtml")
                                }
                            ),
                        ),
                )
        )

    private fun idle() = on.settle()

    private fun reader(chapters: Int = 60) = on.open(100, long(chapters))

    private fun open(act: Act = Act.CHAPTERS) {
        r.act(act)
        p.idle()
    }

    private fun tagged(tag: String): SemanticsNode {
        p.idle()
        return screen.onNode(hasTestTag(tag)).fetchSemanticsNode()
    }

    /** The rows of the list on the screen. */
    private fun rows() = tagged("list").children.sortedBy { it.positionInRoot.y }

    private fun words() =
        rows().mapNotNull {
            it.config.getOrNull(SemanticsProperties.Text)?.joinToString { t -> t.text }
        }

    /** The number of the first chapter on the screen, counted from 0. */
    private fun first() = words().first().filter { it.isDigit() }.toInt() - 1

    /** How far the panel has been dragged out to the left. */
    private fun pulled() = tagged("panel").positionInRoot.x

    private fun touch(what: TouchInjectionScope.() -> Unit) {
        screen.onNode(hasTestTag("side")).performTouchInput(what)
    }

    /** A finger going from one place to another, in parts of the panel's size. */
    private fun drag(
        x: Float,
        y: Float,
        toX: Float,
        toY: Float,
        millis: Long = 600,
        lift: Boolean = true,
    ) {
        p.idle()
        touch {
            fun at(f: Float) = Offset(width * (x + (toX - x) * f), height * (y + (toY - y) * f))
            down(at(0f))
            for (i in 1..12) moveTo(at(i / 12f), millis / 12)
        }
        if (lift) lift() else p.idle()
    }

    private fun lift() {
        touch { up() }
        p.idle()
    }

    private fun shot(name: String) {
        p.idle()
        Made.save(on.shot(), "shared-$name")
    }

    @Test
    fun currentChapterIsTheFirstRow() {
        reader()
        r.goHref("t/c30.xhtml")
        idle()
        open()
        assertEquals("Chapter 31 √", words().first())
        assertEquals(tagged("list").positionInRoot.y, rows().first().positionInRoot.y, .5f)
        shot("drawer-chapters")
    }

    @Test
    fun tabNamesTurnThePagesAndTheOrderTurnsAround() {
        reader()
        open()
        p.press("Bookmarks")
        assertTrue(p.chosen("Bookmarks"))
        assertTrue(p.shows("No bookmarks"))
        shot("drawer-empty")
        p.press("Pictures")
        assertTrue(p.chosen("Pictures"))
        assertTrue(p.shows("1 picture"))
        shot("drawer-pictures")
        p.press("Turn the order around")
        assertTrue(p.chosen("Pictures"))
        p.press("Chapters")
        assertEquals("Chapter 1", words().last())
    }

    @Test
    fun aHalfDoneDragShowsBothTabsAndGoesOn() {
        reader()
        open()
        drag(.9f, .5f, .5f, .5f, lift = false)
        shot("drawer-between")
        touch { moveTo(Offset(width * .1f, height * .5f), 200) }
        lift()
        assertTrue(p.chosen("Bookmarks"))
    }

    @Test
    fun sidewaysDragChangesTheTab() {
        val a = reader()
        open()
        drag(.9f, .5f, .2f, .55f)
        assertTrue(p.chosen("Bookmarks"))
        assertTrue(a.covered)
        drag(.2f, .5f, .9f, .5f)
        assertTrue(p.chosen("Chapters"))
    }

    @Test
    fun aDragThatStopsShortGoesBack() {
        reader()
        open()
        drag(.8f, .5f, .55f, .5f, millis = 20_000)
        assertTrue(p.chosen("Chapters"))
        drag(.8f, .5f, .55f, .5f, millis = 80)
        assertTrue(p.chosen("Bookmarks"))
    }

    @Test
    fun upAndDownScrollsTheList() {
        val a = reader()
        open()
        drag(.5f, .8f, .4f, .2f)
        assertTrue(first() > 0)
        assertTrue(p.chosen("Chapters"))
        assertTrue(a.covered)
    }

    @Test
    fun rightOnTheFirstTabDoesNothing() {
        val a = reader()
        open()
        drag(.1f, .5f, .9f, .5f, millis = 80)
        assertTrue(p.chosen("Chapters"))
        assertTrue(a.covered)
        assertEquals(0f, pulled())
    }

    @Test
    fun leftOnTheFirstTabOnlyTurnsIt() {
        val a = reader()
        open()
        drag(.9f, .5f, .1f, .5f, millis = 80)
        assertTrue(p.chosen("Bookmarks"))
        assertTrue(a.covered)
        assertEquals(0f, pulled())
    }

    @Test
    fun leftOnTheLastTabCloses() {
        val a = reader()
        open()
        p.press("Pictures")
        drag(.8f, .5f, .6f, .5f, lift = false)
        assertTrue(pulled() < 0)
        lift()
        assertTrue(a.covered)
        assertEquals(0f, pulled())
        drag(.8f, .5f, .5f, .5f, millis = 80)
        assertFalse(a.covered)
    }

    @Test
    fun oneSwipeToTheLastTabDoesNotAlsoClose() {
        val a = reader()
        open(Act.BOOKMARKS)
        drag(.99f, .5f, -1f, .5f, millis = 80)
        assertTrue(p.chosen("Pictures"))
        assertTrue(a.covered)
    }

    @Test
    fun electronicPaperDoesNotMoveUntilTheFingerLifts() {
        S.eink.set(true)
        Themes.apply(Themes.DAY)
        val a = reader()
        open()
        val at = rows().first().positionInRoot.x
        drag(.9f, .5f, .2f, .5f, lift = false)
        assertTrue(p.chosen("Chapters"))
        assertEquals(at, rows().first().positionInRoot.x)
        lift()
        assertTrue(p.chosen("Bookmarks"))
        drag(.2f, .5f, .9f, .5f)
        assertTrue(p.chosen("Chapters"))
        p.press("Pictures")
        drag(.8f, .5f, .2f, .5f, lift = false)
        assertEquals(0f, pulled())
        lift()
        assertFalse(a.covered)
    }

    @Test
    fun filteringFindsChaptersAndGivesTheListBack() {
        reader()
        open()
        p.press("Search")
        p.type("Search", "Chapter 1")
        // Chapter 1 and the ten from 10 to 19.
        assertEquals(listOf("Chapter 1") + (10..19).map { "Chapter $it" }, words())
        shot("drawer-search")
        p.type("Search", "")
        assertEquals("Chapter 1", words().first())
        assertEquals("Chapter 2", words()[1])
    }

    @Test
    fun aHeldBookmarkCanBeRenamedAndDeleted() {
        val a = reader()
        val marks = Session.open!!.marks
        marks.addBookmark("epubcfi(/6/4!/4/2)", "The old name", {})
        open(Act.BOOKMARKS)
        p.node("The old name").performTouchInput { longClick() }
        p.press("Edit")
        p.type("Edit", "The new name")
        p.press("OK")
        assertTrue(p.shows("The new name"))
        p.node("The new name").performTouchInput { longClick() }
        p.press("Delete")
        assertTrue(p.shows("No bookmarks"))
        assertTrue(marks.bookmarks.isEmpty())
        assertTrue(a.covered)
    }

    @Test
    fun aChapterTappedIsGoneTo() {
        val a = reader()
        open()
        p.press("Chapter 7")
        assertFalse(a.covered)
        on.await { !on.page.waiting }
        assertEquals(6, on.page.index)
    }

    @Test
    fun theOptionsOfBothListsAreKept() {
        val a = reader()
        open()
        p.press("Options")
        p.press("Show the chapter list automatically when opening a new book")
        p.press("OK")
        assertTrue(S.chaptersAtNew())
        p.press("Bookmarks")
        p.press("Options")
        p.press("Sort by time")
        p.press("OK")
        assertTrue(S.bookmarkByTime())
        assertTrue(a.covered)
    }

    @Test
    fun theThumbGoesFarInAVeryLongBook() {
        reader(3000)
        // The thumb stands where the list is: at the top from the first chapter.
        r.goHref("t/c0.xhtml")
        idle()
        open()
        val list = tagged("list")
        val panel = tagged("side").positionInRoot
        val top = list.positionInRoot.y - panel.y
        // The thumb stands at the top; taken there and pulled to the bottom it has to reach the end
        // of the list.
        touch {
            down(Offset(width - 4f, top + 20))
            for (i in 1..20) moveTo(Offset(width - 4f, top + 20 + list.size.height * i / 20f))
            up()
        }
        assertTrue("reached ${first()}", first() > 2900)
    }

    @Test
    fun aThumbPulledAskewDoesNotTurnTheTab() {
        reader()
        // The thumb stands where the list is: at the top from the first chapter.
        r.goHref("t/c0.xhtml")
        idle()
        open()
        shot("drawer-thumb")
        val list = tagged("list")
        val top = list.positionInRoot.y - tagged("side").positionInRoot.y
        touch {
            down(Offset(width - 4f, top + 20))
            // Sideways first, then down.
            for (i in 1..5) moveTo(Offset(width - 4f - i * 40, top + 20))
            for (i in 1..10) moveTo(
                Offset(width - 200f - i * 20, top + 20 + list.size.height * i / 12f)
            )
        }
        shot("drawer-thumb-held")
        lift()
        assertTrue(p.chosen("Chapters"))
        assertTrue("reached ${first()}", first() > 30)
    }

    @Test
    fun resultsComeInWithoutTheListJumping() {
        val waiting = ArrayList<suspend () -> Unit>()
        reader()
        r.goHref("t/c30.xhtml")
        idle()
        Work.start = { waiting += it }
        r.search("lantern")
        idle()
        fun some() {
            assertTrue("the search has ended", waiting.isNotEmpty())
            repeat(4) { waiting.removeFirstOrNull()?.let { runBlocking { it() } } }
            idle()
        }
        fun rest() {
            idle()
            screen.waitForIdle()
            idle()
        }
        val f = r.results!!
        val l = f.list
        while (f.hits.isEmpty()) some()
        rest()
        val before = f.hits.size
        assertEquals(0, l.firstVisibleItemIndex)
        while (f.hits.size < 30) some()
        rest()
        // Earlier chapters have come in above; a list at its top shows them.
        assertTrue(f.hits.size > before)
        assertEquals(0, l.firstVisibleItemIndex)
        assertEquals(f.hits[0].key, l.layoutInfo.visibleItemsInfo[0].key)
        l.requestScrollToItem(7, 25)
        rest()
        val row = l.layoutInfo.visibleItemsInfo[1]
        while (waiting.isNotEmpty()) some()
        rest()
        val now = l.layoutInfo.visibleItemsInfo[1]
        assertTrue(f.hits.size > 40)
        assertEquals(row.key, now.key)
        assertEquals(row.offset, now.offset)
        assertTrue("rows came in above", now.index > row.index)
    }
}
