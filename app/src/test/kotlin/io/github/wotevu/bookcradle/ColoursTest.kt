package io.github.wotevu.bookcradle

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.look.DayNight
import io.github.wotevu.bookcradle.look.accents
import io.github.wotevu.bookcradle.reader.ReaderActivity
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.ShellActivity
import io.github.wotevu.bookcradle.ui.Skin
import io.github.wotevu.bookcradle.ui.lookAtPhone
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
 * One theme for the whole app: how it is chosen, by hand and by the phone, and that every screen
 * wears it, the old ones too.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class ColoursTest {
    @get:Rule val screen = createEmptyComposeRule()
    private val app
        get() = RuntimeEnvironment.getApplication()

    private var scenario: ActivityScenario<ShellActivity>? = null

    @Before
    fun before() {
        Shown.library()
        S.chaptersAtNew.set(false)
    }

    @After
    fun after() {
        scenario?.close()
        Session.open = null
        Covers.source = null
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(600))

    private fun page(): ShellActivity {
        scenario?.close()
        scenario = ActivityScenario.launch(ShellActivity.colours(app))
        lateinit var a: ShellActivity
        scenario!!.onActivity { a = it }
        screen.waitForIdle()
        return a
    }

    private fun shown(s: String) =
        screen.onAllNodesWithText(s, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun press(m: SemanticsMatcher) {
        screen.onNode(m).performScrollTo().performClick()
        screen.waitForIdle()
    }

    private val radio =
        SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.Role,
            androidx.compose.ui.semantics.Role.RadioButton,
        )

    private fun tile(s: String) = press(hasText(s) and radio)

    private fun on(s: String) =
        screen
            .onNode(hasText(s) and radio)
            .fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Selected]

    private fun reader(): ReaderActivity {
        Session.open = Session(Library.find(Shown.OPEN)!!, Made.contents, Made.source)
        return Robolectric.buildActivity(
                ReaderActivity::class.java,
                Intent(app, ReaderActivity::class.java).putExtra("book", Shown.OPEN),
            )
            .setup()
            .get()
            .also { idle() }
    }

    private fun phone(dark: Boolean) {
        val c = Configuration(app.resources.configuration)
        c.uiMode =
            c.uiMode and
                Configuration.UI_MODE_NIGHT_MASK.inv() or
                if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        @Suppress("DEPRECATION") app.resources.updateConfiguration(c, app.resources.displayMetrics)
    }

    private fun worn() = S.appTheme()

    // ---- The page

    @Test
    fun everyThemeIsThereAndIsPutOnAtOnce() {
        val a = page()
        assertTrue(shown("9 themes"))
        assertTrue(on("Night"))
        for (t in AppThemes.all.drop(1) + AppThemes.night) {
            tile(say(t.name))
            assertEquals(t.id, worn())
            assertTrue(on(say(t.name)))
            assertEquals(t.id, t.palette.bg.toArgb(), (a.root.background as ColorDrawable).color)
            assertEquals(t.id, t.palette.bg.toArgb(), Skin.page)
        }
    }

    @Test
    fun theChoiceSurvivesARestartAndABackup() {
        page()
        tile("Dawn")
        tile("Plum")
        press(hasContentDescription("Leaf green"))
        press(hasText("Pure black") and isToggleable())
        S.open(app.kept("settings"))
        page()
        assertTrue(on("Plum"))
        assertTrue(shown("Leaf green"))
        val kept = S.export()
        S.restore("{}")
        assertEquals(AppThemes.night.palette, AppThemes.palette())
        S.restore(kept)
        screen.waitForIdle()
        assertTrue(on("Plum"))
        assertEquals("dawn" to "plum", S.dayTheme() to S.nightTheme())
        assertEquals(
            accents.first { it.name == Res.string.accent_green }.color.toArgb(),
            S.accent(),
        )
        assertTrue(S.amoled())
        assertEquals(Color.Black, AppThemes.palette().bg)
        // A backup with a setting that is not known and a colour that is not in the list.
        S.restore(
            """{"unknown":1,"accent":${0xFF90CAF9.toInt()},"fontColor":${0xFF222222.toInt()}}"""
        )
        screen.waitForIdle()
        assertTrue(on("Night"))
        assertTrue(shown("Custom"))
        Skin.wear()
        assertTrue(Skin.night)
    }

    @Test
    fun aThemeForTheDayAndOneForTheNight() {
        page()
        tile("Sage")
        assertEquals("sage" to "night", S.dayTheme() to S.nightTheme())
        assertFalse(S.appNight())
        press(hasText("Night") and isSelectable() and radio.not())
        assertEquals("night", worn())
        press(hasText("By day"))
        press(hasText("Dawn") and isSelectable() and hasAnyAncestor(isDialog()))
        assertEquals("night", worn())
        assertEquals("dawn", S.dayTheme())
        DayNight.swap()
        assertEquals("dawn", worn())
        DayNight.swap()
        assertEquals("night", worn())
    }

    @Test
    fun thePhoneDecidesWhenItIsAskedTo() {
        phone(false)
        page()
        assertEquals("night", worn())
        press(hasText("Follow system") and isToggleable())
        assertEquals("paper", worn())
        // Chosen by hand while the phone is bright: it is the theme for the day, dark or not, and
        // it stays until the phone changes.
        tile("Plum")
        assertEquals("plum", S.dayTheme())
        assertEquals("night", S.nightTheme())
        assertFalse(S.appNight())
        phone(true)
        app.lookAtPhone()
        assertEquals("night", worn())
        DayNight.swap()
        app.lookAtPhone()
        assertEquals("by hand", "plum", worn())
        phone(false)
        app.lookAtPhone()
        assertEquals("plum", worn())
        phone(true)
        app.lookAtPhone()
        assertEquals("night", worn())
        press(hasText("Follow system") and isToggleable())
        phone(false)
        app.lookAtPhone()
        assertEquals("night", worn())
    }

    @Test
    fun electronicPaper() {
        val a = page()
        tile("Plum")
        press(hasText("E-ink mode") and isToggleable())
        assertEquals(Color.White, AppThemes.palette().bg)
        assertEquals(android.graphics.Color.WHITE, (a.root.background as ColorDrawable).color)
        assertTrue(Skin.paper)
        assertTrue(shown("Off while e-ink mode is on"))
        press(hasText("E-ink mode") and isToggleable())
        assertEquals(AppThemes.plum.palette, AppThemes.palette())
        assertFalse(Skin.paper)
    }

    @Test
    fun aColourOfOnesOwn() {
        val a = page()
        assertTrue(shown("Theme default"))
        press(hasContentDescription("Custom color"))
        assertFalse(a.covered)
        screen.onNodeWithContentDescription("#0000FF").performClick()
        assertEquals("not yet", 0, S.accent())
        screen.onNodeWithText("Use").performScrollTo().performClick()
        screen.waitForIdle()
        assertEquals(0xFF0000FF.toInt(), S.accent())
        assertTrue(shown("Custom"))
        assertEquals(AppThemes.palette().accent.toArgb(), Skin.accent)
        press(hasContentDescription("Theme default"))
        assertEquals(0, S.accent())
    }

    @Test
    fun thePageOfABookKeepsItsColours() {
        page()
        val before = Triple(S.fontColor(), S.backColor(), S.texture())
        tile("Paper")
        assertEquals(before, Triple(S.fontColor(), S.backColor(), S.texture()))
    }

    // ---- The panel over the book

    /** Whether a pixel of [color] is within what is written [word]. */
    private fun painted(seen: Bitmap, word: String, color: Int): Boolean {
        val b =
            screen
                .onAllNodesWithText(word, useUnmergedTree = true)
                .onFirst()
                .fetchSemanticsNode()
                .boundsInRoot
        return (b.left.toInt() until b.right.toInt()).any { x ->
            (b.top.toInt() until b.bottom.toInt()).any { y -> seen.getPixel(x, y) == color }
        }
    }

    @Test
    fun theChapterListWearsItAndThePageDoesNot() {
        for (t in listOf(AppThemes.plum, AppThemes.paper, AppThemes.pine)) {
            DayNight.choose(t)
            val a = reader()
            a.act(Act.CHAPTERS)
            idle()
            screen.waitForIdle()
            val v = a.window.decorView
            val seen = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(seen))
            val p = t.palette
            assertTrue(t.id, painted(seen, "Chapter 2: Brass and Rain", p.text.toArgb()))
            assertTrue(t.id, painted(seen, "Chapters", p.text.toArgb()))
            assertTrue(t.id, painted(seen, "Bookmarks", p.soft.toArgb()))
            // The header, and the list below the last chapter.
            assertEquals(t.id, p.card.toArgb(), seen.getPixel(5, 5))
            assertEquals(t.id, p.bg.toArgb(), seen.getPixel(5, v.height * 4 / 5))
            assertEquals(0xFF000000.toInt(), S.backColor())
        }
    }
}
