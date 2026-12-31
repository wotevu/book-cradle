package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SentencesTest {
    private fun cut(t: String, mode: Int = 1) =
        Sentences.split(t, mode).map { t.substring(it.first, it.last + 1) }

    @Test
    fun titles() =
        assertEquals(
            listOf("Mr. Smith met Dr. Jones.", "They left."),
            cut("Mr. Smith met Dr. Jones. They left."),
        )

    @Test
    fun initials() =
        assertEquals(
            listOf("J. R. R. Tolkien wrote.", "So did we."),
            cut("J. R. R. Tolkien wrote. So did we."),
        )

    @Test fun initialA() = assertEquals(listOf("A. A. Milne wrote."), cut("A. A. Milne wrote."))

    @Test
    fun noAsSentence() =
        assertEquals(listOf("She said no.", "Then she left."), cut("She said no. Then she left."))

    @Test
    fun decimals() =
        assertEquals(listOf("It cost 3.5 coins.", "Cheap."), cut("It cost 3.5 coins. Cheap."))

    @Test
    fun ellipses() =
        assertEquals(
            listOf("Wait... what is it?", "Well…", "Nothing."),
            cut("Wait... what is it? Well… Nothing."),
        )

    @Test
    fun sheAsked() =
        assertEquals(
            listOf("\"What?\" she asked.", "“Run!” he said."),
            cut("\"What?\" she asked. “Run!” he said."),
        )

    @Test
    fun closingQuotes() =
        assertEquals(
            listOf("“Go home.”", "(He did.)", "‘Good.’"),
            cut("“Go home.” (He did.) ‘Good.’"),
        )

    @Test
    fun chinese() =
        assertEquals(listOf("他说：“你好。”", "然后走了！", "「はい？」", "终"), cut("他说：“你好。”然后走了！「はい？」终"))

    @Test
    fun modes() {
        val t = "One, two; three. Four.\nFive, six."
        assertEquals(listOf("One,", "two;", "three.", "Four.", "Five,", "six."), cut(t, 0))
        assertEquals(listOf("One, two; three.", "Four.", "Five, six."), cut(t, 1))
        assertEquals(listOf("One, two; three. Four.", "Five, six."), cut(t, 2))
        assertEquals(listOf(0..15, 17..32), Sentences.split(t, 3, intArrayOf(0, 17)))
        assertEquals(listOf("1,000 men at 10:30."), cut("1,000 men at 10:30.", 0))
    }

    private fun check(t: String) {
        for (mode in 0..3) {
            val l = Sentences.split(t, mode, if (mode == 3) intArrayOf(0, t.length / 2) else null)
            var end = -1
            val seen = BooleanArray(t.length)
            for (r in l) {
                assertTrue("empty", !r.isEmpty())
                assertTrue("overlap", r.first > end)
                end = r.last
                assertTrue("too long ${r.last - r.first + 1}", r.last - r.first < 3500)
                for (i in r) seen[i] = true
            }
            // page mode may cut a word in two, but both halves are still there
            val lost = t.indices.filter { t[it].isLetterOrDigit() && !seen[it] }
            assertTrue("mode $mode left out letters at $lost", lost.isEmpty())
        }
    }

    @Test
    fun mixedKeepsAll() =
        check("  Alpha, beta. “Gamma?!” delta… 3.5 e.g. this.\n\n\uFFFC \n***\nZeta".repeat(40))

    @Test fun longWithSpaces() = check("word ".repeat(3000))

    @Test fun longWithoutSpaces() = check("a".repeat(9000))

    @Test fun longChineseParagraph() = check("他走了很远的路，".repeat(1000))
}
