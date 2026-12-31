package io.github.wotevu.bookcradle.page

import io.github.wotevu.bookcradle.res.Res
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * Where the words of one language may be split at the end of a line. Uses Liang's method and the
 * patterns made for TeX, so that words are split alike on every system; most systems do not split
 * them at all.
 */
class Hyphens internal constructor(file: String) {
    /** The shortest part of a word before and after a split. */
    private val left: Int
    private val right: Int
    private val own = HashMap<String, IntArray>()

    // The patterns as a tree of letters. A node has a letter, the next one beside it, the first one
    // below it, and the values of the pattern that ends there, as a place in [values].
    private var letters = CharArray(1 shl 12)
    private var beside = IntArray(1 shl 12)
    private var below = IntArray(1 shl 12)
    private var ends = IntArray(1 shl 12)
    private var nodes = 1
    private val values = ArrayList<ByteArray>()

    private val lock = SynchronizedObject()
    /** Words come back all the time in a novel. */
    private val known = HashMap<String, IntArray>()

    init {
        val lines = file.lines().filterNot { it.startsWith('%') }
        val (before, after) = lines[0].split(' ').map { it.toInt() }
        left = before
        right = after
        for (word in lines[1].split(' ')) if (word.isNotEmpty()) {
            var at = 0
            val cuts = ArrayList<Int>()
            for (c in word) if (c == '-') cuts += at else at++
            own[word.replace("-", "")] = cuts.toIntArray()
        }
        for (p in lines[2].split(' ')) if (p.isNotEmpty()) add(p)
    }

    /** A digit in [pattern] says how good or bad a split is at its place: ".hy3ph". */
    private fun add(pattern: String) {
        val v = ByteArray(pattern.count { !it.isDigit() } + 1)
        var node = 0
        var at = 0
        for (c in pattern) if (c.isDigit()) v[at] = (c - '0').toByte()
        else {
            node = child(node, c).let { if (it != 0) it else grow(node, c) }
            at++
        }
        values += v
        ends[node] = values.size
    }

    private fun child(node: Int, c: Char): Int {
        var n = below[node]
        while (n != 0 && letters[n] != c) n = beside[n]
        return n
    }

    private fun grow(node: Int, c: Char): Int {
        if (nodes == letters.size) {
            letters = letters.copyOf(nodes * 2)
            beside = beside.copyOf(nodes * 2)
            below = below.copyOf(nodes * 2)
            ends = ends.copyOf(nodes * 2)
        }
        letters[nodes] = c
        beside[nodes] = below[node]
        below[node] = nodes
        return nodes++
    }

    /** The places before which [word], a run of letters, may be split, from left to right. */
    fun splits(word: String): IntArray {
        if (word.length < left + right) return none
        return synchronized(lock) { known.getOrPut(word) { find(word.lowercase()) } }
    }

    private fun find(word: String): IntArray {
        own[word]?.let {
            return it
        }
        val w = ".$word."
        val best = ByteArray(w.length + 1)
        for (from in w.indices) {
            var node = 0
            for (i in from until w.length) {
                node = child(node, w[i])
                if (node == 0) break
                val v = values.getOrNull(ends[node] - 1) ?: continue
                for (k in v.indices) if (v[k] > best[from + k]) best[from + k] = v[k]
            }
        }
        // An odd value allows a split. The word begins at 1, after the dot.
        return (left..word.length - right).filter { best[it + 1] % 2 == 1 }.toIntArray()
    }

    companion object {
        private val none = IntArray(0)

        /** The languages there are patterns for, by the ways books name them. */
        private val files =
            mapOf(
                "en" to "en-us",
                "eng" to "en-us",
                "english" to "en-us",
                "en-gb" to "en-gb",
                "en-au" to "en-gb",
                "en-nz" to "en-gb",
                "en-ie" to "en-gb",
                "de" to "de",
                "deu" to "de",
                "ger" to "de",
                "german" to "de",
                "fr" to "fr",
                "fra" to "fr",
                "fre" to "fr",
                "french" to "fr",
                "es" to "es",
                "spa" to "es",
                "spanish" to "es",
                "it" to "it",
                "ita" to "it",
                "italian" to "it",
                "pt" to "pt",
                "por" to "pt",
                "portuguese" to "pt",
                "nl" to "nl",
                "nld" to "nl",
                "dut" to "nl",
                "dutch" to "nl",
                "pl" to "pl",
                "pol" to "pl",
                "polish" to "pl",
            )

        private val lock = SynchronizedObject()
        private val read = HashMap<String, Hyphens>()

        /**
         * For a book in this [language], as its file or the server names it: "en", "eng" or
         * "en-GB". Without one it is taken for English. Null for a language without patterns.
         */
        suspend fun of(language: String): Hyphens? {
            val l = language.trim().lowercase().replace('_', '-').ifEmpty { "en" }
            val file = files[l] ?: files[l.substringBefore('-')] ?: return null
            synchronized(lock) { read[file] }
                ?.let {
                    return it
                }
            val made = Hyphens(Res.readBytes("files/hyphens/$file.txt").decodeToString())
            return synchronized(lock) { read.getOrPut(file) { made } }
        }
    }
}
