package io.github.wotevu.bookcradle.formats

import io.github.wotevu.bookcradle.core.decode
import io.github.wotevu.bookcradle.core.readText
import kotlin.math.max

/** A book of nothing but text: what is a paragraph and where a chapter begins has to be guessed. */
internal class PlainText(private val text: String) {
    constructor(b: ByteArray) : this(Letters.read(b))

    private class Chapter(val title: String, val level: Int, val lines: List<String>)

    fun book(name: String): MadeBook {
        val lines =
            text.replace("\r\n", "\n").replace('\r', '\n').replace('\u000C', '\n').split('\n')
        val chapters = chapters(paragraphs(lines))
        val titled = chapters.any { it.title.isNotEmpty() }
        return MadeBook(
            about(lines, name),
            chapters.mapIndexed { i, c -> Section(MadeBook.name(i)) { page(c) } },
            if (titled)
                chapters.mapIndexedNotNull { i, c ->
                    if (c.title.isEmpty()) null else Place(c.title, MadeBook.name(i), c.level)
                }
            else emptyList(),
        )
    }

    private fun about(lines: List<String>, name: String): MadeBook.About {
        // Project Gutenberg and others write this in front.
        val top = lines.take(60)
        fun of(s: String) =
            top.firstOrNull { it.startsWith("$s:", true) }?.substringAfter(':')?.trim().orEmpty()
        val author = of("Author")
        return MadeBook.About(
            of("Title")
                .takeIf { author.isNotEmpty() || it.isNotEmpty() && it in name }
                ?.ifEmpty { null } ?: name.replace('_', ' ').trim(),
            listOf(author).filter { it.isNotEmpty() },
        )
    }

    private fun page(c: Chapter) =
        MadeBook.page(
            buildString {
                if (c.title.isNotEmpty()) append("<h2>${MadeBook.safe(c.title)}</h2>")
                for (l in c.lines) if (BREAK.matches(l)) append("<p class=\"break\">* * *</p>")
                else append("<p>${MadeBook.safe(l)}</p>")
            },
            "<style>h2, .break { text-align: center } .break { text-indent: 0 }</style>",
        )

    /**
     * One line for each paragraph. Some texts end every line at the same width and leave a line
     * empty between paragraphs, or indent them; others have each paragraph on one long line.
     */
    private fun paragraphs(lines: List<String>): List<String> {
        val full = lines.filter { it.isNotBlank() }
        if (full.isEmpty()) return emptyList()
        // Long lines all end near one width if they were cut there.
        val long = full.map { it.trimEnd().length }.sorted()
        val width = long[long.size * 95 / 100]
        val near = long.count { it in width * 3 / 4..width + 8 }
        val cut = width in 40..120 && near > full.size * 2 / 5 && long.last() < width * 3
        val out = ArrayList<String>()
        if (!cut) {
            for (l in full) out += l.trim()
            return out
        }
        val blank = lines.size - full.size
        val indented = full.count {
            it.startsWith("  ") || it.startsWith('\t') || it.startsWith('\u3000')
        }
        // With few empty lines it is the indent that shows where a paragraph begins.
        val byIndent = blank < full.size / 12 && indented in full.size / 50 + 1..full.size * 3 / 4
        val now = StringBuilder()
        fun done() {
            if (now.isNotBlank()) out += now.toString().trim()
            now.clear()
        }
        var before = ""
        for (l in lines) {
            val t = l.trim()
            val starts =
                t.isEmpty() ||
                    byIndent && l.first().isWhitespace() ||
                    // A short line ended its paragraph, a heading stands alone.
                    !byIndent &&
                        before.isNotEmpty() &&
                        blank < full.size / 12 &&
                        before.length < width / 2 ||
                    heading(t) != null && (before.length < width / 2 || heading(before) != null)
            if (starts) done()
            if (t.isNotEmpty()) {
                // A word that was cut in two stays as it is: its hyphen may belong to it.
                if (now.isNotEmpty() && !wide(now.last())) now.append(' ')
                now.append(t)
            }
            before = t
        }
        done()
        return out
    }

    /** Chinese and Japanese have no spaces between words. */
    private fun wide(c: Char) = c in '\u3000'..'\u9FFF' || c in '\uFF00'..'\uFFEF'

