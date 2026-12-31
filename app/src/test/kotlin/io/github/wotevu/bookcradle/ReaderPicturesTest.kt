package io.github.wotevu.bookcradle

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.core.Rule as Change
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.look.DayNight
import io.github.wotevu.bookcradle.reader.Panels
import io.github.wotevu.bookcradle.reader.Speaker
import io.github.wotevu.bookcradle.reader.menu.*
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Draws everything that comes up over the page of the shared reading screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class ReaderPicturesTest {
    @get:Rule val screen = createEmptyComposeRule()
    private val p by lazy { Pressing(screen) }
    private val on by lazy { OpenReader(screen) }
    private val a
        get() = on.a

    private val r
        get() = on.r

    private val page
        get() = on.page

    @Before
    fun before() {
        Shown.library()
        S.chaptersAtNew.set(false)
        S.askBeforeSpeak.set(false)
        S.remindAt.set(false)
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

    private fun reader() {
        on.open(Shown.OPEN)
        on.goTo(4)
        r.act(Act.PAGE_DOWN)
        on.settle()
    }

    private fun shot(name: String) {
        on.settle(400)
        repeat(2) { p.idle(400) }
        val v = a.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        v.draw(c)
        // What drops from a button lies in a window of its own, at the place it asked for.
        for (w in android.view.inspector.WindowInspector.getGlobalWindowViews()) (w.layoutParams
                as? android.view.WindowManager.LayoutParams)
            ?.takeIf {
                it.type in
                    android.view.WindowManager.LayoutParams.FIRST_SUB_WINDOW..android.view
                            .WindowManager
                            .LayoutParams
                            .LAST_SUB_WINDOW
            }
            ?.let {
                c.save()
                c.translate(it.x.toFloat(), it.y.toFloat())
                w.draw(c)
                c.restore()
            }
        Made.save(b, "shared-reader-$name")
    }

    /** Night with a dark page, then Paper with a light one. */
    private fun both(draw: (String) -> Unit) {
        reader()
        draw("")
        DayNight.choose(AppThemes.paper)
        Themes.apply(Themes.DAY)
        reader()
        draw("-paper")
    }

    @Test
    fun tips() {
        both { t ->
            S.readingMode.set("SCROLL")
            a.readerTip {}
            shot("tip$t")
            a.popAll()
            S.readingMode.set("LEFT_TO_RIGHT")
            a.readerTip {}
            shot("tip-zones$t")
            a.popAll()
            a.aloudTip {}
            shot("tip-aloud$t")
            a.popAll()
            a.askToRunOn {}
            shot("run-on$t")
            a.popAll()
            a.aloudOptions()
            shot("aloud-plain$t")
            p.press("Sleep timer")
            shot("aloud-timer$t")
            S.stopAfter.reset()
            a.popAll()
            S.readingMode.set("SCROLL")
            a.readingModeSettings()
            shot("reading-mode-scroll$t")
            a.popAll()
        }
    }

    @Test
    fun menu() {
        both { t ->
            r.act(Act.MENU)
            shot("menu$t")
            p.press("More")
            shot("menu-dots$t")
            p.press("More…")
            shot("menu-dots-more$t")
            if (t.isEmpty()) {
                p.press("Rotation")
                shot("menu-dots-rotation")
            }
            r.act(Act.MENU)
            p.idle()
            r.act(Act.MENU)
            p.node("Position in the book").performTouchInput {
                down(center)
                moveBy(androidx.compose.ui.geometry.Offset(width * .2f, 0f))
            }
            shot("menu-slider$t")
            r.act(Act.MENU)
        }
        S.eink.set(true)
        reader()
        r.act(Act.MENU)
        shot("menu-eink")
    }

    @Test
    fun menuFull() {
        both { t ->
            S.showRecent.set(true)
            S.barButtons.set("SPEAK,AUTO_SCROLL,CHAPTERS,SEARCH,BRIGHTNESS,ORIENTATION,TILT,VISUAL")
            r.goHref("t/c2.xhtml")
            on.settle()
            r.act(Act.MENU)
            shot("menu-full$t")
            p.press("Brightness")
            shot("menu-full-brightness$t")
            r.act(Act.MENU)
            p.idle()
        }
    }

    @Test
    fun places() {
        reader()
        r.goHref("t/c2.xhtml")
        on.settle()
        r.goHref("t/c7.xhtml")
        on.settle()
        a.back()
        shot("places")
    }

    @Test
    fun look() = both { t ->
        for (part in LookPart.entries) {
            a.lookPanel(part)
            shot("look-${part.name.lowercase()}$t")
            a.popAll()
        }
        if (t.isEmpty()) {
            a.lookPanel(LookPart.TEXT)
            p.node("Reset text")
            screenTo("Reset text")
            shot("look-text-lower")
            a.popAll()
            a.lookPanel(LookPart.PAGE)
            screenTo("Status bar")
            shot("look-page-middle")
            screenTo("Screen off after")
            shot("look-page-lower")
            a.popAll()
            a.lookPanel(LookPart.THEMES)
            p.press("Transparency and blur")
            screenTo("Save these colors")
            shot("look-themes-open")
            screenTo("Pictures")
            shot("look-themes-lower")
            a.popAll()
            a.fontList()
            shot("look-fonts")
            a.popAll()
            for (m in ReadingMode.entries) {
                ReadingMode.now = m
                a.readingModeSettings()
                shot("mode-${m.name.lowercase()}")
                a.popAll()
            }
            ReadingMode.now = ReadingMode.LEFT_TO_RIGHT
            S.turnSound.set(true)
            a.readingModeSettings()
            screenTo("Repeat the last line")
            shot("look-turning-lower")
            a.popAll()
            S.turnSound.set(false)
            ReadingMode.now = ReadingMode.SCROLL
            a.lookPanel()
            screenTo("Paragraph spacing")
            shot("look-spacing")
            screenTo("Indents")
            shot("look-keep")
            a.popAll()
            a.bottomLineSettings()
            shot("look-bottom-line")
            a.popAll()
            S.autoTheme.set(true)
            a.dayNightSettings()
            shot("look-day-night")
            a.popAll()
            S.autoTheme.set(false)
            a.askColor("Text", S.fontColor()) {}
            shot("look-colour")
            a.popAll()
            a.askTime("Starts at", S.dayTime)
            shot("look-time")
            a.popAll()
            a.brightnessPanel()
            shot("look-brightness")
            a.popAll()
            a.pictureSettings()
            shot("look-pictures")
            a.popAll()
            a.rulerSettings()
            shot("look-ruler")
            a.popAll()
            r.act(Act.FONT_SIZE)
            shot("size")
        }
    }

    private fun screenTo(s: String) {
        p.node(s).performScrollTo()
        p.idle()
    }

    @Test
    fun aloud() {
        both { t ->
            r.act(Act.SPEAK)
            p.idle(200)
            val c = page.chapter!!
            for (l in Speaker.listeners) l.piece(c, page.first + 104..page.first + 160)
            p.idle(200)
            shotNow("aloud$t")
            // Its first row begins 9 dp below its edge.
            val top = p.node("Volume: less").fetchSemanticsNode().boundsInRoot.top - 27
            val panel = a.root.height - top
            assertTrue(
                "The panel takes $panel of ${a.root.height}",
                panel <= a.root.height / 4,
            )
            Panels.voiceOptions(a)
            S.stopAfter.set(true)
            shot("aloud-options$t")
            a.popAll()
            Speaker.stop()
        }
    }

    private fun shotNow(name: String) = Made.save(on.shot(), "shared-reader-$name")

    @Test
    fun selection() = both { t ->
        val f = page.first + 330
        page.select(f..f + 60)
        shot("selection$t")
        if (t.isEmpty()) {
            p.press("More")
            shot("selection-more")
            a.popAll()
            p.press("Note")
            p.type("Your note", "Who has the key?")
            shot("selection-note")
            a.popAll()
            page.select(null)
        }
        page.select(f..f + 60)
        p.press("Note")
        p.type("Your note", "Who has the key?")
        p.press("Save")
        p.idle()
        val m = Session.open!!.marks.marks.last()
        r.mark(m, page.box(f..f + 60)!!)
        shot("selection-mark$t")
        a.back()
    }

    @Test
    fun meaning() = both { t ->
        val text = page.chapter!!.text.toString()
        fun of(word: String) {
            val i = text.indexOf(word, page.first)
            page.select(i..<i + word.length)
            p.idle()
        }
        of("lantern")
        shot("meaning-no-dictionary$t")
        MadeWords.put()
        for (w in listOf("lantern", "climbed", "stairs", "lamps")) {
            of(w)
            shot("meaning-$w$t")
        }
        of("lantern")
        p.press("Look up")
        shot("meaning-all$t")
        a.popAll()
        of("Teo")
        p.press("Look up")
        shot("meaning-none$t")
        a.popAll()
        for (d in listOf("wiktionary", "wordnet")) io.github.wotevu.bookcradle.core.Dictionaries
            .remove(d)
    }

    /**
     * Electronic paper has no colour: what is chosen must show by a thicker line or a bold word.
     */
    @Test
    fun eink() {
        S.eink.set(true)
        Themes.apply(Themes.DAY)
        reader()
        for (part in LookPart.entries) {
            a.lookPanel(part)
            shot("look-${part.name.lowercase()}-eink")
            a.popAll()
        }
        S.turnSound.set(true)
        a.readingModeSettings()
        shot("look-turning-eink")
        a.popAll()
        val f = page.first + 330
        page.select(f..f + 60)
        shot("selection-eink")
        a.back()
        r.search("lantern")
        shot("search-eink")
        a.popAll()
        r.act(Act.SPEAK)
        p.idle(200)
        shotNow("aloud-eink")
        Speaker.stop()
    }

    /** The small things that lie on the page itself. */
    @Test
    fun onThePage() = both { t ->
        r.search("lantern")
        p.idle()
        val f = r.results!!
        f.open(f.hits.first())
        shot("back-to-results$t")
        p.press("Close")
        r.act(Act.SPEAK)
        p.idle(5200)
        shot("voice-button$t")
        Speaker.stop()
    }

    @Test
    fun replace() {
        Rules.save(
            Rules.Kind.PAGE,
            Shown.OPEN,
            listOf(
                Change("Teo", "Theodore"),
                Change("Mr. Alder", "Master Alder"),
                Change("Yu (Sowol|Seowol)", "Sable"),
            ),
        )
        Rules.save(Rules.Kind.PAGE, null, listOf(Change("\\[TN\\]", "")))
        both { t ->
            Panels.names(a)
            shot("replace$t")
            if (t.isEmpty()) {
                p.press("Preview")
                shot("replace-try")
            }
        }
    }

    @Test
    fun search() = both { t ->
        S.lastSearch.set("")
        r.act(Act.SEARCH)
        shot("search-empty$t")
        a.popAll()
        r.search("lantern")
        shot("search$t")
        p.press("Search options")
        p.press("Whole words")
        shot("search-options$t")
        p.press("Whole words")
        a.popAll()
        S.save(S.searches, listOf("lantern", "Mr. Alder", "brass wheel"))
        r.search("lantern")
        p.press("Recent searches")
        shot("search-earlier$t")
        a.popAll()
        r.search("zebra")
        shot("search-none$t")
        a.popAll()
    }

    @Test
    fun small() {
        reader()
        Panels.scrollOptions(a, true) {}
        shot("autoscroll")
        a.popAll()
        r.addBookmark()
        shot("bookmark")
        a.popAll()
        r.link("https://example.org/a")
        shot("link")
        a.popAll()
        a.askRotation()
        shot("rotation")
        a.popAll()
        Panels.voices(a)
        org.robolectric.Shadows.shadowOf(
                org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance()
            )
            .onInitListener
            .onInit(0)
        shot("aloud-voices")
    }
}
