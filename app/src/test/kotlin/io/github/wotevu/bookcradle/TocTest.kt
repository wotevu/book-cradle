package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.Contents
import io.github.wotevu.bookcradle.core.Toc
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TocTest {
    private val place = mapOf("t/a.xhtml" to 0, "t/b.xhtml" to 1, "t/c.xhtml" to 2)
    private val ncx =
        """<?xml version='1.0'?><ncx xmlns="http://www.daisy.org/z3986/2005/ncx/"><docTitle><text>Made Up</text></docTitle><navMap>
        <navPoint id="1"><navLabel><text>Cover</text></navLabel><content src="t/a.xhtml"/></navPoint>
        <navPoint id="2"><navLabel><text>Chapter 1 A &amp; B</text></navLabel><content src="t/b.xhtml"/>
            <navPoint id="3"><navLabel><text> Part
              two </text></navLabel><content src="t/b.xhtml#p2"/></navPoint></navPoint>
        <navPoint id="4"><navLabel><text>Not in the book</text></navLabel><content src="t/zz.xhtml"/></navPoint>
        <ncx:navPoint xmlns:ncx="x" id="5"><ncx:navLabel><ncx:text>Chapter 2</ncx:text></ncx:navLabel><ncx:content src="t/c.xhtml"/></ncx:navPoint></navMap></ncx>"""
    private val nav =
        """<html><body><nav epub:type="landmarks"><ol><li><a href="a.xhtml">Start</a></li></ol></nav>
        <nav epub:type="toc" id="toc"><h1>Contents</h1><ol><li><a href="a.xhtml">Cover</a></li><li><a href="b.xhtml"><span>Chapter</span> 1</a><ol><li><a href="b.xhtml#p2">Part two</a></li></ol></li><li><a href="c.xhtml">Chapter 2</a></li></ol></nav></body></html>"""

    @Test
    fun ncx() {
        val t = Toc.parse(ncx, "toc.ncx", place)
        assertEquals(
            listOf("Cover", "Chapter 1 A & B", "Part two", "Chapter 2"),
            t.map { it.title },
        )
        assertEquals(listOf(0, 0, 1, 0), t.map { it.level })
        assertEquals(listOf(0, 1, 1, 2), t.map { it.spine })
        assertEquals("t/b.xhtml#p2", t[2].href)
    }

    @Test
    fun navPage() {
        val t = Toc.parse(nav, "t/nav.xhtml", place)
        assertEquals(listOf("Cover", "Chapter 1", "Part two", "Chapter 2"), t.map { it.title })
        assertEquals(listOf(0, 0, 1, 0), t.map { it.level })
        assertEquals(listOf(0, 1, 1, 2), t.map { it.spine })
    }

    @Test
    fun ownListWinsOverTheServers() {
        val info =
            JSONObject()
                .put(
                    "manifest",
                    JSONArray(
                        place.keys.map {
                            JSONObject()
                                .put("href", it)
                                .put("mediaType", "application/xhtml+xml")
                                .put("size", 10)
                        }
                    ),
                )
                .put("spine", JSONArray(place.keys.map { JSONObject().put("href", it) }))
                .put(
                    "toc",
                    JSONObject()
                        .put(
                            "children",
                            JSONArray(
                                place.keys.map {
                                    JSONObject().put("label", "Unknown").put("href", it)
                                }
                            ),
                        ),
                )
        assertEquals(listOf("Unknown", "Unknown", "Unknown"), Contents(info).toc.map { it.title })
        assertEquals("Chapter 1 A & B", Contents(info, ncx, "toc.ncx").toc[1].title)
        assertEquals("Unknown", Contents(info, "<broken", "toc.ncx").toc[0].title)
    }
}
