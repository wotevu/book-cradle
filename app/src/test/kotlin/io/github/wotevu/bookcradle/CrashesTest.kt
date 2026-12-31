package io.github.wotevu.bookcradle

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import io.github.wotevu.bookcradle.config.Page
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.reader.ReaderActivity
import io.github.wotevu.bookcradle.shell.ShellActivity
import java.io.File
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What is written down of a crash, and how the user hears of it at the next start. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class CrashesTest {
    @get:Rule val screen = createEmptyComposeRule()
    private val app
        get() = RuntimeEnvironment.getApplication()

    private var scenario: ActivityScenario<ShellActivity>? = null

    @After
    fun after() {
        scenario?.close()
        Keep.forget()
        Keep.server = ""
        Keep.user = ""
        Crashes.ended = false
    }

    private fun crash(message: String = "Out of paper") =
        Thread.getDefaultUncaughtExceptionHandler()!!.let { h ->
            // The one of the app alone; the next one would end the test.
            assertEquals("Noter", h.javaClass.simpleName)
            Crashes.note("Android 16, Made Phone", IllegalStateException(message))
            Crashes.open()
        }

    private fun shown(s: String) =
        screen
            .onAllNodesWithText(s, substring = true, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .isNotEmpty()

    private fun press(s: String) {
        screen.onNode(hasText(s) and hasClickAction()).performClick()
        screen.waitForIdle()
    }

    @Test
    fun aReportTellsNothingAboutTheUser() {
        Keep.server = "https://books.my-house.example:8443"
        Keep.user = "mira"
        crash(
            "https://books.my-house.example:8443/api/v1/books of Mira at books.my-house.example:8443, " +
                "content://com.android.providers/document/77\n" +
                "/storage/emulated/0/Download/The Lantern Keeper.epub: not found\n" +
                "D:\\Books\\Mira Holt\\a.epub"
        )
        val r = Crashes.last()!!
        assertTrue(r, r.startsWith("Book Cradle $appVersion\nAndroid 16, Made Phone\n20"))
        assertTrue(r, "IllegalStateException" in r && "CrashesTest.crash(CrashesTest.kt:" in r)
        for (s in listOf("my-house", "mira", "document/77", "Lantern", "Holt")) assertFalse(
            "$s in $r",
            r.contains(s, true),
        )
    }

    @Test
    fun theNextStartSaysSoAndLeavesTheBookClosed() {
        S.noServer.set(true)
        val f = File(app.getExternalFilesDir(null), "a.epub")
        val book = Files.book(MadeEpub.write(f, MadeEpub.novel("The Lantern Keeper")))
        S.lastBook.set(book.id)
        S.readerOpen.set(true)
        fun start(): Intent? {
            scenario?.close()
            while (shadowOf(app).nextStartedActivity != null) Unit
            scenario =
                ActivityScenario.launch(
                    Intent(app, ShellActivity::class.java)
                        .setAction(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                )
            screen.waitForIdle()
            return shadowOf(app).nextStartedActivity
        }
        assertEquals(ReaderActivity::class.java.name, start()?.component?.className)
        assertFalse(shown("crashed"))
        crash()
        assertNull("the book may be the reason", start())
        assertTrue(shown("Sorry, the app crashed last time"))
        press("Report")
        assertTrue(shown("It stays on this phone until you send it"))
        assertTrue(shown("IllegalStateException"))
        press("Report on GitHub")
        val sent = shadowOf(app).nextStartedActivity.dataString!!
        assertTrue(sent, sent.startsWith("https://github.com/wotevu/book-cradle/issues/new?"))
        assertTrue(sent, "title=Crash%3A%20IllegalStateException" in sent && sent.length < 8000)
        // Once is enough; the report stays in the settings until it is deleted.
        assertNull(start())
        assertFalse(shown("crashed"))
        scenario!!.close()
        scenario = ActivityScenario.launch(ShellActivity.settings(app, Page.ABOUT))
        screen.waitForIdle()
        screen.onNode(hasText("Crash report") and hasClickAction()).performScrollTo()
        press("Crash report")
        press("Delete")
        assertNull(Crashes.last())
    }
}
