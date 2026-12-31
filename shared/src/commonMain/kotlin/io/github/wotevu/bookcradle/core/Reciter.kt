package io.github.wotevu.bookcradle.core

/**
 * What [Reciter] needs from a speech engine. Results arrive through [Reciter.started],
 * [Reciter.finished] and [Reciter.failed].
 */
interface Voice {
    fun say(text: String, id: String, first: Boolean)

    fun silence(ms: Int, id: String)

    fun quiet()
}

/**
 * Reads a book aloud piece by piece and continues into the next chapter. Independent of Android
 * speech APIs.
 */
class Reciter(
    val session: Session,
    private val voice: Voice,
    private val pages: (Int) -> IntArray? = { null },
) {
    enum class State {
        STOPPED,
        LOADING,
        SPEAKING,
        PAUSED,
    }

    class Piece(val range: IntRange, val spoken: String)

    var state = State.STOPPED
        private set

    var chapter: Chapter? = null
        private set

    private var pieces: List<Piece> = emptyList()
    var at = 0
        private set

    private var next = 0
    private var run = 0

    var onPiece: (Chapter, Piece) -> Unit = { _, _ -> }
    var onState: () -> Unit = {}
    var onProblem: (String) -> Unit = {}
    val piece
        get() = pieces.getOrNull(at)

    private fun to(s: State) {
        if (s != state) {
            state = s
            onState()
        }
    }

    /**
     * The chapter being loaded, or that failed to load, and the position in it. [exact]: start at
     * that exact letter.
     */
    private class Ask(val index: Int, val exact: Boolean, val place: (Chapter) -> Int)

    private var asked: Ask? = null
    private var loading = false
    private var quietly = false

    /**
     * Starts at [letter]. If a page starts mid-sentence, speech starts there with only the rest of
     * it. A negative letter means the last piece of the chapter.
     */
    fun begin(index: Int, letter: Int, paused: Boolean = false) =
        begin(index, paused, true) { letter }

    /**
     * If not [exact]: starts at the first piece not entirely before the letter given by [place].
     */
    private fun begin(
        index: Int,
        paused: Boolean,
        exact: Boolean = false,
        place: (Chapter) -> Int,
    ) {
        val mine = ++run
        voice.quiet()
        asked = Ask(index, exact, place)
        loading = true
        quietly = paused
        to(State.LOADING)
        val mode = S.divide()
        val cuts = pages(index)
        Work.run(
            {
                val c = session.load(index)
                c to cut(c, mode, cuts)
            },
            {
                if (mine == run) {
                    loading = false
                    to(State.PAUSED)
                    onProblem(it.message ?: "The chapter could not be loaded")
                }
            },
        ) { (c, list) ->
            if (mine != run) return@run
            loading = false
            asked = null
            chapter = c
            pieces = list
            val letter = place(c)
            at =
                if (letter < 0) list.size - 1
                else if (exact) cutAt(letter)
                else
                    list
                        .indexOfFirst { it.range.last >= letter }
                        .let { if (it < 0) list.size else it }
            session.ahead(index)
            if (pieces.isEmpty() || at >= pieces.size) {
                if (letter < 0 && index > 0) begin(index - 1, -1, quietly)
                else if (index + 1 < session.count) begin(index + 1, 0, quietly)
                else to(State.STOPPED)
                return@run
            }
            if (quietly) {
                to(State.PAUSED)
                onPiece(c, pieces[at])
            } else speak()
        }
    }

    private fun cut(c: Chapter, mode: Int, cuts: IntArray?): List<Piece> {
        val text = c.text.toString()
        val rules = Rules.active(Rules.Kind.SPEECH, session.book.id)
        return Sentences.split(text, if (mode == 3 && cuts == null) 2 else mode, cuts)
            .map { make(text, rules, it) }
            .filter { Sentences.speakable(it.spoken) }
    }

    private fun make(
        text: String,
        rules: List<Swap>,
        r: IntRange,
    ) =
        Piece(
            r,
            Rules.apply(rules, text.substring(r.first, r.last + 1))
                .replace('\n', ' ')
                .replace("\uFFFC", ""),
        )

    /**
     * Splits the piece containing [letter] so speech can start at the top of a page mid-sentence.
     * Returns the index of the piece starting there, or the next one with words.
     */
    private fun cutAt(letter: Int): Int {
        val c = chapter
        val k = pieces.indexOfFirst { it.range.last >= letter }
        if (c == null || k < 0) return pieces.size
        val r = pieces[k].range
        if (letter <= r.first) return k
        val text = c.text.toString()
        val rules = Rules.active(Rules.Kind.SPEECH, session.book.id)
        var end = letter
        while (end > r.first && text[end - 1].isWhitespace()) end--
        val rest = make(text, rules, letter..r.last)
        if (!Sentences.speakable(rest.spoken)) return k + 1
        val start = make(text, rules, r.first until end)
        pieces =
            pieces.subList(0, k) +
                listOfNotNull(start.takeIf { Sentences.speakable(it.spoken) }, rest) +
                pieces.subList(k + 1, pieces.size)
        return pieces.indexOf(rest)
    }

    private fun speak() {
        run++
        voice.quiet()
        next = at
        to(State.SPEAKING)
        queue(true)
    }

    /** Keeps one piece queued beyond the current one, so there is no gap between sentences. */
    private fun queue(first: Boolean) {
        var f = first
        while (next < pieces.size && next <= at + 1) {
            if (!f && S.intervalMs() > 0) voice.silence(S.intervalMs(), "$run:-1")
            voice.say(pieces[next].spoken, "$run:$next", f)
            f = false
            next++
        }
    }

    private fun mine(id: String): Int? =
        id.split(':').let { if (it[0].toInt() == run) it[1].toInt() else null }?.takeIf { it >= 0 }

    fun started(id: String) {
        val k = mine(id) ?: return
        if (state != State.SPEAKING) return
        at = k
        chapter?.let { onPiece(it, pieces[k]) }
        queue(false)
    }

    fun finished(id: String) {
        val k = mine(id) ?: return
        if (state == State.SPEAKING && k == pieces.size - 1) goChapter(1, fromEnd = true)
    }

    fun failed(id: String) {
        val k = mine(id) ?: return
        if (state != State.SPEAKING) return
        run++
        to(State.PAUSED)
        onProblem("The voice stopped at piece ${k + 1}. Tap play to go on.")
    }

    /** A chapter still loading arrives but waits for [resume]. */
    fun pause() {
        if (loading) {
            quietly = true
            to(State.PAUSED)
        } else if (state == State.SPEAKING) {
            run++
            voice.quiet()
            to(State.PAUSED)
        }
    }

    fun resume() {
        if (state != State.PAUSED) return
        val c = chapter
        val a = asked
        when {
            loading -> {
                quietly = false
                to(State.LOADING)
            }
            a != null -> begin(a.index, false, a.exact, a.place)
            c == null || pieces.isEmpty() ->
                begin(session.place?.spine ?: 0, session.place?.letter ?: 0)
            else -> speak()
        }
    }

    fun toggle() = if (state == State.PAUSED) resume() else pause()

    fun stop() {
        run++
        loading = false
        asked = null
        voice.quiet()
        to(State.STOPPED)
    }

    /** Speed, pitch or voice changed: repeat the current piece. */
    fun again() {
        if (state == State.SPEAKING) speak()
    }

    /** The page text or speech rules changed. */
    fun rebuild() {
        // Still loading: request it again; a paused voice stays paused.
        if (loading) {
            asked?.let { begin(it.index, quietly, it.exact, it.place) }
            return
        }
        val c = chapter ?: return
        val (p, l) = c.toBook(piece?.range?.first ?: 0)
        begin(c.index, state == State.PAUSED) { it.toPage(p, l) }
    }

    /** The range of the piece at this letter of the current chapter, or the next one. */
    fun pieceAt(letter: Int): IntRange? = pieces.firstOrNull { it.range.last >= letter }?.range

    /** Continues from the piece at this letter. */
    fun speakFrom(letter: Int) {
        val c = chapter ?: return
        val k = pieces.indexOfFirst { it.range.last >= letter }
        if (loading || k < 0) return
        at = k
        if (state == State.PAUSED) onPiece(c, pieces[at]) else speak()
    }

    /**
     * Page arrows: continue from this exact letter (top of a page), even mid-sentence. A paused
     * voice resumes.
     */
    fun speakAt(letter: Int) {
        if (loading || chapter == null) return
        val k = cutAt(letter)
        if (k >= pieces.size) {
            speakBeside(1)
            return
        }
        at = k
        speak()
    }

    /**
     * Page arrows at chapter ends: continue in the adjacent chapter, from the letter given by
     * [place].
     */
    fun speakBeside(n: Int, place: (Chapter) -> Int = { 0 }) {
        val i = (asked?.index ?: chapter?.index ?: return) + n
        if (i in session.contents.spine.indices) begin(i, false, true, place)
    }

    fun step(n: Int) {
        val c = chapter ?: return
        if (loading) return
        val to = at + n
        when {
            to < 0 -> if (c.index > 0) begin(c.index - 1, -1, state == State.PAUSED)
            to >= pieces.size -> goChapter(1)
            else -> {
                at = to
                if (state == State.PAUSED) onPiece(c, pieces[at]) else speak()
            }
        }
    }

    fun goChapter(n: Int, fromEnd: Boolean = false) {
        val i = (asked?.index ?: chapter?.index ?: return) + n
        if (i in session.contents.spine.indices) begin(i, 0, state == State.PAUSED)
        else if (fromEnd) stop()
    }
}
