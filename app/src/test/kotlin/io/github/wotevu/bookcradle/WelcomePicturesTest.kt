package io.github.wotevu.bookcradle

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.look.BookCradleTheme
import io.github.wotevu.bookcradle.look.DayNight
import io.github.wotevu.bookcradle.welcome.WelcomeScreen
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Draws every step of the introduction. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class WelcomePicturesTest {
    @get:Rule val screen = createAndroidComposeRule<ComponentActivity>()

    @Before fun before() = Shown.library()

    @After
    fun after() {
        Covers.source = null
        Keep.forget()
    }

    private fun settle() =
        repeat(25) {
            screen.waitForIdle()
            Thread.sleep(30)
            shadowOf(Looper.getMainLooper()).idle()
        }

    private fun steps(name: String) {
        S.noServer.set(true)
        screen.setContent { BookCradleTheme { WelcomeScreen(false, {}, {}) } }
        MadeWords.coming()
        for (n in 1..6) {
            settle()
            screen.onRoot().captureToImage()
            settle()
            Made.save(screen.onRoot().captureToImage().asAndroidBitmap(), "app-welcome-$name-$n")
            screen
                .onNodeWithText(
                    if (n == 1) "Get started" else if (n == 6) "Open my books" else "Next"
                )
                .performClick()
        }
    }

    @Test fun night() = steps("night")

    @Test
    fun paper() {
        DayNight.choose(AppThemes.paper)
        steps("paper")
    }
}
