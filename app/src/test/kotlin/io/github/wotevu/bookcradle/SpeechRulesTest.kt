package io.github.wotevu.bookcradle

import android.text.InputType
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.reader.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech

/**
 * A rule for the voice, entered the way a person does it on the shared reading screen, up to what
 * the speech engine is given.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class SpeechRulesTest {
    @get:org.junit.Rule val compose = createEmptyComposeRule()
    private val p by lazy { Pressing(compose) }
    private val app
        get() = RuntimeEnvironment.getApplication()

    private val on by lazy { OpenReader(compose) }
    private val a
        get() = on.a

    private val r
        get() = on.r

    private val page
        get() = on.page

    private val later = ArrayDeque<suspend () -> Unit>()

    @Before
    fun before() {
        Keep.plain = true
        Work.start = { runBlocking { it() } }
        Work.toScreen = { it() }
        Stores.library(listOf(Made.book(0)))
        S.lastBook.set(100)
        S.chaptersAtNew.set(false)
        S.askBeforeSpeak.set(false)
        on.open(100)
    }

    @After
    fun after() {
        Speaker.stop()
        Speaker.service = null
        Speaker.listeners.clear()
        on.close()
        Session.open = null
    }

    private fun idle() = on.settle(0)

    private fun all(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(all(v.getChildAt(i)))
    }

    private fun open() {
        Panels.voiceOptions(a)
        p.press("Read aloud replacements")
    }

    /** Fills in a new line, which is the last one. */
    private fun line(from: String, to: String) {
        p.press("Add replacement")
        val n = generateSequence(1) { it + 1 }.first { !p.shows("Original, line ${it + 1}") }
        p.type("Original, line $n", from)
        p.type("Replacement, line $n", to)
    }

    private fun add(from: String, to: String, tab: String = "This book", regex: Boolean = false) {
        open()
        p.press(tab)
        line(from, to)
        if (p.on("Regular expressions") != regex) p.press("Regular expressions")
        p.press("Save")
        a.popAll()
    }

    private val tts
        get() = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())

    private var from = 0

    private fun mark() {
        from = tts.spokenTextList.size
    }

    private fun said() = tts.spokenTextList.drop(from).joinToString(" | ")

    private fun speak() {
        r.act(Act.SPEAK)
        val i = shadowOf(app).nextStartedService
        Robolectric.buildService(SpeechService::class.java, i).create().startCommand(0, 1)
        from = 0
        if (tts.spokenTextList.isEmpty()) tts.onInitListener.onInit(0)
        // No "finished" from the made-up engine: it would read the whole book in one go. The voice
        // stays at its first piece.
        ShadowTextToSpeech.getLastTextToSpeechInstance().setOnUtteranceProgressListener(null)
        idle()
    }

    private fun replaced() {
        val s = said()
        assertTrue(s, "PIER" in s)
        assertFalse(s, "voice" in s)
    }

    private fun settle() = on.settle()

    /**
     * The made-up engine is kept from answering (see [speak]); here it says once that it began the
     * piece it was given.
     */
    private fun heard() {
        val v = Speaker.reciter!!
        v.onPiece(v.chapter!!, v.piece!!)
        settle()
    }

    private fun arrow(n: Int) {
        r.aloud.page(n)
        heard()
    }

    private fun where() =
        "page ${page.index} y=${page.y} of ${page.page?.height} pages=${page.page?.pages?.toList()} voice ${Speaker.reciter?.chapter?.index} ${Speaker.reciter?.piece?.range} ${Speaker.reciter?.state}"

    /**
     * The outer arrows of the read-aloud bar go a page, not a chapter: the voice goes on from the
     * very top of that page.
     */
    @Test
    fun pageArrows() {
        page.goLetter(0, 0)
        settle()
        speak()
        settle()
        val v = Speaker.reciter!!
        val below = page.pageStart(1)
        assertNotNull(where(), below)
        arrow(1)
        assertEquals(0, v.chapter!!.index)
        assertEquals(where(), below, v.piece!!.range.first)
        assertEquals(where(), below, page.first)
        assertEquals(where(), page.page!!.pages[1], page.y)
        // Twice in a row, quicker than the page glides: two pages.
        val second = page.pageStart(1)!!
        arrow(-1)
        assertEquals(where(), 0, page.y)
        r.aloud.page(1)
        v.onPiece(v.chapter!!, v.piece!!)
        arrow(1)
        assertEquals(where(), second, page.first)
        assertEquals(second, v.piece!!.range.first)
        // Back, and a paused voice reads again.
        v.pause()
        arrow(-1)
        assertEquals(where(), below, page.first)
        assertEquals(below, v.piece!!.range.first)
        assertEquals(Reciter.State.SPEAKING, v.state)
    }

    @Test
    fun pageArrowsAtTheEndsOfAChapter() {
        page.goLetter(1, 0)
        settle()
        speak()
        settle()
        val v = Speaker.reciter!!
        assertEquals(1, v.chapter!!.index)
        assertNull(where(), page.pageStart(-1))
        // Before the first page: the last page of the chapter before, from its top.
        arrow(-1)
        assertEquals(where(), 0, v.chapter!!.index)
        assertEquals(where(), 0, page.index)
        assertEquals(where(), page.page!!.pages.last(), page.y)
        assertEquals(where(), page.first, v.piece!!.range.first)
        assertNull(where(), page.pageStart(1))
        // Past the last page: the start of the next chapter.
        arrow(1)
        assertEquals(where(), 1, v.chapter!!.index)
        assertEquals(0, v.piece!!.range.first)
        assertEquals(where(), 1, page.index)
        assertEquals(where(), 0, page.y)
    }

    @Test
    fun thisBook() {
        add("voice", "PIER")
        speak()
        replaced()
    }

    @Test
    fun allBooks() {
        add("voice", "PIER", tab = "All books")
        speak()
        replaced()
    }

    @Test
    fun regularExpression() {
        add("vo(i)ce", "PIER", regex = true)
        speak()
        replaced()
    }

    @Test
    fun everyDivision() {
        add("voice", "PIER")
        for (m in 0..3) {
            S.divide.set(m)
            speak()
            replaced()
            Speaker.stop()
        }
    }

    @Test
    fun whileSpeaking() {
        speak()
        assertTrue(said(), "voice" in said())
        mark()
        add("voice", "PIER")
        idle()
        replaced()
    }

    /** What replaces a word on the page is also what is read. */
    @Test
    fun aRuleForThePageWhileSpeaking() {
        speak()
        mark()
        Rules.save(Rules.Kind.PAGE, 100, listOf(Rule("voice", "PIER")))
        idle()
        assertTrue("PIER" in page.chapter!!.text)
        replaced()
    }

    @Test
    fun whilePaused() {
        speak()
        Speaker.reciter!!.pause()
        mark()
        add("voice", "PIER")
        assertEquals("", said())
        Speaker.reciter!!.resume()
        idle()
        replaced()
    }

    /**
     * On the phone chapters are cut away from the screen, so a second change arrives while the
     * first is still under way.
     */
    @Test
    fun pausedStaysPaused() {
        speak()
        Speaker.reciter!!.pause()
        mark()
        Work.start = { later += it }
        add("voice", "PIER")
        while (later.isNotEmpty()) runBlocking { later.removeFirst()() }
        idle()
        assertEquals(Reciter.State.PAUSED, Speaker.state)
        assertEquals("", said())
    }

    /**
     * A cut that starts after the first list is written and before the second would keep old rules.
     */
    @Test
    fun listsAreWrittenBeforeAnyoneIsTold() {
        val was = Rules.changed
        val seen = ArrayList<Int>()
        Rules.changed = { k ->
            seen += Rules.list(k, null).size
            was(k)
        }
        add("voice", "PIER", tab = "All books")
        assertEquals(listOf(1), seen)
    }

    @Test
    fun afterRestart() {
        add("voice", "PIER")
        runBlocking { Rules.open() }
        S.open(app.kept("settings"))
        speak()
        replaced()
    }

    /** Back in the frame the voice reads on, and a rule can still be added there. */
    @Test
    fun pageScreenGone() {
        speak()
        val other =
            Robolectric.buildActivity(io.github.wotevu.bookcradle.shell.ShellActivity::class.java)
                .setup()
                .get()
        on.c.pause().stop().destroy()
        mark()
        Panels.names(other, kind = Rules.Kind.SPEECH)
        p.press("All books")
        line("voice", "PIER")
        p.press("Save")
        replaced()
    }

    /**
     * The view all of a panel is drawn in; the keyboard asks it what kind of field has the cursor.
     */
    private fun drawn() = all(a.root).last { it.javaClass.simpleName == "AndroidComposeView" }

    @Test
    fun fieldsKeepWhatIsTyped() {
        open()
        p.press("Add replacement")
        for (n in listOf("Original, line 1", "Replacement, line 1")) {
            p.node(n).performClick()
            p.idle()
            val i = android.view.inputmethod.EditorInfo()
            assertNotNull(n, drawn().onCreateInputConnection(i))
            assertTrue(
                "$n ${i.inputType}",
                i.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0,
            )
            assertEquals(0, i.inputType and InputType.TYPE_TEXT_FLAG_AUTO_CORRECT)
        }
    }

    /**
     * The lists fill the screen: there is no beside, and a touch on an empty place of theirs
     * changes nothing.
     */
    @Test
    fun aTapBesideKeepsTheWindow() {
        open()
        line("voice", "PIER")
        val w = a.root
        for ((x, y) in
            listOf(2f to 2f, w.width - 2f to w.height / 2f, 2f to w.height - 2f)) for (act in
            listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
            val e = android.view.MotionEvent.obtain(0, 0, act, x, y, 0)
            w.dispatchTouchEvent(e)
            e.recycle()
        }
        assertTrue(p.shows("PIER"))
        p.press("Save")
        assertEquals(listOf(Rule("voice", "PIER")), Rules.list(Rules.Kind.SPEECH, 100))
    }
}
