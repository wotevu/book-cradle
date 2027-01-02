package io.github.wotevu.bookcradle.core

/**
 * EPUB CFI positions, for example `epubcfi(/6/14!/4/10/1:32)`: the 7th spine item, then child
 * elements down to a text node, then the character offset. The server's web reader uses the same
 * format, so both open the book at the same position.
 */
object Cfi {
    /** [spine]: the [SpineItem.number] of the chapter. */
    fun write(spine: Int, paragraphs: List<Paragraph>, paragraph: Int, letter: Int): String {
        // An empty paragraph has no position of its own; use the nearest text above it.
        var k = minOf(paragraph, paragraphs.size - 1)
        while (k > 0 && paragraphs[k].runs.isEmpty()) k--
        val runs = paragraphs.getOrNull(k)?.runs ?: emptyList()
        val r =
            (if (k < paragraph) runs.lastOrNull() else runs.lastOrNull { it.at <= letter })
                ?: runs.firstOrNull()
                ?: return "epubcfi(/6/${(spine + 1) * 2}!/4)"
        val text = steps(r.path).lastOrNull()?.let { it % 2 == 1 } == true
        return "epubcfi(/6/${(spine + 1) * 2}!${r.path}${if (text) ":${r.letter + if (k < paragraph) 0 else maxOf(0, letter - r.at)}" else ""})"
    }

    /** A text range, for a highlight. Both ends share the path of their common ancestor. */
    fun range(spine: Int, paragraphs: List<Paragraph>, p1: Int, l1: Int, p2: Int, l2: Int): String {
        val a = write(spine, paragraphs, p1, l1).removePrefix("epubcfi(").removeSuffix(")")
        val b = write(spine, paragraphs, p2, l2).removePrefix("epubcfi(").removeSuffix(")")
        val x = a.substringAfter('!').split('/').drop(1)
        val y = b.substringAfter('!').split('/').drop(1)
        var n = 0
        while (n < minOf(x.size, y.size) - 1 && x[n] == y[n]) n++
        fun path(l: List<String>) = l.joinToString("") { "/$it" }
        return "epubcfi(${a.substringBefore('!')}!${path(x.take(n))},${path(x.drop(n))},${path(y.drop(n))})"
    }

    /** Start and end of a highlight, each as paragraph and character offset. */
    fun ends(cfi: String, paragraphs: List<Paragraph>): Pair<Pair<Int, Int>, Pair<Int, Int>>? {
        val parts = brackets.replace(cfi.removePrefix("epubcfi(").removeSuffix(")"), "").split(',')
        if (parts.size < 3) return null
        val a = find("epubcfi(${parts[0]}${parts[1]})", paragraphs) ?: return null
        val b = find("epubcfi(${parts[0]}${parts[2]})", paragraphs) ?: return null
        return a to b
    }

    private val brackets = Regex("\\[[^]]*]")

    private fun steps(path: String) =
        path.split('/').mapNotNull { it.substringBefore(':').toIntOrNull() }

    /** The start position, also for a range. */
    private fun point(cfi: String): String {
        val s = brackets.replace(cfi.removePrefix("epubcfi(").removeSuffix(")"), "")
        val parts = s.split(',')
        return if (parts.size >= 2) parts[0] + parts[1] else s
    }

    /** The [SpineItem.number] of the chapter; [Contents.chapter] says which that is. */
    fun spine(cfi: String): Int? =
        steps(point(cfi).substringBefore('!')).getOrNull(1)?.let { it / 2 - 1 }?.takeIf { it >= 0 }

    /** Paragraph and character offset in it, or the nearest position before. */
    fun find(cfi: String, paragraphs: List<Paragraph>): Pair<Int, Int>? {
        val inside = point(cfi).substringAfter('!', "")
        if (inside.isEmpty()) return null
        val want = steps(inside)
        val letter = inside.substringAfterLast(':', "0").toIntOrNull() ?: 0
        var best: Pair<Int, Int>? = null
        var here = false // the best match is in the wanted text node
        for ((i, p) in paragraphs.withIndex()) for (r in p.runs) {
            val have = steps(r.path)
            // The CFI points to an element around this text: use the first text in it.
            if (have.size > want.size && want.isNotEmpty() && have.subList(0, want.size) == want)
                return i to r.at
            val c = compare(have, want)
            if (c == 0 && r.letter <= letter) {
                best = i to minOf(p.text.length, r.at + letter - r.letter)
                here = true
            } else if (c == 0) return best.takeIf { here } ?: (i to r.at)
            else if (c < 0) best = i to r.at else return best ?: (i to r.at)
        }
        return best
    }

    private fun compare(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until minOf(a.size, b.size)) if (a[i] != b[i]) return a[i].compareTo(b[i])
        return if (a.size > b.size) (if (b.isEmpty()) 0 else 1) else a.size.compareTo(b.size)
    }
}
