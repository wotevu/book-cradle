package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.page.usualGap
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

fun doc(body: String, head: String = "") =
    "<?xml version=\"1.0\"?><!DOCTYPE html><html><head><title>Made Up</title>$head</head><body>$body</body></html>"

fun read(html: String, footnotes: Boolean = true) =
    Markup(html, "text/c1.xhtml", Css(), Follow.everything, footnotes).read()

@RunWith(RobolectricTestRunner::class)
class MarkupTest {
    private fun texts(body: String) = read(doc(body)).map { it.text.toString() }

    @Test
    fun paragraphsAndHeadings() {
        val p =
            read(
                doc(
                    "<h2>Title</h2><div><div><span>One </span><em>two</em></div> three</div><p>four</p>"
                )
            )
        assertEquals(listOf("Title", "One two", "three", "four"), p.map { it.text.toString() })
        assertEquals(listOf(2, 0, 0, 0), p.map { it.heading })
        val s = p[1].text.spans.single()
        assertEquals(Format.Face(bold = false, italic = true), s.format)
        assertEquals("two", p[1].text.substring(s.from, s.to))
    }

    @Test
    fun usualGapIsTheReaders() {
        val p =
            read(
                doc(
                    "<h2>T</h2>" +
                        "<p style=\"margin:0 0 18pt\">a</p>".repeat(5) +
                        "<p style=\"margin:36pt 0 18pt\">scene</p>"
                )
            )
        val (top, bottom) = usualGap(p)
        assertEquals(0f, top, .01f)
        assertTrue(bottom > 1f)
        assertEquals(p[1].look.bottom, bottom, .01f)
        assertTrue(p.last().look.top > 2f)
        assertEquals(
            0f to 0f,
            usualGap(read(doc("<p>a</p><p>b</p><p style=\"margin-bottom:2em\">c</p>"))),
        )
    }

    @Test
    fun entities() =
        assertEquals(
            listOf("a & b’s \u00A0c < d — ’ &unknown; & e"),
            texts("<p>a &amp; b&#8217;s &nbsp;c &lt; d &mdash; &#x2019; &unknown; & e</p>"),
        )

    /** Older books use the numbers of Windows for these signs. */
    @Test
    fun entitiesOfWindows() {
        assertEquals("“Don’t” – €", unescape("&#147;Don&#146;t&#x94; &#150; &#128;"))
        assertEquals("Don’t", plainLine("<b>Don&#146;t</b>"))
    }

    @Test
    fun nbspSpacer() {
        val p = read(doc("<p>a</p><p>&nbsp;</p><p>b</p>"))
        assertEquals(3, p.size)
        assertTrue(p[1].blank)
    }

    @Test
    fun breaks() {
        assertEquals(listOf("a", "b", "c"), texts("<p>a<br/>b<br>c</p>"))
        assertEquals(listOf("a", "", "b"), texts("<p>a<br/><br/>b</p>"))
    }

    @Test
    fun lists() =
        assertEquals(
            listOf("1. a", "2. b", "• c", "• d"),
            texts("<ol><li>a<li>b</ol><ul>\n <li><p>c</p></li>\n <li>d</li></ul>").filter {
                it.isNotBlank()
            },
        )

    @Test
    fun pictures() {
        val p =
            read(
                doc(
                    "<p><img src=\"../img/a%20b.png\" alt=\"x\"/></p><svg><title>no</title><image xlink:href=\"../img/c.jpg\"/></svg>"
                )
            )
        assertTrue(p.all { it.picture })
        assertEquals(
            listOf("img/a b.png", "img/c.jpg"),
            p.flatMap { q -> q.text.spans.map { (it.format as Format.Picture).href } },
        )
    }

    @Test
    fun linksAndFootnotes() {
        val body =
            "<p>See<a id=\"back\" href=\"#fn1\">1</a> <a href=\"c2.xhtml#x\">next</a> <a href=\"https://example.invalid/a\">web</a></p><aside epub:type=\"footnote\" id=\"fn1\"><p>Note.</p></aside>"
        val p = read(doc(body))
        assertEquals(
            listOf("text/c1.xhtml#fn1", "text/c2.xhtml#x", "https://example.invalid/a"),
            p[0].text.spans.mapNotNull { (it.format as? Format.Link)?.href },
        )
        assertTrue("back" to 3 in p[0].ids)
        assertTrue("fn1" to 0 in p[1].ids)
        assertEquals("Note.", p[1].text.toString())
        assertEquals(1, read(doc(body), footnotes = false).size)
    }

    @Test
    fun whitespace() =
        assertEquals(listOf("a b c d"), texts("\n  <p>\n\t a  <b> b </b>\r\n c<i> </i>d  </p>\n  "))

    @Test
    fun nothingHiddenShown() {
        val p =
            read(
                doc(
                        "<p>a<script>var x = '<p>bad</p>';</script><style>p{color:red}</style>b</p><p hidden=\"\">bad</p><p style=\"display:none\">bad</p><template>bad</template>",
                        "<style>.z{display:none}</style><script>bad()</script>bad<meta charset=\"utf-8\">",
                    )
                    .replace("</body>", "<p class=\"z\">bad</p></body>")
            )
        assertEquals(listOf("ab"), p.map { it.text.toString() })
    }

    @Test
    fun untidy() {
        assertEquals(
            listOf("one", "two", "three"),
            texts("<p>one<p>two</i></span></p></p></div><p>three"),
        )
        assertEquals(listOf("1 < 2"), texts("<p>1 < 2</p>"))
    }

    @Test
    fun brokenNeverCrashes() {
        val s =
            doc(
                "<p class='a' id=\"b\">x &amp; &#x41; <!-- c --> <![CDATA[d]]> <br/> <a href=y>z</a></p><script>s</script><style>p{</style>",
                "<style>a{b:c}</style>",
            )
        val crashes = LinkedHashMap<String, String>() // where it broke -> first input that did it
        fun attempt(x: String) {
            try {
                read(x)
            } catch (e: Exception) {
                crashes.putIfAbsent(
                    "${e.javaClass.simpleName} ${e.stackTrace.firstOrNull { "bookcradle" in it.className }}",
                    x.takeLast(40),
                )
            }
        }
        for (i in 0..s.length) {
            attempt(s.substring(0, i))
            attempt(s.substring(i))
        }
        val r = java.util.Random(1)
        val bits =
            listOf(
                "<",
                ">",
                "/",
                "p",
                " ",
                "=",
                "\"",
                "'",
                "&",
                ";",
                "#",
                "!",
                "-",
                "[",
                "a",
                "br",
                "style",
                "script",
            )
        repeat(3000) {
            attempt("<html><body>" + (1..40).joinToString("") { bits[r.nextInt(bits.size)] })
        }
        assertTrue(crashes.toString(), crashes.isEmpty())
    }
}
