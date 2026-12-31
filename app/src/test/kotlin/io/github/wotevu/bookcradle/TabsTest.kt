package io.github.wotevu.bookcradle

import android.content.Intent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import io.github.wotevu.bookcradle.config.Page
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.notes.Notebook
import io.github.wotevu.bookcradle.shell.ShellActivity
import io.github.wotevu.bookcradle.shelves.ShelvesViewModel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The two main pages side by side: a swipe from one to the other, what does not turn them, and
 * Back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class TabsTest {
    @get:Rule val screen = createEmptyComposeRule()
    private val app
        get() = RuntimeEnvironment.getApplication()

    private val server = BookServer()
    private var scenario: ActivityScenario<ShellActivity>? = null

    @Before
    fun before() {
        Library.listeners.clear()
        Shown.library()
        server.start()
        server.likeThePictures()
        Notebook.open()
        server.marks.put(
            JSONObject()
                .put("id", 9)
                .put("bookId", 101)
                .put("cfi", "epubcfi(/6/4!/4/2)")
                .put("text", "Every clock in the harbor was wrong.")
                .put("note", "")
                .put("color", "#FFA726")
                .put("style", "underline")
                .put("chapterTitle", "Chapter 2")
                .put("createdAt", "2026-12-28T20:00:00")
        )
    }

    @After
    fun after() {
        scenario?.close()
        server.close()
        Session.open = null
        Covers.source = null
        Keep.forget()
        Keep.server = ""
        Library.listeners.clear()
    }

    private fun start(route: String? = null): ShellActivity {
        scenario =
            ActivityScenario.launch(
                Intent(app, ShellActivity::class.java).apply {
                    if (route != null) putExtra("route", route)
                }
            )
        return now()
    }

    private fun now(): ShellActivity {
        lateinit var a: ShellActivity
        scenario!!.onActivity { a = it }
        screen.waitForIdle()
        return a
    }

    private fun back() {
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        screen.waitForIdle()
    }

    private fun shown(s: String) =
        screen
            .onAllNodesWithText(s, substring = true, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .isNotEmpty()

    /** No bar says which of the two is on the screen; each says its own name to a screen reader. */
    private fun pane(s: String) = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, s)

    /** The main page on the screen; null on a page further in, and while both can be seen. */
    private fun chosen() =
        screen
            .onAllNodes(pane("Home") or pane("Library"))
            .fetchSemanticsNodes()
            .singleOrNull()
            ?.config
            ?.get(SemanticsProperties.PaneTitle)

    private val upright = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    private val sideways =
        SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)

    /** The rows to pull sideways at; the two pages themselves are no row. */
    private fun rows() = screen.onAllNodes(sideways and !hasAnyDescendant(upright))

    private fun SemanticsNodeInteraction.most() =
        fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange].maxValue()

    private fun SemanticsNodeInteraction.across() =
        fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange].value()

    /** The first row with more in it than fits, or the first in which everything fits. */
    private fun row(longer: Boolean): SemanticsNodeInteraction {
        val i =
            rows().fetchSemanticsNodes().indexOfFirst {
                (it.config[SemanticsProperties.HorizontalScrollAxisRange].maxValue() > .5f) ==
                    longer
            }
        assertTrue("no such row", i >= 0)
        return rows()[i]
    }

    /**
     * Across the page, [y] dp down; without it at a height where no row with more than fits lies,
     * since such a row keeps the finger.
     */
    private fun swipe(left: Boolean, y: Float? = null) {
        val kept =
            rows()
                .fetchSemanticsNodes()
                .filter {
                    it.config[SemanticsProperties.HorizontalScrollAxisRange].maxValue() > .5f
                }
                .map { it.boundsInRoot }
        screen.onRoot().performTouchInput {
            val at =
                y?.let { it * density }
                    ?: (1..12)
                        .map { it * 60 * density }
                        .first { h ->
                            kept.none { h > it.top - 8 * density && h < it.bottom + 8 * density }
                        }
            val a = Offset(width * .85f, at)
            val b = Offset(width * .15f, at)
            if (left) swipe(a, b, 150) else swipe(b, a, 150)
        }
        screen.waitForIdle()
    }

    private fun toLeft() = swipe(true)

    private fun toRight() = swipe(false)

    private fun click(m: SemanticsMatcher) {
        screen.onAllNodes(m and hasClickAction()).onLast().performClick()
        screen.waitForIdle()
    }

    private fun list() = screen.onAllNodes(upright).onFirst()

    private fun down() =
        list().fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun shelves(): ShelvesViewModel = ViewModelProvider(now())[ShelvesViewModel::class.java]

    // ---- 1: the finger

    @Test
    fun aSwipeGoesToTheOtherPage() {
        start()
        assertEquals("Home", chosen())
        assertFalse("only what is looked at is made", shown("14 books"))
        toLeft()
        assertEquals("Library", chosen())
        assertTrue(shown("· 14 books"))
        assertFalse(shown("Continue"))
        toRight()
        assertEquals("Home", chosen())
        assertTrue(shown("Continue"))
        toRight()
        assertEquals("nothing lies before it", "Home", chosen())
    }

    /** The word underlined in a row of the Library's heading. */
    private fun marked(vararg of: String) = of.single { s ->
        screen
            .onAllNodes(hasTextExactly(s) and isSelectable() and isSelected())
            .fetchSemanticsNodes()
            .isNotEmpty()
    }

    private val groupings =
        arrayOf("All", "Series", "Authors", "Shelves", "Genres", "Tags", "Ratings", "Downloaded")

    /** What the heading says: where the books of this page are. */
    private fun source() =
        listOf("Grimmory", "My files").single { s ->
            screen
                .onAllNodes(
                    hasTextExactly(s) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
                )
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

    private fun go(s: String) {
        screen
            .onNode(
                SemanticsMatcher("the menu of the heading") {
                    it.config.getOrNull(SemanticsActions.OnClick)?.label ==
                        "Choose where the books are"
                }
            )
            .performClick()
        screen.waitForIdle()
        click(hasText(s) and !SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    /** One swipe after the other leads through the whole Library, which has an end. */
    @Test
    fun theWholeLibraryIsOneRowOfPages() {
        start()
        for (g in groupings) {
            toLeft()
            assertEquals(g, marked(*groupings))
            assertEquals("Grimmory", source())
        }
        toLeft()
        assertEquals("nothing lies behind it", "Downloaded", marked(*groupings))
        for (g in groupings.reversed().drop(1)) {
            toRight()
            assertEquals("the same way back", g, marked(*groupings))
        }
        toRight()
        assertEquals("Home", chosen())
    }

    /** The files of the phone are chosen in the heading; beside them lies only Home. */
    @Test
    fun myFilesAreAPlaceOfTheirOwn() {
        start()
        toLeft()
        go("My files")
        assertEquals("My files", source())
        toLeft()
        assertEquals("nothing lies behind them", "My files", source())
        assertEquals("Library", chosen())
        toRight()
        assertEquals("Home", chosen())
        toLeft()
        assertEquals("as it was left", "My files", source())
    }

    /** While the server is away its line stays like the heading, and it goes by itself. */
    @Test
    fun theServerComesBack() {
        server.fails = { 502 }
        start()
        toLeft()
        fun lines() =
            screen
                .onAllNodes(hasTextExactly("Can’t reach the server") and there)
                .fetchSemanticsNodes()
                .map { it.positionInRoot }
        val at = lines().single()
        screen.onRoot().performTouchInput {
            down(Offset(width * .8f, 60 * density))
            repeat(6) { moveBy(Offset(-width * .05f, 0f), 40) }
        }
        screen.waitForIdle()
        assertEquals("both pages have it", 2, lines().size)
        for (n in lines()) {
            assertEquals(at.x, n.x, 1f)
            assertEquals(at.y, n.y, 1f)
        }
        screen.onRoot().performTouchInput { up() }
        screen.waitForIdle()
        click(hasTextExactly("Downloaded"))
        assertEquals("there as well", at, lines().single())
        screen.mainClock.advanceTimeBy(20_000)
        screen.waitForIdle()
        assertEquals("still away", 1, lines().size)
        server.fails = { 0 }
        // It asks every few seconds; the word about it does not stay for long.
        repeat(9) {
            if (lines().isNotEmpty()) screen.mainClock.advanceTimeBy(1_000)
            screen.waitForIdle()
        }
        assertEquals(0, lines().size)
        assertTrue(shown("Server online"))
    }

    /** A tap on a word shows its page at once, and swiping goes on from there. */
    @Test
    fun theWordsAndTheSwipesAgree() {
        start()
        toLeft()
        click(hasTextExactly("Genres"))
        assertEquals("Genres", marked(*groupings))
        toLeft()
        assertEquals("Tags", marked(*groupings))
        go("My files")
        assertEquals("My files", source())
        go("Grimmory")
        assertEquals("the grouping it was left in", "Tags", marked(*groupings))
        assertEquals("tag", S.libraryKind())
        toRight()
        assertEquals("Genres", marked(*groupings))
    }

    /** The heading stays where it is while the books slide. */
    @Test
    fun theHeadingStandsStill() {
        start()
        toLeft()
        fun title() =
            screen.onAllNodes(hasTextExactly("Grimmory")).fetchSemanticsNodes().map {
                it.positionInRoot.x
            }
        val x = title().single()
        screen.onRoot().performTouchInput {
            down(Offset(width * .8f, 60 * density))
            repeat(6) { moveBy(Offset(-width * .05f, 0f), 40) }
        }
        screen.waitForIdle()
        assertEquals("both pages have it", 2, title().size)
        for (n in title()) assertEquals(x, n, 1f)
        screen.onRoot().performTouchInput { up() }
        screen.waitForIdle()
    }

    /** Each page begins at its start, and has its own place when one comes back. */
    @Test
    fun aPageDoesNotTakeOverThePlaceOfAnother() {
        S.coversPerRow2.set(0)
        start("library")
        list().performScrollToIndex(8)
        screen.waitForIdle()
        val all = down()
        assertTrue(all > 0)
        toLeft()
        assertEquals("Series", marked(*groupings))
        assertEquals(0f, down(), .5f)
        toRight()
        assertEquals(all, down(), 1f)
    }

    /** Nothing below the heading moves when it becomes a search field or a selection. */
    @Test
    fun theSearchFieldTakesTheRoomOfTheHeading() {
        start("library")
        fun top(s: String) =
            screen.onNode(hasTextExactly(s) and isSelectable()).fetchSemanticsNode().boundsInRoot
        val more = top("Authors")
        val groups = top("Series")
        click(hasContentDescription("Search your books"))
        assertEquals(more, top("Authors"))
        assertEquals(groups, top("Series"))
        back()
        assertEquals(groups, top("Series"))
        val shelves = shelves()
        screen.runOnUiThread { shelves.choose() }
        screen.waitForIdle()
        assertTrue(shown("0 selected"))
        assertEquals(more, top("Authors"))
        assertEquals(groups, top("Series"))
    }

    @Test
    fun thereIsNoBarOfTabs() {
        start()
        val tabs =
            SemanticsMatcher.expectValue(
                SemanticsProperties.Role,
                androidx.compose.ui.semantics.Role.Tab,
            ) and isSelectable() and (hasTextExactly("Home") or hasTextExactly("Library"))
        assertEquals(0, screen.onAllNodes(tabs).fetchSemanticsNodes().size)
        toLeft()
        assertEquals(0, screen.onAllNodes(tabs).fetchSemanticsNodes().size)
    }

    @Test
    fun thePagesFollowTheFinger() {
        start()
        val x = { screen.onNode(pane("Library")).fetchSemanticsNode().positionInRoot.x }
        screen.onRoot().performTouchInput {
            down(Offset(width * .8f, 60 * density))
            repeat(5) { moveBy(Offset(-width * .05f, 0f), 40) }
        }
        screen.waitForIdle()
        val one = x()
        assertTrue(shown("Continue"))
        screen.onRoot().performTouchInput { repeat(2) { moveBy(Offset(-width * .05f, 0f), 40) } }
        screen.waitForIdle()
        assertTrue("$one ${x()}", x() < one - 50)
        // Taken back before it is let go.
        screen.onRoot().performTouchInput {
            repeat(7) { moveBy(Offset(width * .05f, 0f), 60) }
            up()
        }
        screen.waitForIdle()
        assertEquals("Home", chosen())
        assertFalse(shown("14 books"))
    }

    @Test
    fun aTapThatLeadsToTheLibraryFadesAndNothingSlides() {
        start()
        screen.mainClock.autoAdvance = false
        screen
            .onNode(hasContentDescription("Search your books") and hasClickAction())
            .performClick()
        repeat(3) { screen.mainClock.advanceTimeByFrame() }
        assertEquals(
            "the page before is gone at once",
            0,
            screen.onAllNodes(pane("Home")).fetchSemanticsNodes().size,
        )
        assertEquals(1, screen.onAllNodes(pane("Library")).fetchSemanticsNodes().size)
        screen.mainClock.autoAdvance = true
        screen.waitForIdle()
        assertEquals("Library", chosen())
    }

    @Test
    fun onEpaperATapJumpsAndASwipeStillWorks() {
        S.eink.set(true)
        start()
        screen.mainClock.autoAdvance = false
        screen
            .onNode(hasContentDescription("Search your books") and hasClickAction())
            .performClick()
        repeat(3) { screen.mainClock.advanceTimeByFrame() }
        assertEquals(
            "nothing slides",
            0,
            screen.onAllNodes(pane("Home")).fetchSemanticsNodes().size,
        )
        assertEquals(1, screen.onAllNodes(pane("Library")).fetchSemanticsNodes().size)
        screen.mainClock.autoAdvance = true
        screen.waitForIdle()
        back()
        assertEquals("Back ends the search first", "Library", chosen())
        toRight()
        assertEquals("Home", chosen())
        assertTrue(shown("Continue"))
        toLeft()
        assertEquals("Library", chosen())
    }

    // ---- 2: rows

    @Test
    fun aRowThatScrollsSidewaysKeepsThePage() {
        start()
        val row =
            screen
                .onAllNodes(
                    sideways and
                        hasAnyDescendant(
                            hasContentDescription("Thirteen Bells", substring = true)
                        ) and
                        !hasAnyDescendant(upright)
                )
                .onFirst()
        row.performScrollTo()
        // To its end, and on from there.
        val from = row.across()
        repeat(6) {
            row.performTouchInput { swipeLeft(durationMillis = 120) }
            screen.waitForIdle()
            assertEquals("Home", chosen())
        }
        assertTrue(row.across() > from)
        assertEquals(row.most(), row.across(), .5f)
        // Beside the row the page turns.
        toLeft()
        assertEquals("Library", chosen())
    }

    /**
     * In a narrow window the Library has a row with more in it than fits: the finger moves the row,
     * also at its start, and Home does not come.
     */
    @Test
    @Config(sdk = [35], qualifiers = "w280dp-h891dp-420dpi")
    fun aRowInTheLibraryKeepsThePageToo() {
        start("library")
        val row = row(longer = true)
        repeat(3) {
            row.performTouchInput { swipeLeft(durationMillis = 120) }
            screen.waitForIdle()
            assertEquals("Library", chosen())
        }
        assertTrue(row.across() > 0)
        repeat(6) {
            row.performTouchInput { swipeRight(durationMillis = 120) }
            screen.waitForIdle()
            assertEquals("Library", chosen())
        }
        assertEquals(0f, row.across(), .5f)
    }

    /**
     * On a wide window the rows of the Library all fit: there is nothing to pull at, so the finger
     * turns the page.
     */
    @Test
    @Config(sdk = [35], qualifiers = "w900dp-h891dp-420dpi")
    fun aRowInWhichAllFitsLetsThePageTurn() {
        start("library")
        val row = row(longer = false)
        row.performTouchInput { swipeRight(durationMillis = 120) }
        screen.waitForIdle()
        assertEquals("Home", chosen())
    }

    // ---- 3: pages further in, and pages opened by themselves

    @Test
    fun twoQuickTapsOpenOnePage() {
        val a = start()
        shadowOf(a).setIsTaskRoot(false)
        val t = screen.onNode(hasContentDescription("Settings") and hasClickAction())
        screen.mainClock.autoAdvance = false
        t.performClick()
        t.performClick()
        screen.mainClock.autoAdvance = true
        screen.waitForIdle()
        assertNull(chosen())
        back()
        assertEquals("Home", chosen())
        assertFalse(a.isFinishing)
    }

    /**
     * The finger goes across the bar at the head: the sky and the lines below it are things to
     * press.
     */
    @Test
    fun pagesFurtherInDoNotTurn() {
        start()
        click(hasContentDescription("Settings"))
        assertNull(chosen())
        toLeft()
        toRight()
        assertNull(chosen())
        assertTrue(shown("Taps, swipes and keys"))
        back()
        assertEquals("Home", chosen())
    }

    @Test
    fun theFrameCanBeginWithTheLibrary() {
        start("library")
        assertEquals("Library", chosen())
        assertTrue(shown("· 14 books"))
        toLeft()
        assertEquals("Library", chosen())
        toRight()
        toRight()
        assertEquals("Home", chosen())
    }

    @Test
    fun aPageOpenedByItselfLiesBelowTheMainPages() {
        val a = start(Page.STORED.route)
        assertNull(chosen())
        shadowOf(a).setIsTaskRoot(false)
        val shelves = shelves()
        screen.runOnUiThread { shelves.choose() }
        screen.waitForIdle()
        assertTrue("the Library, to choose in", shown("0 selected"))
        back()
        assertEquals("Library", chosen())
        toRight()
        assertEquals("Home", chosen())
        assertFalse(a.isFinishing)
        back()
        assertNull("the page it began with", chosen())
        assertFalse(a.isFinishing)
        back()
        assertTrue(a.isFinishing)
    }

    // ---- 5: Back

    private fun twice(a: ShellActivity) {
        back()
        assertTrue(shown("Press back again to exit"))
        assertFalse("once only says so", a.isFinishing)
        back()
        assertTrue(a.isFinishing)
    }

    @Test
    fun backLeavesFromBothMainPages() {
        val a = start()
        shadowOf(a).setIsTaskRoot(false)
        click(hasContentDescription("Settings"))
        assertNull(chosen())
        back()
        assertEquals("Home", chosen())
        assertFalse(a.isFinishing)
        twice(a)
        scenario!!.close()
        val b = start("library")
        shadowOf(b).setIsTaskRoot(false)
        toLeft()
        assertEquals("Series", marked(*groupings))
        click(
            hasContentDescription("Tales of the Harbor", substring = true) or
                hasText("Tales of the Harbor", substring = true)
        )
        assertNull("a page further in", chosen())
        back()
        assertEquals("Library", chosen())
        assertFalse(b.isFinishing)
        back()
        // Only two that follow each other count.
        screen.mainClock.advanceTimeBy(2_500)
        screen.waitForIdle()
        assertFalse(shown("Press back again to exit"))
        assertEquals("the groupings are no way to go back in", "Series", marked(*groupings))
        twice(b)
    }

    // ---- 6: what was left stays

    @Test
    fun eachPageStaysAsItWasLeft() {
        start()
        list().performScrollToNode(hasText("New on the server"))
        screen.waitForIdle()
        val home = down()
        assertTrue(home > 0)
        toLeft()
        assertEquals("Library", chosen())
        click(hasContentDescription("Search your books"))
        screen.onNode(hasSetTextAction()).performTextInput("bells")
        screen.waitForIdle()
        assertTrue(shown("1 found") || shown("1 book"))
        // Away over the empty part of the page: the head is a field now.
        swipe(false, 700f)
        assertEquals("Home", chosen())
        assertTrue(
            "the field has let go",
            screen.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty(),
        )
        assertEquals(home, down(), 1f)
        toLeft()
        assertEquals("Library", chosen())
        screen.onNode(hasSetTextAction()).assertTextContains("bells").assertIsFocused()
        assertFalse(shown("Clockwork Harbor"))
        back()
        assertEquals("Back ends the search first", "Library", chosen())
        assertEquals(0, screen.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size)
        swipe(false, 700f)
        assertEquals(home, down(), 1f)
        // A page further in lies over Home and leaves it as it was, also after a restart.
        list().performScrollToNode(hasText("Series") and hasClickAction())
        screen.waitForIdle()
        val end = down()
        click(hasText("Series") and hasClickAction())
        assertNull(chosen())
        scenario!!.recreate()
        screen.waitForIdle()
        assertNull(chosen())
        back()
        assertEquals("Home", chosen())
        assertEquals(end, down(), 1f)
    }

    @Test
    fun searchFromHomeEndsInTheField() {
        start()
        click(hasContentDescription("Search your books"))
        assertEquals("Library", chosen())
        screen.onNode(hasSetTextAction()).assertIsFocused()
        assertFalse(shown("Continue"))
    }

    // ---- 7: choosing

    @Test
    fun whileSeveralAreChosenThePageStays() {
        start()
        toLeft()
        val shelves = shelves()
        screen.runOnUiThread { shelves.choose() }
        screen.waitForIdle()
        assertTrue(shown("0 selected"))
        swipe(false, 700f)
        toRight()
        assertEquals("Library", chosen())
        assertTrue(shown("0 selected"))
        back()
        assertFalse(shown("0 selected"))
        assertEquals("Library", chosen())
        toRight()
        assertEquals("Home", chosen())
    }
}
