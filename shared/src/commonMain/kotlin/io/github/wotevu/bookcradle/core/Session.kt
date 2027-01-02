package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.time.millis
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/** A chapter as displayed: replacement rules are already applied. */
class Chapter(
    val index: Int,
    val paragraphs: List<Paragraph>,
    val text: Styled,
    val starts: IntArray,
    val shownIds: Map<String, Int>,
) {
    fun paragraphAt(letter: Int): Int {
        var low = 0
        var high = starts.size
        while (low < high) {
            val k = (low + high) / 2
            if (starts[k] <= letter) low = k + 1 else high = k
        }
        return maxOf(0, low - 1)
    }

    private fun length(p: Int) =
        (if (p + 1 < starts.size) starts[p + 1] - 1 else text.length) - starts[p]

    /**
     * Maps a displayed offset to paragraph and offset in the original text. Exact unless a rule
     * changed the paragraph.
     */
    fun toBook(letter: Int): Pair<Int, Int> {
        if (starts.isEmpty()) return 0 to 0
        val p = paragraphAt(letter)
        val shown = length(p)
        val own = paragraphs[p].text.length
        val at = (letter - starts[p]).coerceIn(0, shown)
        return p to if (shown == own || shown == 0) at else (at.toLong() * own / shown).toInt()
    }

    fun toPage(p: Int, at: Int): Int {
        if (p !in starts.indices) return if (p <= 0) 0 else text.length
        val shown = length(p)
        val own = paragraphs[p].text.length
        return starts[p] +
            if (shown == own || own == 0) minOf(at, shown)
            else (at.toLong() * shown / own).toInt().coerceIn(0, shown)
    }

    companion object {
        fun build(
            index: Int,
            all: List<Paragraph>,
            rules: List<Swap>,
            trimBlank: Boolean,
        ): Chapter {
            val paragraphs = if (trimBlank) all.filter { !it.blank } else all
            val text = Styling()
            val starts = IntArray(paragraphs.size)
            val ids = HashMap<String, Int>()
            for ((i, p) in paragraphs.withIndex()) {
                if (i > 0) text.add('\n')
                starts[i] = text.length
                val shown = if (rules.isEmpty() || p.blank) p.text else p.text.swap(rules)
                text.add(shown)
                for ((id, at) in p.ids) ids.getOrPut(id) {
                    starts[i] + if (shown.length == p.text.length) at else 0
                }
            }
            return Chapter(index, paragraphs, text.done(), starts, ids)
        }
    }
}

/**
 * An open book. Chapters are loaded on demand from the server or a local file (see [Opening]) and
 * only cached in memory: only [Copies] writes books to storage. Shared by the reader screen and
 * read aloud, so speech continues after the screen is gone.
 */