    private fun chapters(all: List<String>): List<Chapter> {
        val found = all.map(::heading)
        val real = real(all, found)
        if (real.size < 2) return pieces(all)
        val levels = real.map { found[it]!! }.toSet().sorted()
        val out = ArrayList<Chapter>()
        if (real.first() > 0) out += Chapter("", 0, all.subList(0, real.first()))
        for ((k, i) in real.withIndex()) {
            val end = real.getOrNull(k + 1) ?: all.size
            var from = i + 1
            var title = all[i]
            // "Chapter 5", and its name on the next line.
            val next = all.getOrNull(from)
            if (
                BARE.matches(title) &&
                    next != null &&
                    from < end - 1 &&
                    next.length < 60 &&
                    ENDS.none { next.endsWith(it) }
            ) {
                title = "$title: $next"
                from++
            }
            title = title.replace(SPACES, " ")
            out += Chapter(title, levels.indexOf(found[i]!!), all.subList(from, max(from, end)))
        }
        return out.flatMap(::short)
    }

    /**
     * The headings that begin a chapter. Many in a row are a list of contents. The first chapter
     * can follow it at once: there the first heading of the list comes up again.
     */
    private fun real(all: List<String>, found: List<Int?>): List<Int> {
        val out = ArrayList<Int>()
        var i = 0
        while (i < found.size) {
            if (found[i] == null) {
                i++
                continue
            }
            var end = i
            while (end < found.size && found[end] != null) end++
            val again = (i + 1 until end).lastOrNull { number(all[it]) == number(all[i]) }
            val from = if (end - i < LIST) i else again ?: end
            if (end - from < LIST) out += from until end
            i = end
        }
        return out
    }

    /** "chapter 5" of "CHAPTER 5: The Door". */
    private fun number(l: String) =
        (VOLUME.find(l) ?: CHAPTER.find(l))?.value?.replace(SPACES, " ")?.trim()?.lowercase()

    /** No chapters were found: pieces of a size that is laid out at once. */
    private fun pieces(all: List<String>): List<Chapter> {
        val out = ArrayList<Chapter>()
        var now = ArrayList<String>()
        var size = 0
        for (l in all) {
            if (size > PIECE) {
                out += Chapter("", 0, now)
                now = ArrayList()
                size = 0
            }
            now += l
            size += l.length
        }
        if (now.isNotEmpty() || out.isEmpty()) out += Chapter("", 0, now)
        return out
    }

    /** A chapter that is far too long goes on in the next file, without a name. */
    private fun short(c: Chapter): List<Chapter> {
        if (c.lines.sumOf { it.length } < PIECE * 4) return listOf(c)
        return pieces(c.lines).mapIndexed { i, p ->
            if (i == 0) Chapter(c.title, c.level, p.lines) else p
        }
    }

    /** What begins here: 0 a volume, 1 a chapter; null if this line is no heading. */
    private fun heading(l: String): Int? =
        when {
            l.length > 90 || l.length > 50 && l.endsWith('.') -> null
            VOLUME.containsMatchIn(l) -> 0
            CHAPTER.containsMatchIn(l) -> 1
            else -> null
        }

