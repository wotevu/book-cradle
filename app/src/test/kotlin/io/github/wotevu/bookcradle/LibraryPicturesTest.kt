package io.github.wotevu.bookcradle

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.compose.rememberNavController
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.library.LocalFiles
import io.github.wotevu.bookcradle.library.Shelf
import io.github.wotevu.bookcradle.library.Storage
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.look.BookCradleTheme
import io.github.wotevu.bookcradle.look.DropBox
import io.github.wotevu.bookcradle.look.DropLine
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Palette
import io.github.wotevu.bookcradle.look.SheetFrame
import io.github.wotevu.bookcradle.shell.*
import io.github.wotevu.bookcradle.shelves.*
import java.io.File
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Draws the Library tab and its pages. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class LibraryPicturesTest {
    @get:Rule val screen = createAndroidComposeRule<ComponentActivity>()
    private val app
        get() = RuntimeEnvironment.getApplication()

    private val server = MockWebServer()
    private val storages = LocalFiles.storages

    /** Books with something to filter by. */
    private val various =
        List(14) { i ->
            Shown.book(i).apply {
                put("libraryId", if (getString("libraryName") == "Novels") 1 else 2)
                fun some(all: List<String>, n: Int) =
                    io.github.wotevu.bookcradle.json.JSONArray(
                        all.filterIndexed { k, _ -> (i * 7 + k * 5) % n == 0 }
                    )
                getJSONObject("metadata")
                    .put(
                        "categories",
                        some(
                            listOf(
                                "Fantasy",
                                "Adventure",
                                "Mystery",
                                "Drama",
                                "Romance",
                                "Comedy",
                                "Slice of Life",
                            ),
                            2,
                        ),
                    )
                    .put(
                        "tags",
                        some(
                            listOf(
                                "Isekai",
                                "Magic Academy",
                                "Found Family",
                                "Slow Burn",
                                "Tower Climbing",
                                "Regression",
                                "Cozy",
                                "Seafaring",
                                "Clockwork",
                                "Weak to Strong",
                                "Dragons",
                                "Hidden Identity",
                                "Dungeons",
                                "Villain Lead",
                                "Cooking",
                            ),
                            3,
                        ),
                    )
                    .put("pageCount", 180 + i * 37)
                    .put("publisher", listOf("Harbor Press", "Tide House", "Lamp & Quill")[i % 3])
            }
        }
    private lateinit var shell: ShellViewModel
    private lateinit var vm: ShelvesViewModel
    private lateinit var files: FilesViewModel
    private lateinit var root: File

    @Before
    fun before() {
        Shown.library()
        S.shelfSort.set(4)
        runBlocking { Copies.open() }
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    FacetServer.answer(request.url, various)?.let {
                        return MockResponse(body = it)
                    }
                    val id =
                        Regex("/books/(\\d+)/download")
                            .find(request.url.encodedPath)
                            ?.groupValues
                            ?.get(1)
                            ?.toInt() ?: return MockResponse(body = "[]")
                    return MockResponse.Builder()
                        .body(
                            Buffer()
                                .write(
                                    MadeEpub.zip(
                                        MadeEpub.novel("A book", 4, 4_000_000 + id % 7 * 700_000)
                                    )
                                )
                        )
                        .build()
                }
            }
        server.start()
        @Suppress("DEPRECATION") run { root = android.os.Environment.getExternalStorageDirectory() }
        root.listFiles()?.forEach { it.deleteRecursively() }
        LocalFiles.allowed = { true }
        LocalFiles.storages = { listOf(Storage("Phone", root)) }
    }

    @After
    fun after() {
        Covers.source = null
        LocalFiles.allowed = { false }
        LocalFiles.storages = storages
        server.close()
        Session.open = null
    }

    /** Three downloads, and two books that are only kept for a while. */
    private suspend fun stored() {
        val api = Api(server.url("/").toString().trimEnd('/'))
        for ((id, kept) in
            listOf(103 to false, 109 to false, 102 to true, 112 to true, 104 to true)) {
            Copies.fetch(api, Library.find(id.toLong())!!, kept)
            if (id != 112) Copies.touch(id.toLong())
        }
    }

    private fun folder() {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        fun put(name: String, ago: Int, size: Int) =
            File(root, "Download/Books/$name").apply {
                parentFile!!.mkdirs()
                writeBytes(ByteArray(size))
                setLastModified(now - ago * day)
            }
        repeat(12) { put("Fan stories/Story $it.epub", 30, 10) }
        for ((i, n) in listOf("The Orchard Below", "Ashes of the Glass City").withIndex()) MadeEpub
            .write(
                File(root, "Download/Books/$n.epub"),
                MadeEpub.novel(n, 4, 5_200_000 + i * 2_700_000) +
                    ("img/cover.png" to Made.picture(listOf(13, 6)[i])),
            )
            .setLastModified(now - i * day)
        put("Harbor maps and notes.pdf", 8, 12_000_000)
        put("Reading list.md", 11, 4000)
        S.filesFolder.set(File(root, "Download/Books").path)
    }

    private fun settle() {
        repeat(25) {
            screen.waitForIdle()
            Thread.sleep(30)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    /** Another theme on the page that is already shown: a test can set its content only once. */
    private val worn = androidx.compose.runtime.mutableStateOf<Palette?>(null)

    private fun show(
        palette: Palette = AppThemes.night.palette,
        over: Over? = null,
        hold: Sheet? = null,
        doors: Doors = Shown.Asked(),
        drop: Drop? = null,
    ) {
        screen.runOnUiThread {
            shell = ViewModelProvider(screen.activity)[ShellViewModel::class.java]
        }
        screen.setContent {
            BookCradleTheme(worn.value ?: palette) {
                Box(Modifier.fillMaxSize().background(Look.colors.bg)) {
                    Box(Modifier.padding(top = 30.dp)) { Shell(shell, doors, Tab.LIBRARY.route) }
                    Lies(over, hold, doors)
                    if (sheet.value)
                        Box(Modifier.fillMaxSize().background(Look.colors.scrim)) {
                            io.github.wotevu.bookcradle.look.TallFrame(
                                Modifier.align(Alignment.BottomCenter)
                            ) {
                                Filters(vm)
                            }
                        }
                    if (drop != null)
                        Box(Modifier.fillMaxSize()) {
                            DropBox(
                                Modifier.align(Alignment.TopEnd)
                                    .padding(top = drop.top.dp, end = drop.end.dp)
                            ) {
                                val v =
                                    androidx.lifecycle.viewmodel.compose.viewModel<
                                        ShelvesViewModel
                                    >()
                                val f =
                                    androidx.lifecycle.viewmodel.compose.viewModel<FilesViewModel>()
                                drop.rows(this, v, f, doors)
                            }
                        }
                }
            }
        }
        settle()
        screen.runOnUiThread {
            val p = ViewModelProvider(screen.activity)
            vm = p[ShelvesViewModel::class.java]
            files = p[FilesViewModel::class.java]
        }
    }

    /**
     * A small menu as it hangs under its button; a real one is a window of its own, like a sheet.
     * [top] and [end]: where that button puts it.
     */
    private class Drop(
        val top: Int,
        val end: Int,
        val rows: @Composable ColumnScope.(ShelvesViewModel, FilesViewModel, Doors) -> Unit,
    )

    private fun underSort(rows: @Composable ColumnScope.() -> Unit) =
        Drop(80, 64) { _, _, _ -> rows() }

    /**
     * A sheet as it lies over the page; a real one would be a window of its own, which no picture
     * shows.
     */
    @Composable
    private fun Lies(over: Over?, hold: Sheet?, doors: Doors) {
        if (over == null && hold == null) return
        val v = androidx.lifecycle.viewmodel.compose.viewModel<ShelvesViewModel>()
        val f = androidx.lifecycle.viewmodel.compose.viewModel<FilesViewModel>()
        val nav = rememberNavController()
        val d =
            rememberShelfDoors(
                shell,
                doors,
                nav,
                io.github.wotevu.bookcradle.shell.rememberTabs(nav, Tab.LIBRARY.route, v),
                v,
                f,
            )
        Box(Modifier.fillMaxSize().background(Look.colors.scrim)) {
            SheetFrame(Modifier.align(Alignment.BottomCenter)) {
                if (over != null) OverContent(over, v, f, d) {}
                else SheetContent(hold!!, Shown.state(), SheetActions(shell, d), d)
            }
        }
    }

    private fun go(what: () -> Unit) {
        screen.runOnUiThread(what)
        settle()
    }

    private fun up(dp: Int) {
        val d = screen.density.density
        screen.onRoot().performTouchInput {
            val slop = viewConfiguration.touchSlop
            swipe(
                Offset(width * .02f, height * .8f),
                Offset(width * .02f, height * .8f - dp * d - slop),
                4000,
            )
        }
        settle()
    }

    private fun save(name: String) {
        // A cover fades in from the moment it is first drawn, which is when the picture is taken:
        // so one is taken for that alone.
        screen.onRoot().captureToImage()
        Thread.sleep(300)
        settle()
        Made.save(screen.onRoot().captureToImage().asAndroidBitmap(), "app-$name")
    }

    @Test
    fun library() =
        runBlocking<Unit> {
            stored()
            Shelf.pin(Library.find(104)!!, true)
            show()
            save("library")
        }

    @Test
    fun libraryPaper() =
        runBlocking<Unit> {
            stored()
            Shelf.pin(Library.find(104)!!, true)
            show(AppThemes.paper.palette)
            save("library-paper")
        }

    @Test
    fun libraryThemes() =
        runBlocking<Unit> {
            stored()
            Shelf.pin(Library.find(104)!!, true)
            show()
            for (t in AppThemes.all) {
                go { worn.value = t.palette }
                save("library-in-${t.id}")
            }
        }

    @Test
    fun libraryBare() =
        runBlocking<Unit> {
            S.libraryNames.set(false)
            stored()
            show()
            save("library-bare")
        }

    @Test
    fun librarySeries() {
        S.libraryKind.set("series")
        show()
        save("library-series")
    }

    /** Home as it is after the introduction, while the hand swipes. */
    @Test
    fun swipeHint() {
        S.swipeHint.set(true)
        screen.runOnUiThread {
            shell = ViewModelProvider(screen.activity)[ShellViewModel::class.java]
        }
        screen.mainClock.autoAdvance = false
        screen.setContent {
            BookCradleTheme {
                Box(Modifier.fillMaxSize().background(Look.colors.bg)) {
                    Shell(shell, Shown.Asked(), Tab.HOME.route)
                }
            }
        }
        for ((n, ms) in listOf("start" to 1300L, "middle" to 450L, "end" to 400L)) {
            screen.mainClock.advanceTimeBy(ms)
            repeat(10) {
                Thread.sleep(30)
                shadowOf(Looper.getMainLooper()).idle()
            }
            Made.save(screen.onRoot().captureToImage().asAndroidBitmap(), "app-swipe-$n")
        }
    }

    @Test
    fun libraryFolders() {
        val folders = listOf("Mira Holt/Tales of the Harbor", "Ansel Reed", "Web novels", "")
        val books =
            List(14) { i ->
                Shown.book(i).apply {
                    put("libraryName", "Novels")
                    getJSONObject("primaryFile").put("fileSubPath", folders[i * 7 % 4])
                }
            }
        Shown.library(books)
        show()
        go { vm.library("Novels") }
        save("library-novels")
        S.library.reset()
    }

    /** The advanced search: the panel, and the Library behind it. */
    private fun filters(name: String, palette: Palette) {
        Shown.library(various)
        Keep.server = server.url("/").toString().trimEnd('/')
        show(palette)
        go {
            vm.search()
            vm.filter.begin()
            for (k in listOf("genre", "tag", "page_count")) vm.filter.toggle(k)
            vm.filter.turn("genre", "Fantasy")
            vm.filter.turn("tag", "Magic Academy")
            vm.filter.turn("tag", "Slow Burn")
            vm.filter.turn("tag", "Regression")
            vm.filter.turn("tag", "Regression")
        }
        save("$name-search")
        sheet.value = true
        save(name)
    }

    /** Lays the filters over the page, as [Lies] does with other sheets. */
    private val sheet = androidx.compose.runtime.mutableStateOf(false)

    @Test fun filtersNight() = filters("filters", AppThemes.night.palette)

    @Test fun filtersPaper() = filters("filters-paper", AppThemes.paper.palette)

    @Test
    fun libraryAuthors() {
        S.libraryKind.set("author")
        show()
        save("library-authors")
    }

    @Test
    fun libraryShelves() {
        S.libraryKind.set("shelf")
        show()
        save("library-shelves")
    }

    @Test
    fun libraryList() =
        runBlocking<Unit> {
            stored()
            S.shelfLayout.set(0)
            S.shelfSort.set(0)
            show()
            save("library-list")
        }

    @Test
    fun libraryListPaper() =
        runBlocking<Unit> {
            stored()
            S.shelfLayout.set(0)
            S.shelfSort.set(0)
            show(AppThemes.paper.palette)
            save("library-list-paper")
        }

    @Test
    fun libraryLarge() {
        S.shelfLayout.set(2)
        S.coverRating.set(true)
        show()
        save("library-large")
    }

    @Test
    fun libraryDense() {
        S.coversPerRow2.set(3)
        S.coverRating.set(true)
        show()
        save("library-five")
    }

    @Test
    fun librarySearch() {
        show()
        go {
            vm.search()
            vm.find("harbor")
        }
        save("library-search")
    }

    @Test
    fun libraryNotFound() {
        show()
        go {
            vm.search()
            vm.find("harbour")
        }
        save("library-not-found")
    }

    @Test
    fun libraryHidden() {
        S.shelfUnread.set(false)
        S.shelfReading.set(false)
        S.shelfFinished.set(false)
        show()
        save("library-hidden")
    }

    @Test
    fun libraryEmpty() {
        Library.clear()
        show()
        save("library-empty")
    }

    @Test
    fun librarySignedOut() {
        Keep.forget()
        show()
        save("library-signed-out")
    }

    @Test
    fun librarySort() {
        show(
            drop =
                underSort {
                    SortRows {}
                    DropLine()
                    FilterRows()
                    DropLine()
                    LayoutRow {}
                }
        )
        save("library-sort")
    }

    @Test
    fun librarySortPaper() {
        show(
            AppThemes.paper.palette,
            drop =
                underSort {
                    SortRows {}
                    DropLine()
                    FilterRows()
                    DropLine()
                    LayoutRow {}
                },
        )
        save("library-sort-paper")
    }

    @Test
    fun libraryMenu() {
        show(drop = Drop(80, 12) { v, f, d -> MenuRows(v, f, d) {} })
        save("library-menu")
    }

    @Test
    fun libraryLayout() {
        show(over = Over.Layout)
        save("library-layout")
    }

    @Test
    fun phoneSort() =
        runBlocking<Unit> {
            stored()
            S.librarySide.set("phone")
            show(drop = underSort { CopySortRows {} })
            save("phone-sort")
        }

    @Test
    fun filesSort() {
        folder()
        S.librarySide.set("files")
        show(
            drop =
                underSort {
                    FileSortRows {}
                    DropLine()
                    LayoutRow {}
                }
        )
        save("files-sort")
    }

    // Piles of two and of three stand in line with single covers and with each other.
    @Test
    fun pilesInLine() {
        S.coversPerRow2.set(0)
        show()
        save("library-two-in-a-row")
        go { S.coversPerRow2.set(2) }
        save("library-four-in-a-row")
    }

    @Test
    fun hold() =
        runBlocking<Unit> {
            stored()
            show(hold = Sheet.Hold(BookItem.of(Library.find(104)!!, setOf(104L), emptySet())))
            save("library-hold")
        }

    // Large letters on a small phone: the words of the head can be pulled sideways, nothing lies on
    // something else.
    @Config(qualifiers = "w320dp-h640dp-xxhdpi", fontScale = 1.5f)
    @Test
    fun libraryLargeLetters() =
        runBlocking<Unit> {
            stored()
            show()
            save("library-large-letters")
        }

    private fun pileOf() {
        screen
            .onNode(
                hasContentDescription("Tales of the Harbor, 6 books", substring = true) and
                    hasClickAction()
            )
            .performClick()
        settle()
    }

    @Test
    fun pile() =
        runBlocking<Unit> {
            stored()
            show()
            pileOf()
            save("pile")
        }

    @Test
    fun pilePaper() {
        show(AppThemes.paper.palette)
        pileOf()
        save("pile-paper")
    }

    /** A pile that is no series has its page here: the books of an author. */
    @Test
    fun pileOfAuthor() {
        S.libraryKind.set("author")
        show()
        screen
            .onNode(
                hasContentDescription("Mira Holt, 7 books", substring = true) and hasClickAction()
            )
            .performClick()
        settle()
        save("pile-author")
        go {
            vm.choose()
            vm.toggle(vm.places("author:Mira Holt").books().take(2))
        }
        save("pile-author-select")
    }

    @Test
    fun select() {
        show()
        go {
            vm.choose()
            vm.toggle(vm.state.value.books.filter { it.id in setOf(102L, 103L, 101L, 100L) })
        }
        save("select")
    }

    @Test
    fun selectPaper() {
        show(AppThemes.paper.palette)
        go {
            vm.choose()
            vm.toggle(vm.state.value.books.filter { it.id in setOf(102L, 103L) })
        }
        save("select-paper")
    }

    /** The last row is not hidden behind what can be done with the chosen books. */
    @Test
    fun selectEnd() {
        show()
        go {
            vm.choose()
            vm.toggle(vm.state.value.books.take(2))
        }
        repeat(4) { up(500) }
        save("select-end")
    }

    @Test
    fun selectList() {
        S.shelfLayout.set(0)
        show()
        go {
            vm.choose()
            vm.toggle(vm.state.value.books.take(3))
        }
        save("select-list")
    }

    @Test
    fun selectMark() {
        show(over = Over.Mark(listOf(102, 103)))
        save("select-mark")
    }

    @Test
    fun selectShelves() {
        show(
            over =
                Over.Shelves(
                    listOf(102, 103),
                    listOf(
                        Tick(1, "Favorites", 2),
                        Tick(2, "Later", 1),
                        Tick(3, "Comfort reads", 0),
                    ),
                )
        )
        save("select-shelves")
    }

    @Test
    fun selectMore() {
        show(over = Over.Rest(listOf(102, 103), "Later"))
        save("select-more")
    }

    @Test
    fun phone() =
        runBlocking<Unit> {
            stored()
            S.librarySide.set("phone")
            show()
            save("phone")
        }

    @Test
    fun phoneLower() =
        runBlocking<Unit> {
            stored()
            Copies.ask(Library.find(111)!!)
            S.librarySide.set("phone")
            show()
            up(500)
            save("phone-lower")
        }

    @Test
    fun phonePaper() =
        runBlocking<Unit> {
            stored()
            S.librarySide.set("phone")
            show(AppThemes.paper.palette)
            save("phone-paper")
        }

    @Test
    fun phoneNothing() {
        S.librarySide.set("phone")
        show()
        save("phone-nothing")
    }

    @Test
    fun files() {
        folder()
        S.librarySide.set("files")
        show()
        save("files")
    }

    @Test
    fun filesPaper() {
        folder()
        S.librarySide.set("files")
        show(AppThemes.paper.palette)
        save("files-paper")
    }

    @Test
    fun filesCards() {
        folder()
        S.filesLayout.set(Showing.GRID)
        S.librarySide.set("files")
        show()
        save("files-cards")
    }

    @Test
    fun filesLarge() {
        folder()
        S.filesLayout.set(Showing.LARGE)
        S.librarySide.set("files")
        show()
        save("files-large")
    }

    @Test
    fun filesLayout() {
        folder()
        S.filesLayout.set(Showing.GRID)
        S.librarySide.set("files")
        show(over = Over.FilesLayout)
        save("files-layout")
    }

    @Test
    fun filesCardsPaper() {
        folder()
        S.filesLayout.set(Showing.GRID)
        S.librarySide.set("files")
        show(AppThemes.paper.palette)
        go { files.choose(File(root, "Download/Books/Reading list.md").toOkioPath()) }
        save("files-cards-paper")
    }

    @Test
    fun filesSelect() {
        folder()
        S.librarySide.set("files")
        show()
        go { files.choose(File(root, "Download/Books/Reading list.md").toOkioPath()) }
        save("files-select")
    }

    @Test
    fun filesAsk() {
        LocalFiles.allowed = { false }
        S.librarySide.set("files")
        show()
        save("files-ask")
    }

    @Test
    fun filesAlone() {
        folder()
        val id = Files.book(File(root, "Download/Books/The Orchard Below.epub")).id
        Files.moved(id, 34f)
        Library.clear()
        Keep.forget()
        S.noServer.set(true)
        show()
        up(400)
        save("files-alone")
    }

    @Test
    fun filesMenu() {
        folder()
        S.librarySide.set("files")
        show(
            over =
                Over.OneFile(
                    Entry(File(root, "Download/Books/The Orchard Below.epub")),
                    1,
                )
        )
        save("files-menu")
    }
}