class Session(
    val book: Book,
    val contents: Contents,
    private val source: Source,
    val marks: Marks = Marks(book.id, null),
    private val trial: Boolean = false,
) {
    private val lock = SynchronizedObject()
    private val raw = Lru<Int, String>(6_000_000) { it.length }
    private val built = Lru<Int, Chapter>(8)
    private val pictures = Lru<String, ByteArray>(24_000_000) { it.size }
    /**
     * Only the stylesheets a chapter links apply to it; many books use a different one for the
     * title page.
     */
    private val sheets = HashMap<List<String>, Css>()
    @Volatile private var version = 0
    private val total = contents.spine.sumOf { it.size }.toDouble()
    private val before =
        LongArray(contents.spine.size + 1).also { a ->
            contents.spine.forEachIndexed { i, s -> a[i + 1] = a[i] + s.size }
        }
    /** Characters per byte of the book files, estimated from the chapters loaded so far. */
    private var density = 0.8
    private val letters = HashMap<Int, Int>()

    var place: Place? = null
        private set

    val count
        get() = contents.spine.size

    /** Asks the server; call it from [Work]. Several callers may request the same chapter. */
    suspend fun load(index: Int): Chapter {
        built.get(index)?.let {
            return it
        }
        val v = version
        val c = read(index)
        // Two callers at once get the same chapter, or what one of them made of it is lost.
        return synchronized(lock) {
            if (v != version) c else built.get(index) ?: c.also { built.put(index, it) }
        }
    }

    /**
     * [load] without evicting nearby chapters from the cache; used for searching the whole book.
     */
    suspend fun read(index: Int): Chapter {
        val item = contents.spine[index]
        val html =
            raw.get(index) ?: readText(source.file(book.id, item.href)).also { raw.put(index, it) }
        val paragraphs =
            Markup(
                    html,
                    item.href,
                    styles(Markup.styles(html, item.href)),
                    Follow.now(),
                    S.footnotes(),
                )
                .read()
        if (poorNames)
            paragraphs
                .firstOrNull { it.text.any { x -> x.isLetterOrDigit() } }
                ?.text
                ?.toString()
                ?.trim()
                ?.let {
                    val name =
                        if (it.length <= 90) it else it.take(80).substringBeforeLast(' ') + "…"
                    synchronized(lock) { names[index] = name }
                }
        val c =
            Chapter.build(index, paragraphs, Rules.active(Rules.Kind.PAGE, book.id), S.trimBlank())
        synchronized(lock) {
            letters[index] = c.text.length
            if (c.text.length > 2000) density = c.text.length / item.size.toDouble()
        }
        return c
    }

    /** The cached chapter, if any; never blocks. */
    fun ready(index: Int): Chapter? = built.get(index)

    /** Preloads the adjacent chapters so page turns do not wait. */
    fun ahead(index: Int) {
        for (i in listOf(index + 1, index - 1, index + 2)) if (
            i in contents.spine.indices && built.get(i) == null
        )
            Work.run({ load(i) })
    }

    /** Settings or rules changed: rebuild the text without fetching from the server again. */
    fun forget() {
        version++
        built.clear()
    }

    private suspend fun styles(files: List<String>): Css =
        synchronized(lock) { sheets[files] }
            ?: Css()
                .apply {
                    for (f in files) try {
                        add(readText(source.file(book.id, f)))
                    } catch (_: ServerError) {}
                }
                .also { synchronized(lock) { sheets[files] = it } }

    suspend fun picture(path: String): ByteArray =
        pictures.get(path) ?: source.file(book.id, path).also { pictures.put(path, it) }

    fun pictureHere(path: String): ByteArray? = pictures.get(path)

    fun percent(index: Int, part: Float): Float =
        ((before[index] + contents.spine[index].size * part.coerceIn(0f, 1f)) / total * 100)
            .toFloat()
            .coerceIn(0f, 100f)

    /** Chapter and fraction (0 to 1) for a slider position. */
    fun at(percent: Float): Pair<Int, Float> {
        val want = percent / 100 * total
        val i = contents.spine.indices.firstOrNull { before[it + 1] > want } ?: (count - 1)
        return i to ((want - before[i]) / contents.spine[i].size).toFloat().coerceIn(0f, 1f)
    }

    fun lettersIn(index: Int): Int =
        synchronized(lock) { letters[index] ?: (contents.spine[index].size * density).toInt() }

    fun lettersAfter(index: Int): Long = ((total - before[index + 1]) * density).toLong()

    /** Table of contents entry for this chapter. */
    fun tocAt(index: Int): Int = contents.toc.indexOfLast { it.spine <= index }

    fun chapterName(index: Int): String =
        tocAt(index).let { if (it >= 0) tocName(it) else contents.toc.firstOrNull()?.title }
            ?: book.title

    fun tocName(i: Int): String =
        contents.toc[i].let { if (poorNames) name(it.spine) ?: it.title else it.title }

    /**
     * Many converted books have no useful table of contents (all entries alike); then the first
     * words of each chapter are used.
     */
    val poorNames =
        contents.toc.size > 2 &&
            contents.toc
                .map { it.title }
                .let { l ->
                    l.toSet().size < l.size * .7 ||
                        l.count {
                            Regex("(?i)unknown|untitled|…|part \\d+|.*\\.x?html?|.*split[_ ]?\\d+")
                                .matches(it)
                        } > l.size / 2
                }
    private val names = HashMap<Int, String>()

    private fun name(spine: Int) = synchronized(lock) { names[spine] }

    @Volatile private var naming = false

    /** Loads the chapters that have no name yet, one by one. */
    fun findNames(more: () -> Boolean) {
        if (!poorNames || naming) return
        naming = true
        Work.run(
            {
                var n = 0
                for (t in contents.toc) if (name(t.spine) == null) {
                    read(t.spine)
                    if (++n % 10 == 0) Work.toScreen { if (!more()) naming = false }
                    if (!naming) break
                }
            },
            { naming = false },
        ) {
            naming = false
            more()
        }
    }

    /** The CFI of a place in a chapter, as paragraph and letter of the book. */
    fun cfi(c: Chapter, paragraph: Int, letter: Int) =
        Cfi.write(contents.spine[c.index].number, c.paragraphs, paragraph, letter)

    fun spineOf(href: String): Int =
        contents.spine.indexOfFirst { it.href == href.substringBefore('#') }

    fun moved(chapter: Chapter, letter: Int, percent: Float) {
        val old = place
        if (old != null && old.spine == chapter.index && old.letter == letter) return
        val (p, at) = chapter.toBook(letter)
        // Opening is not reading: the first position is only noted; nothing is saved until the user
        // moves.
        if (old == null) {
            place =
                Place(
                    chapter.index,
                    letter,
                    percent,
                    cfi(chapter, p, at),
                    contents.spine[chapter.index].href,
                    millis(),
                    true,
                )
            return
        }
        place =
            Place(
                chapter.index,
                letter,
                percent,
                cfi(chapter, p, at),
                contents.spine[chapter.index].href,
                millis(),
                false,
            )
        if (trial) return
        Places.keep(book.id, place!!)
        book.percent = percent
        book.lastRead = place!!.time
        sender?.cancel()
        sender = Work.later(5000, ::send)
    }

    private var sender: Work.Later? = null

    /** Sends the position to the server. On failure it stays unsent and is sent later. */
    fun send() {
        sender?.cancel()
        val p = place ?: return
        if (p.sent || trial) return
        Work.run(
            { source.savePlace(book, p.cfi, p.href, p.percent) },
            done = {
                if (place === p) {
                    place = p.copy(sent = true).also { Places.keep(book.id, it) }
                    book.cfi = p.cfi
                }
            },
        )
    }

    /** Records reading time, for the calendar and reading speed. */
    fun read(seconds: Long, letters: Long, percent: Float) {
        if (!trial) Stats.add(book.id, seconds, letters, percent)
    }

    /** Counts a page turn for the statistics. */
    fun turn() {
        if (!trial) Stats.turned()
    }

    fun reported(from: Long, start: Float) {
        val end = place?.percent ?: return
        val now = clock()
        if (now - from > 60_000 && !trial) Work.run({ source.session(book, from, now, start, end) })
    }

    /**
     * Start position: the newest one, else the beginning. The offset can only be computed once the
     * chapter is loaded.
     */
    fun start(): Pair<Int, (Chapter) -> Int> {
        Places.start(book)?.let { p ->
            if (p.spine in contents.spine.indices)
                return p.spine to { c -> minOf(p.letter, c.text.length) }
        }
        val s = contents.chapter(book.cfi) ?: spineOf(book.href).takeIf { it >= 0 }
        if (s != null)
            return s to
                { c ->
                    Cfi.find(book.cfi, c.paragraphs)?.let { c.toPage(it.first, it.second) } ?: 0
                }
        if (book.percent > 0f) {
            val (i, part) = at(book.percent)
            return i to { c -> (c.text.length * part).toInt() }
        }
        return 0 to { 0 }
    }

    companion object {
        /** The open book, shared by the reader screen and read aloud. */
        var open: Session? = null
            set(v) {
                val old = field
                field = v
                if (old !== v) old?.source?.close()
            }

        /** Clock for reading time; tests replace it. */
        var clock: () -> Long = ::millis
    }
}
