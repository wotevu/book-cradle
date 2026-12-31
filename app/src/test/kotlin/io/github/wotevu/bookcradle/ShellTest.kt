package io.github.wotevu.bookcradle

import android.app.Activity
import android.content.Intent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.library.Shelf
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.reader.ReaderActivity
import io.github.wotevu.bookcradle.shell.IntoBook
import io.github.wotevu.bookcradle.shell.ShellActivity
import io.github.wotevu.bookcradle.time.now
import java.util.Collections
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
import org.robolectric.annotation.Config

/**
 * The new frame as a whole: the two main pages, Back, what a tap and a long press do, and the way
 * to and from the older screens.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class ShellTest {
    @get:Rule val screen = createEmptyComposeRule()
    private val app
        get() = RuntimeEnvironment.getApplication()

    private var scenario: ActivityScenario<ShellActivity>? = null
    private val server = MockWebServer()
    private val asked = Collections.synchronizedList(ArrayList<String>())

    @Before fun before() = Shown.library()

    @After
    fun after() {
        scenario?.close()
        server.close()
        Session.open = null
        io.github.wotevu.bookcradle.library.Covers.source = null
    }

    private fun start(): ShellActivity {
        scenario = ActivityScenario.launch(ShellActivity::class.java)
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

    /** A screen that is the only one of its window is left by its arrow as by Back. */
    private fun arrowLeaves(i: Intent) {
        scenario = ActivityScenario.launchActivityForResult(i)
        val a = now()
        shadowOf(a).setIsTaskRoot(false)
        assertFalse(a.isFinishing)
        screen.onNode(hasContentDescription("Back") and hasClickAction()).performClick()
        screen.waitForIdle()
        assertTrue(a.isFinishing)
    }

    @Test fun theArrowLeavesTheSignIn() = arrowLeaves(ShellActivity.signIn(app))

    @Test
    fun theArrowLeavesTheBookPageOfTheReader() =
        arrowLeaves(ShellActivity.bookPage(app, Shown.OPEN))

    /** The height of what covers the lower edge of the window, for system bars of [high] pixels. */
    private fun strip(high: Int, buttons: Boolean): Int {
        val room = Insets.of(0, 0, 0, high)
        val bars =
            WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), room)
                .setInsets(
                    WindowInsetsCompat.Type.tappableElement(),
                    if (buttons) room else Insets.NONE,
                )
                .build()
        scenario!!.onActivity { ViewCompat.dispatchApplyWindowInsets(it.window.decorView, bars) }
        screen.waitForIdle()
        return screen.onNodeWithTag("keys").fetchSemanticsNode().size.height
    }

    @Test
    fun nothingShowsBetweenTheButtonsOfThePhone() {
        start()
        assertEquals(126, strip(126, buttons = true))
        library()
        assertEquals(126, strip(126, buttons = true))
    }

    @Test
    fun gesturesNeedNoRoomOfTheirOwn() {
        start()
        assertEquals(0, strip(60, buttons = false))
    }

    private fun started(): Intent? = shadowOf(app).nextStartedActivity

    private fun Intent.opens(c: Class<out Activity>) = component?.className == c.name

    private fun text(s: String) = screen.onNodeWithText(s, useUnmergedTree = true)

    private fun shown(s: String) =
        screen.onAllNodesWithText(s, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun tap(s: String) {
        val node = screen.onNode(hasText(s) and hasClickAction())
        // Not everything lies on a page that scrolls.
        if (
            screen
                .onAllNodes(hasText(s) and hasClickAction() and hasAnyAncestor(hasScrollAction()))
                .fetchSemanticsNodes()
                .isNotEmpty()
        )
            node.performScrollTo()
        node.performClick()
        // On a book a second tap could follow.
        screen.mainClock.advanceTimeBy(300)
        screen.waitForIdle()
    }

    /** To the Library: a finger across the head of Home. */
    private fun library() {
        screen.onRoot().performTouchInput {
            swipe(Offset(width * .85f, 60 * density), Offset(width * .15f, 60 * density), 150)
        }
        screen.waitForIdle()
    }

    /** The cover of a book in one of the rows, by the sentence a screen reader hears. */
    private fun cover(s: String) =
        screen.onAllNodes(hasContentDescription(s, substring = true) and hasClickAction()).onFirst()

    private fun hold(s: String) {
        cover(s).performScrollTo().performTouchInput { longClick() }
        screen.waitForIdle()
    }

    /** A server that knows the made-up books and writes down what it is asked to change. */
    private fun answer() {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.url.encodedPath
                    val body = request.body?.utf8() ?: ""
                    if (request.method != "GET") asked += "${request.method} $path $body"
                    return MockResponse.Builder()
                        .body(
                            when {
                                path == "/api/v1/books" ->
                                    JSONArray(List(14) { Shown.book(it) }).toString()
                                path == "/api/v1/shelves" && request.method == "GET" ->
                                    JSONArray(
                                            listOf("Favorites", "Later", "Comfort reads")
                                                .mapIndexed { i, n ->
                                                    JSONObject()
                                                        .put("id", i + 1)
                                                        .put("name", n)
                                                        .put("bookCount", 1)
                                                }
                                        )
                                        .toString()
                                path == "/api/v1/shelves" -> JSONObject().put("id", 9).toString()
                                else -> "{}"
                            }
                        )
                        .build()
                }
            }
        server.start()
        Keep.server = "http://127.0.0.1:${server.port}"
    }

    // ---- The frame

    @Test
    fun itIsTheStartScreen() {
        val main =
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(app.packageName)
        assertEquals(
            listOf(ShellActivity::class.java.name),
            app.packageManager.queryIntentActivities(main, 0).map { it.activityInfo.name },
        )
    }

    @Test
    fun backLeadsOutOfThePagesAndThenOutOfTheApp() {
        val a = start()
        shadowOf(a).setIsTaskRoot(false)
        screen.onNodeWithContentDescription("Settings").performClick()
        screen.waitForIdle()
        assertFalse(shown("Continue"))
        back()
        assertTrue(shown("Continue"))
        assertFalse(a.isFinishing)
        back()
        back()
        assertTrue(a.isFinishing)
    }

    @Test
    fun theChosenPageOutlivesTheScreen() {
        start()
        library()
        assertTrue(shown("· 14 books"))
        scenario!!.recreate()
        screen.waitForIdle()
        assertTrue(shown("· 14 books"))
    }

    @Test
    fun theIntroductionFromTheSettingsEndsOnHome() {
        val a = start()
        shadowOf(a).setIsTaskRoot(false)
        screen.onNodeWithContentDescription("Settings").performClick()
        screen.waitForIdle()
        tap("About Book Cradle")
        tap("Show the introduction")
        tap("Get started")
        tap("Skip")
        assertTrue(shown("Continue"))
        assertTrue(shown("Swipe left for your Library"))
        assertFalse(shown("Show the introduction"))
        back()
        back()
        assertTrue("nothing is left below Home", a.isFinishing)
    }

    @Test
    fun aNewThemeColoursTheRunningApp() {
        val a = start()
        fun ground() = (a.root.background as android.graphics.drawable.ColorDrawable).color
        assertEquals(AppThemes.night.palette.bg.toArgb(), ground())
        screen.runOnIdle { S.appTheme.set("paper") }
        screen.waitForIdle()
        assertSame(a, now())
        assertEquals(AppThemes.paper.palette.bg.toArgb(), ground())
        // The clock stands on the night sky at the head of Home, which is dark in a light theme
        // too; the bar at the foot stands on the page.
        fun bars() = androidx.core.view.WindowCompat.getInsetsController(a.window, a.root)
        assertFalse(bars().isAppearanceLightStatusBars)
        assertTrue(bars().isAppearanceLightNavigationBars)
        screen.onNodeWithContentDescription("Settings").performClick()
        screen.waitForIdle()
        assertTrue("a page without the sky", bars().isAppearanceLightStatusBars)
        back()
        assertFalse(bars().isAppearanceLightStatusBars)
        // The backup carries it, and a theme this version does not know is Night.
        assertEquals("paper", JSONObject(S.export()).getString("appTheme"))
        S.appTheme.set("from the future")
        assertSame(AppThemes.night, AppThemes.chosen())
    }

    // ---- Books

    @Test
    fun continueAndReadAloudOpenTheLastBook() {
        start()
        tap("Continue")
        started()!!.let {
            assertTrue(it.opens(ReaderActivity::class.java))
            assertEquals(Shown.OPEN, it.getLongExtra("book", 0))
            assertFalse(it.getBooleanExtra("speak", false))
        }
        tap("Read aloud")
        started()!!.let {
            assertEquals(Shown.OPEN, it.getLongExtra("book", 0))
            assertTrue(it.getBooleanExtra("speak", false))
        }
    }

    @Test
    fun aTapOnACoverOpensThatBook() {
        start()
        cover("Thirteen Bells").performScrollTo().performClick()
        screen.waitForIdle()
        assertNull("a second tap could follow", started())
        screen.mainClock.advanceTimeBy(300)
        screen.waitForIdle()
        assertEquals(112L, started()!!.getLongExtra("book", 0))
    }

    @Test
    fun aDoubleTapOpensThePageOfTheBook() {
        start()
        cover("Thirteen Bells").performScrollTo().performTouchInput { doubleClick() }
        screen.mainClock.advanceTimeBy(300)
        screen.waitForIdle()
        assertNull("it is not read", started())
        assertFalse("Home is gone", shown("Book Cradle"))
        assertTrue(shown("Thirteen Bells"))
    }

    @Test
    fun theLastBookOpensAtStartOnlyIfItWasOpen() {
        val main =
            Intent(app, ShellActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
        S.readerOpen.set(false)
        Robolectric.buildActivity(ShellActivity::class.java, main).setup()
        assertNull(started())
        S.readerOpen.set(true)
        Robolectric.buildActivity(ShellActivity::class.java, main).setup()
        assertEquals(Shown.OPEN, started()!!.getLongExtra("book", 0))
    }

    @Test
    fun theMenuPinsAndUnpins() {
        start()
        hold("Thirteen Bells")
        assertTrue(shown("Pin to top"))
        tap("Pin to top")
        assertTrue(Shelf.pinned(Library.find(112)!!))
        assertFalse("the sheet is gone", shown("Edit details"))
        hold("Thirteen Bells")
        tap("Unpin")
        assertFalse(Shelf.pinned(Library.find(112)!!))
    }

    @Test
    fun theMenuTellsTheServer() {
        answer()
        start()
        hold("Thirteen Bells")
        tap("Mark as finished")
        assertTrue(
            "$asked",
            asked.any { it.startsWith("POST /api/v1/books/status") && "112" in it && "READ" in it },
        )
        hold("The Lantern Keeper")
        tap("Mark as unread")
        assertTrue("$asked", asked.any { "UNREAD" in it && "100" in it })
    }

    @Test
    fun theMenuPutsABookOnShelves() {
        // Thirteen Bells stands on "Favorites" (1). It goes on "Later" (2) as well, and on a new
        // shelf.
        answer()
        start()
        hold("Thirteen Bells")
        tap("Shelves")
        // Home has a shelf of that name too, behind the sheet.
        screen.onAllNodes(hasText("Later") and hasClickAction()).onLast().performClick()
        screen.waitForIdle()
        tap("Save")
        val sent =
            JSONObject(
                asked
                    .single { it.startsWith("POST /api/v1/books/shelves") }
                    .substringAfter("shelves ")
            )
        assertEquals("[2]", sent.getJSONArray("shelvesToAssign").toString())
        assertEquals("[]", sent.getJSONArray("shelvesToUnassign").toString())
        assertEquals("[112]", sent.getJSONArray("bookIds").toString())
        hold("Thirteen Bells")
        tap("Shelves")
        screen.onAllNodes(hasText("New shelf") and hasClickAction()).onLast().performClick()
        screen.waitForIdle()
        screen.onNode(hasSetTextAction()).performTextInput("Rainy days")
        tap("Create shelf")
        assertTrue(
            "$asked",
            asked.any { it.startsWith("POST /api/v1/shelves ") && "Rainy days" in it } &&
                asked.any { "[9]" in it },
        )
    }

    @Test
    fun forgettingAPlaceAsksFirst() {
        answer()
        start()
        hold("Salt and Starlight")
        tap("More")
        tap("Reset progress")
        assertTrue(asked.none { "reset-progress" in it })
        tap("Cancel")
        assertTrue(asked.none { "reset-progress" in it })
        assertEquals(Shown.OPEN, S.lastBook())
        hold("Salt and Starlight")
        tap("More")
        tap("Reset progress")
        tap("Reset")
        assertTrue("$asked", asked.any { "reset-progress" in it && "104" in it })
        assertEquals(0L, S.lastBook())
    }

    @Test
    fun detailsLieOnTopAndBackClosesThem() {
        val a = start()
        hold("Thirteen Bells")
        tap("Book page")
        assertFalse(a.covered)
        a.runOnUiThread { a.push(android.view.View(a)) }
        screen.waitForIdle()
        assertTrue(a.covered)
        back()
        assertFalse(a.covered)
        assertTrue(shown("In this series"))
        back()
        assertTrue(shown("Continue"))
        // On the Library too: Back belongs to the page on top, not to the two pages under it.
        library()
        a.runOnUiThread { a.push(android.view.View(a)) }
        screen.waitForIdle()
        back()
        assertFalse(a.covered)
        assertTrue(shown("· 14 books"))
    }

    @Test
    fun settingsAreAPageOfTheFrame() {
        val a = start()
        screen.onNodeWithContentDescription("Settings").performClick()
        screen.waitForIdle()
        assertFalse(a.covered)
        assertTrue(shown("Taps, swipes and keys"))
        assertNull(started())
        back()
        assertTrue(shown("Continue"))
    }

    @Test
    fun aLockedAppHidesTheMenuToo() {
        start()
        hold("Thirteen Bells")
        assertTrue(shown("Edit details"))
        S.askAtStart.set(true)
        scenario!!.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        scenario!!.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        screen.waitForIdle()
        assertFalse(shown("Edit details"))
    }

    // ---- The server

    @Test
    fun awayFromHomeTheListStays() {
        start()
        assertTrue(shown("Can’t reach the server"))
        assertTrue(shown("Salt and Starlight"))
        answer()
        tap("Try again")
        assertFalse(shown("Can’t reach the server"))
    }

    @Test
    fun signedOutThereIsOneThingToDo() {
        S.welcomed.set(true)
        Keep.forget()
        Library.clear()
        start()
        tap("Sign in")
        val i = started()!!
        assertTrue(i.opens(ShellActivity::class.java))
        assertEquals("sign-in", i.getStringExtra("route"))
        // Signed in there, Home has the books.
        answer()
        Keep.access = "a"
        Keep.refresh = "b"
        Library.clear()
        scenario!!.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        scenario!!.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        screen.waitForIdle()
        assertTrue(shown("Continue"))
        assertFalse(shown("Where are your books?"))
    }

    @Test
    fun theMenuLeadsToAbout() {
        start()
        library()
        fun menu() {
            screen.onNodeWithContentDescription("More").performClick()
            screen.waitForIdle()
        }
        menu()
        tap("About Book Cradle")
        assertTrue(shown("Version ${BuildConfig.VERSION_NAME}"))
        assertNull(started())
        back()
    }

    @Test
    fun aReaderFromTheHomeScreenGoesBackToHome() {
        runBlocking { Copies.open() }
        Session.open = Session(Library.find(Shown.OPEN)!!, Made.contents, Made.source)
        val a =
            Robolectric.buildActivity(ReaderActivity::class.java, IntoBook.reader(app, Shown.OPEN))
                .setup()
                .get()
        shadowOf(a).setIsTaskRoot(true)
        a.act(Act.SHELF)
        assertTrue(a.isFinishing)
        assertTrue(started()!!.opens(ShellActivity::class.java))
    }

    @Test
    fun theVoiceBeginsWhenThePageIsThere() {
        S.tipReader.set(false)
        S.tipAloud.set(false)
        S.askedToRunOn.set(true)
        io.github.wotevu.bookcradle.reader.Speaker.run {
            stop()
            service = null
        } // another test may have left it on
        Session.open = Session(Library.find(Shown.OPEN)!!, Made.contents, Made.source)
        val a =
            Robolectric.buildActivity(
                    ReaderActivity::class.java,
                    IntoBook.reader(app, Shown.OPEN, speak = true),
                )
                .setup()
                .get()
        assertNotNull(a.page.page)
        assertEquals(
            io.github.wotevu.bookcradle.reader.SpeechService::class.java.name,
            shadowOf(app).nextStartedService?.component?.className,
        )
        assertFalse("only once", a.intent.hasExtra("speak"))
        io.github.wotevu.bookcradle.reader.Speaker.stop()
    }

    // ---- What is remembered of a book

    @Test
    fun theChapterIsRememberedForHome() =
        runBlocking<Unit> {
            val b = Library.find(103)!!
            val s = Session(b, Made.contents, Made.source)
            val c = s.load(4)
            s.moved(c, 0, 30f)
            s.moved(c, 200, 33f)
            Session.open = s
            Stops.note()
            val stop = Stops.of(b)!!
            assertEquals("Chapter 5: Brass and Rain", stop.chapter)
            assertTrue("${stop.minutes()}", stop.minutes() > 0)
            // Read on another device since: what this phone remembers is no longer true.
            b.percent = 60f
            assertNull(Stops.of(b))
            assertNull(Stops.of(Library.find(105)!!))
        }
}
