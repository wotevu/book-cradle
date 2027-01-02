package io.github.wotevu.bookcradle

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.core.Rule as Change
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.look.Textures
import io.github.wotevu.bookcradle.page.PageState
import io.github.wotevu.bookcradle.reader.Panels
import io.github.wotevu.bookcradle.reader.Reader
import io.github.wotevu.bookcradle.reader.ReaderActivity
import io.github.wotevu.bookcradle.reader.Speaker
import io.github.wotevu.bookcradle.reader.SpeechService
import io.github.wotevu.bookcradle.reader.menu.*
import io.github.wotevu.bookcradle.shell.ShellActivity
import io.github.wotevu.bookcradle.time.now
import io.github.wotevu.bookcradle.time.words
import java.io.File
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
import org.robolectric.shadows.ShadowTextToSpeech
import org.robolectric.shadows.ShadowToast

/**
 * What comes up over the page of the shared reading screen, used the way a person uses it: what
 * each control does to the page, the settings and the marks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class ReaderPanelsTest {
    @get:Rule val screen = createEmptyComposeRule()
    private val p by lazy { Pressing(screen) }
    private val on by lazy { OpenReader(screen) }
    private val app
        get() = RuntimeEnvironment.getApplication()

    private val a
        get() = on.a

    private val r
        get() = on.r

    /** The page, once it has come to rest. */
    private val page: PageState
        get() {
            on.settle(0)
            return on.page
        }

    @Before
    fun before() {
        Shown.library()
        S.chaptersAtNew.set(false)
        S.remindAt.set(false) // at half past eleven the reminder would lie over everything
        on.open(Shown.OPEN)
        on.goTo(4)
        while (shadowOf(app).nextStartedActivity != null) Unit
    }

    @After
    fun after() {
        Speaker.stop()
        Speaker.service = null
        Speaker.listeners.clear()
        on.close()
        Covers.source = null
        Session.open = null
        Keep.forget()
    }

    @Test
    fun timeAwayFromTheBookIsNotReading() {
        val told = ArrayList<Long>()
        var time = System.currentTimeMillis()
        Session.clock = { time }
        fun later(minutes: Long) {
            time += minutes * 60_000
        }
        try {
            on.open(
                Shown.OPEN,
                source =
                    object : Source by Made.source {
                        override suspend fun session(
                            book: Book,
                            from: Long,
                            to: Long,
                            start: Float,
                            end: Float,
                        ) {
                            told += (to - from) / 60_000
                        }
                    },
            )
            on.goTo(4)
            later(5)
            on.c.pause().stop()
            p.idle()
            later(180)
            on.c.restart().resume()
            p.idle()
            later(4)
            on.c.pause().stop()
            p.idle()
            assertEquals(
                "three hours with the phone put down are not three hours of reading",
                listOf(5L, 4L),
                told,
            )
        } finally {
            Session.clock = System::currentTimeMillis
        }
    }

    private fun views(v: View = a.root): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(views(v.getChildAt(i)))
    }

    /** How many things lie over the page: layers of the window, and what the reader shows. */
    private fun panels() =
        views().count { it is ComposeView } - 1 +
            listOf(
                    r.menu != null,
                    r.chosen != null,
                    r.sizing,
                    r.fromResults,
                    r.voicePanel != Reader.VoicePanel.NONE,
                )
                .count { it }

    private fun toast() = ShadowToast.getTextOfLatestToast()

    private fun started(): Intent? = shadowOf(a).nextStartedActivity

    private fun menu() {
        r.act(Act.MENU)
        p.idle()
    }

    private fun slide(name: String, to: Float) {
        p.node(
                name,
                androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
                    SemanticsActions.SetProgress
                ),
            )
            .performSemanticsAction(SemanticsActions.SetProgress) { it(to) }
        p.idle()
    }

    private fun answer(name: String, content: ByteArray?): File {
        val asked = shadowOf(a).nextStartedActivityForResult ?: error("No file was asked for")
        val f = File(app.cacheDir, name)
        if (content != null) f.writeBytes(content)
        Robolectric.setupContentProvider(Named::class.java, "picker").file = f
        shadowOf(a)
            .receiveResult(
                asked.intent,
                Activity.RESULT_OK,
                Intent()
                    .setData(
                        if (asked.intent.action == Intent.ACTION_CREATE_DOCUMENT) Uri.fromFile(f)
                        else Uri.parse("content://picker/$name")
                    ),
            )
        p.idle()
        return f
    }

    // ---- The menu

    private fun back() {
        val v = android.view.inspector.WindowInspector.getGlobalWindowViews().last()
        for (k in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) v.dispatchKeyEvent(
            KeyEvent(k, KeyEvent.KEYCODE_BACK)
        )
        p.idle()
    }

    /** How many windows there are: a menu that drops lies in one of its own. */
    private fun windows() = android.view.inspector.WindowInspector.getGlobalWindowViews().size

    private fun top(s: String) = p.node(s).fetchSemanticsNode().boundsInRoot.top

    private fun more(s: String) {
        menu()
        p.press("More")
        if (!p.shows(s)) p.press("More…")
        p.press(s)
    }

    @Test
    fun theMenuKnowsThePlaceAndGoesAbout() {
        assertEquals("nothing is there while one only reads", 0, panels())
        menu()
        assertTrue(p.shows("Salt and Starlight – Mira Holt"))
        assertTrue(p.has("Page 1/"))
        assertTrue(p.has("min left"))
        assertTrue(p.shows("${page.percent().toInt()}%"))
        assertFalse(p.shows("Recent places"))
        fun arrow() = p.node("Next chapter").fetchSemanticsNode().positionInRoot
        val there = arrow()
        p.press("Next chapter")
        assertEquals(5, page.index)
        assertEquals("ready for the next tap", there, arrow())
        assertTrue("it stays open", p.shows("Previous chapter"))
        assertTrue(p.shows("Recent places"))
        p.press("Previous chapter")
        assertEquals(4, page.index)
        slide("Position in the book", 80f)
        assertTrue("${page.percent()}", page.percent() in 74f..82f)
        p.press("Recent places")
        assertTrue(p.shows("Recent places"))
        assertFalse("the clock only goes to places", p.shows("Close book"))
        a.popAll()
        p.idle()
        // The Back button is the way out as well.
        r.back()
        p.press("Close book")
        assertTrue(a.isFinishing)
    }

    @Test
    fun theSliderSaysWhereItLeads() {
        menu()
        val at = page.index
        assertFalse(p.has("Chapter "))
        val n =
            p.node(
                "Position in the book",
                androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
                    SemanticsActions.SetProgress
                ),
            )
        n.performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(width * .3f, 0f))
        }
        p.idle()
        assertEquals("nothing moves before the finger lifts", at, page.index)
        val hint =
            screen.onAllNodes(hasText("Chapter ", substring = true), useUnmergedTree = true)[0]
        assertTrue(
            "over the panel",
            hint.fetchSemanticsNode().boundsInRoot.bottom < top("Previous chapter"),
        )
        n.performTouchInput { up() }
        p.idle()
        assertTrue(page.index > at)
        assertFalse("it goes with the finger", p.has("Chapter "))
    }

    @Test
    fun theMenuCloses() {
        menu()
        assertEquals(1, panels())
        on.tap(200f, a.root.height * .4f)
        p.idle()
        assertEquals(0, panels())
        assertFalse(a.covered)
        menu()
        p.press("More")
        p.press("Display")
        assertTrue(a.covered)
        assertEquals("the menu made way", 1, panels())
        a.back()
        p.idle()
        assertEquals(0, panels())
    }

    @Test
    fun everyButtonOfTheMenuDoesItsThing() {
        S.barButtons.set(
            "DAY_NIGHT,CHAPTERS,BOOKMARKS,SEARCH,AUTO_SCROLL,VISUAL,SPEAK,CONTROL,FONT_SIZE"
        )
        menu()
        p.press("Day")
        assertEquals(Themes.DAY, S.theme())
        menu()
        p.press("Night")
        assertEquals(Themes.NIGHT, S.theme())
        menu()
        p.press("Chapters")
        assertTrue(a.covered)
        a.popAll()
        menu()
        p.press("Notes")
        assertTrue(a.covered)
        a.popAll()
        menu()
        p.press("Search")
        assertTrue(p.shows("Search in book"))
        a.popAll()
        menu()
        p.press("Display")
        assertTrue(p.shows("Colors"))
        a.popAll()
        menu()
        p.press("Autoscroll")
        assertTrue(p.shows("Smooth scroll"))
        a.popAll()
        menu()
        p.press("Add a bookmark")
        assertTrue(p.shows("Bookmark name"))
        a.popAll()
        menu()
        p.press("Text size")
        assertTrue(p.shows("Close"))
        p.press("Close")
        menu()
        p.press("Taps")
        assertEquals("settings/taps", started()!!.getStringExtra("route"))
        menu()
        p.press("Salt and Starlight – Mira Holt")
        started()!!.let {
            assertEquals(ShellActivity::class.java.name, it.component!!.className)
            assertEquals("book/104", it.getStringExtra("route"))
        }
        menu()
        p.press("Publisher layout")
        assertEquals(0, panels())
        menu()
        p.press("Back to my layout")
        menu()
        assertTrue(p.shows("Publisher layout"))
    }

    @Test
    fun theRowIsTheOwnersOwn() {
        val names =
            mapOf(
                Act.ORIENTATION to "Rotation",
                Act.DAY_NIGHT to "Day",
                Act.SPEAK to "Read aloud",
                Act.AUTO_SCROLL to "Autoscroll",
                Act.CHAPTERS to "Chapters",
                Act.BOOKMARKS to "Notes",
                Act.BRIGHTNESS to "Brightness",
                Act.FONT_SIZE to "Text size",
                Act.SEARCH to "Search",
                Act.TILT to "Tilt to turn",
                Act.VISUAL to "Display",
                Act.CONTROL to "Taps",
                Act.THEME to "Colors",
                Act.BOOK_INFO to "Book page",
                Act.RULER to "Reading ruler",
                Act.DUAL to "Two pages",
            )
        assertEquals("none was forgotten", Panels.barNames.toSet(), names.keys)
        // A long press on a button of the menu leads to the list of them.
        val button =
            hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)
        fun row() =
            names
                .filter { (_, n) ->
                    screen.onAllNodes(hasText(n) and button).fetchSemanticsNodes().isNotEmpty()
                }
                .keys
        fun lines() =
            screen
                .onAllNodes(hasText("", substring = true), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .flatMap { n -> n.config[SemanticsProperties.Text].map { it.text } }
                .toSet()
        fun x(a: Act) = p.node(names[a]!!, button).fetchSemanticsNode().boundsInRoot.left
        for (set in
            listOf(
                S.barButtons.default,
                "",
                "TILT,SPEAK,BOOKMARKS",
                Panels.barNames.joinToString(",") { it.name },
            )) {
            S.barButtons.set(set)
            val chosen = barActs()
            menu()
            assertEquals(set, chosen.toSet(), row())
            val across = if (chosen.size > 5) 4 else 5
            chosen.chunked(across).forEach { row ->
                assertEquals("in their order", row, row.sortedBy(::x))
            }
            p.press("More")
            val seen = lines().toMutableSet()
            p.press("More…")
            seen += lines()
            for ((act, n) in names) if (act !in chosen)
                assertTrue(
                    "$n is in neither, with $set",
                    n in seen ||
                        act == Act.FONT_SIZE && "Text size" in seen ||
                        act == Act.BOOKMARKS && "Notes and bookmarks" in seen ||
                        act == Act.CONTROL && "Taps, swipes and keys" in seen ||
                        act == Act.THEME && "Page colors" in seen,
                )
            for (n in
                listOf(
                    "Replacements",
                    "App settings",
                    "Menu buttons",
                    "Previous book",
                    "Next book",
                    "Share title",
                )) assertTrue(n, n in seen)
            back()
            r.act(Act.MENU)
            p.idle()
            assertEquals(0, panels())
        }
        S.barButtons.reset()
        menu()
        p.hold("Autoscroll")
        assertTrue(p.shows("Reader menu buttons"))
        p.press("Reading ruler")
        assertEquals("CHAPTERS,SPEAK,AUTO_SCROLL,SEARCH,RULER", S.barButtons())
        p.press("Done")
        assertFalse(a.covered)
        assertTrue("the menu is there again and has it", Act.RULER in row())
        val one = windows()
        p.press("More")
        p.press("More…")
        assertEquals(one + 1, windows())
        p.press("Menu buttons")
        assertTrue(a.covered)
        assertEquals("the list that dropped is gone", one, windows())
        a.popAll()
        r.act(Act.MENU)
        p.idle()
        S.barButtons.set("ORIENTATION,BRIGHTNESS,TILT")
        menu()
        p.press("Tilt to turn")
        assertTrue(S.tilt())
        assertEquals("the menu stays", 1, panels())
        val before = windows()
        p.press("Rotation")
        assertEquals("it drops from its button", before + 1, windows())
        assertFalse(a.covered)
        p.press("Landscape")
        assertEquals(1, S.orientation())
        assertEquals(0, panels())
        menu()
        p.press("Brightness")
        assertFalse(a.covered)
        slide("Brightness", 30f)
        assertEquals(30, S.brightness())
        p.press("Automatic")
        assertEquals(-1, S.brightness())
        back()
        assertEquals(1, panels())
    }

    @Test
    fun theThreeDots() {
        menu()
        val one = windows()
        p.press("More")
        assertEquals("a window of its own", one + 1, windows())
        assertFalse("no sheet", a.covered)
        assertEquals("the menu stays", 1, panels())
        back()
        assertEquals(one, windows())
        assertEquals("Back takes only what dropped", 1, panels())
        assertFalse(a.isFinishing)
        p.press("More")
        p.press("Size: more")
        assertEquals(18.5f, S.fontSize(), .001f)
        p.press("Size: more")
        assertEquals("it stays for the next press", one + 1, windows())
        S.fontSize.reset()
        slide("Brightness", 40f)
        assertEquals(40, S.brightness())
        p.press("Automatic")
        assertEquals(-1, S.brightness())
        p.press("More…")
        assertTrue(p.shows("Share title"))
        assertFalse(p.shows("App settings"))
        p.press("Rotation")
        assertTrue(p.shows("Landscape"))
        assertFalse(p.chosen("Landscape"))
        p.press("Back")
        assertTrue(p.shows("Share title"))
        p.press("Back")
        assertTrue(p.shows("App settings"))
        back()
        r.act(Act.MENU)
        p.idle()
        // Whatever has a switch there leaves everything open, and what belongs to it comes below.
        menu()
        p.press("More")
        p.press("More…")
        val both = windows()
        val sorts = SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
        assertEquals(
            "every switch is tried here",
            switches.size,
            screen.onAllNodes(sorts and there).fetchSemanticsNodes().size,
        )
        for ((name, s) in
            listOf(
                "Reading ruler" to S.ruler,
                "Two pages" to S.dualPage,
                "Tilt to turn" to S.tilt,
            )) {
            for (on in listOf(true, false, true)) {
                p.press(name)
                assertEquals(name, on, s())
                assertEquals("$name leaves the list", both, windows())
                assertEquals("$name leaves the menu", 1, panels())
                assertEquals(S.ruler(), p.shows("Ruler style"))
                assertEquals(S.dualPage(), p.shows("Only in landscape"))
            }
        }
        p.press("Only in landscape")
        assertTrue(S.dualLandscapeOnly())
        S.dualPage.set(false)
        S.tilt.set(false)
        p.press("Ruler style")
        assertTrue(a.covered)
        p.press("Dim the rest")
        assertEquals(1, S.rulerStyle())
        a.popAll()
        p.idle()
        assertEquals(0, panels())
        more("Page colors")
        assertTrue(p.shows("Save these colors"))
        a.popAll()
        more("Replacements")
        assertTrue(p.shows("Add replacement"))
        a.popAll()
        more("Notes and bookmarks")
        assertTrue(a.covered)
        a.popAll()
        more("Day")
        assertEquals(Themes.DAY, S.theme())
        more("Night")
        assertEquals(Themes.NIGHT, S.theme())
        more("Book page")
        assertEquals("book/104", started()!!.getStringExtra("route"))
        // The settings are pages of the frame, opened over the book.
        more("Taps, swipes and keys")
        assertEquals("settings/taps", started()!!.getStringExtra("route"))
        more("App settings")
        assertEquals("settings", started()!!.getStringExtra("route"))
        more("Next book")
        assertTrue(p.has("Open “The Cartographer's Oath”?") || p.has("Open “"))
        p.press("Open")
        assertEquals(ReaderActivity::class.java.name, started()!!.component!!.className)
        more("Share title")
        @Suppress("DEPRECATION")
        assertEquals(
            "Salt and Starlight by Mira Holt",
            started()!!
                .getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
                .getStringExtra(Intent.EXTRA_TEXT),
        )
        S.publisherButton.set(false)
        S.nameMenu.set(false)
        menu()
        assertFalse(p.shows("Publisher layout"))
        p.press("More")
        assertFalse(p.shows("Replacements"))
        p.press("More…")
        assertFalse(p.shows("Publisher layout"))
    }

    // ---- The look

    @Test
    fun theTextFollowsAtOnce() {
        r.act(Act.VISUAL)
        val size = page.style!!.size
        p.press("Size: more")
        assertEquals(18.1f, S.fontSize(), .001f)
        slide("Size", 240f)
        assertEquals(24f, S.fontSize(), 0f)
        assertTrue(page.style!!.size > size)
        p.press("Weight: more")
        assertEquals(500, S.fontWeight())
        p.press("Literata")
        assertEquals("Literata", S.fontName())
        assertTrue(p.chosen("Literata"))
        p.press("Line spacing: more")
        assertEquals(2, S.lineSpace())
        p.press("Paragraph spacing: more")
        assertEquals(10, S.paragraphSpace())
        p.press("Justify text")
        assertTrue(S.justify())
        p.press("Breaks long words at the end of a line")
        assertTrue(S.hyphenate())
        p.press("Letter spacing: less")
        assertEquals(-1, S.fontSpace())
        p.press("Letter width: more")
        assertEquals(5, S.fontScale())
        for ((n, s) in
            listOf(
                "Bold" to S.bold,
                "Italic" to S.italic,
                "Underline" to S.underline,
                "Shadow" to S.shadow,
                "Font smoothing" to S.smooth,
            )) {
            val was = s()
            p.press(n)
            assertEquals(n, !was, s())
        }
        slide("Italic slant", 40f)
        assertEquals(-.4f, S.italicSkew(), .001f)
        p.press("Reset text")
        for (s in S.visual.take(20)) assertEquals(s.key, s.default, s())
    }

    @Test
    fun thePagePart() {
        r.act(Act.VISUAL)
        p.press("Page")
        slide("Brightness", 30f)
        assertEquals(30, S.brightness())
        p.press("Automatic")
        assertEquals(-1, S.brightness())
        val wide = page.columnWidth
        repeat(3) { p.press("Left: more") }
        assertEquals(25, S.marginLeft())
        p.idle()
        assertTrue(page.columnWidth < wide)
        p.press("Reset margins")
        assertEquals(22, S.marginLeft())
        for ((n, s) in
            listOf(
                "Highlight the first word of each sentence" to S.firstWord,
                "Highlight the first letters of each word" to S.firstChars,
                "Blue light filter" to S.blueFilter,
                "Avoid the camera cutout" to S.fitNotch,
                "Swipe an edge to change brightness" to S.edgeBright,
            )) {
            val was = s()
            p.press(n)
            assertEquals(n, !was, s())
        }
        p.press("Screen off after")
        p.press("Never")
        assertEquals(0, S.awakeMinutes())
        // They stand in the list behind the three dots.
        for (n in listOf("Rotation", "Two pages", "Reading ruler")) assertFalse(n, p.shows(n))
        p.press("Reading mode")
        assertFalse(
            "nothing turns while the text is endless",
            p.shows("Fade") || p.shows("Page turn sound"),
        )
        p.press("Right to left")
        assertEquals(ReadingMode.RIGHT_TO_LEFT, ReadingMode.now)
        p.press("Fade")
        assertEquals(5, S.flip())
        p.press("Page turn sound")
        slide("Sound volume", 20f)
        assertEquals(20, S.turnSoundLevel())
        S.turnSound.set(false)
        p.press("Repeat the last line")
        assertTrue(S.keepLine())
        a.back()
        p.idle()
        p.press("Status bar")
        p.press("Pages in book")
        assertTrue(S.barTotalPages())
        p.press("Reset status bar")
        assertFalse(S.barTotalPages())
        a.back()
        p.idle()
        assertTrue("one step back, not out", a.covered && p.shows("Colors"))
    }

    @Test
    fun fontsOfOnesOwn() {
        r.act(Act.VISUAL)
        p.press("Add font")
        answer("notes.txt", "not a font".toByteArray())
        assertEquals("This is not a font file (ttf, otf)", toast())
        assertEquals("Lora", S.fontName())
        addHarbor()
        assertEquals("Harbor", S.fontName())
        assertTrue(p.chosen("Harbor"))
        p.press("All fonts")
        p.type("Search fonts", "mono")
        assertTrue(p.shows("Serif Monospace"))
        assertFalse(p.shows("Condensed"))
        p.press("Monospace")
        assertEquals("Monospace", S.fontName())
        p.type("Search fonts", "harb")
        p.press("Harbor")
        assertEquals("Harbor", S.fontName())
    }

    private fun addHarbor() {
        p.press("Add font")
        answer(
            "Harbor.ttf",
            app.assets.open("composeResources/io.github.wotevu.bookcradle.res/font/lora.ttf").use {
                it.readBytes()
            },
        )
    }

    @Test
    fun aFontInUseIsDeleted() {
        // Android's own code for fonts keeps the file open, and Windows never deletes such a file.
        // The app for Windows reads fonts into memory instead.
        org.junit.Assume.assumeTrue(java.io.File.separatorChar == '/')
        r.act(Act.VISUAL)
        addHarbor()
        p.press("All fonts")
        p.type("Search fonts", "harb")
        p.press("Delete Harbor")
        p.press("Delete")
        assertEquals("Lora", S.fontName())
        assertTrue(io.github.wotevu.bookcradle.look.Fonts.own().isEmpty())
    }

    @Test
    fun themesOfThePage() {
        r.act(Act.THEME)
        p.press("Old paper")
        assertEquals("Old paper", S.theme())
        assertEquals("day-old", S.texture())
        assertTrue("it stays to try others", a.covered)
        assertTrue(p.chosen("Old paper"))
        p.press("Night weave")
        assertEquals("night-weave", S.texture())
        assertTrue(p.chosen("Night weave"))
        p.press("Old paper")
        S.fontSize.set(21f)
        p.press("Save these colors")
        p.type("Save these colors", "Evening")
        p.press("Save")
        assertEquals("Evening", S.theme())
        assertEquals("Colors saved", toast())
        p.hold("Evening")
        p.press("Rename")
        p.type("Rename", "Late")
        p.press("Save")
        assertTrue(Themes.list().any { it.name == "Late" })
        assertFalse(Themes.list().any { it.name == "Evening" })
        assertEquals("Late", S.theme())
        p.press("Export")
        val f = answer("themes.json", null)
        assertTrue("Late" in f.readText())
        p.hold("Late")
        p.press("Delete")
        assertFalse(Themes.list().any { it.name == "Late" })
        p.press("Import")
        answer("bad.json", "hello".toByteArray())
        assertEquals("This file has no page colors in it", toast())
        p.press("Import")
        answer("themes.json", null)
        assertEquals("1 set of page colors added", toast())
        assertTrue(p.shows("Late"))
        p.press("Only change the colors")
        assertFalse(S.themeColorsOnly())
        S.fontSize.set(12f)
        p.press("Late")
        assertEquals(21f, S.fontSize(), 0f)
        p.hold("Meadow")
        p.press("Update with current look")
        assertEquals("day-old", Themes.list().first { it.name == "Meadow" }.texture)
    }

    @Test
    fun layoutsOfThePage() {
        r.act(Act.VISUAL)
        assertTrue("as the app comes", p.chosen("Standard"))
        val wide = page.columnWidth
        p.press("Large print")
        assertEquals(25f, S.fontSize(), 0f)
        assertFalse(S.indent())
        assertTrue(p.chosen("Large print"))
        assertTrue(page.columnWidth > wide)
        p.node("Save this layout", isNotEnabled()).assertExists("nothing to save")
        S.marginLeft.set(40)
        p.idle()
        assertFalse(p.chosen("Large print"))
        p.press("Save this layout")
        p.press("Save")
        assertTrue(p.chosen("Mine"))
        assertEquals(listOf("Mine"), Layouts.mine().map { it.name })
        p.press("Compact")
        assertEquals(14, S.marginLeft())
        p.press("Mine")
        assertEquals(40, S.marginLeft())
        assertEquals(25f, S.fontSize(), 0f)
        assertEquals("Atkinson Hyperlegible", S.fontName())
        p.hold("Mine")
        p.press("Rename")
        p.type("Rename", "Standard")
        p.press("Save")
        assertEquals("A built-in layout already has this name", toast())
        assertTrue(p.shows("Mine"))
        p.hold("Mine")
        p.press("Delete")
        assertFalse(p.shows("Mine"))
        assertTrue(p.shows("Save this layout"))
    }

    /**
     * Somebody who has read here before layouts existed keeps the page and finds it as a layout;
     * whoever is new gets the app's.
     */
    @Test
    fun aPageThatWasSetUpIsKept() {
        S.store.clear()
        S.store.putFloat("fontSize", 16f)
        S.store.putInt("marginLeft", 12)
        S.store.putInt("lineSpace", 0)
        Layouts.welcome("Mine")
        val m = Layouts.mine().single()
        assertEquals("Mine", m.name)
        assertTrue(Layouts.worn(m))
        assertEquals(16f, S.fontSize(), 0f)
        assertEquals(12, S.marginLeft())
        assertEquals("the margin it had", 0, S.marginTop())
        Layouts.apply(Layouts.ours[4])
        Layouts.welcome("Mine")
        assertEquals("only once", 1, Layouts.mine().size)
        Layouts.apply(Layouts.mine()[0])
        assertEquals(16f, S.fontSize(), 0f)
        S.store.clear()
        Layouts.welcome("Mine")
        assertTrue(Layouts.mine().isEmpty())
        assertTrue(Layouts.worn(Layouts.ours[0]))
        assertEquals(12, S.marginTop())
    }

    @Test
    fun colorsAndBackgroundsOfOnesOwn() {
        r.act(Act.THEME)
        p.press("Text")
        a.popAll()
        r.act(Act.THEME)
        screenLine("#CCCCCC")
        p.press("#FFFF00")
        p.press("Cancel")
        assertEquals(0xFFCCCCCC.toInt(), S.fontColor())
        screenLine("#CCCCCC")
        p.press("#FFFF00")
        p.press("Use this color")
        assertEquals(0xFFFFFF00.toInt(), S.fontColor())
        screenLine("#FFFF00")
        p.type("Hex code", "#12345")
        p.type("Hex code", "#123456")
        p.press("Use this color")
        assertEquals(0xFF123456.toInt(), S.fontColor())
        assertFalse(p.shows("Background"))
        p.press("Transparency and blur")
        slide("Transparency", 25f)
        assertEquals(75, S.textureAlpha())
        p.press("Add a picture as background")
        answer("x.png", "no".toByteArray())
        assertEquals("This is not a picture", toast())
        p.press("Add a picture as background")
        answer("y.png", Made.picture(1))
        assertTrue(S.texture().startsWith("file:"))
        assertEquals("Picture 1", S.theme())
        assertTrue(p.chosen("Picture 1"))
        val files = Textures.folder.toFile()
        assertEquals(1, files.list()!!.size)
        p.press("Slate")
        p.hold("Picture 1")
        p.press("Delete")
        assertFalse(p.shows("Picture 1"))
        assertEquals("its file goes with it", 0, files.list()!!.size)
    }

    private fun screenLine(value: String) = p.press(value)

    @Test
    fun theFinerSettings() {
        a.lookPanel()
        for ((n, s) in
            listOf(
                "Indent the first line" to S.indent,
                "Remove blank lines" to S.trimBlank,
                "Show footnotes in the chapter text" to S.footnotes,
                "Centered lines" to S.keepAlign,
                "Fonts" to S.bookFonts,
            )) {
            val was = s()
            p.press(n)
            assertEquals(n, !was, s())
        }
        assertNotNull(page.page)
        a.popAll()
        a.dayNightSettings()
        p.press("On a schedule")
        assertTrue(S.autoTheme())
        p.press("6:00")
        p.press("Save")
        assertEquals("6:00", S.dayTime())
        a.popAll()
        a.pictureSettings()
        p.press("Dim pictures at night")
        slide("Dim amount", 50f)
        assertEquals(50, S.nightImagesDim())
    }

    // ---- Reading aloud

    private fun voice() {
        r.act(Act.SPEAK)
        Robolectric.buildService(SpeechService::class.java, shadowOf(app).nextStartedService)
            .create()
            .startCommand(0, 1)
        val t = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
        if (t.spokenTextList.isEmpty()) t.onInitListener.onInit(0)
        ShadowTextToSpeech.getLastTextToSpeechInstance().setOnUtteranceProgressListener(null)
        p.idle(100)
    }

    @Test
    fun theSmallPanel() {
        voice()
        val v = Speaker.reciter!!
        assertTrue(p.shows("Speed"))
        assertEquals("a normal pace at first", 10, S.speed())
        p.press("Speed: more")
        assertEquals(11, S.speed())
        slide("Speed", 40f)
        assertEquals(40, S.speed())
        p.press("40")
        assertEquals("a tap on the number", 10, S.speed())
        p.press("Pitch: less")
        assertEquals(9, S.pitch())
        p.press("Pause")
        assertEquals(Reciter.State.PAUSED, v.state)
        p.press("Resume")
        assertNotEquals(Reciter.State.PAUSED, v.state)
        val at = v.piece!!.range.first
        p.press("Next sentence")
        assertTrue(v.piece!!.range.first > at)
        p.press("Previous sentence")
        assertEquals(at, v.piece!!.range.first)
        p.press("Next page")
        assertTrue(v.piece!!.range.first > at)
        p.press("Read aloud settings")
        assertFalse(p.shows("Minutes"))
        p.press("Sleep timer")
        assertTrue("its options come with it", p.shows("Minutes"))
        p.press("Pause after")
        p.press("Paragraphs")
        assertEquals(2, S.divide())
        p.press("Undo changes")
        assertFalse(S.stopAfter())
        assertEquals(1, S.divide())
        assertFalse(a.covered)
        // Left alone, it goes away, and the round button brings it back.
        r.special(PageState.Gesture.TAP)
        r.special(PageState.Gesture.TAP)
        p.idle()
        assertFalse(p.shows("Speed"))
        p.press("Show the read-aloud panel")
        assertTrue(p.shows("Speed"))
        p.idle(5000)
        assertFalse(p.shows("Speed"))
        p.press("Show the read-aloud panel")
        p.press("Stop")
        assertFalse(Speaker.on)
        assertEquals(0, panels())
    }

    @Test
    fun touchesCanBeLockedWhileItReads() {
        voice()
        val v = Speaker.reciter!!
        fun tap() {
            on.tap(a.root.width / 2f, a.root.height / 2f)
            p.idle(400)
        }
        assertFalse("the panel is there first", p.shows("Lock touch"))
        p.idle(5000)
        tap()
        assertEquals("a tap pauses", Reciter.State.PAUSED, v.state)
        tap()
        assertNotEquals(Reciter.State.PAUSED, v.state)
        Made.save(on.shot(), "touch-unlocked")
        p.press("Lock touch")
        assertTrue(r.locked)
        assertFalse("nothing else can be touched", p.shows("Show the read-aloud panel"))
        tap()
        assertNotEquals("the page does not notice", Reciter.State.PAUSED, v.state)
        assertTrue(p.shows("Touch is locked"))
        on.pass(2000)
        assertFalse(p.shows("Touch is locked"))
        Made.save(on.shot(), "touch-locked")
        // A swipe sideways would end it.
        on.send(MotionEvent.ACTION_DOWN, a.root.width * .9f, a.root.height / 2f)
        for (i in 8 downTo 1) {
            OpenReader.time += 20
            on.send(MotionEvent.ACTION_MOVE, a.root.width * i / 10f, a.root.height / 2f)
        }
        on.send(MotionEvent.ACTION_UP, a.root.width * .1f, a.root.height / 2f)
        OpenReader.time += 1000
        p.idle(400)
        assertTrue(Speaker.on)
        r.back()
        p.idle()
        assertFalse("Back does not leave the book", a.isFinishing)
        // The one way out, and back to where it was.
        p.press("Unlock touch")
        assertFalse(r.locked)
        assertTrue(p.shows("Show the read-aloud panel"))
        tap()
        assertEquals(Reciter.State.PAUSED, v.state)
        // It ends with the voice, and does not wait for the next time.
        tap()
        p.press("Lock touch")
        Speaker.stop()
        p.idle()
        assertFalse(r.locked)
        assertFalse(p.shows("Unlock touch"))
        voice()
        assertFalse(r.locked)
    }

    @Test
    fun theLockOutlivesATurnOfThePhone() {
        voice()
        p.idle(5000)
        p.press("Lock touch")
        on.c.recreate()
        on.settle()
        assertTrue(Speaker.on)
        assertTrue(r.locked)
        p.press("Unlock touch")
        assertFalse(r.locked)
    }

    @Test
    fun askedBeforeItReads() {
        S.askBeforeSpeak.set(true)
        r.act(Act.SPEAK)
        assertFalse(Speaker.on)
        p.press("Cancel")
        assertFalse(Speaker.on)
        r.act(Act.SPEAK)
        p.press("Read aloud")
        assertTrue(Speaker.on)
    }

    // ---- Words, highlights and notes

    private fun words(): IntRange {
        val t = page.chapter!!.text.toString()
        val i = t.indexOf("Teo", page.first)
        return i until i + 3
    }

    private fun pick(): IntRange =
        words().also {
            page.select(it)
            p.idle()
        }

    private val marks
        get() = Session.open!!.marks.marks

    @Test
    fun wordsAreMarked() {
        pick()
        p.press("Wavy underline")
        assertEquals(3, S.markStyle())
        p.press("Pink")
        marks.single().let {
            assertEquals("Teo", it.text)
            assertEquals(Mark.WAVE, it.style)
            assertEquals(Mark.colors[2], it.color)
        }
        assertNull(page.selection)
        assertEquals(0, panels())
        val m = marks.single()
        fun touch() {
            r.mark(m, page.box(words())!!)
            p.idle()
        }
        touch()
        p.press("Blue")
        assertEquals(Mark.colors[4], m.color)
        touch()
        p.press("Underline")
        assertEquals(Mark.UNDER, m.style)
        p.press("Note")
        p.type("Your note", " Who? ")
        p.press("Save")
        assertEquals("Who?", m.note)
        touch()
        p.press("Delete")
        assertTrue("it asks first", marks.isNotEmpty())
        p.press("Delete")
        assertTrue(marks.isEmpty())
    }

    /** Selects the first place of this word in the chapter. */
    private fun pick(word: String) {
        val at = Regex("\\b$word\\b").find(page.chapter!!.text)!!.range
        screen.runOnUiThread {
            page.goLetter(page.index, at.first)
            page.select(at)
        }
        p.idle()
    }

    /** In a box beside the word, together with the buttons; no window of its own. */
    @Test
    fun theMeaningOfAWord() {
        MadeWords.put()
        pick("stairs")
        assertFalse("only the box", a.covered)
        assertTrue(p.shows("stair"))
        assertTrue(p.has("A single step in a staircase."))
        assertTrue("several of them", p.has("A series of steps; a staircase."))
        assertTrue("with the buttons", p.shows("Highlight"))
        p.press("Wiktionary")
        p.press("WordNet")
        assertTrue(p.has("a flight of steps"))
        assertFalse(p.has("A single step in a staircase."))
        // The dictionary chosen last comes first, for a highlight too.
        p.press("Highlight")
        assertEquals("stairs", marks.single().text)
        r.mark(marks.single(), page.box(words())!!)
        p.idle()
        assertTrue(p.has("a flight of steps"))
        p.press("Underline")
        assertTrue("it stays", p.has("a flight of steps"))
        p.press("Copy")
        assertFalse(p.has("a flight of steps"))
        pick("the stairs")
        assertTrue(p.shows("Highlight"))
        assertFalse("not for several words", p.has("a flight of steps"))
    }

    @Test
    fun lookingAWordUpShowsAllThereIs() {
        MadeWords.put()
        pick("stairs")
        p.press("Look up")
        assertTrue(a.covered)
        assertTrue("with examples", p.shows("They met on the stair."))
        p.press("Search on Google")
        val asked = started()!!.dataString!!
        assertTrue(asked, "google" in asked && "stairs" in asked)
        assertFalse(a.covered)
        S.dictionaryGoogle.set(false)
        pick("stairs")
        p.press("Look up")
        assertFalse(p.shows("Search on Google"))
    }

    @Test
    fun wordsWithoutAMeaning() {
        // Without a dictionary, the list to choose one from.
        pick("stairs")
        assertTrue(p.shows("Copy"))
        p.press("Get a dictionary")
        assertTrue(
            "words" in
                started()!!
                    .extras!!
                    .let { e -> e.keySet().map { "${e.get(it)}" } }
                    .toString()
                    .lowercase()
        )
        assertNull(page.selection)
        pick("the stairs")
        assertFalse(p.shows("Get a dictionary"))
        MadeWords.put()
        for (w in listOf("the stairs", "Teo")) {
            pick(w)
            assertFalse(w, a.covered)
            assertTrue(w, p.shows("Copy"))
            assertFalse(w, p.shows("Get a dictionary"))
        }
        p.press("Look up")
        assertTrue(p.shows("No meaning found"))
        a.popAll()
        S.meaning.set(false)
        pick("stairs")
        assertTrue(p.shows("Copy"))
        assertFalse(p.has("A single step in a staircase."))
        p.press("Look up")
        assertTrue(p.shows("A single step in a staircase."))
    }

    /** What other apps offer for selected text has no place here: a phone fills it with ads. */
    @Test
    fun noOtherAppsForSelectedText() {
        pick()
        p.press("More")
        assertTrue(p.shows("Select paragraph"))
        assertFalse(p.shows("Other apps"))
    }

    @Test
    fun aNoteOnEveryPlace() {
        pick()
        p.press("Note")
        p.press("Cancel")
        assertNull(page.selection)
        assertTrue(marks.isEmpty())
        pick()
        p.press("Note")
        p.type("Your note", "He")
        p.press("Highlight every “Teo” in this chapter")
        p.press("Save")
        assertEquals(Regex("Teo").findAll(page.chapter!!.text).count(), marks.size)
        assertEquals(1, marks.count { it.note == "He" })
    }

    @Test
    fun whatElseWordsCanDo() {
        pick()
        p.press("Copy")
        assertEquals(
            "Teo",
            app.getSystemService(android.content.ClipboardManager::class.java)
                .primaryClip!!
                .getItemAt(0)
                .text,
        )
        assertNull(page.selection)
        pick()
        p.press("More")
        p.press("Replace this word")
        assertTrue(p.shows("Teo"))
        p.type("Replacement, line 1", "Theo")
        p.press("Save")
        assertEquals(listOf(Change("Teo", "Theo")), Rules.list(Rules.Kind.PAGE, Shown.OPEN))
        p.idle()
        assertTrue("Theo" in page.chapter!!.text)
        Rules.save(Rules.Kind.PAGE, Shown.OPEN, emptyList())
        p.idle()
        pick()
        p.press("More")
        p.press("Select paragraph")
        assertTrue(page.selection!!.count() > 10)
        a.back()
        assertNull(page.selection)
        pick()
        p.press("More")
        a.back()
        p.idle()
        assertNotNull("Back takes only the list away", page.selection)
        page.select(null)
        pick()
        p.press("More")
        p.press("Search")
        assertTrue(p.shows("Search in book"))
        assertEquals("Teo", S.lastSearch())
        a.popAll()
        pick()
        p.press("More")
        p.press("Read aloud")
        assertTrue(Speaker.on)
    }

    @Test
    fun theSelectionLetsTouchesThrough() {
        pick()
        val box = page.box(words())!!
        val away = if (box.top > a.root.height / 2) 40f else a.root.height - 300f
        on.tap(20f, away)
        p.idle()
        assertNull("a tap on the page ends it", page.selection)
    }

    @Test
    fun aBookmarkWithAName() {
        r.addBookmark()
        p.type("Bookmark name", "The lamps")
        p.press("Ask for a name each time")
        p.press("Save")
        assertEquals("The lamps", Session.open!!.marks.bookmarks.single().title)
        assertFalse(S.bookmarkAsk())
        r.addBookmark()
        p.idle()
        assertFalse(a.covered)
        assertEquals(2, Session.open!!.marks.bookmarks.size)
    }

    // ---- Search

    private fun tall() = a.root.getChildAt(a.root.childCount - 1).height

    @Test
    fun searchAndBackToTheResults() {
        r.act(Act.SEARCH)
        p.idle()
        val panel = a.root.getChildAt(a.root.childCount - 1)
        assertEquals("at the top", 0, panel.top)
        val low = tall()
        assertTrue("a small panel: $low of ${a.root.height}", low < a.root.height / 4)
        val one = windows()
        p.press("Search options")
        assertEquals("the options drop", one + 1, windows())
        p.press("Whole words")
        p.press("Only from this page on")
        assertTrue(p.chosen("Whole words"))
        assertFalse(p.chosen("Only up to this page"))
        back()
        assertEquals(one, windows())
        assertTrue(a.covered)
        p.type("Search in this book", "Alder")
        p.node("Search in this book").performImeAction()
        p.idle()
        val f = r.results!!
        assertTrue("it has grown: ${tall()}", tall() > a.root.height / 2)
        assertTrue("some of the page stays in view", tall() < a.root.height)
        assertEquals(0, a.root.getChildAt(a.root.childCount - 1).top)
        assertTrue(S.searchWord() && S.searchForward())
        assertTrue(f.hits.isNotEmpty() && f.hits.all { it.chapter >= 4 })
        val h = f.hits.last { it.chapter == 5 }
        f.open(h)
        p.idle(3000)
        assertEquals(5, page.index)
        assertEquals(h.range, page.found)
        assertFalse(a.covered)
        p.press("Back to results")
        assertNull(page.found)
        assertSame(f, r.results)
        assertTrue(p.has("places"))
        a.back()
        p.idle()
        assertFalse(a.covered)
        assertEquals(0, panels())
        r.act(Act.SEARCH)
        p.press("Recent searches")
        assertEquals(one + 1, windows())
        assertTrue(p.shows("Alder"))
        p.press("Remove Alder")
        assertTrue(S.strings(S.searches).isEmpty())
        assertTrue(p.shows("No recent searches"))
        back()
        assertTrue(a.covered)
        a.back()
        p.idle()
        assertFalse(a.covered)
    }

    @Test
    fun theWayToSearchCountsAtOnce() {
        r.search("the")
        p.idle()
        val f = r.results!!
        val all = f.hits.size
        p.press("Search options")
        p.press("Only from this page on")
        p.idle()
        val ahead = f.hits.size
        assertTrue("$ahead of $all", ahead in 1 until all)
        p.press("Only from this page on")
        p.idle()
        assertEquals(all, f.hits.size)
        back()
        p.type("Search in this book", "zeb")
        p.press("Search options")
        p.press("Whole words")
        p.idle()
        assertEquals("words still being typed are not looked for", all, f.hits.size)
        assertEquals(listOf("the"), S.strings(S.searches))
        back()
        S.save(S.searches, listOf("Teo", "Mira"))
        p.press("Recent searches")
        p.press("Mira")
        assertEquals("Mira", f.word)
        assertTrue(f.hits.isNotEmpty())
        assertTrue(f.hits.all { "Mira" in it.text })
        p.press("Recent searches")
        p.press("Clear all")
        assertTrue(S.strings(S.searches).isEmpty())
    }

    // ---- The rest

    @Test
    fun autoscroll() {
        fun fill() {
            p.press("Page by page")
            slide("Speed", 70f)
            p.press("Ask each time")
        }
        r.act(Act.AUTO_SCROLL)
        fill()
        p.press("Cancel")
        assertEquals(Triple(2, 50, true), Triple(S.scrollMode(), S.scrollSpeed(), S.scrollAsk()))
        assertFalse(on.page.autoRunning)
        var begun = false
        Panels.scrollOptions(a, true) { begun = true }
        fill()
        p.press("Start")
        assertTrue(begun)
        assertEquals(Triple(4, 70, false), Triple(S.scrollMode(), S.scrollSpeed(), S.scrollAsk()))
        // It moves for as long as it runs, so the test must not wait for quiet here.
        r.act(Act.AUTO_SCROLL)
        assertTrue(on.page.autoRunning)
        a.back()
        assertFalse(on.page.autoRunning)
    }

    @Test
    fun linksAndFootnotes() {
        r.link("https://example.org/a")
        p.press("Cancel")
        assertNull(started())
        r.link("https://example.org/a")
        p.press("Open")
        assertEquals("https://example.org/a", started()!!.dataString)
        r.link("t/notes.xhtml#n1")
        assertTrue(p.shows("A bell tower in the old quarter."))
        p.press("Close")
        assertEquals(4, page.index)
        r.link("t/notes.xhtml#n1")
        p.press("Go there")
        assertEquals(12, page.index)
        a.back()
        assertTrue("the way back", p.shows("Recent places"))
        a.back()
        p.idle()
        assertFalse(a.isFinishing)
    }

    /** The reader's own words at the time that is set, over whatever is open, and once. */
    @Test
    fun theReminder() {
        val t = now().time
        S.remindAtTime.set("${t.hour}:%02d".format(t.minute))
        S.remindAtText.set("Bed, now.")
        S.remindAt.set(true)
        // The clock is looked at every minute.
        repeat(2) { on.pass(60_000) }
        if (now().time.minute == t.minute) {
            assertTrue(p.shows("Bed, now."))
            p.press("OK")
            assertFalse(a.covered)
        }
    }

    @Test
    fun electronicPaperKeepsStill() {
        S.eink.set(true)
        io.github.wotevu.bookcradle.ui.Skin.wear()
        a.lookPanel()
        val v = a.root.getChildAt(a.root.childCount - 1)
        assertEquals(0f, v.translationY)
        p.idle(0)
        assertEquals(0f, v.translationY)
    }

    /**
     * Read on from the page of the book: that closes this session. The page below has to go on all
     * the same.
     */
    @Test
    fun theBookWasClosedElsewhere() {
        val id =
            Files.book(
                    MadeEpub.write(File(app.filesDir, "own/lamps.epub"), MadeEpub.novel("Lamps"))
                )
                .id
        Session.open = null
        on.start(id)
        r.act(Act.NEXT_CHAPTER)
        val s = page.session
        on.c.pause().stop()
        Session.open = null
        on.c.start().resume()
        p.idle(3000)
        assertNotSame(s, page.session)
        assertSame(Session.open, page.session)
        assertEquals(1, page.index)
        r.act(Act.NEXT_CHAPTER)
        assertEquals(2, page.index)
    }

    /** The Back key and gesture of the system: they close what is on top, and the book last. */
    @Test
    fun backTakesOneThingAtATime() {
        fun press() {
            a.onBackPressedDispatcher.onBackPressed()
            p.idle()
        }
        r.act(Act.VISUAL)
        assertTrue(p.shows("Colors"))
        press()
        assertFalse(a.covered)
        assertFalse(a.isFinishing)
        pick()
        press()
        assertNull(page.selection)
        assertFalse(a.isFinishing)
        press()
        assertTrue(a.isFinishing)
    }

    /** The menu is not a step of its own: Back does the same whether it is open or not. */
    @Test
    fun backDoesNotOnlyCloseTheMenu() {
        menu()
        p.press("Next chapter")
        a.onBackPressedDispatcher.onBackPressed()
        p.idle()
        assertTrue("the earlier places come first", p.shows("Close book"))
        assertFalse(a.isFinishing)
        a.onBackPressedDispatcher.onBackPressed()
        p.idle()
        assertFalse(p.shows("Close book"))
    }

    @Test
    fun backLeavesTheBookFromTheMenu() {
        menu()
        a.onBackPressedDispatcher.onBackPressed()
        p.idle()
        assertTrue(a.isFinishing)
    }

    /** A palm or a gesture of the system ends a touch without a tap. */
    @Test
    fun aTouchTakenAwayDoesNothing() {
        val at = page.first
        val x = a.root.width / 2f
        val y = a.root.height / 2f
        on.send(MotionEvent.ACTION_DOWN, x, y)
        OpenReader.time += 20
        on.send(MotionEvent.ACTION_CANCEL, x, y)
        OpenReader.time += 1000
        p.idle()
        assertNull(r.menu)
        assertEquals(at, page.first)
        on.tap(x, y)
        p.idle()
        assertNotNull("at once", r.menu)
    }

    /** Someone who does not look at the page is not reminded of anything. */
    @Test
    fun remindersAreForTheOneWhoReads() {
        fun later() {
            on.pass(3 * 60_000)
        }
        S.remindLongMinutes.set(0)
        on.c.pause().stop()
        S.remindLong.set(true)
        later()
        assertFalse(a.covered)
        on.c.restart().resume()
        later()
        assertTrue(a.covered)
    }

    /** The voice stopped by itself while the page was not seen. */
    @Test
    fun thePageTurnsAgainAfterReadAloudEndedElsewhere() {
        voice()
        assertTrue(page.autoRunning)
        on.c.pause().stop()
        Speaker.stop()
        on.c.restart().resume()
        p.idle()
        assertFalse(page.autoRunning)
        assertEquals(Reader.VoicePanel.NONE, r.voicePanel)
    }

    @Test
    fun publisherLayoutChangesTheLetters() {
        S.lineSpace.set(3)
        S.italic.set(true)
        p.idle()
        val own = page.style!!.lineExtra
        r.actions.publisher()
        p.idle()
        assertTrue("${page.style!!.lineExtra}", page.style!!.lineExtra < own)
        assertSame(page.style, page.page!!.style)
        r.actions.publisher()
        p.idle()
        assertEquals(own, page.style!!.lineExtra, .01f)
        assertSame(page.style, page.page!!.style)
    }

    /**
     * The tip comes once, after the introduction. The tap that ends it already does what it says.
     */
    @Test
    fun theTipForTheFirstBook() {
        S.welcomed.set(true)
        for (mode in listOf("SCROLL", "LEFT_TO_RIGHT")) {
            S.tipReader.reset()
            S.readingMode.set(mode)
            on.open(Shown.OPEN)
            p.idle()
            assertTrue(a.covered)
            assertEquals(mode == "SCROLL", p.shows("Tap anywhere to open the menu"))
            assertEquals(
                0,
                screen.onAllNodes(hasText("tips", true, true)).fetchSemanticsNodes().size,
            )
            // Anywhere, also at the edge.
            on.tap(40f, a.root.height * .8f)
            p.idle()
            assertNotNull(r.menu)
            assertFalse(a.covered)
            on.open(Shown.OPEN)
            p.idle()
            assertFalse("only once", a.covered)
        }
    }

    /** A new book opens with its chapters, but the very first one with the tip alone. */
    @Test
    fun theFirstBookIsANewOneToo() {
        S.welcomed.set(true)
        S.tipReader.reset()
        S.chaptersAtNew.set(true)
        on.open(105)
        p.idle()
        assertTrue(p.shows("Tap anywhere to open the menu"))
        assertFalse(p.shows("Bookmarks"))
        on.tap(400f, 900f)
        p.idle()
        assertNotNull(r.menu)
        assertFalse("nothing lies over the menu", a.covered)
        on.open(106)
        p.idle()
        assertTrue(p.shows("Bookmarks"))
    }

    @Test
    fun theTipOfReadAloudComesOnce() {
        S.welcomed.set(true)
        S.tipReader.set(false)
        S.askedToRunOn.set(true)
        r.act(Act.SPEAK)
        p.idle()
        assertTrue(p.shows("Read aloud gestures"))
        assertFalse("nothing is said before", Speaker.on)
        p.press("Start reading")
        assertTrue(Speaker.on)
        Speaker.stop()
        p.idle()
        r.act(Act.SPEAK)
        p.idle()
        assertFalse(a.covered)
        assertTrue(Speaker.on)
    }

    /** Asked once, before the voice starts for the first time. */
    @Test
    fun askedToGoOnWithTheScreenOff() {
        S.askedToRunOn.set(false)
        r.act(Act.SPEAK)
        p.idle()
        assertTrue(p.shows("Keep reading with the screen off?"))
        assertFalse(Speaker.on)
        p.press("Not now")
        assertTrue(Speaker.on)
        Speaker.stop()
        p.idle()
        r.act(Act.SPEAK)
        p.idle()
        assertFalse(a.covered)
        assertTrue(Speaker.on)
    }

    /** Only one bar lies at the foot of the page. */
    @Test
    fun theBarsMakeRoomForEachOther() {
        r.search("the")
        p.idle()
        val f = r.results!!
        fun result() {
            on.await { f.hits.isNotEmpty() }
            f.open(f.hits.first())
            p.idle()
        }
        result()
        assertTrue(r.fromResults)
        r.act(Act.FONT_SIZE)
        p.idle()
        assertTrue(r.sizing)
        assertFalse(r.fromResults)
        result()
        assertFalse(r.sizing)
        menu()
        assertFalse(r.fromResults)
    }

    /** Without a page there is nothing to go back to. */
    @Test
    fun aBookThatDoesNotOpenIsLeft() {
        Session.open = null
        on.start(Shown.OPEN, comes = false)
        assertTrue(a.covered)
        assertTrue(p.shows("Try again"))
        a.onBackPressedDispatcher.onBackPressed()
        p.idle()
        assertTrue(a.isFinishing)
    }

    @Test
    fun theFrameOpensAtTheBook() {
        more("Book page")
        val i = started()!!
        on.c.pause().stop()
        val f = Robolectric.buildActivity(ShellActivity::class.java, i).setup().get()
        shadowOf(f).setIsTaskRoot(false)
        p.idle()
        assertTrue(p.shows("Salt and Starlight"))
        assertFalse("no tabs on a page further in", p.shows("Journal"))
        f.onBackPressedDispatcher.onBackPressed()
        p.idle()
        assertTrue("back to the reader", f.isFinishing)
    }
}
