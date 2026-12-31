package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReciterTest {
    private val start = Work.start
    private val screen = Work.toScreen
    private var held = false
    private val waiting = ArrayList<suspend () -> Unit>()

    @Before
    fun direct() {
        S.store.clear()
        Rules.forget()
        Work.start = { if (held) waiting += it else runBlocking { it() } }
        Work.toScreen = { it() }
    }

    @After
    fun restore() {
        Work.start = start
        Work.toScreen = screen
    }

    private class Fake : Voice {
        val said = ArrayList<Pair<String, String>>()

        override fun say(text: String, id: String, first: Boolean) {
            said += id to text
        }

        override fun silence(ms: Int, id: String) {}

        override fun quiet() {}
    }

    private val voice = Fake()

    private fun session(vararg bodies: String): Session {
        val files = bodies.indices.map { "c$it.xhtml" }
        val info =
            JSONObject()
                .put(
                    "manifest",
                    JSONArray(files.map { JSONObject().put("href", it).put("size", 500) }),
                )
                .put("spine", JSONArray(files.map { JSONObject().put("href", it) }))
        return Session(
            Book(JSONObject().put("id", 5)),
            Contents(info),
            object : Source {
                override suspend fun contents(id: Long) = throw UnsupportedOperationException()

                override suspend fun file(id: Long, path: String) =
                    doc(bodies[files.indexOf(path)]).toByteArray()

                override suspend fun savePlace(
                    book: Book,
                    cfi: String,
                    href: String,
                    percent: Float,
                ) {}
            },
        )
    }

    private fun three() = session("<p>One. Two.</p>", "<p>Three. Four.</p>", "<p>Five.</p>")

    private fun now(r: Reciter) = r.piece?.spoken

    @Test
    fun readsToTheEnd() {
        val r = Reciter(three(), voice)
        r.begin(0, 0)
        val heard = ArrayList<String>()
        val done = HashSet<String>()
        // the voice speaks what was queued, in the order it got it
        while (r.state == Reciter.State.SPEAKING && heard.size < 20) {
            val (id, words) = voice.said.firstOrNull { it.first !in done } ?: break
            done += id
            heard += words
            r.started(id)
            r.finished(id)
        }
        assertEquals(listOf("One.", "Two.", "Three.", "Four.", "Five."), heard)
        assertEquals(Reciter.State.STOPPED, r.state)
    }

    @Test
    fun pauseResumeStep() {
        val r = Reciter(three(), voice)
        r.begin(0, 0)
        r.pause()
        assertEquals(Reciter.State.PAUSED, r.state)
        r.resume()
        assertEquals("One.", now(r))
        assertEquals(Reciter.State.SPEAKING, r.state)
        r.step(1)
        assertEquals("Two.", now(r))
        r.step(1)
        assertEquals("Three.", now(r))
        r.step(-1)
        assertEquals("Two.", now(r))
        assertEquals(0, r.chapter!!.index)
        r.step(-1)
        r.step(-1)
        assertEquals("One.", now(r))
        r.pause()
        r.step(1)
        r.step(1)
        assertEquals("Three.", now(r))
        assertEquals(Reciter.State.PAUSED, r.state)
        r.step(-1)
        assertEquals("Two.", now(r))
        assertEquals(Reciter.State.PAUSED, r.state)
    }

    @Test
    fun oldAnswersIgnored() {
        val r = Reciter(three(), voice)
        r.begin(0, 0)
        val old = voice.said.first().first.substringBefore(':')
        r.step(1)
        r.started("$old:0")
        r.finished("$old:1")
        r.failed("$old:1")
        assertEquals("Two.", now(r))
        assertEquals(0, r.chapter!!.index)
        assertEquals(Reciter.State.SPEAKING, r.state)
    }

    @Test
    fun pauseWhileNextChapterLoads() {
        val r = Reciter(three(), voice)
        r.begin(0, 0)
        held = true
        r.goChapter(1)
        r.pause()
        held = false
        waiting.forEach { runBlocking { it() } }
        r.resume()
        assertEquals("Three.", now(r))
    }

    @Test
    fun pauseWhileFirstLoad() {
        val r = Reciter(three(), voice)
        held = true
        r.begin(1, 0)
        r.pause()
        held = false
        waiting.forEach { runBlocking { it() } }
        r.resume()
        assertEquals("Three.", now(r))
    }

    @Test
    fun rebuildKeepsPlace() {
        val s = session("<p>Ann ran. Ann sat.</p><p>Ann hid. Ann won.</p>")
        val r = Reciter(s, voice)
        r.begin(0, 0)
        r.step(1)
        r.step(1)
        assertEquals("Ann hid.", now(r))
        Rules.save(Rules.Kind.PAGE, null, listOf(Rule("Ann", "Annabella Maria")))
        s.forget()
        r.rebuild()
        assertEquals("Annabella Maria hid.", now(r))
        assertEquals(Reciter.State.SPEAKING, r.state)
        r.pause()
        Rules.save(Rules.Kind.PAGE, null, emptyList())
        s.forget()
        r.rebuild()
        assertEquals("Ann hid.", now(r))
        assertEquals(Reciter.State.PAUSED, r.state)
    }

    @Test
    fun speechRulesOnlySpoken() {
        Rules.save(Rules.Kind.SPEECH, 5, listOf(Rule("Two", "Deux")))
        val r = Reciter(three(), voice)
        r.begin(0, 0)
        assertEquals("Deux.", voice.said[1].second)
        assertEquals("One. Two.", r.chapter!!.text.toString())
    }

    /**
     * A page can start in the middle of a sentence: the voice says the rest of it, and what came
     * before stays a piece of its own.
     */
    @Test
    fun fromTheTopOfAPage() {
        val r = Reciter(three(), voice)
        r.begin(0, 0)
        r.speakAt(6)
        assertEquals("wo.", now(r))
        assertEquals(6..8, r.piece!!.range)
        assertEquals("wo.", voice.said.last().second)
        r.step(-1)
        assertEquals("T", now(r))
        r.step(-1)
        assertEquals("One.", now(r))
        // Where a piece starts anyway, nothing is cut.
        r.speakAt(5)
        assertEquals("T", now(r))
        r.step(1)
        r.step(1)
        assertEquals(1, r.chapter!!.index)
        // The same when the voice is started there.
        r.begin(0, 7)
        assertEquals("o.", now(r))
        // A paused voice reads again.
        r.pause()
        r.speakAt(0)
        assertEquals("One.", now(r))
        assertEquals(Reciter.State.SPEAKING, r.state)
        // Nothing with words is left from there on: the next chapter.
        r.speakAt(8)
        assertEquals("Three.", now(r))
        assertEquals(1, r.chapter!!.index)
    }

    @Test
    fun pageArrowsOverTheEndsOfAChapter() {
        val r = Reciter(three(), voice)
        r.begin(1, 0)
        r.pause()
        r.speakBeside(-1) { c -> c.text.indexOf("wo") }
        assertEquals("wo.", now(r))
        assertEquals(0, r.chapter!!.index)
        assertEquals(Reciter.State.SPEAKING, r.state)
        // Before the first chapter there is nothing.
        r.speakBeside(-1)
        assertEquals("wo.", now(r))
        assertEquals(0, r.chapter!!.index)
        r.speakBeside(1)
        assertEquals("Three.", now(r))
        // Where the last page starts is not known: the last piece.
        r.speakBeside(-1) { -1 }
        assertEquals("Two.", now(r))
    }

    @Test
    fun emptyChapterSkippedForward() {
        val r = Reciter(session("<p>One.</p>", "<p>***</p>", "<p>Three.</p>"), voice)
        r.begin(0, 0)
        r.step(1)
        assertEquals("Three.", now(r))
        assertEquals(2, r.chapter!!.index)
    }

    @Test
    fun emptyChapterSkippedBackward() {
        val r = Reciter(session("<p>One.</p>", "<p>***</p>", "<p>Three.</p>"), voice)
        r.begin(2, 0)
        r.step(-1)
        assertEquals("One.", now(r))
    }

    @Test
    fun emptyLastChapterStops() {
        val r = Reciter(session("<p>One.</p>", "<p>***</p>"), voice)
        r.begin(0, 0)
        r.started(voice.said[0].first)
        r.finished(voice.said[0].first)
        assertEquals(Reciter.State.STOPPED, r.state)
    }
}
