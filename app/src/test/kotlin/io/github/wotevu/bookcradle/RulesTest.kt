package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RulesTest {
    private fun run(text: String, regex: Boolean, vararg r: Pair<String, String>) =
        Rules.apply(Rules.compile(r.map { Rule(it.first, it.second) }, regex), text)

    private fun spanned(text: String, vararg r: Pair<String, String>) =
        Styled(text).swap(Rules.compile(r.map { p -> Rule(p.first, p.second) }, true)).toString()

    @Test
    fun plainAndRegex() {
        assertEquals("a-b axb", run("a.b axb", false, "a.b" to "a-b"))
        assertEquals("Z Z", run("a.b axb", true, "a.b" to "Z"))
        assertEquals("v \$1 \\ w", run("v x w", false, "x" to "\$1 \\"))
    }

    @Test
    fun star() {
        assertEquals("Z axb", run("a.b axb", true, "*a.b" to "Z"))
        assertEquals("unchanged", run("unchanged", true, "*" to "Z"))
    }

    @Test fun brokenRegexIsPlain() = assertEquals("x Z \$1", run("x (ab \$1", true, "(ab" to "Z"))

    @Test
    fun groups() {
        assertEquals("cat,the", run("the cat", true, "(\\w+) (\\w+)" to "\$2,\$1"))
        assertEquals("\$2 cat \$ \\n \${x}", run("cat", true, "(cat)" to "\$2 \$1 \$ \\n \${x}"))
        assertEquals("end\$", run("cat", true, "cat" to "end\$"))
    }

    @Test fun emptyMatchStar() = assertEquals("abc", run("abc", true, "z*" to "!"))

    @Test fun emptyMatchWordBoundary() = assertEquals("one two", run("one two", true, "\\b" to "!"))

    @Test fun emptyMatchLookahead() = assertEquals("tree", run("tree", true, "(?=e)" to "!"))

    @Test
    fun bookRulesFirstAndKindsSeparate() {
        S.store.clear()
        Rules.save(Rules.Kind.PAGE, null, listOf(Rule("cat", "dog")))
        Rules.save(Rules.Kind.PAGE, 7, listOf(Rule("cat", "lynx")))
        Rules.save(Rules.Kind.SPEECH, null, listOf(Rule("cat", "owl")))
        assertEquals("lynx", Rules.apply(Rules.active(Rules.Kind.PAGE, 7), "cat"))
        assertEquals("dog", Rules.apply(Rules.active(Rules.Kind.PAGE, 8), "cat"))
        assertEquals("owl", Rules.apply(Rules.active(Rules.Kind.SPEECH, 7), "cat"))
        assertEquals(listOf(Rule("cat", "lynx")), Rules.list(Rules.Kind.PAGE, 7))
    }

    @Test
    fun readLines() =
        assertEquals(
            listOf(Rule("a", "b=c"), Rule("d=e", "f"), Rule("g", "")),
            Rules.read("a=b=c\r\nd=e\tf\nnothing\n=x\ng=\n"),
        )

    @Test
    fun readOurJson() {
        val l = listOf(Rule("a\"=", "\\$1\n"))
        assertEquals(l, Rules.read("  \n" + Rules.write(l)))
    }

    @Test
    fun readLineStartingWithBracket() =
        assertEquals(listOf(Rule("[TN]", ""), Rule("a", "b")), Rules.read("[TN]=\na=b"))

    @Test
    fun readWithByteOrderMark() = assertEquals(listOf(Rule("a", "b")), Rules.read("\uFEFFa=b"))

    @Test
    fun exportImport() {
        Rules.save(Rules.Kind.PAGE, 3, listOf(Rule("q", "r")))
        Rules.save(Rules.Kind.SPEECH, null, listOf(Rule("s", "t")))
        val text = Rules.export().toString()
        Rules.save(Rules.Kind.PAGE, 3, emptyList())
        Rules.save(Rules.Kind.PAGE, null, listOf(Rule("gone", "")))
        Rules.import(io.github.wotevu.bookcradle.json.JSONObject(text))
        assertEquals(listOf(Rule("q", "r")), Rules.list(Rules.Kind.PAGE, 3))
        assertEquals(listOf(Rule("s", "t")), Rules.list(Rules.Kind.SPEECH, null))
        assertTrue(Rules.list(Rules.Kind.PAGE, null).isEmpty())
    }

    @Test
    fun spannedSameAsString() {
        val text = "Mr. Ash sat. The ash tree ash-gray, aaa 12 and 345."
        val sets =
            listOf(
                arrayOf("ash" to "oak tree"),
                arrayOf("(\\d+)" to "<\$1>"),
                arrayOf("^Mr\\." to "Sir", "a+?" to "A"),
                arrayOf("(?<= )a+(?= )" to "b"),
                arrayOf("\\bash\\b" to ""),
                arrayOf("\\.$" to "!"),
                arrayOf("(a)(s)?" to "\$2\$1"),
            )
        for (r in sets) assertEquals(r.joinToString(), run(text, true, *r), spanned(text, *r))
    }

    @Test
    fun boldNeighbourStays() {
        val t = bold("big red fox", 8, 11, "red" to "very dark red")
        assertEquals("big very dark red fox", t.toString())
        assertEquals(listOf("fox"), t.bold())
    }

    private fun bold(text: String, from: Int, to: Int, vararg r: Pair<String, String>) =
        Styled(text, listOf(Span(from, to, Format.Face(bold = true, italic = false))))
            .swap(Rules.compile(r.map { Rule(it.first, it.second) }, false))

    private fun Styled.bold() = spans.map { substring(it.from, it.to) }

    /** New text takes over a style only if the whole of what it replaces had it. */
    @Test
    fun boldAroundAndAcrossAChange() {
        assertEquals(listOf("tiny"), bold("a big fox", 2, 5, "big" to "tiny").bold())
        assertEquals(listOf("one tiny two"), bold("one big two", 0, 11, "big" to "tiny").bold())
        assertEquals(listOf("one "), bold("one big two", 0, 6, "big" to "tiny").bold())
        assertEquals(listOf(" two"), bold("one big two", 5, 11, "big" to "tiny").bold())
        assertEquals(emptyList<String>(), bold("one big two", 5, 6, "big" to "tiny").bold())
        assertEquals(emptyList<String>(), bold("one big two", 4, 7, "big" to "").bold())
        assertEquals(listOf("b"), bold("aa b aa", 3, 4, "aa" to "x").bold())
        assertEquals(listOf("x b x"), bold("aa b aa", 0, 7, "aa" to "x").bold())
        assertEquals(listOf("zz b"), bold("aa b aa", 0, 4, "aa" to "y", "y" to "zz").bold())
    }
}
