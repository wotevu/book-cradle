package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CfiTest {
    private fun cfi(p: List<Paragraph>, i: Int, l: Int) = Cfi.write(1, p, i, l)

    private val nested =
        doc(
            "<div><h1>The Long Road Home</h1><section><p>Once <b>upon <i>a very</i> long</b> time, there was a <span>miller</span>. He had three sons and a cat.</p>" +
                "<!-- note --><div>Loose words &amp; more<p>Inner <em>emphasised words here</em> and a tail of text after it.</p>trailing words &#8217;here&#8217; too</div></section></div>" +
                "<blockquote><p>First line<br/>second line of the quote goes on</p></blockquote>"
        )

    @Test
    fun roundTrip() {
        val p = read(nested)
        for ((i, q) in p.withIndex()) for (l in 0 until q.text.length step 7) assertEquals(
            "$i:$l ${cfi(p, i, l)}",
            i to l,
            Cfi.find(cfi(p, i, l), p),
        )
    }

    @Test
    fun roundTripEveryLetter() {
        val p = read(nested)
        for ((i, q) in p.withIndex()) for (l in 0 until q.text.length) assertEquals(
            "$i:$l ${cfi(p, i, l)}",
            i to l,
            Cfi.find(cfi(p, i, l), p),
        )
    }

    @Test
    fun roundTripPre() {
        val p = read(doc("<pre>first line\nsecond line\nthird line</pre>"))
        for ((i, q) in p.withIndex()) for (l in 0 until q.text.length step 7) assertEquals(
            "$i:$l",
            i to l,
            Cfi.find(cfi(p, i, l), p),
        )
    }

    @Test
    fun plainPath() = assertEquals("epubcfi(/6/4!/4/2/1:4)", cfi(read(doc("<p>one two</p>")), 0, 4))

    // Other readers count letters in the file as it is, with all its spaces and line breaks.
    @Test
    fun hardWrappedSource() {
        val p = read(doc("<p>one\n    two</p>"))
        assertEquals("epubcfi(/6/4!/4/2/1:8)", cfi(p, 0, 4))
    }

    @Test
    fun hardWrappedFromOtherReader() =
        assertEquals(0 to 4, Cfi.find("epubcfi(/6/4!/4/2/1:8)", read(doc("<p>one\n    two</p>"))))

    @Test
    fun spaceBeforeInlineTag() {
        val p = read(doc("<p>a <b>bold</b></p>"))
        assertEquals("epubcfi(/6/4!/4/2/2/1:0)", cfi(p, 0, 2))
    }

    @Test
    fun range() {
        val p = read(nested)
        for ((a, b) in
            listOf(
                (1 to 2) to (1 to 9),
                (1 to 6) to (1 to 30),
                (0 to 4) to (3 to 8),
                (2 to 0) to (4 to 5),
            )) {
            val r = Cfi.range(1, p, a.first, a.second, b.first, b.second)
            assertEquals(r, a to b, Cfi.ends(r, p))
            assertEquals(1, Cfi.spine(r))
            assertEquals(a, Cfi.find(r, p))
        }
    }

    @Test
    fun spine() {
        assertEquals(6, Cfi.spine("epubcfi(/6/14!/4/10/1:32)"))
        assertEquals(6, Cfi.spine("epubcfi(/6/14[ch7]!/4[body01]/10/1:32)"))
        assertEquals(6, Cfi.spine("epubcfi(/6/14!/4/10,/1:2,/1:9)"))
        assertNull(Cfi.spine(""))
        assertNull(Cfi.spine("junk"))
    }

    private val two = doc("<p>alpha</p><p><em>beta gamma</em></p><p>delta</p>")

    @Test
    fun idAssertions() =
        assertEquals(1 to 3, Cfi.find("epubcfi(/6/4[c.1]!/4[b/2]/4[p:9]/2/1:3[x;s=a])", read(two)))

    @Test
    fun elementWithoutLetter() = assertEquals(1 to 0, Cfi.find("epubcfi(/6/4!/4/4)", read(two)))

    @Test
    fun elementWithoutLetterLast() = assertEquals(2 to 0, Cfi.find("epubcfi(/6/4!/4/6)", read(two)))

    @Test
    fun indentedTextFirstLetter() =
        assertEquals(
            1 to 0,
            Cfi.find("epubcfi(/6/4!/4/4/1:0)", read(doc("<p>alpha</p><p>\n   beta</p>"))),
        )
}
