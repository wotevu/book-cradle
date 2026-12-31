package io.github.wotevu.bookcradle

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import io.github.wotevu.bookcradle.core.Library
import io.github.wotevu.bookcradle.core.Stats
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.look.BookCradleTheme
import io.github.wotevu.bookcradle.look.Palette
import io.github.wotevu.bookcradle.shell.Sheet
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Draws the Home tab in every state it can be in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class HomePicturesTest {
    @get:Rule val screen = createAndroidComposeRule<ComponentActivity>()

    @Before fun before() = Shown.library()

    @After
    fun after() {
        Covers.source = null
    }

    private fun settle() {
        repeat(25) {
            screen.waitForIdle()
            Thread.sleep(30)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun picture(
        name: String,
        palette: Palette = AppThemes.night.palette,
        up: Int = 0,
        content: @Composable () -> Unit,
    ) {
        screen.setContent { BookCradleTheme(palette, content = content) }
        settle()
        // A slow finger, so that the page stops where it lets go.
        if (up > 0) {
            val d = screen.density.density
            screen.onRoot().performTouchInput {
                val slop = viewConfiguration.touchSlop
                swipe(
                    Offset(width * .02f, height * .8f),
                    Offset(width * .02f, height * .8f - up * d - slop),
                    4000,
                )
            }
            settle()
        }
        // A cover fades in from the moment it is first drawn, which here is when the picture is
        // taken: so one is taken for that alone.
        screen.onRoot().captureToImage()
        Thread.sleep(300)
        settle()
        Made.save(screen.onRoot().captureToImage().asAndroidBitmap(), "app-$name")
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xxhdpi")
    fun mock() = picture("360-home") { Shown.Home(Shown.state()) }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xxhdpi")
    fun mockLower() = picture("360-home-lower", up = 500) { Shown.Home(Shown.state()) }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xxhdpi")
    fun mockHold() {
        val s = Shown.state()
        picture("360-hold") { Shown.Home(s, sheet = Sheet.Hold(s.last!!)) }
    }

    @Test
    fun everyTheme() {
        var now by mutableStateOf(AppThemes.night)
        screen.setContent { BookCradleTheme(now.palette) { Shown.Home(Shown.state()) } }
        for (t in AppThemes.all) {
            now = t
            settle()
            screen.onRoot().captureToImage()
            Thread.sleep(300)
            settle()
            Made.save(screen.onRoot().captureToImage().asAndroidBitmap(), "app-home-${t.id}")
        }
    }

    @Test fun lower() = picture("home-lower", up = 480) { Shown.Home(Shown.state()) }

    @Test fun end() = picture("home-end", up = 2400) { Shown.Home(Shown.state()) }

    @Test
    fun black() =
        picture("home-black", AppThemes.night.palette.black()) { Shown.Home(Shown.state()) }

    @Test
    fun paperLower() =
        picture("home-paper-lower", AppThemes.paper.palette, up = 480) { Shown.Home(Shown.state()) }

    @Test
    fun accent() =
        picture(
            "home-accent",
            AppThemes.paper.palette.accented(androidx.compose.ui.graphics.Color(0xFF26A69A)),
        ) {
            Shown.Home(Shown.state())
        }

    @Test
    fun nothingOpen() {
        Shown.library(
            List(14) {
                Shown.book(it)
                    .put("epubProgress", JSONObject.NULL)
                    .put("lastReadTime", JSONObject.NULL)
            },
            last = 0,
        )
        Stats.clear()
        picture("home-nothing-open") { Shown.Home(Shown.state()) }
    }

    @Test fun away() = picture("home-away") { Shown.Home(Shown.state(away = true)) }

    @Test
    fun awayAndEmpty() {
        Library.clear()
        picture("home-away-empty") { Shown.Home(Shown.state(away = true)) }
    }

    @Test
    fun noBooks() {
        Library.clear()
        picture("home-no-books") { Shown.Home(Shown.state()) }
    }

    @Test
    fun loading() {
        Library.clear()
        picture("home-loading") { Shown.Home(Shown.state(asking = true)) }
    }

    @Test
    fun signedOut() {
        Library.clear()
        picture("home-signed-out", AppThemes.paper.palette) {
            Shown.Home(Shown.state(signedIn = false))
        }
    }

    @Test
    fun longTitle() {
        val long =
            Shown.book(4).apply {
                getJSONObject("metadata")
                    .put(
                        "title",
                        "The Extraordinarily Long and Entirely True Account of the Keeper Who Counted Every Star Above the Harbor",
                    )
                    .put(
                        "seriesName",
                        "Tales of the Harbor and of All the Islands Beyond the Last Lighthouse",
                    )
            }
        Shown.library(List(14) { if (it == 4) long else Shown.book(it) })
        picture("home-long-title") { Shown.Home(Shown.state()) }
    }

    @Test
    fun withoutSeries() {
        Shown.library(last = 102)
        picture("home-no-series") { Shown.Home(Shown.state()) }
    }

    @Test
    fun hold() {
        val s = Shown.state()
        picture("hold") { Shown.Home(s, sheet = Sheet.Hold(s.last!!)) }
    }

    @Test
    fun holdPaper() {
        val s = Shown.state()
        picture("hold-paper", AppThemes.paper.palette) {
            Shown.Home(s, sheet = Sheet.Hold(s.last!!))
        }
    }

    @Test
    fun more() {
        val s = Shown.state()
        picture("hold-more") { Shown.Home(s, sheet = Sheet.More(s.last!!)) }
    }
}
