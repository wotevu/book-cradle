package io.github.wotevu.bookcradle

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.compose.rememberNavController
import io.github.wotevu.bookcradle.book.*
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.shell.ShellViewModel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Genres, moods and tags on the page of a book: a long list is folded. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class LabelsTest {
    @get:Rule val screen = createAndroidComposeRule<ComponentActivity>()
    private val server = BookServer()

    @Before
    fun before() {
        Shown.library()
        server.start()
    }

    @After
    fun after() {
        server.close()
        Covers.source = null
        Keep.forget()
    }

    private fun open(tags: Int) {
        val details = server.books[Shown.OPEN]!!.getJSONObject("metadata")
        details.put("categories", JSONArray(listOf("Fantasy", "Mystery")))
        details.put("moods", JSONArray(listOf("Quiet")))
        details.put("tags", JSONArray(List(tags) { "Tag number ${it + 1}" }))
        val shell = ShellViewModel()
        val vm = BookViewModel(Shown.OPEN, shell) { Shown.EVENING }.also { it.refresh() }
        screen.setContent {
            val nav = rememberNavController()
            BookCradleTheme(AppThemes.night.palette, still = false) {
                Box(Modifier.fillMaxSize().background(Look.colors.bg)) {
                    BookPage(vm, rememberWays(shell, Shown.Asked(), nav), {}, Shown.EVENING)
                }
            }
        }
        screen.waitForIdle()
    }

    private fun show(s: String) {
        screen
            .onAllNodes(hasScrollToNodeAction())
            .onFirst()
            .performScrollToNode(hasAnyDescendant(hasText(s)) or hasText(s))
        screen.waitForIdle()
    }

    private fun shown(s: String) = screen.onAllNodesWithText(s).fetchSemanticsNodes().isNotEmpty()

    private fun shoot(name: String) =
        Made.save(screen.onRoot().captureToImage().asAndroidBitmap(), name)

    @Test
    fun aLongListIsFolded() {
        open(60)
        show("Fantasy")
        // Two genres, one mood and the first nine tags.
        assertTrue(shown("Tag number 9"))
        assertFalse(shown("Tag number 10"))
        shoot("labels-folded")
        screen.onNodeWithText("Show all 63").performScrollTo().performClick()
        assertTrue(shown("Tag number 60"))
        shoot("labels-all")
        screen.onAllNodesWithText("Show less").onLast().performScrollTo().performClick()
        assertFalse(shown("Tag number 60"))
    }

    @Test
    fun aShortOneIsNot() {
        open(12)
        show("Fantasy")
        assertTrue(shown("Tag number 12"))
        assertFalse(shown("Show all 15"))
    }
}
