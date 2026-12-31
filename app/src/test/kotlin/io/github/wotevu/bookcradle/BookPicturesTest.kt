package io.github.wotevu.bookcradle

import android.os.Looper
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.compose.rememberNavController
import io.github.wotevu.bookcradle.book.*
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.shell.ShellViewModel
import io.github.wotevu.bookcradle.time.minusDays
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Draws the pages of a book in Night and once each in Paper. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class BookPicturesTest {
    @get:Rule val screen = createAndroidComposeRule<ComponentActivity>()
    private val server = BookServer()
    private val shell by lazy { ShellViewModel() }

    @Before
    fun before() {
        Shown.library()
        server.start()
        server.likeThePictures()
    }

    @After
    fun after() {
        server.close()
        Covers.source = null
        Keep.forget()
    }

    private fun settle() {
        repeat(25) {
            screen.waitForIdle()
            Thread.sleep(30)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun shoot(name: String) {
        settle()
        screen.onRoot().captureToImage()
        Thread.sleep(300)
        settle()
        Made.save(screen.onRoot().captureToImage().asAndroidBitmap(), "app-$name")
    }

    /**
     * A page in the frame, with room for the phone's clock. [sky]: the page goes up behind the
     * clock and is told how high that is, as by the phone.
     */
    private fun page(
        palette: Palette = AppThemes.night.palette,
        sky: Boolean = false,
        content: @Composable (Ways) -> Unit,
    ) {
        screen.setContent {
            val nav = rememberNavController()
            BookCradleTheme(palette, still = palette.paper) {
                Box(
                    Modifier.fillMaxSize()
                        .background(Look.colors.bg)
                        .padding(top = if (sky) 0.dp else 30.dp)
                ) {
                    content(rememberWays(shell, Shown.Asked(), nav))
                }
            }
        }
        if (!sky) return
        screen.waitForIdle()
        screen.runOnUiThread {
            val clock =
                WindowInsetsCompat.Builder()
                    .setInsets(
                        WindowInsetsCompat.Type.statusBars(),
                        Insets.of(0, (30 * screen.density.density).toInt(), 0, 0),
                    )
                    .build()
            ViewCompat.dispatchApplyWindowInsets(
                screen.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0),
                clock,
            )
        }
    }

    private fun book(id: Long = Shown.OPEN) =
        BookViewModel(id, shell) { Shown.EVENING }.also { it.refresh() }

    private fun chip(s: String) {
        val any =
            listOf("About", "My reading", "Notes", "Reviews")
                .map { hasText(it) }
                .reduce { a, b -> a or b } and hasClickAction()
        screen
            .onAllNodes(hasScrollToNodeAction() and hasAnyChild(any))
            .onLast()
            .performScrollToNode(hasText(s) and hasClickAction())
        screen.onAllNodes(hasText(s) and hasClickAction()).onLast().performClick()
        settle()
    }

    @Test
    fun night() =
        runBlocking<Unit> {
            Copies.fetch(Api(Keep.server), Library.find(104)!!, kept = true)
            val vm = book()
            page(sky = true) { BookPage(vm, it, {}, Shown.EVENING) }
            shoot("book-page")
            // The chips at the top of the page itself, then those of the bar.
            for ((part, name) in
                listOf(
                    "About" to "about",
                    "My reading" to "my-reading",
                    "Notes" to "notes",
                    "Reviews" to "reviews",
                    "Files" to "files",
                )) {
                chip(part)
                shoot("book-$name")
            }
        }

    @Test
    fun paper() {
        val vm = book()
        page(AppThemes.paper.palette, sky = true) { BookPage(vm, it, {}, Shown.EVENING) }
        shoot("book-paper")
        chip("My reading")
        shoot("book-paper-lower")
    }

    @Test
    fun sessions() {
        val vm = book()
        page { SessionsPage(vm, it, Shown.EVENING) }
        shoot("book-sessions")
    }

    /** Electronic paper has no sky and no ground of a cover, only lines. */
    @Test
    fun ink() =
        runBlocking<Unit> {
            series()
            val vm = book()
            val s = SeriesViewModel("Tales of the Harbor", shell)
            var first by androidx.compose.runtime.mutableStateOf(true)
            page(AppThemes.ink, sky = true) {
                if (first) BookPage(vm, it, {}, Shown.EVENING) else SeriesPage(s, it) {}
            }
            shoot("book-ink")
            first = false
            shoot("series-ink")
        }

    @Test
    fun failed() {
        server.fails = { if ("reviews" in it || "sessions" in it || "book-notes" in it) 500 else 0 }
        val vm = book()
        page(sky = true) { BookPage(vm, it, {}, Shown.EVENING) }
        chip("My reading")
        shoot("book-failed")
    }

    @Test
    fun away() {
        server.fails = { 502 }
        val vm = book()
        page(sky = true) { BookPage(vm, it, {}, Shown.EVENING) }
        shoot("book-away")
    }

    @Test
    fun signedOut() =
        runBlocking<Unit> {
            Copies.fetch(Api(Keep.server), Library.find(104)!!, kept = true)
            Library.clear()
            Keep.forget()
            val vm = book()
            page(sky = true) { BookPage(vm, it, {}, Shown.EVENING) }
            shoot("book-signed-out")
        }

    @Test
    fun ownFile() {
        val app = RuntimeEnvironment.getApplication()
        Keep.forget()
        Library.clear()
        val id = Files.book(MadeEpub.write(File(app.filesDir, "own/lantern.epub"), MadeEpub.two)).id
        Files.moved(id, 34f)
        Stats.add(id, 1800, 40000, 34f, Shown.EVENING.date.minusDays(1))
        val vm = book(id)
        page(sky = true) { BookPage(vm, it, {}, Shown.EVENING) }
        shoot("book-own-file")
        chip("Files")
        shoot("book-own-file-lower")
    }

    @Test
    fun menus() {
        val vm = book()
        var now by androidx.compose.runtime.mutableStateOf<BookSheet>(BookSheet.Menu)
        page(sky = true) { w ->
            Box(Modifier.fillMaxSize()) {
                BookPage(vm, w, {}, Shown.EVENING)
                Box(Modifier.fillMaxSize().background(Look.colors.scrim))
                SheetFrame(Modifier.align(Alignment.BottomCenter)) {
                    BookSheetContent(now, vm.state.value, vm, w)
                }
            }
        }
        shoot("book-menu")
        now = BookSheet.Status
        shoot("book-status")
        vm.show(BookSheet.Note(vm.state.value.notes.value!![0]))
        vm.close()
        now = BookSheet.Note(vm.state.value.notes.value!![0])
        shoot("book-note")
    }

    private suspend fun series() {
        shell.refresh()
        Copies.fetch(Api(Keep.server), Library.find(112)!!, kept = true)
    }

    @Test
    fun seriesNight() =
        runBlocking<Unit> {
            series()
            val vm = SeriesViewModel("Tales of the Harbor", shell)
            page(sky = true) { SeriesPage(vm, it) {} }
            shoot("series")
            vm.pick(true)
            vm.pick(112)
            vm.pick(111)
            shoot("series-several")
            screen
                .onAllNodes(hasScrollToNodeAction())
                .onFirst()
                .performScrollToNode(hasText("Not in your library"))
            shoot("series-lower")
        }

    @Test
    fun seriesPaper() =
        runBlocking<Unit> {
            series()
            val vm = SeriesViewModel("Tales of the Harbor", shell)
            page(AppThemes.paper.palette, sky = true) { SeriesPage(vm, it) {} }
            shoot("series-paper")
        }

    @Test
    fun editNight() {
        val vm = EditViewModel(104, shell)
        vm.type(Detail.PUBLISHER, Held("Tide House"))
        vm.type(Detail.PAGES, Held("4l2"))
        page { EditPage(vm, it) }
        shoot("edit")
        screen.onNodeWithText("Age").performScrollTo()
        shoot("edit-middle")
        vm.save {}
        screen.onRoot().performTouchInput { swipeUp() }
        settle()
        screen.onNodeWithText("IDs on other sites").performClick()
        screen.onNodeWithText("Ratings on other sites").performScrollTo()
        shoot("edit-lower")
    }

    @Test
    fun editSeveral() {
        val vm = ManyViewModel(listOf(104, 102, 103, 101), shell)
        vm.wish(Detail.GENRES, Wish(Held(listOf("Seafaring", "Cozy")), How.ADD))
        vm.wish(Detail.PUBLISHER, Wish(Held("Tide House"), How.SET))
        page { ManyPage(vm, it) }
        shoot("many")
        screen.onNodeWithText("Publisher").performScrollTo()
        shoot("many-lower")
    }

    @Test
    fun editPaper() {
        val vm = EditViewModel(104, shell)
        page(AppThemes.paper.palette) { EditPage(vm, it) }
        shoot("edit-paper")
        screen.onNodeWithText("Age").performScrollTo()
        shoot("edit-paper-middle")
    }

    @Test
    fun editNotAllowed() {
        server.rights = JSONObject()
        val vm = EditViewModel(104, shell)
        page { EditPage(vm, it) }
        shoot("edit-not-allowed")
    }

    @Test
    fun findNight() {
        val vm = FindViewModel(104, shell)
        page { FindPage(vm, it) }
        shoot("find")
    }

    @Test
    fun findPaper() {
        val vm = FindViewModel(104, shell)
        page(AppThemes.paper.palette) { FindPage(vm, it) }
        shoot("find-paper")
    }

    @Test
    fun findNothing() {
        server.found = JSONArray()
        val vm = FindViewModel(104, shell)
        page { FindPage(vm, it) }
        shoot("find-nothing")
    }

    private fun chosen(): FindViewModel {
        server
            .details()
            .put("description", JSONObject.NULL)
            .put("categories", JSONArray(listOf("Fantasy")))
            .put("pageCount", 398)
            .put("seriesTotal", JSONObject.NULL)
            .put("coverLocked", false)
            .put("seriesNameLocked", false)
            .put("seriesNumberLocked", false)
            .put("titleLocked", false)
        return FindViewModel(104, shell).apply {
            choose(state.value.results.found[0])
            takeAll()
            take(state.value.rows.first { it.id == Detail.PAGES })
        }
    }

    @Test
    fun compareNight() {
        val vm = chosen()
        page { ComparePage(vm, it) }
        shoot("compare")
    }

    @Test
    fun comparePaper() {
        val vm = chosen()
        page(AppThemes.paper.palette) { ComparePage(vm, it) }
        shoot("compare-paper")
    }
}
