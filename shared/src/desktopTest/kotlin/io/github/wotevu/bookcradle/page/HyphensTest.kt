package io.github.wotevu.bookcradle.page

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlinx.coroutines.runBlocking

class HyphensTest {
    private fun of(language: String) = runBlocking { Hyphens.of(language) }

    private fun Hyphens.show(word: String): String {
        val cuts = splits(word).toSet()
        return word.indices.joinToString("") { (if (it in cuts) "-" else "") + word[it] }
    }

    @Test
    fun englishWords() {
        val h = assertNotNull(of("en"))
        for (word in
            listOf(
                "hy-phen-ation",
                "com-mu-ni-ca-tion",
                "ex-tra-or-di-nar-ily",
                "arch-i-pel-ago",
                "Un-ques-tion-ably",
                "lantern",
            )) assertEquals(word, h.show(word.replace("-", "")))
        // From the list of words with their own splits.
        assertEquals("ta-ble", h.show("table"))
        assertEquals("project", h.show("project"))
        // Too short to be split.
        for (word in listOf("a", "the", "door")) assertEquals(word, h.show(word))
    }

    @Test
    fun otherLanguages() {
        assertEquals("Sil-ben-tren-nung", of("de")!!.show("Silbentrennung"))
        assertEquals("im-por-tan-te", of("es")!!.show("importante"))
        assertEquals("im-por-tan-te", of("it")!!.show("importante"))
        assertEquals("consti-tu-tion", of("fr")!!.show("constitution"))
    }

    @Test
    fun namesOfLanguages() {
        val en = of("en")
        for (l in listOf("", "EN", "eng", "English", "en-US", "en_CA")) assertSame(en, of(l), l)
        assertSame(of("en-gb"), of("en_AU"))
        assertSame(of("de"), of("de-AT"))
        // Not split at all is better than split wrongly.
        assertNull(of("ja"))
        assertNull(of("xx-unknown"))
    }

    /** Every letter ten wide, a dash too. */
    private fun lines(text: String, width: Int, indent: Int = 0): List<String> {
        val c = cuts(text, width * 10f, indent * 10f, 10f, of("en")!!) { (indent + it) * 10f }
        val out = StringBuilder(text)
        for (x in c.reversed()) out.insert(x, "-|")
        return out.split('|')
    }

    @Test
    fun wordsAreOnlySplitWhereALineEnds() {
        assertContentEquals(listOf("the communi-", "cation"), lines("the communication", 13))
        assertContentEquals(listOf("the com-", "munica-", "tion"), lines("the communication", 8))
        assertContentEquals(listOf("the communication"), lines("the communication", 17))
        // The first line has less room.
        assertContentEquals(listOf("the com-", "munication"), lines("the communication", 13, 4))
        // No dash where there is one already, and none in numbers.
        assertContentEquals(listOf("holo-computer"), lines("holo-computer", 8))
        assertContentEquals(listOf("nr 123456789abcdefgh"), lines("nr 123456789abcdefgh", 9))
    }
}
