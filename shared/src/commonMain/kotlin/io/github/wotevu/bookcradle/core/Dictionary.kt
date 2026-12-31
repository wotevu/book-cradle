package io.github.wotevu.bookcradle.core

import okio.Path

/**
 * An English dictionary in a zip file, made by tools/dictionaries.py or from someone's own file by
 * [StarDict]. Each text file in it holds the words that begin with the same three letters, so a
 * look-up reads only one or two.
 */
class Dictionary internal constructor(file: Path) {
    /** [OTHER]: the dictionary does not say. */
    enum class Part(internal val letter: Char) {
        NOUN('n'),
        VERB('v'),
        ADJECTIVE('a'),
        ADVERB('r'),
        PRONOUN('p'),
        PREPOSITION('e'),
        CONJUNCTION('c'),
        INTERJECTION('i'),
        DETERMINER('d'),
        NUMBER('m'),
        PHRASE('h'),
        OTHER('-'),
    }

    /** One meaning, with an example (may be empty) and words that mean the same. */
    class Meaning(val part: Part, val text: String, val example: String, val same: List<String>)

    /** [said]: the pronunciation in phonetic letters; may be empty. */
    class Entry(val word: String, val said: String, val meanings: List<Meaning>)

    private val zip = Zip(disk, file)

    fun close() = zip.close()

    /**
     * The entries for a word as it stands in a text: the word itself, and the one it is a form of,
     * so "left" has its own meanings and those of "leave". Empty if it is not known.
     */
    fun find(selected: String): List<Entry> {
        val word = tidy(selected)
        if (word.isEmpty() || word.length > 60) return emptyList()
        val here = page(word)
        val out = here.entries(word).toMutableList()
        // Irregular forms are listed; regular ones are made by rules, one for each part of speech.
        val bases = LinkedHashMap<String, MutableSet<Part>>()
        for ((base, part) in here.forms(word)) bases.getOrPut(base) { LinkedHashSet() } += part
        // "Was" does not come from "wa".
        val least = if (out.isEmpty() && bases.isEmpty()) 2 else 3
        for (part in Part.entries) if (bases.values.none { part in it })
            for (base in Forms.bases(word, part)) if (
                base.length >= least && page(base).entries(base).any { it.has(part) }
            ) {
                bases.getOrPut(base) { LinkedHashSet() } += part
                break
            }
        for ((base, parts) in bases) for (e in page(base).entries(base)) if (
            out.none { it.word == e.word }
        )
            e.meanings
                .filter { it.part in parts || it.part == Part.OTHER }
                .let { if (it.isNotEmpty()) out += Entry(e.word, e.said, it) }
        return out
    }

    private fun Entry.has(part: Part) = meanings.any { it.part == part || it.part == Part.OTHER }

    /** One file. */
    private class Page(val name: String, private val text: String) {
        fun entries(word: String): List<Entry> {
            val asked = plain(word)
            val out = ArrayList<Entry>()
            each('=') { line, next ->
                val head = line.split('\t')
                if (plain(head[0]) == asked)
                    out += Entry(head[0], head.getOrElse(1) { "" }, meanings(next))
            }
            // "Turkey" and "turkey" are two words; the one written like this comes first. At the
            // start of a sentence that is not known, and an ordinary word is more likely than
            // "WoW".
            return out.sortedBy {
                if (it.word == word) 0 else if (it.word == it.word.lowercase()) 1 else 2
            }
        }

        fun forms(word: String): List<Pair<String, Part>> {
            val asked = plain(word)
            val out = ArrayList<Pair<String, Part>>()
            each('>') { line, _ ->
                val (form, base, part) = line.split('\t')
                if (plain(form) == asked) part(part[0])?.let { out += base to it }
            }
            return out.distinct()
        }

        /** Calls [what] with every line that begins with [sign] and the place after it. */
        private inline fun each(sign: Char, what: (String, Int) -> Unit) {
            var at = 0
            while (at < text.length) {
                val end = text.indexOf('\n', at).let { if (it < 0) text.length else it }
                if (text[at] == sign) what(text.substring(at + 1, end), end + 1)
                at = end + 1
            }
        }

