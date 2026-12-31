package io.github.wotevu.bookcradle

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.rememberNavController
import io.github.wotevu.bookcradle.book.Ways
import io.github.wotevu.bookcradle.book.rememberWays
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.notes.*
import io.github.wotevu.bookcradle.shell.ShellViewModel
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Draws the notes of a book. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class NotesPicturesTest {
    @get:Rule val screen = createAndroidComposeRule<ComponentActivity>()
    private val server = BookServer()
    private val shell by lazy { ShellViewModel() }

    @Before
    fun before() {
        Shown.library()
        server.start()
        server.likeThePictures()
        Notebook.open()
        server.marks.getJSONObject(1).put("createdAt", "2026-12-29T22:40:00")
    }

    @After
    fun after() {
        server.close()
        Covers.source = null
        Keep.forget()
    }

    private fun shoot(
        name: String,
        over: @Composable BoxScope.(NotesViewModel, Ways) -> Unit = { _, _ -> },
    ) {
        shell.refresh()
        val vm = NotesViewModel(104, shell).also { it.refresh() }
        screen.setContent {
            val nav = rememberNavController()
            BookCradleTheme(AppThemes.night.palette) {
                Box(Modifier.fillMaxSize().background(Look.colors.bg).padding(top = 30.dp)) {
                    val w = rememberWays(shell, Shown.Asked(), nav)
                    NotesScreen(vm, w, Shown.EVENING)
                    over(vm, w)
                }
            }
        }
        repeat(25) {
            screen.waitForIdle()
            Thread.sleep(30)
            shadowOf(Looper.getMainLooper()).idle()
        }
        Made.save(screen.onRoot().captureToImage().asAndroidBitmap(), "app-$name")
    }

    @Test fun ofABook() = shoot("notes-book")

    @Test
    fun empty() {
        server.marks = JSONArray()
        server.bookmarks = JSONArray()
        server.notes.clear()
        shoot("notes-empty")
    }

    @Test
    fun away() {
        server.fails = { 502 }
        shoot("notes-away")
    }

    @Test
    fun menu() =
        shoot("notes-menu") { vm, w ->
            Box(Modifier.fillMaxSize().background(Look.colors.scrim))
            SheetFrame(Modifier.align(Alignment.BottomCenter)) {
                val e = vm.state.value.shown.first { it.kind == Kind.NOTE }
                NoteSheetContent(NoteSheet.Menu(e), vm.state.value, vm, w, Out(null))
            }
        }
}
