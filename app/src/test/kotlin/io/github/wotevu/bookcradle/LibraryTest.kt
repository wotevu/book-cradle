package io.github.wotevu.bookcradle

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.library.LocalFiles
import io.github.wotevu.bookcradle.library.Shelf
import io.github.wotevu.bookcradle.library.Storage
import io.github.wotevu.bookcradle.reader.ReaderActivity
import io.github.wotevu.bookcradle.shell.BookItem
import io.github.wotevu.bookcradle.shell.ShellActivity
import io.github.wotevu.bookcradle.shelves.Over
import io.github.wotevu.bookcradle.shelves.Piles
import io.github.wotevu.bookcradle.shelves.Place
import io.github.wotevu.bookcradle.shelves.Showing
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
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

/**
 * The Library tab in the running frame, with a made-up server that keeps what it is told, and a
 * made-up phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class LibraryTest {
    @get:Rule val screen = createEmptyComposeRule()
    private val app
        get() = RuntimeEnvironment.getApplication()

    private var scenario: ActivityScenario<ShellActivity>? = null
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()
    /** The books as the server has them. */
    private val books = LinkedHashMap<Long, JSONObject>()
    @Volatile private var refuses = false
    /** The server does not answer questions about filters. */
    @Volatile private var noFilters = false
    @Volatile private var version = "v3.6.0"
    /** The last question of each kind about filters, decoded. */
    private val questions = java.util.concurrent.ConcurrentHashMap<String, List<String?>>()
    private val storages = LocalFiles.storages
    private lateinit var root: File
    private lateinit var api: Api

    @Before
    fun before() {
        Library.listeners.clear()
        Shown.library()
        repeat(14) { books[100L + it] = Shown.book(it) }
        val epub = MadeEpub.zip(MadeEpub.novel("The Lantern Keeper", 4))
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val p = request.url.encodedPath
                    val body = request.body?.utf8() ?: ""
                    asked += "${request.method} $p $body"
                    if (request.method != "GET" && refuses)
                        return MockResponse(
                            code = 403,
                            body = """{"message":"You may not do that"}""",
                        )
                    if (p.endsWith("/healthcheck"))
                        return MockResponse(body = """{"data":{"version":"$version"}}""")
                    if (noFilters && ("/facets" in p || p.endsWith("/ids")))
                        return MockResponse(code = 500, body = """{"message":"Out of order"}""")
                    synchronized(books) { FacetServer.answer(request.url, books.values) }
                        ?.let {
                            questions[p.substringAfterLast('/')] =
                                request.url.queryParameterValues("facet")
                            return MockResponse(body = it)
                        }
                    return when {
                        p.endsWith("/download") ->
                            MockResponse.Builder().body(Buffer().write(epub)).build()
                        p == "/api/v1/books" ->
                            MockResponse(body = JSONArray(books.values.toList()).toString())
                        p == "/api/v1/shelves" && request.method == "GET" ->
                            MockResponse(
                                body =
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
                            )
                        // Grimmory knows no other kinds of icons and refuses the whole request.
                        p == "/api/v1/shelves" ->
                            if (
                                JSONObject(body).getString("iconType") in
                                    listOf("LUCIDE", "CUSTOM_SVG")
                            )
                                MockResponse(body = """{"id":9}""")
                            else
                                MockResponse(
                                    code = 400,
                                    body = """{"message":"Request body is missing or malformed"}""",
                                )
                        p == "/api/magic-shelves" ->
                            MockResponse(body = """[{"id":4,"name":"Long ones"}]""")
                        p == "/api/v1/users/me" ->
                            MockResponse(body = """{"permissions":{"canBulkEditMetadata":true}}""")
                        p == "/api/v1/books/status" -> {
                            val o = JSONObject(body)
                            for (i in ids(o)) books[i]!!
                                .put("readStatus", o.getString("status"))
                                .put("epubProgress", JSONObject.NULL)
                            MockResponse(body = "{}")
                        }
                        else -> MockResponse(body = "{}")
                    }
                }
            }
        server.start()
        api = Api("http://127.0.0.1:${server.port}")
        Keep.server = api.server
        runBlocking { Copies.open() }
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app,
            Configuration.Builder().setExecutor(Executor { it.run() }).build(),
        )
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        LocalFiles.allowed = { true }
        @Suppress("DEPRECATION") run { root = android.os.Environment.getExternalStorageDirectory() }
        root.listFiles()?.forEach { it.deleteRecursively() }
    }

    @After
    fun after() {
        scenario?.close()
        Session.open = null
        server.close()
        Covers.source = null
        LocalFiles.allowed = { false }
        LocalFiles.storages = storages
        Keep.forget()
        Keep.server = ""
        Keep.plain = false
        Library.listeners.clear()
    }

    private fun ids(o: JSONObject) =
        o.getJSONArray("bookIds").let { a -> List(a.length()) { a.getLong(it) } }

    private fun start(tab: Boolean = true): ShellActivity {
        scenario?.close()
        scenario = ActivityScenario.launch(ShellActivity::class.java)
        lateinit var a: ShellActivity
        scenario!!.onActivity { a = it }
        screen.waitForIdle()
        if (tab) turn(true)
        return a
    }

    /**
     * To the Library, which lies beside Home, or back: a finger across the head of the page, where
     * nothing else moves sideways.
     */
    private fun turn(left: Boolean) {
        screen.onRoot().performTouchInput {
            val y = 60 * density
            val a = Offset(width * .85f, y)
            val b = Offset(width * .15f, y)
            if (left) swipe(a, b, 150) else swipe(b, a, 150)
        }
        screen.waitForIdle()
    }

    private fun again() {
        scenario!!.moveToState(Lifecycle.State.CREATED)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        screen.waitForIdle()
    }

    private fun back() {
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        screen.waitForIdle()
    }

    /** Closes the sheet; it is a window with a Back of its own, which a test cannot press. */
    private fun over(): Over? {
        var o: Over? = null
        scenario!!.onActivity {
            o =
                androidx.lifecycle
                    .ViewModelProvider(it)[
                        io.github.wotevu.bookcradle.shelves.ShelvesViewModel::class.java]
                    .over
                    .value
        }
        return o
    }

    private fun shut() {
        scenario!!.onActivity {
            androidx.lifecycle
                .ViewModelProvider(it)[
                    io.github.wotevu.bookcradle.shelves.ShelvesViewModel::class.java]
                .close()
        }
        screen.waitForIdle()
    }

    private fun started(): Intent? = shadowOf(app).nextStartedActivity

    private fun Intent.opens(c: Class<out Activity>) = component?.className == c.name

    private fun shown(s: String) =
        screen
            .onAllNodes(hasText(s) and there, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .isNotEmpty()

    private fun tab(s: String) {
        screen.onNode(hasText(s) and isSelectable()).performClick()
        screen.waitForIdle()
    }

    /** Another place in the menu of the heading. */
    private fun source(s: String) {
        heading("Choose where the books are")
        tap(s)
    }

    private fun library(s: String) {
        heading("Choose a library")
        tap(s)
    }

    /** Opens a menu by what it says to a screen reader. */
    private fun heading(label: String) {
        screen
            .onNode(
                SemanticsMatcher(label) {
                    it.config.getOrNull(SemanticsActions.OnClick)?.label == label
                }
            )
            .performClick()
        screen.waitForIdle()
    }

    private fun tap(s: String) {
        val m = hasText(s) and hasClickAction()
        val node = screen.onAllNodes(m).onLast()
        // Not everything lies on something that scrolls.
        try {
            node.performScrollTo()
        } catch (_: AssertionError) {}
        node.performClick()
        // On a book a second tap could follow.
        screen.mainClock.advanceTimeBy(300)
        screen.waitForIdle()
    }

    private fun button(s: String) {
        screen.onAllNodes(hasContentDescription(s) and hasClickAction()).onLast().performClick()
        screen.waitForIdle()
    }

    /** The one button for how the list is shown. */
    private fun sort() {
        screen
            .onAllNodes(
                (hasTextExactly("Sort and filter") or hasTextExactly("Sort")) and hasClickAction()
            )
            .onLast()
            .performClick()
        screen.waitForIdle()
    }

    private fun cover(s: String) =
        screen.onAllNodes(hasContentDescription(s, substring = true) and hasClickAction()).onFirst()

    private fun touch(s: String) {
        cover(s).performScrollTo().performClick()
        // On a book a second tap could follow.
        screen.mainClock.advanceTimeBy(300)
        screen.waitForIdle()
    }

    private fun hold(s: String) {
        cover(s).performScrollTo().performTouchInput { longClick() }
        screen.waitForIdle()
    }

    /** The books and piles on the page, in reading order. */
    private fun page() =
        screen
            .onAllNodes(
                hasClickAction() and
                    !hasSetTextAction() and
                    SemanticsMatcher("a cover") { n ->
                        n.config
                            .getOrNull(SemanticsProperties.ContentDescription)
                            ?.firstOrNull()
                            ?.let { ", " in it } == true
                    }
            )
            .fetchSemanticsNodes()
            .sortedWith(compareBy({ it.boundsInRoot.top.toInt() }, { it.boundsInRoot.left }))
            .map { it.config[SemanticsProperties.ContentDescription].first().substringBefore(", ") }

    private fun changes() = asked.filter { !it.startsWith("GET") }

    private fun all(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(all(v.getChildAt(i)))
    }

    private fun type(s: String) {
        screen.onNode(hasSetTextAction()).performTextInput(s)
        screen.waitForIdle()
    }

    // ---- The same books in the same order as on the older shelf

    private val item: (Book) -> BookItem = {
        BookItem.of(it, emptySet(), S.strings(S.pinned).toSet())
    }

    /** What is always asked for: any of the formats the app reads. */
    private val formats = listOf("EPUB", "AZW3", "MOBI", "FB2").map { "file_type:$it" }

    @Test
    fun theOrderIsThatOfTheOlderShelf() {
        val l = Made.books(30)
        Shelf.pin(l[7], true)
        Shelf.pin(l[0], true)
        for (sort in Shelf.sorts.indices) for (turned in listOf(false, true)) for (filter in
            0..7) for (find in listOf("", "harbor", "the m", "nothing at all")) {
            S.shelfSort.set(sort)
            S.shelfReverse.set(turned)
            S.shelfUnread.set(filter and 1 == 0)
            S.shelfReading.set(filter and 2 == 0)
            S.shelfFinished.set(filter and 4 == 0)
            val old = Shelf.books("all", find, l).map { it.id }
            val says = "$sort $turned $filter $find"
            assertEquals(
                says,
                old,
                (if (find.isEmpty()) Piles.all(false, l, item)
                    else Piles.found(find, null, false, l, item))
                    .map { (it as Place.One).book.id },
            )
            if (find.isNotEmpty()) continue
            // Piles take the place of the first of their books and leave the others as they were.
            val piled = Piles.all(true, l, item)
            val inPiles =
                piled
                    .filterIsInstance<Place.Many>()
                    .flatMap { p -> p.pile.books.map { it.id } }
                    .toSet()
            assertEquals(
                says,
                old.toSet(),
                piled.filterIsInstance<Place.One>().map { it.book.id }.toSet() + inPiles,
            )
            assertEquals(
                says,
                piled
                    .map { p ->
                        when (p) {
                            is Place.One -> old.indexOf(p.book.id)
                            is Place.Many ->
                                p.pile.books.filter { !it.pinned }.minOf { old.indexOf(it.id) }
                        }
                    }
                    .sorted(),
                piled.map { p ->
                    when (p) {
                        is Place.One -> old.indexOf(p.book.id)
                        is Place.Many ->
                            p.pile.books.filter { !it.pinned }.minOf { old.indexOf(it.id) }
                    }
                },
            )
        }
    }

    @Test
    fun thePilesAreTheGroupsOfTheOlderShelf() {
        val l = Made.books(30)
        val shelves = listOf("Favorites" to 3, "Empty one" to 0)
        for (k in Shelf.Kind.entries.filter { it != Shelf.Kind.ALL }) {
            val piles = Piles.piles(k, l, shelves, item).map { (it as Place.Many).pile }
            assertEquals("$k", Shelf.groups(k, l, shelves), piles.map { it.name to it.books.size })
            for (p in piles) assertEquals(
                "$k ${p.name}",
                Shelf.books(p.group, "", l).map { it.id }.toSet(),
                p.books.map { it.id }.toSet(),
            )
        }
        // Hidden books are not counted, a pile of nothing but hidden ones is gone, and an empty
        // shelf stays.
        S.shelfUnread.set(false)
        S.shelfReading.set(false)
        val left =
            Piles.piles(Shelf.Kind.FAVORITES, l, shelves, item).map { (it as Place.Many).pile }
        assertTrue(left.any { it.name == "Empty one" })
        for (p in left) assertTrue(p.books.all { it.finished })
        assertEquals(
            listOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0),
            run {
                S.shelfUnread.set(true)
                S.shelfReading.set(true)
                S.shelfSort.set(2)
                (Piles.piles(Shelf.Kind.SERIES, l, shelves, item).single() as Place.Many)
                    .pile
                    .books
                    .map { it.book.seriesNumber }
            },
        )
    }

    // ---- The server's side

    @Test
    fun booksAndPilesOnThePage() {
        S.shelfSort.set(4)
        start()
        assertTrue(shown("· 14 books"))
        assertEquals(
            listOf("Tales of the Harbor", "A Map of Quiet Rivers", "The Ninth Apprentice"),
            page().take(3),
        )
        touch("A Map of Quiet Rivers")
        started()!!.let {
            assertTrue(it.opens(ReaderActivity::class.java))
            assertEquals(102L, it.getLongExtra("book", 0))
        }
        // The pile opens in reading order, Back leads out of it, and a book in it opens too.
        // A series has a page of its own; Back leads out of it.
        touch("Tales of the Harbor")
        assertFalse(shown("· 14 books"))
        assertFalse("a page of its own", shown("Grimmory"))
        back()
        assertTrue(shown("· 14 books"))
        // Another pile opens on a page of the Library, and a book in it opens too.
        tap("Authors")
        assertEquals(listOf("Ines Vale", "Jonah Reed", "Mira Holt", "Teo Brandt"), page())
        touch("Ines Vale")
        assertTrue(shown("3 books"))
        assertFalse("a page of its own", shown("Grimmory"))
        touch("A Map of Quiet Rivers")
        assertEquals(102L, started()!!.getLongExtra("book", 0))
        back()
        // If the app is to begin with the Library, it shows what was looked at last.
        S.startWith.set(Start.LIBRARY.ordinal)
        start(tab = false)
        assertEquals("Ines Vale", page().first())
    }

    @Test
    fun orderAndFilters() {
        S.shelfSort.set(4)
        start()
        sort()
        assertNull("a small menu, no sheet", over())
        tap("Title")
        assertEquals(0, S.shelfSort())
        assertFalse("choosing closes it", shown("Date added"))
        // The chosen one turns round and stays, so that the turn is seen.
        sort()
        tap("Title")
        assertTrue(S.shelfReverse())
        assertTrue(shown("Title, Z to A · tap to reverse"))
        tap("Title")
        assertFalse(S.shelfReverse())
        again()
        sort()
        tap("Layout")
        tap("Group by series")
        assertFalse(S.libraryPiles())
        shut()
        // The filters are below. Several can be ticked, so the menu stays.
        sort()
        assertNull(over())
        tap("Unread")
        assertFalse(S.shelfUnread())
        again()
        assertTrue(says("1 filter is on"))
        assertEquals(Shelf.books("all").map { it.title }, page())
        sort()
        tap("Reading")
        tap("Finished")
        again()
        assertTrue(says("3 filters are on"))
        assertTrue(shown("Nothing to show"))
        tap("Show all books")
        assertTrue(S.shelfUnread() && S.shelfReading() && S.shelfFinished())
        assertTrue(page().isNotEmpty())
        // Stacks have no order to choose, so there it is only a filter.
        tab("Series")
        assertFalse(shown("Sort and filter"))
        tap("Filter")
        assertFalse(shown("Sort by"))
        assertTrue(shown("Layout"))
    }

    private fun says(s: String) =
        screen
            .onAllNodes(hasContentDescription(s), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .isNotEmpty()

    @Test
    fun theLayoutIsASheetBehindTheMenus() {
        start()
        sort()
        tap("Layout")
        assertEquals(Over.Layout, over())
        assertFalse("the menu made way", shown("Sort by"))
        tap("List")
        assertEquals(Showing.LIST, S.shelfLayout())
        assertFalse(shown("Books per row"))
        tap("Grid")
        assertTrue(shown("Books per row"))
        shut()
        assertTrue(page().isNotEmpty())
    }

    @Test
    fun theOtherSidesHaveTheirOwnOrder() =
        runBlocking<Unit> {
            Copies.fetch(api, Library.find(102)!!, kept = false)
            epub("Download/Clockwork Harbor.epub")
            start()
            tab("Downloaded")
            sort()
            assertNull(over())
            tap("Largest first")
            assertEquals(2, S.libraryCopies())
            assertFalse("the menu is gone", shown("Sort by"))
            source("My files")
            sort()
            tap("Layout")
            assertEquals(Over.FilesLayout, over())
            tap("Grid")
            assertEquals(Showing.GRID, S.filesLayout())
            tap("Folders first")
            assertFalse(S.filesFoldersFirst())
            shut()
            sort()
            tap("Name, Z to A")
            assertEquals(1, S.filesSort())
        }

    @Test
    fun searching() {
        start()
        button("Search your books")
        type("harbor")
        assertEquals(Shelf.books("all", "harbor").map { it.title }, page())
        assertTrue(shown("6 books found"))
        type("zzz")
        assertTrue(shown("Nothing found"))
        back()
        assertTrue(shown("· 14 books"))
        assertTrue(asked.none { "search" in it })
        // The glass on Home leads here.
        turn(false)
        button("Search your books")
        type("bells")
        assertEquals(listOf("Thirteen Bells"), page())
    }

    @Test
    fun pullingDownReadsTheServerAgain() {
        start()
        val before = asked.count { it.startsWith("GET /api/v1/books ") }
        books.remove(102)
        screen
            .onNode(
                hasScrollToNodeAction() and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
            )
            .performTouchInput { swipeDown(startY = height * .3f, endY = height * .95f) }
        screen.waitForIdle()
        assertEquals(before + 1, asked.count { it.startsWith("GET /api/v1/books ") })
        assertTrue(shown("· 13 books"))
    }

    @Test
    fun whenTheServerIsAwayTheListStays() {
        server.close()
        start()
        assertTrue(shown("Can’t reach the server"))
        assertTrue(shown("· 14 books"))
        assertTrue(page().isNotEmpty())
        Library.clear()
        again()
        assertTrue(shown("Try again"))
        assertTrue(shown("Is this phone on your home network?"))
    }

    @Test
    fun theDoorsOfHomeLeadHere() {
        start(tab = false)
        tap("Mira Holt")
        assertTrue(shown("7 books · 2 finished"))
        back()
        assertTrue(shown("Continue"))
        down("Later")
        tap("Later")
        assertTrue(shown("5 books · 1 finished"))
        back()
        down("Edit")
        tap("Edit")
        tap("Later")
        assertEquals("Later", S.favorite())
        assertNull(started())
    }

    @Test
    fun theMenuAtTheTop() {
        val a = start()
        button("More")
        tap("Settings")
        assertTrue(shown("Search settings"))
        back()
        assertTrue(shown("· 14 books"))
        button("More")
        assertNull("a small menu, no sheet", over())
        again()
        assertFalse(shown("Settings"))
        button("More")
        tap("Open a random book")
        assertTrue(started()!!.getLongExtra("book", 0) in 100L..113L)
        val gets = asked.count { it.startsWith("GET /api/v1/books ") }
        button("More")
        tap("Refresh")
        assertEquals(gets + 1, asked.count { it.startsWith("GET /api/v1/books ") })
        button("More")
        tap("Reload all covers")
        assertTrue(page().isNotEmpty())
        button("More")
        tap("Upload a book")
        assertEquals(
            Intent.ACTION_OPEN_DOCUMENT,
            shadowOf(a).nextStartedActivityForResult.intent.action,
        )
    }

    @Test
    fun aLockedAppHidesTheSheet() {
        start()
        sort()
        tap("Layout")
        assertTrue(shown("Books per row"))
        S.askAtStart.set(true)
        again()
        assertFalse(shown("Books per row"))
    }

    @Test
    fun aSmallMenuDoesNotOutliveLeavingTheApp() {
        start()
        sort()
        assertTrue(shown("Date added"))
        again()
        assertFalse(shown("Date added"))
    }

    // ---- Several at once

    @Test
    fun choosingBeginsInTheMenuOfABook() {
        start(tab = false)
        hold("Thirteen Bells")
        tap("More")
        tap("Select more books")
        assertTrue(shown("1 selected"))
        // The way leads through the piles, not to the other sides.
        screen.onNode(hasText("Downloaded")).assertHasNoClickAction()
        touch("A Map of Quiet Rivers")
        assertTrue(shown("2 selected"))
        assertNull("nothing opens", started())
        touch("A Map of Quiet Rivers")
        assertTrue(shown("1 selected"))
        hold("A Map of Quiet Rivers")
        assertTrue(shown("2 selected"))
        // A tap on a pile takes all of it, holding it opens it, and what was chosen stays.
        touch("Tales of the Harbor")
        assertTrue(shown("7 selected"))
        hold("Tales of the Harbor")
        assertEquals(
            listOf(
                "The Lantern Keeper",
                "Clockwork Harbor",
                "Salt and Starlight",
                "Thirteen Bells",
                "The Cartographer's Oath",
                "Moonlit Ledger",
            ),
            page(),
        )
        touch("Moonlit Ledger")
        assertTrue(shown("6 selected"))
        assertTrue(page().contains("Moonlit Ledger"))
        back()
        assertFalse(shown("6 selected"))
        back()
        screen.onNode(hasText("Downloaded")).assertHasClickAction()
        assertTrue("nothing was changed", changes().isEmpty())
    }

    private fun choose(vararg names: String) {
        button("More")
        tap("Select books")
        names.forEach { touch(it) }
    }

    @Test
    fun markingSeveral() {
        start()
        choose("A Map of Quiet Rivers", "Paper Dragons")
        tap("Mark")
        tap("Finished")
        val sent = JSONObject(changes().single().substringAfter("status "))
        assertEquals("READ", sent.getString("status"))
        assertEquals(setOf(102L, 109L), ids(sent).toSet())
        assertFalse(shown("2 selected"))
        assertTrue(
            "as the server says it",
            Library.find(102)!!.finished && Library.find(109)!!.finished,
        )
        assertTrue(
            cover("A Map of Quiet Rivers")
                .fetchSemanticsNode()
                .config[SemanticsProperties.ContentDescription]
                .first()
                .endsWith("Finished")
        )
        choose("A Map of Quiet Rivers")
        tap("Mark")
        tap("Unread")
        assertFalse(Library.find(102)!!.finished)
    }

    @Test
    fun aRefusedChangeIsSaidAndNothingIsPretended() {
        refuses = true
        start()
        choose("A Map of Quiet Rivers", "Paper Dragons")
        val gets = asked.count { it.startsWith("GET /api/v1/books ") }
        tap("Mark")
        tap("Finished")
        assertTrue(shown("You may not do that"))
        assertFalse(Library.find(102)!!.finished)
        assertTrue(
            cover("A Map of Quiet Rivers")
                .fetchSemanticsNode()
                .config[SemanticsProperties.ContentDescription]
                .first()
                .endsWith("71%")
        )
        assertEquals(
            "the list was read again",
            gets + 1,
            asked.count { it.startsWith("GET /api/v1/books ") },
        )
        assertTrue("one can try something else", shown("2 selected"))
    }

    @Test
    fun shelvesOfSeveral() {
        // 102 is on "Comfort reads" (3), 109 on "Favorites" (1).
        start()
        choose("A Map of Quiet Rivers", "Paper Dragons")
        tap("Shelves")
        assertEquals(
            2,
            screen
                .onAllNodesWithText(
                    "1 of 2 on this shelf",
                    substring = true,
                    useUnmergedTree = true,
                )
                .fetchSemanticsNodes()
                .size,
        )
        tap("Later")
        tap("Favorites")
        tap("Favorites")
        tap("Save")
        val o = JSONObject(changes().single().substringAfter("shelves "))
        assertEquals("[2]", o.getJSONArray("shelvesToAssign").toString())
        assertEquals(
            "touched and put back is taken off",
            "[1]",
            o.getJSONArray("shelvesToUnassign").toString(),
        )
        choose("Paper Dragons")
        tap("Shelves")
        tap("New shelf")
        type("Rainy days")
        tap("Create shelf")
        assertTrue(changes().any { it.startsWith("POST /api/v1/shelves ") && "Rainy days" in it })
        assertTrue("[9]" in changes().last())
        // Nothing chosen: that is said, and nothing is asked.
        val n = changes().size
        choose()
        tap("Shelves")
        assertTrue(shown("Select some books first"))
        assertEquals(n, changes().size)
    }

    @Test
    fun theOtherThingsForSeveral() {
        start()
        fun more(name: String): String {
            choose("A Map of Quiet Rivers", "Paper Dragons")
            tap("More")
            tap(name)
            return changes().last()
        }
        more("Lock details").let {
            assertTrue(
                it,
                "toggle-all-lock" in it && "\"LOCK\"" in it && "102" in it && "109" in it,
            )
        }
        more("Unlock details").let { assertTrue(it, "\"UNLOCK\"" in it) }
        more("Fill in details automatically").let {
            assertTrue(it, "REFRESH_METADATA_MANUAL" in it && "102" in it)
        }
        assertFalse(shown("2 selected"))
        // Off a shelf, from the page of that shelf.
        tap("Shelves")
        touch("Comfort reads")
        button("Select books")
        touch("A Map of Quiet Rivers")
        tap("More")
        tap("Remove from this shelf")
        JSONObject(changes().last().substringAfter("shelves ")).let {
            assertEquals("[3]", it.getJSONArray("shelvesToUnassign").toString())
            assertEquals("[102]", it.getJSONArray("bookIds").toString())
        }
        // The same for one book, out of its own menu there.
        hold("A Map of Quiet Rivers")
        tap("More")
        tap("Remove from this shelf")
        assertEquals(2, changes().count { "\"shelvesToUnassign\":[3]" in it })
    }

    // ---- The advanced search

    /** Books with something to choose between; "Aura" is a detail this app does not know. */
    private fun various() {
        for ((id, o) in books) {
            val i = (id - 100).toInt()
            val m = o.getJSONObject("metadata")
            m.put(
                "categories",
                JSONArray(listOf("Fantasy") + if (i % 3 == 0) listOf("Harem") else listOf()),
            )
            m.put("tags", JSONArray(if (i < 4) listOf("Isekai", "Magic") else listOf("Magic")))
            m.put("pageCount", 100 + i * 50)
            m.put("publisher", if (i == 2) "Lamp & Quill, Inc." else "Harbor Press")
            if (i == 5) m.put("aura", "Golden")
            o.put("libraryId", if (o.getString("libraryName") == "Novels") 1 else 2)
        }
        Shown.library(books.values.toList())
        Keep.server = api.server
    }

    /** What the chip of a value says to a screen reader about being chosen. */
    private fun chip(s: String) =
        screen.onAllNodes(
            hasText(s) and
                hasClickAction() and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription)
        )

    private fun choice(s: String) {
        chip(s).onLast().performScrollTo().performClick()
        screen.waitForIdle()
    }

    private fun state(s: String) =
        chip(s).fetchSemanticsNodes().last().config[SemanticsProperties.StateDescription]

    @Test
    fun filtersComeFromTheServerAndNarrowTheBooks() {
        various()
        S.libraryPiles.set(false)
        start()
        button("Search your books")
        button("Filters")
        // A filter without a name here has the server's, and one nobody has a value for is absent.
        for (s in
            listOf(
                "Read status",
                "Genre",
                "Tags",
                "Library",
                "Publisher",
                "Format",
                "Pages",
                "Aura",
            )) assertTrue(s, shown(s))
        assertEquals("only what this app can open", formats, questions["facets"])
        tap("Tags")
        choice("Isekai")
        assertEquals("included", state("Isekai"))
        assertTrue(shown("Show 4 books"))
        // Different filters narrow each other; a second tap leaves out.
        tap("Genre")
        choice("Harem")
        assertTrue(shown("Show 2 books"))
        choice("Harem")
        assertEquals("excluded", state("Harem"))
        assertEquals(formats + listOf("tag:Isekai", "-genre:Harem"), questions["ids"])
        assertTrue(shown("Show 2 books"))
        tap("Show 2 books")
        shut()
        assertEquals(setOf("Clockwork Harbor", "A Map of Quiet Rivers").size, page().size)
        assertTrue(shown("2 books found"))
        // Typing narrows what the filters found.
        val first = page()[0]
        type(first)
        assertEquals(listOf(first), page())
        // The chosen filters stand under the field; a tap takes one off.
        tap("Genre: not Harem")
        assertFalse(shown("Genre: not Harem"))
        assertEquals(formats + listOf("tag:Isekai"), questions["ids"])
        button("Stop searching")
        assertEquals("all of them again", 14, state().books.size)
        button("Search your books")
        assertFalse("a new search begins without filters", shown("Tags: Isekai"))
    }

    private fun state(): io.github.wotevu.bookcradle.shelves.LibraryState {
        lateinit var s: io.github.wotevu.bookcradle.shelves.LibraryState
        scenario!!.onActivity {
            s =
                androidx.lifecycle
                    .ViewModelProvider(it)[
                        io.github.wotevu.bookcradle.shelves.ShelvesViewModel::class.java]
                    .state
                    .value
        }
        return s
    }

    @Test
    fun namesCodesAndRangesOfFilters() {
        various()
        start()
        lateinit var f: io.github.wotevu.bookcradle.shelves.Filtering
        scenario!!.onActivity {
            f =
                androidx.lifecycle
                    .ViewModelProvider(it)[
                        io.github.wotevu.bookcradle.shelves.ShelvesViewModel::class.java]
                    .filter
        }
        button("Search your books")
        button("Filters")
        // Numbers and codes of the server read as words.
        tap("Library")
        assertTrue(shown("Novels") && shown("Fanfiction"))
        tap("Shelf")
        assertTrue(shown("Comfort reads"))
        assertEquals("Long ones", f.state.value.names["shelf"]!!["magic:4"])
        tap("Read status")
        assertTrue(shown("No status"))
        tap("Language")
        assertTrue(shown("English"))
        // A value with a comma stays whole, and "All of these" asks for every one.
        screen.runOnIdle { f.turn("publisher", "Lamp & Quill, Inc.") }
        assertEquals(listOf(102L), state().books.map { it.id })
        screen.runOnIdle {
            f.reset()
            f.turn("tag", "Isekai")
            f.turn("tag", "Magic")
        }
        assertEquals(14, state().books.size)
        screen.runOnIdle { f.all("tag", true) }
        assertEquals(formats + listOf("+tag:Isekai", "+tag:Magic"), questions["ids"])
        assertEquals(4, state().books.size)
        // Pages 200 to 300: the third, fourth and fifth book.
        screen.runOnIdle {
            f.reset()
            f.range("page_count", 200, 300)
        }
        assertEquals(setOf(102L, 103L, 104L), state().books.map { it.id }.toSet())
        // A new tag on the server is there as soon as the filter is opened.
        synchronized(books) {
            books
                .getValue(103)
                .getJSONObject("metadata")
                .put("tags", JSONArray(listOf("Brand new")))
        }
        screen.runOnIdle { f.reset() }
        tap("Tags")
        assertTrue(shown("Brand new"))
        // Finished books are found by their status even if the Library hides them.
        S.shelfFinished.set(false)
        screen.runOnIdle { f.turn("read_status", "READ") }
        assertEquals(setOf(100L, 101L).size, state().books.size)
    }

    @Test
    fun filtersThatCannotBeAskedForSaySo() {
        various()
        start()
        button("Search your books")
        version = "v3.5.1"
        button("Filters")
        assertTrue(shown("The filters need Grimmory 3.6 or newer. This server has 3.5.1."))
        assertFalse(asked.any { "/facets" in it })
        // The server was updated meanwhile.
        version = "v3.6.0"
        noFilters = true
        tap("Try again")
        assertTrue(shown("Out of order"))
        noFilters = false
        tap("Try again")
        tap("Tags")
        noFilters = true
        choice("Isekai")
        assertTrue("no books are shown as if they matched", state().books.isEmpty())
        noFilters = false
        tap("Try again")
        assertEquals(4, state().books.size)
    }

    @Test
    fun editingSeveral() {
        start()
        choose("A Map of Quiet Rivers", "Paper Dragons")
        tap("More")
        tap("Edit details")
        assertTrue(shown("2 books"))
        screen
            .onNode(hasSetTextAction() and hasContentDescription("Publisher"))
            .performScrollTo()
            .performTextInput("Tide House")
        tap("Change 2 books")
        assertTrue(shown("Publisher: Tide House"))
        assertTrue("asks first", changes().isEmpty())
        tap("Change 2 books")
        JSONObject(changes().single().substringAfter("bulk-edit-metadata ")).let {
            assertEquals(setOf(102L, 109L), ids(it).toSet())
            assertEquals("Tide House", it.getString("publisher"))
            assertEquals("nothing else is sent", 2, it.length())
        }
        assertFalse("back in the Library", shown("Change 2 books"))
        assertFalse(shown("2 selected"))
    }

    /** Nine books in folders: three of Mira's, two of them in a folder below, and one alone. */
    private fun inFolders() {
        val folders =
            mapOf(
                102L to "Mira/Rivers",
                109L to "Mira/Rivers",
                103L to "Mira",
                100L to "Ansel/One book",
                104L to "",
            )
        for ((id, o) in books) {
            o.put("libraryName", "Novels")
            o.getJSONObject("primaryFile").put("fileSubPath", folders[id] ?: "Rest")
        }
        Shown.library(books.values.toList())
    }

    @Test
    fun foldersOpenOneInsideTheOther() {
        inFolders()
        start()
        library("Browse folders")
        // A folder with one book is that book.
        assertEquals(listOf("Mira", "Rest"), page().take(2))
        assertEquals(4, page().size)
        touch("Mira")
        assertTrue(shown("1 folder · 3 books"))
        assertEquals("Rivers", page().first())
        touch("Rivers")
        assertTrue(shown("2 books"))
        assertEquals(setOf("A Map of Quiet Rivers", "Paper Dragons"), page().toSet())
        back()
        assertTrue(shown("1 folder · 3 books"))
        back()
        assertEquals(4, page().size)
        // A filter hides books, but does not turn a folder into a book.
        S.shelfHere.set(true)
        assertTrue(Piles.folder("Novels", "", Library.books, item).isEmpty())
    }

    /** One library of several: only its books in every grouping, but a search looks everywhere. */
    @Test
    fun aLibraryIsChosenInTheHeading() {
        S.shelfSort.set(0)
        val fan = setOf(102L, 104L, 109L)
        for ((id, o) in books) o.put("libraryName", if (id in fan) "Fanfiction" else "Novels")
        Shown.library(books.values.toList())
        val titles = fan.map { Library.find(it)!!.title }.toSet()
        start()
        assertTrue(shown("All libraries") && shown("· 14 books"))
        library("Fanfiction")
        assertTrue(shown("· 3 books"))
        assertEquals(titles, page().toSet())
        tap("Authors")
        assertEquals(listOf("Ines Vale", "Mira Holt", "Teo Brandt"), page())
        // Mira Holt wrote seven books, one of them is here.
        touch("Mira Holt")
        assertEquals(listOf("Salt and Starlight"), page())
        back()
        // It is kept, and each grouping has it.
        start()
        assertTrue(shown("Fanfiction"))
        assertEquals(titles, page().toSet())
        button("Search your books")
        type("harbor")
        assertEquals(Shelf.books("all", "harbor").map { it.title }.toSet(), page().toSet())
        back()
        assertEquals(titles, page().toSet())
        library("All libraries")
        assertTrue(shown("· 14 books"))
        // A library that is gone hides nothing.
        S.library.set("Nowhere")
        screen.waitForIdle()
        assertTrue(shown("All libraries") && shown("· 14 books"))
    }

    @Test
    fun downloadingSendingAndRemovingSeveral() =
        runBlocking<Unit> {
            val a = start()
            choose("A Map of Quiet Rivers", "Paper Dragons")
            tap("Download")
            assertEquals(
                setOf(102L, 109L),
                Copies.flow.value.filter { it.kept }.map { it.book }.toSet(),
            )
            assertFalse(shown("2 selected"))
            for (i in listOf(102L, 109L)) if (!Copies.has(i)) Copies.finish(api, i)
            screen.waitForIdle()
            choose("A Map of Quiet Rivers", "Paper Dragons")
            tap("Share")
            val i = shadowOf(a).nextStartedActivity ?: started()!!
            @Suppress("DEPRECATION") val sent = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
            assertEquals(Intent.ACTION_SEND_MULTIPLE, sent.action)
            assertEquals(2, sent.clipData!!.itemCount)
            assertTrue("they are here already", asked.count { it.endsWith("/download ") } <= 2)
            choose("A Map of Quiet Rivers", "Paper Dragons")
            tap("More")
            tap("Remove from this phone")
            assertTrue(Copies.flow.value.isEmpty())
        }

    @Test
    fun oneBookComesAndGoes() =
        runBlocking<Unit> {
            start()
            hold("Paper Dragons")
            tap("Download")
            assertTrue(Copies.flow.value.single().let { it.book == 109L && it.kept })
            if (!Copies.has(109)) {
                hold("Paper Dragons")
                tap("Cancel download")
                assertTrue(Copies.flow.value.isEmpty())
            }
            Copies.fetch(api, Library.find(109)!!, kept = true)
            screen.waitForIdle()
            S.lastBook.set(109)
            hold("Paper Dragons")
            assertFalse(shown("Download"))
            tap("Remove from this phone")
            assertFalse(Copies.has(109))
            assertEquals("it is read on from the server", 109L, S.lastBook())
            // A copy the app made by itself can be made to stay, or be removed.
            Copies.fetch(api, Library.find(109)!!, kept = false)
            screen.waitForIdle()
            hold("Paper Dragons")
            tap("Download")
            assertTrue(Copies.row(109)!!.kept)
            Copies.unkeep(109)
            screen.waitForIdle()
            hold("Paper Dragons")
            tap("More")
            tap("Remove from this phone")
            assertFalse(Copies.has(109))
        }

    // ---- On this phone

    @Test
    fun whatIsStoredHere() =
        runBlocking<Unit> {
            for ((id, kept) in listOf(102L to true, 109L to true, 103L to false)) Copies.fetch(
                api,
                Library.find(id)!!,
                kept,
            )
            val a = start()
            tab("Downloaded")
            assertTrue(shown("3 books on this phone"))
            assertTrue(shown("Downloaded · 2") && shown("Cached · 1"))
            tap("Keep")
            assertTrue(Copies.row(103)!!.kept)
            assertFalse(shown("Cached"))
            tap("The Ninth Apprentice")
            assertEquals(103L, started()!!.getLongExtra("book", 0))
            screen
                .onAllNodes(hasText("The Ninth Apprentice") and hasClickAction())
                .onFirst()
                .performTouchInput { longClick() }
            screen.waitForIdle()
            tap("Move to cache")
            assertFalse(Copies.row(103)!!.kept)
            button("Search your books")
            type("dragons")
            assertTrue(shown("Paper Dragons"))
            assertFalse(shown("A Map of Quiet Rivers"))
            tap("Remove")
            assertFalse(Copies.has(109))
            assertTrue(shown("Nothing found"))
            back()
            down("Storage and Wi-Fi")
            tap("Storage and Wi-Fi")
            assertFalse(a.covered)
            assertTrue(shown("Wi-Fi only"))
            back()
            down("Clear cache")
            tap("Clear cache")
            assertTrue("it asks first", Copies.has(103))
            tap("Cancel")
            assertTrue(Copies.has(103))
            tap("Clear cache")
            tap("Remove")
            assertFalse(Copies.has(103))
            assertTrue(Copies.has(102))
            down("Remove all books from this phone")
            tap("Remove all books from this phone")
            tap("Remove")
            assertTrue(Copies.flow.value.isEmpty())
            assertTrue(shown("No downloads yet"))
        }

    @Test
    fun filtersForDownloadedBooks() =
        runBlocking<Unit> {
            for (id in listOf(102L, 109L, 103L)) Copies.fetch(api, Library.find(id)!!, true)
            start()
            tab("Downloaded")
            button("Search your books")
            button("Filters")
            val one = Library.find(109)!!
            val same = listOf(102L, 103L).filter { Library.find(it)!!.authors == one.authors }
            assertEquals(emptyList<Long>(), same)
            tap("Author")
            choice(one.authors[0])
            assertTrue(shown("Show 1 book"))
            tap("Show 1 book")
            shut()
            assertTrue(shown(one.title))
            assertFalse(shown(Library.find(102)!!.title))
            tap("Author: ${one.authors[0]}")
            assertTrue(shown(Library.find(102)!!.title))
            assertNull("the server is not asked", questions["ids"])
        }

    private fun down(s: String) {
        screen
            .onAllNodes(
                hasScrollToNodeAction() and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
            )
            .onFirst()
            .performScrollToNode(hasText(s))
        screen.waitForIdle()
    }

    // ---- Phone files

    private fun epub(path: String, title: String = File(path).nameWithoutExtension) =
        MadeEpub.write(File(root, path), MadeEpub.novel(title))

    private fun text(path: String) =
        File(root, path).apply {
            parentFile!!.mkdirs()
            writeText("x")
        }

    private fun menu(name: String) = button("Options for $name")

    @Test
    fun foldersAndBooks() {
        val f = epub("Download/Clockwork Harbor.epub")
        text("Download/Old/one.md")
        text("Download/.secret.epub")
        text("Download/picture.jpg")
        text("Download/Tides.pdf")
        epub("Books/Salt.epub")
        start()
        source("My files")
        assertTrue(
            shown("Clockwork Harbor.epub") && shown("Tides.pdf") && shown("Old") && shown("1 item")
        )
        assertFalse(shown(".secret.epub") || shown("picture.jpg"))
        assertTrue(shown("1 folder, 2 files"))
        tap("Old")
        assertTrue(shown("one.md"))
        assertFalse(shown("Tides.pdf"))
        tap("Download")
        assertTrue(shown("Tides.pdf"))
        // Not everything opens here.
        tap("Tides.pdf")
        assertTrue(shown("Book Cradle cannot open this kind of file yet."))
        tap("Cancel")
        assertNull(started())
        tap("Clockwork Harbor.epub")
        val id = Files.row(f)!!.book
        started()!!.let {
            assertTrue(it.opens(ReaderActivity::class.java))
            assertEquals(id, it.getLongExtra("book", 0))
        }
        assertTrue(shown("Recently opened"))
        // Out of the list again: the file stays. It asks first.
        menu("Clockwork Harbor.epub")
        tap("Remove from list")
        assertNotNull(Files.row(f))
        tap("Remove")
        assertNull(Files.row(f))
        assertTrue(f.exists())
        assertFalse(shown("Recently opened"))
        tap("Phone storage")
        tap("Books")
        assertTrue(shown("Salt.epub"))
        button("Search files")
        type("tide")
        assertTrue(shown("Nothing found"))
        back()
        assertTrue("Back ends the search first", shown("Salt.epub"))
        val a = start()
        shadowOf(a).setIsTaskRoot(false)
        source("My files")
        assertTrue("the folder of last time", shown("Salt.epub"))
        back()
        assertFalse(shown("Salt.epub"))
        assertTrue("up one folder", shown("Books") && shown("Download"))
        assertFalse(a.isFinishing)
        back()
        assertTrue("nothing is above it", shown("Press back again to exit"))
        back()
        assertTrue(a.isFinishing)
    }

    /** They look into files that were never opened, in this folder and below. */
    @Test
    fun filtersForFiles() {
        epub("Download/Clockwork Harbor.epub")
        text("Download/Broken.epub")
        text("Download/Old/Tides.fb2")
            .writeText(
                "<FictionBook><description><title-info><genre>sea</genre><author><first-name>Bo</first-name></author>" +
                    "<book-title>Tides</book-title></title-info></description><body><section><p>x</p></section></body></FictionBook>"
            )
        start()
        source("My files")
        button("Search files")
        button("Filters")
        assertFalse("nobody has one", shown("Tags"))
        tap("Genre")
        choice("sea")
        assertTrue(shown("Show 1 book"))
        tap("Show 1 book")
        shut()
        assertTrue(shown("Tides.fb2"))
        assertFalse(shown("Clockwork Harbor.epub") || shown("Old"))
        assertEquals("looking is not opening", 0, Files.flow.value.size)
        tap("Tides.fb2")
        assertEquals("Tides", Files.row(started()!!.getLongExtra("book", 0))!!.title)
        tap("Genre: sea")
        assertTrue(shown("Clockwork Harbor.epub") && shown("Old"))
        assertNull("the server is not asked", questions["ids"])
    }

    @Test
    fun aBrokenBookIsSaid() {
        text("Download/Broken.epub")
        start()
        source("My files")
        tap("Broken.epub")
        assertTrue(shown("Can’t open this book"))
        assertNull(started())
        tap("Close")
        assertTrue(shown("Broken.epub"))
    }

    @Test
    fun deletingAsksFirst() {
        val a = epub("Download/A.epub")
        val b = epub("Download/B.epub")
        val c = text("Download/C.txt")
        start()
        source("My files")
        val id = Files.book(a).id
        S.lastBook.set(id)
        screen.waitForIdle()
        menu("A.epub")
        tap("Delete file")
        assertTrue(a.exists())
        tap("Cancel")
        assertTrue(a.exists())
        menu("A.epub")
        tap("Delete file")
        tap("Delete")
        assertFalse(a.exists())
        assertNull(Files.row(id))
        assertEquals(0L, S.lastBook())
        assertFalse(shown("A.epub"))
        button("More")
        tap("Select")
        button("Select all")
        assertTrue(shown("2 selected"))
        tap("Delete")
        assertTrue(b.exists() && c.exists())
        tap("Delete")
        assertFalse(b.exists() || c.exists())
        assertTrue(shown("No books in this folder"))
        assertTrue(changes().isEmpty())
    }

    @Test
    fun sendingToTheServer() {
        epub("Download/A.epub")
        epub("Download/B.epub")
        start()
        source("My files")
        tap("Upload to server")
        assertTrue(shown("0 selected"))
        tap("A.epub")
        tap("Upload to server")
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(1, changes().count { "/files/upload/bookdrop" in it })
        assertTrue(File(root, "Download/A.epub").exists())
    }

    @Test
    fun withoutAndroidsLeaveThereIsOneButton() {
        epub("Download/A.epub")
        LocalFiles.allowed = { false }
        val a = start()
        source("My files")
        assertFalse(shown("A.epub"))
        tap("Allow access")
        val i = shadowOf(a).nextStartedActivity ?: started()!!
        assertEquals(
            android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            i.action,
        )
        LocalFiles.allowed = { true }
        again()
        assertTrue(shown("A.epub"))
    }

    @Test
    fun twoStorages() {
        val card = File(app.cacheDir, "card").apply { mkdirs() }
        MadeEpub.write(File(card, "On the card.epub"), MadeEpub.novel("On the card"))
        epub("Download/A.epub")
        LocalFiles.storages = { listOf(Storage("Phone storage", root), Storage("SD card", card)) }
        start()
        source("My files")
        tap("Phone storage")
        tap("SD card")
        assertTrue(shown("On the card.epub"))
    }

    // ---- Without a server

    @Test
    fun withoutAServerNothingIsAskedOfIt() =
        runBlocking<Unit> {
            Copies.fetch(api, Library.find(102)!!, kept = true)
            val f = epub("Download/Clockwork Harbor.epub")
            Library.clear()
            Keep.forget()
            S.noServer.set(true)
            asked.clear()
            start()
            assertTrue("downloaded from there", shown("Grimmory"))
            assertFalse("there is nothing to group", shown("Authors"))
            assertTrue(shown("A Map of Quiet Rivers"))
            tap("A Map of Quiet Rivers")
            assertEquals(102L, started()!!.getLongExtra("book", 0))
            down("Sign in to a server")
            tap("Sign in to a server")
            assertEquals("sign-in", started()!!.getStringExtra("route"))
            button("More")
            assertFalse(shown("Upload a book") || shown("Earlier shelf") || shown("Refresh"))
            assertTrue(shown("Settings"))
            again()
            source("My files")
            menu("Clockwork Harbor.epub")
            tap("Upload to server")
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Pressing(screen).let { p ->
                assertTrue(p.has("Sign in to a server to upload"))
                p.press("Cancel")
                assertFalse(p.has("Sign in to a server to upload"))
            }
            assertTrue(f.exists())
            // Home's way to the files leads here too.
            turn(false)
            turn(false)
            down("My files")
            tap("My files")
            assertTrue(shown("Clockwork Harbor.epub"))
            again()
            assertTrue("$asked", asked.isEmpty())
        }

    @Test
    fun beforeAnythingIsChosenThereIsTheWayIn() {
        S.welcomed.set(true)
        Library.clear()
        Keep.forget()
        asked.clear()
        start()
        while (started() != null) Unit
        assertTrue(shown("Where are your books?"))
        tap("Sign in")
        assertTrue(started()!!.opens(ShellActivity::class.java))
        button("More")
        assertTrue(shown("Settings"))
        assertTrue(asked.isEmpty())
    }

    @Test
    fun signingOutEndsTheChoice() {
        val a = start()
        choose("Paper Dragons")
        screen.runOnUiThread {
            androidx.lifecycle
                .ViewModelProvider(a)[io.github.wotevu.bookcradle.shell.ShellViewModel::class.java]
                .signOut()
        }
        screen.waitForIdle()
        assertFalse(shown("1 selected"))
        assertTrue(shown("Where are your books?"))
        assertTrue(shown("Library"))
    }
}