        private fun meanings(from: Int): List<Meaning> {
            val out = ArrayList<Meaning>()
            var at = from
            while (at < text.length && text[at] != '=' && text[at] != '>') {
                val end = text.indexOf('\n', at).let { if (it < 0) text.length else it }
                val l = text.substring(at, end).split('\t')
                part(l[0][0])?.let { p ->
                    out +=
                        Meaning(
                            p,
                            l[1],
                            l.getOrElse(2) { "" },
                            l.getOrElse(3) { "" }.split(", ").filter { it.isNotEmpty() },
                        )
                }
                at = end + 1
            }
            return out
        }

        private fun part(c: Char) = Part.entries.firstOrNull { it.letter == c }
    }

    /** The file read last: a word and its base often are in the same. */
    private var last: Page? = null

    private fun page(word: String): Page {
        val name = file(word)
        last?.let { if (it.name == name) return it }
        return Page(name, zip.read(name)?.decodeToString() ?: "").also { last = it }
    }

    /** What a regular form can come from, the most likely first: "berries" from "berry". */
    internal object Forms {
        private val rules =
            listOf(
                Triple("ies", "y", Part.NOUN),
                Triple("ves", "f", Part.NOUN),
                Triple("ves", "fe", Part.NOUN),
                Triple("s", "", Part.NOUN),
                Triple("es", "", Part.NOUN),
                Triple("ies", "y", Part.VERB),
                Triple("s", "", Part.VERB),
                Triple("es", "", Part.VERB),
                Triple("ied", "y", Part.VERB),
                Triple("ed", "e", Part.VERB),
                Triple("ed", "", Part.VERB),
                Triple("ing", "e", Part.VERB),
                Triple("ing", "", Part.VERB),
                Triple("ier", "y", Part.ADJECTIVE),
                Triple("iest", "y", Part.ADJECTIVE),
                Triple("er", "e", Part.ADJECTIVE),
                Triple("er", "", Part.ADJECTIVE),
                Triple("est", "e", Part.ADJECTIVE),
                Triple("est", "", Part.ADJECTIVE),
            )

        fun bases(word: String, part: Part): List<String> {
            val out = ArrayList<String>()
            val w = word.lowercase()
            for ((end, instead, of) in rules) {
                if (of != part || !w.endsWith(end) || w.length < end.length + 2) continue
                val stem = w.dropLast(end.length)
                // "Stopped" from "stop": the letter was doubled.
                if (instead.isEmpty() && part != Part.NOUN && end != "s" && end != "es") {
                    val n = stem.length
                    if (n > 2 && stem[n - 1] == stem[n - 2] && stem[n - 1] !in "aeiou")
                        out += stem.dropLast(1)
                }
                out += stem + instead
            }
            return out.distinct()
        }
    }

    internal companion object {
        /**
         * Without what surrounds it in a text: quotation marks, commas and the 's of a possessive.
         */
        internal fun tidy(s: String): String {
            val word =
                s.replace("\u00AD", "")
                    .replace('’', '\'')
                    .trim { !it.isLetterOrDigit() }
                    .split(Regex("\\s+"))
                    .joinToString(" ")
            return if (word.endsWith("'s", true)) word.dropLast(2) else word
        }

        /** As words are compared: lower case, without accents. */
        internal fun plain(s: String): String = buildString {
            for (c in s.lowercase()) append(WITH.indexOf(c).let { if (it < 0) c else WITHOUT[it] })
        }

        private const val WITH = "àáâãäåçèéêëìíîïñòóôõöùúûüýÿāēīōūšžčć"
        private const val WITHOUT = "aaaaaaceeeeiiiinooooouuuuyyaeiouszcc"

        /** The file a word is in. */
        fun file(word: String) =
            (plain(word) + "___")
                .take(3)
                .map { if (it in 'a'..'z') it else '_' }
                .joinToString("", postfix = ".txt")
    }
}
