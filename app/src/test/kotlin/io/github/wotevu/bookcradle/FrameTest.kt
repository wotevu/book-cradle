package io.github.wotevu.bookcradle

import android.app.Activity
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.reader.ReaderActivity
import io.github.wotevu.bookcradle.shell.ShellActivity
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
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

/** The new frame signed in, without a server, and before either is chosen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class FrameTest {
    @get:Rule val screen = createEmptyComposeRule()
    private val app
        get() = RuntimeEnvironment.getApplication()

    private var scenario: ActivityScenario<ShellActivity>? = null
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()
    private lateinit var api: Api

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
                    asked += p
                    return when {
                        p.endsWith("/healthcheck") ->
                            MockResponse(body = """{"data":{"version":"v3.6.0"}}""")
                        p.endsWith("/login") ->
                            MockResponse(body = """{"accessToken":"a2","refreshToken":"b2"}""")
                        p.endsWith("/download") ->
                            MockResponse.Builder().body(Buffer().write(epub)).build()
                        p.endsWith("/books") ->
                            MockResponse(body = JSONArray(List(6) { Made.book(it) }).toString())
                        p.endsWith("/shelves") -> MockResponse(body = "[]")
                        "/media/" in p -> MockResponse(code = 404)
                        else -> MockResponse(body = "{}")
                    }
                }
            }
        server.start()
        api = Api(server.url("/").toString())
        Keep.server = api.server.trimEnd('/')
        Keep.user = "reader"
    }

    @After
    fun after() {
        scenario?.close()
        Session.open = null
        server.close()
        Keep.forget()
        Keep.server = ""
        Keep.plain = false
        Covers.source = null
    }

    private fun signedIn() {
        Keep.access = "a"
        Keep.refresh = "b"
        Stores.library(List(6) { Made.book(it) })
    }

    @Suppress("DEPRECATION")
    private fun file(title: String, name: String = "$title.epub") =
        MadeEpub.write(
            File(android.os.Environment.getExternalStorageDirectory(), "Download/$name"),
            MadeEpub.novel(title),
        )

    private fun opened(title: String, percent: Float): Long =
        Files.book(file(title)).id.also { Files.moved(it, percent) }

    private fun start(): ShellActivity {
        scenario?.close()
        scenario = ActivityScenario.launch(ShellActivity::class.java)
        lateinit var a: ShellActivity
        scenario!!.onActivity { a = it }
        screen.waitForIdle()
        return a
    }

    private fun again() {
        scenario!!.moveToState(Lifecycle.State.CREATED)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        screen.waitForIdle()
    }

    private fun started(): Intent? = shadowOf(app).nextStartedActivity

    private fun noneStarted() {
        while (started() != null) Unit
    }

    private fun Intent.opens(c: Class<out Activity>) = component?.className == c.name

    private fun shown(s: String) =
        screen.onAllNodesWithText(s, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun tap(s: String) {
        val m = hasText(s) and hasClickAction()
        val node = screen.onNode(m)
        if (
            screen
                .onAllNodes(m and hasAnyAncestor(hasScrollAction()))
                .fetchSemanticsNodes()
                .isNotEmpty()
        )
            node.performScrollTo()
        node.performClick()
        // On a book a second tap could follow.
        screen.mainClock.advanceTimeBy(300)
        screen.waitForIdle()
    }

    private fun down(s: String) =
        screen
            .onNode(
                hasScrollToNodeAction() and
                    SemanticsMatcher.keyIsDefined(
                        androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange
                    )
            )
            .performScrollToNode(hasText(s))

    private fun hold(s: String) {
        val n =
            screen
                .onAllNodes(hasContentDescription(s, substring = true) and hasClickAction())
                .onFirst()
        n.performScrollTo().performTouchInput { longClick() }
        screen.waitForIdle()
    }

    private fun all(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(all(v.getChildAt(i)))
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(600))

    /**
     * The sign-in page this intent opens, alone on the screen; [then] is what is done on it.
     * Afterwards Home is seen again. True if the page has closed.
     */
    private fun signInPage(i: Intent, then: (ShellActivity) -> Unit): Boolean {
        assertTrue(i.opens(ShellActivity::class.java))
        assertEquals("sign-in", i.getStringExtra("route"))
        scenario!!.moveToState(Lifecycle.State.CREATED)
        val s = ActivityScenario.launch<ShellActivity>(i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        lateinit var a: ShellActivity
        s.onActivity {
            a = it
            shadowOf(it).setIsTaskRoot(false)
        }
        screen.waitForIdle()
        then(a)
        screen.waitForIdle()
        return a.isFinishing.also {
            s.close()
            scenario!!.moveToState(Lifecycle.State.RESUMED)
            screen.waitForIdle()
        }
    }

    private fun back(a: ShellActivity) {
        screen.runOnUiThread { a.onBackPressedDispatcher.onBackPressed() }
        screen.waitForIdle()
    }

    private fun press(v: View, s: String) {
        generateSequence(all(v).last { (it as? TextView)?.text?.toString() == s }) {
                it.parent as? View
            }
            .first { it.hasOnClickListeners() }
            .performClick()
        idle()
    }

    private val ofTheServer =
        listOf(
            "Your shelves",
            "New on the server",
            "Next in your series",
            "New shelf",
            "Can’t reach the server",
        )

    // ---- Before anything is chosen

    @Test
    fun theFirstStartIntroducesTheApp() {
        start()
        assertNull("nothing on top of it", started())
        tap("Get started")
        assertTrue(shown("Where are your books?"))
        // Books have to come from somewhere before the other steps make sense.
        screen.onNode(hasText("Next")).assertIsNotEnabled()
        tap("Only the books on this phone")
        assertTrue(S.noServer())
        tap("Next")
        assertTrue(shown("Pick a theme"))
        tap("Paper")
        assertEquals("paper", S.appTheme())
        tap("Skip")
        assertTrue(shown("No books yet"))
        // Once, Home shows that there is something beside it. A tap ends that, and the button that
        // was meant is pressed.
        assertTrue(shown("Swipe left for your Library"))
        // While the page gives way: a touch must not be taken for stopping it.
        screen.mainClock.autoAdvance = false
        screen.mainClock.advanceTimeBy(1700)
        tap("Open my files")
        screen.mainClock.autoAdvance = true
        screen.waitForIdle()
        assertFalse(shown("Swipe left for your Library"))
        assertTrue("the button was pressed", shown("Files on this phone"))
        screen.onRoot().performTouchInput {
            swipe(Offset(width * .15f, 60 * density), Offset(width * .85f, 60 * density), 150)
        }
        screen.waitForIdle()
        S.swipeHint.set(true)
        screen.waitForIdle()
        screen.onRoot().performTouchInput {
            swipe(Offset(width * .85f, 60 * density), Offset(width * .15f, 60 * density), 150)
        }
        screen.waitForIdle()
        assertFalse(shown("Swipe left for your Library"))
        assertTrue("the swipe went through", shown("Files on this phone"))
        assertFalse(S.swipeHint())
        screen.onRoot().performTouchInput {
            swipe(Offset(width * .15f, 60 * density), Offset(width * .85f, 60 * density), 150)
        }
        screen.waitForIdle()
        assertTrue(shown("No books yet"))
        // Only once.
        start()
        assertFalse(shown("Get started"))
        assertTrue(shown("No books yet"))
    }

    @Test
    fun aTapOnTheLibraryThatPeeksInGoesThere() {
        S.welcomed.set(true)
        S.noServer.set(true)
        S.swipeHint.set(true)
        start()
        screen.mainClock.autoAdvance = false
        // Home has given way as far as it does.
        screen.mainClock.advanceTimeBy(2150)
        // The heading of the Library opens a menu of its own.
        val heading =
            screen.onAllNodes(hasText("My files") and hasClickAction()).fetchSemanticsNodes().map {
                it.boundsInRoot
            }
        val at = heading.first { it.top < 200 }
        screen.onRoot().performTouchInput { click(Offset(at.left + 20 * density, at.center.y)) }
        screen.mainClock.autoAdvance = true
        screen.waitForIdle()
        assertFalse(shown("Swipe left for your Library"))
        assertFalse("nothing opens over Home", shown("Browse the folders on this phone"))
        assertTrue("the Library is there", shown("Files on this phone"))
        assertFalse("Home is gone", shown("No books yet"))
    }

    @Test
    fun theNextStartBringsTheSignInPage() {
        S.welcomed.set(true)
        start()
        val i = started()!!
        assertNull(started())
        assertTrue(shown("Where are your books?"))
        // Back leaves it as it was, and the button on Home brings it again.
        assertTrue(
            signInPage(i) {
                assertTrue(shown("Use without a server"))
                back(it)
            }
        )
        assertFalse(S.noServer())
        tap("Sign in")
        assertTrue("back in the new frame", signInPage(started()!!) { tap("Use without a server") })
        assertTrue(S.noServer())
        again()
        assertFalse(shown("Where are your books?"))
        assertTrue(shown("No books yet"))
        assertTrue(shown("Open my files"))
        // The next start does not ask again.
        noneStarted()
        start()
        assertNull(started())
        assertTrue(asked.isEmpty())
    }

    // ---- Without a server

    @Test
    fun homeShowsThePhonesBooks() {
        S.noServer.set(true)
        val old = opened("Paper Dragons", 80f)
        Thread.sleep(5)
        val id = opened("Clockwork Harbor", 34f)
        S.lastBook.set(id)
        Stats.add(id, 600, 9000, 34f)
        start()
        assertTrue(shown("Clockwork Harbor"))
        assertTrue(shown("34%"))
        assertTrue(shown("Paper Dragons"))
        down("My files")
        assertTrue(shown("2 books opened"))
        assertTrue(shown("Sign in to a server"))
        assertEquals(emptyList<String>(), ofTheServer.filter { shown(it) })
        assertTrue(
            screen
                .onAllNodesWithContentDescription("Search your books")
                .fetchSemanticsNodes()
                .isEmpty()
        )
        tap("My files")
        assertTrue(shown("Files on this phone"))
        assertNull(started())
        start()
        tap("Continue")
        assertEquals(id, started()!!.getLongExtra("book", 0))
        screen
            .onAllNodes(
                hasContentDescription("Paper Dragons", substring = true) and hasClickAction()
            )
            .onFirst()
            .performScrollTo()
            .performClick()
        screen.mainClock.advanceTimeBy(300)
        screen.waitForIdle()
        assertEquals(old, started()!!.getLongExtra("book", 0))
        assertTrue("$asked", asked.isEmpty())
    }

    @Test
    fun theMenuOfAFileOffersWhatCanBeDone() {
        S.noServer.set(true)
        val id = opened("Clockwork Harbor", 34f)
        val other = opened("Paper Dragons", 10f)
        S.lastBook.set(id)
        val a = start()
        hold("Paper Dragons")
        for (s in
            listOf(
                "Read",
                "Read aloud",
                "About this book",
                "Upload to server",
                "Share file",
                "Show in My Files",
                "Remove from list",
                "Delete file",
            )) assertTrue(s, shown(s))
        for (s in
            listOf(
                "Download",
                "Shelves",
                "Mark as finished",
                "Pin to top",
                "Find details online",
                "Edit details",
                "More",
            )) assertFalse(s, shown(s))
        tap("Upload to server")
        idle()
        assertTrue(shown("Sign in to a server to upload books."))
        Pressing(screen).press("Sign in")
        assertFalse(a.covered)
        assertEquals("sign-in", started()!!.getStringExtra("route"))
        // The page of the book, which a file of the phone has too.
        hold("Paper Dragons")
        tap("About this book")
        screen.waitForIdle()
        assertFalse(a.covered)
        assertTrue(shown("My reading"))
        screen.runOnUiThread { a.onBackPressedDispatcher.onBackPressed() }
        screen.waitForIdle()
        hold("Paper Dragons")
        tap("Remove from list")
        assertNotNull("it asks first", Files.row(other))
        tap("Remove")
        assertNull(Files.row(other))
        assertFalse(shown("Paper Dragons"))
        assertTrue(File(Files.row(id)!!.path).exists())
        assertTrue("$asked", asked.isEmpty())
    }

    @Test
    fun aDeletedFileIsGone() {
        S.noServer.set(true)
        val id = opened("Clockwork Harbor", 34f)
        val other = opened("Paper Dragons", 10f)
        S.lastBook.set(id)
        val f = File(Files.row(other)!!.path)
        start()
        hold("Paper Dragons")
        tap("Delete file")
        tap("Cancel")
        assertTrue(f.exists())
        hold("Paper Dragons")
        tap("Delete file")
        tap("Delete")
        assertFalse(f.exists())
        assertNull(Files.row(other))
        assertFalse(shown("Paper Dragons"))
    }

    @Test
    fun storedBooksOfTheServerStay() =
        runBlocking<Unit> {
            signedIn()
            Copies.fetch(api, Library.find(100)!!, kept = true)
            val id = opened("Clockwork Harbor", 34f)
            S.lastBook.set(100)
            val a = start()
            noneStarted()
            // Signed out in the settings.
            screen.onNodeWithContentDescription("Settings").performClick()
            screen.waitForIdle()
            tap("Server and sign-in")
            assertTrue(shown("Signed in as reader"))
            tap("Sign out")
            assertTrue("it asks first", Keep.known)
            screen
                .onNode(hasText("Sign out") and hasClickAction() and hasAnyAncestor(isDialog()))
                .performScrollTo()
                .performClick()
            screen.waitForIdle()
            assertTrue(shown("Sign in to a server"))
            assertFalse(shown("Sign out"))
            back(a)
            back(a)
            assertFalse(Keep.known)
            assertEquals(1, asked.count { it.endsWith("/auth/logout") })
            assertEquals("it can still be read", 100L, S.lastBook())
            assertTrue(shown("Where are your books?"))
            asked.clear()
            S.noServer.set(true)
            screen.waitForIdle()
            assertTrue(shown("The Lantern Keeper"))
            down("From your server")
            assertTrue(shown("From your server"))
            assertEquals(emptyList<String>(), ofTheServer.filter { shown(it) })
            assertEquals(setOf(100L, id), Books.recent().map { it.id }.toSet())
            down("Sign in to a server")
            hold("The Lantern Keeper")
            for (s in
                listOf(
                    "Read",
                    "About this book",
                    "Add to home screen",
                    "Remove from this phone",
                )) assertTrue(s, shown(s))
            for (s in listOf("Shelves", "Share file", "Mark as unread", "Download")) assertFalse(
                s,
                shown(s),
            )
            tap("Read")
            assertEquals(100L, started()!!.getLongExtra("book", 0))
            down("Sign in to a server")
            hold("The Lantern Keeper")
            tap("Remove from this phone")
            assertFalse(Copies.has(100))
            assertFalse(shown("From your server"))
            assertTrue(shown("Clockwork Harbor"))
            assertTrue("$asked", asked.isEmpty())
        }

    @Test
    fun aBookThatIsNotHereIsNeverOpened() {
        S.noServer.set(true)
        opened("Clockwork Harbor", 34f)
        val a = start()
        noneStarted()
        screen.runOnUiThread {
            io.github.wotevu.bookcradle.shell
                .StageDoors(
                    a,
                    androidx.lifecycle
                        .ViewModelProvider(a)[
                            io.github.wotevu.bookcradle.shell.ShellViewModel::class.java],
                )
                .read(103)
        }
        screen.waitForIdle()
        assertNull(started())
        assertTrue(shown("This book is on your server. Sign in to read it."))
        assertTrue(asked.isEmpty())
    }

    @Test
    fun theLastBookOpensAtStart() =
        runBlocking<Unit> {
            S.noServer.set(true)
            val id = opened("Clockwork Harbor", 34f)
            S.lastBook.set(id)
            S.readerOpen.set(true)
            start()
            assertTrue(
                started()!!.let {
                    it.opens(ReaderActivity::class.java) && it.getLongExtra("book", 0) == id
                }
            )
            S.startWith.set(Start.HOME.ordinal)
            start()
            assertNull(started())
            S.startWith.set(Start.WHERE_LEFT.ordinal)
            // One of the server that is not here; then the same one, stored.
            S.lastBook.set(100)
            start()
            assertNull(started())
            signedIn()
            Copies.fetch(api, Library.find(100)!!, kept = true)
            Keep.forget()
            asked.clear()
            start()
            assertEquals(100L, started()!!.getLongExtra("book", 0))
            // Before anything is chosen only the sign-in page comes.
            S.noServer.set(false)
            start()
            assertEquals("sign-in", started()!!.getStringExtra("route"))
            assertNull(started())
            assertTrue("$asked", asked.isEmpty())
        }

    @Test
    fun signingInFromHome() {
        S.noServer.set(true)
        val id = opened("Clockwork Harbor", 34f)
        S.lastBook.set(id)
        start()
        down("Sign in to a server")
        tap("Sign in to a server")
        // Changing one's mind leads back.
        assertTrue(signInPage(started()!!) { back(it) })
        assertTrue(S.noServer())
        tap("Sign in to a server")
        assertTrue(
            signInPage(started()!!) {
                fun type(name: String, s: String) =
                    screen
                        .onNode(hasContentDescription(name) and hasSetTextAction())
                        .performTextReplacement(s)
                type("Server address", api.server)
                type("Username", "reader")
                type("Password", "made-up")
                screen
                    .onNode(hasText("Sign in") and hasClickAction())
                    .performScrollTo()
                    .performClick()
            }
        )
        assertFalse(S.noServer())
        again()
        assertEquals(6, Library.books.size)
        assertTrue(shown("Clockwork Harbor"))
        down("New on the server")
        assertTrue(shown("New on the server"))
        assertTrue("files of the phone keep their place", shown("My files"))
    }

    // ---- Signed in

    @Test
    fun aFileBesideTheServersBooks() {
        signedIn()
        val id = opened("Notes on Bells", 34f)
        S.lastBook.set(id)
        start()
        assertTrue(shown("Notes on Bells"))
        assertTrue(shown("The Lantern Keeper"))
        assertFalse("a file has no series here", shown("Next in your series"))
        noneStarted()
        tap("Continue")
        assertEquals(id, started()!!.getLongExtra("book", 0))
        // Gone files leave the list when the app is looked at again.
        io.github.wotevu.bookcradle.library.LocalFiles.allowed = { true }
        File(Files.row(id)!!.path).delete()
        again()
        assertNull(Files.row(id))
        assertFalse(shown("Notes on Bells"))
        assertEquals(0L, S.lastBook())
    }
}
