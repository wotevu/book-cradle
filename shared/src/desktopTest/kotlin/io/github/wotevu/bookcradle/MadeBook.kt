package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.Book
import io.github.wotevu.bookcradle.core.Contents
import io.github.wotevu.bookcradle.core.Library
import io.github.wotevu.bookcradle.core.Session
import io.github.wotevu.bookcradle.core.Source
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint

/** An invented book of a few chapters, as a server would give it out. */
object MadeBook {
    private val lines =
        listOf(
            "The lamps along the harbor went out one by one, as if someone were walking past them with a wet thumb.",
            "“Did you see that?” Mira asked. She did not lower her voice, because nobody ever came here after the tenth bell.",
            "Teo shook his head. “I saw the dark. It is not the same thing.”",
            "They climbed the stairs of the old tower, ninety-nine of them, and at the top the great lantern was cold. Mr. Alder had kept it burning for forty years; now the glass was clean, the oil was full, and the wick had been cut with something very sharp.",
            "“Clockwork,” Teo said, and he held up a tiny brass wheel between two fingers.",
            "Somewhere below them, a door that had been locked since the winter of the flood began to open.",
        )
    private val names = listOf("The Cold Lantern", "Brass and Rain", "What the Tide Kept")

    /** Chapter 1 has a map and a small ornament in a line. */
    private fun chapter(i: Int) =
        "<html><head><link rel=\"stylesheet\" href=\"../s.css\"/></head><body>" +
            "<h2 id=\"c$i\">Chapter ${i + 1}: ${names[i % 3]}</h2>" +
            (if (i == 1)
                "<p><img src=\"../img/map.png\"/></p><p>A line with <img src=\"../img/dot.png\"/> in it, and then some more words that go on to the next line of the page.</p>"
            else "") +
            List(24) { k ->
                    val t = lines[(k + i) % lines.size]
                    when (k) {
                        1 -> "<p>$t<a href=\"notes.xhtml#n1\"><sup>1</sup></a></p>"
                        2 ->
                            "<p>${t.replace("dark", "<i>dark</i>").replace("head", "<b>head</b>")}</p>"
                        3 -> "<p class=\"letter\">$t</p>"
                        4 -> "<p><span class=\"big\">${t.take(2)}</span>${t.drop(2)}</p>"
                        else -> "<p>$t</p>"
                    }
                }
                .joinToString("") +
            "</body></html>"

    private const val CSS =
        "p{text-indent:1.5em}h2{text-align:center;font-size:1.4em}.letter{margin-left:2em;text-indent:-1em}.big{font-size:2em}"

    private fun picture(w: Int, h: Int): ByteArray {
        val b = Bitmap().apply { allocN32Pixels(w, h) }
        Canvas(b).apply {
            clear(0xFF35506B.toInt())
            drawCircle(w * .4f, h * .4f, w * .25f, Paint().apply { color = 0xFFE0B15A.toInt() })
        }
        return Image.makeFromBitmap(b).encodeToData(EncodedImageFormat.PNG)!!.bytes
    }

    private val source =
        object : Source {
            override suspend fun contents(id: Long) = contents

            override suspend fun file(id: Long, path: String): ByteArray =
                when {
                    path.endsWith(".css") -> CSS.encodeToByteArray()
                    path.endsWith("map.png") -> picture(900, 500)
                    path.endsWith(".png") -> picture(14, 14)
                    path.contains("notes") ->
                        "<html><body><p id=\"n1\">A bell tower in the old quarter.</p></body></html>"
                            .encodeToByteArray()
                    else -> chapter(path.filter { it.isDigit() }.toInt()).encodeToByteArray()
                }

            override suspend fun savePlace(book: Book, cfi: String, href: String, percent: Float) {}
        }

    private fun file(href: String, type: String, size: Int) =
        JSONObject().put("href", href).put("mediaType", type).put("size", size)

    private val pages = List(6) { "t/c$it.xhtml" } + "t/notes.xhtml"
    val contents =
        Contents(
            JSONObject()
                .put(
                    "manifest",
                    JSONArray(
                        pages.map {
                            file(it, "application/xhtml+xml", if ('n' in it) 90 else 5000)
                        } +
                            file("s.css", "text/css", 40) +
                            file("img/map.png", "image/png", 4000) +
                            file("img/dot.png", "image/png", 90)
                    ),
                )
                .put(
                    "spine",
                    JSONArray(pages.map { JSONObject().put("href", it).put("linear", true) }),
                )
                .put(
                    "toc",
                    JSONObject()
                        .put(
                            "children",
                            JSONArray(
                                List(6) {
                                    JSONObject()
                                        .put("label", "Chapter ${it + 1}: ${names[it % 3]}")
                                        .put("href", "t/c$it.xhtml")
                                }
                            ),
                        ),
                )
        )

    fun session() = Session(Library.books.first { it.percent == 0f }, contents, source)
}