    private companion object {
        /** Letters in a piece without chapters. */
        const val PIECE = 40_000
        /** So many headings in a row are a list. */
        const val LIST = 4
        private const val NUMBER =
            "(?:\\d+|[IVXLC]+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|" +
                "(?:thir|four|fif|six|seven|eigh|nine)teen|(?:twen|thir|for|fif|six|seven|eigh|nine)ty(?:[- ]\\w+)?|the \\w+)"
        private const val AFTER = "(?=$|[\\s.:,\\-–—(\\[])"
        val VOLUME =
            Regex(
                "^(?:volume|vol\\.?|book|part|arc)\\s+$NUMBER$AFTER(?![^.]*\\.\\s+\\S.*\\.$)|" +
                    "^第[0-9０-９零〇一二三四五六七八九十百千两]+[卷部集]|^(?:том|часть)\\s+(?:\\d+|[IVXLC]+)",
                RegexOption.IGNORE_CASE,
            )
        val CHAPTER =
            Regex(
                "^(?:chapter|chap\\.?|ch\\.?|episode|ep\\.?)\\s*$NUMBER$AFTER|" +
                    "^(?:prologue|epilogue|interlude|intermission|afterword|foreword|preface|introduction|side story|extra chapter|bonus chapter)(?=$|\\s*[\\d.:\\-–—(])|" +
                    "^第[0-9０-９零〇一二三四五六七八九十百千两]+[章回节話话節]|^(?:序章|楔子|尾声|番外|プロローグ|エピローグ)|" +
                    "^(?:제\\s*)?\\d+\\s*[화장](?=$|[\\s.:])|^глава\\s+(?:\\d+|[IVXLC]+)",
                RegexOption.IGNORE_CASE,
            )
        /** A heading that is only a number. */
        val BARE =
            Regex(
                "^(?:chapter|volume|book|part|episode|глава)\\s+$NUMBER[.:]?$",
                RegexOption.IGNORE_CASE,
            )
        val ENDS = listOf(".", "!", "?", "”", "\"", "…", ",")
        val SPACES = Regex("\\s+")
        /** A line between two scenes. */
        val BREAK = Regex("^[\\s*＊~=_#◇◆○●☆★※·•\\-–—]{1,40}$")
    }
}

/** Finds out in which encoding a text was written, for files that do not say so. */
internal object Letters {
    fun read(b: ByteArray): String {
        val marked =
            b.size > 2 && (b.u8(0) == 0xFF && b.u8(1) == 0xFE || b.u8(0) == 0xFE && b.u8(1) == 0xFF)
        if (marked) return readText(b).removePrefix("\uFEFF")
        if (utf8(b)) return b.decodeToString().removePrefix("\uFEFF")
        // A piece from the middle is enough to tell, and faster.
        val piece = b.copyOfRange(0, minOf(b.size, 20_000))
        val best = NAMES.maxBy { score(decode(piece, it) ?: "") }
        return decode(b, best) ?: b.decodeToString()
    }

    /** Whether all of it is UTF-8; a letter that is cut off at the end does not count. */
    private fun utf8(b: ByteArray): Boolean {
        var i = 0
        while (i < b.size) {
            val x = b.u8(i)
            val more =
                when {
                    x < 0x80 -> 0
                    x in 0xC2..0xDF -> 1
                    x in 0xE0..0xEF -> 2
                    x in 0xF0..0xF4 -> 3
                    else -> return false
                }
            if (i + more >= b.size) return true
            for (k in 1..more) if (b.u8(i + k) and 0xC0 != 0x80) return false
            i += more + 1
        }
        return true
    }

    private val NAMES =
        listOf("windows-1252", "GB18030", "Shift_JIS", "EUC-KR", "Big5", "windows-1251", "EUC-JP")

    /**
     * How much this looks like a language: letters that are common count for it, odd ones against.
     */
    private fun score(s: String): Double {
        var n = 0
        var x = 0.0
        fun latin(i: Int) = s.getOrNull(i).let { it in 'a'..'z' || it in 'A'..'Z' }
        for ((i, c) in s.withIndex()) {
            if (c < '\u0080') continue
            n++
            val near = latin(i - 1) || latin(i + 1)
            x +=
                when (c) {
                    '\uFFFD' -> -8.0
                    in '\u0080'..'\u009F' -> -5.0
                    in "’‘“”—–…éèêàçñöäüß«»" -> 1.6
                    in '\u00A0'..'\u00FF' -> if (near) .8 else -.2
                    // No word mixes the two alphabets.
                    in '\u0410'..'\u044F' -> if (near) -2.0 else if (c >= '\u0430') 1.0 else .3
                    in '\u3040'..'\u30FF' -> 1.5
                    in "，。、！？「」『』：；" -> 2.0
                    in "的一是不了在人有我他这個们中来上大和说你到地出就时也她会那要下看天自" -> 3.0
                    in '\u4E00'..'\u9FFF' -> .5
                    in '\uAC00'..'\uD7A3' -> 1.1
                    in '\uE000'..'\uF8FF' -> -5.0
                    else -> -.5
                }
        }
        return if (n == 0) 0.0 else x / n
    }
}
