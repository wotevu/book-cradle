package io.github.wotevu.bookcradle

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/** A made-up library and a made-up novel. */
object Made {
    private val names =
        listOf(
            "The Lantern Keeper",
            "Clockwork Harbor",
            "A Map of Quiet Rivers",
            "The Ninth Apprentice",
            "Salt and Starlight",
            "The Weaver's Third Daughter",
            "Ashes of the Glass City",
            "Moonlit Ledger",
            "The Gardener of Ruins",
            "Paper Dragons",
            "An Inn at the End of Winter",
            "The Cartographer's Oath",
            "Thirteen Bells",
            "The Orchard Below",
        )
    private val people = listOf("Mira Holt", "Teo Brandt", "Ines Vale", "Jonah Reed")

    fun book(i: Int): JSONObject {
        val n = names[i % names.size]
        return JSONObject()
            .put("id", 100L + i)
            .put("title", n)
            .put("libraryName", if (i % 4 == 3) "Fanfiction" else "Novels")
            .put("addedOn", "2026-12-%02dT10:00:00Z".format(1 + i))
            .put(
                "lastReadTime",
                if (i < 5) "2026-12-%02dT20:00:00Z".format(28 - i) else JSONObject.NULL,
            )
            .put("readStatus", if (i == 4) "READ" else if (i < 4) "READING" else "UNSET")
            .put("personalRating", if (i % 3 == 0) 8 else JSONObject.NULL)
            .put(
                "shelves",
                JSONArray(
                    if (i in listOf(1, 6, 8))
                        listOf(JSONObject().put("id", 1).put("name", "Favorites"))
                    else if (i == 2) listOf(JSONObject().put("id", 2).put("name", "Reading"))
                    else emptyList<Any>()
                ),
            )
            .put(
                "epubProgress",
                if (i < 4)
                    JSONObject().put("percentage", 4.7 + i * 21).put("cfi", "").put("href", "")
                else JSONObject.NULL,
            )
            .put(
                "primaryFile",
                JSONObject()
                    .put("id", 500 + i)
                    .put("bookType", "EPUB")
                    .put("fileName", "$n.epub")
                    .put("fileSizeKb", 6287),
            )
            .put(
                "metadata",
                JSONObject()
                    .put("title", n)
                    .put("authors", JSONArray(listOf(people[i % 4])))
                    .put("seriesName", if (i % 5 == 0) "Tales of the Harbor" else JSONObject.NULL)
                    .put("seriesNumber", if (i % 5 == 0) 1 + i / 5 else JSONObject.NULL)
                    .put(
                        "description",
                        "<p>When the lamps along the harbor go out one by one, the youngest keeper has to find out who is taking the light, and why.</p>",
                    )
                    .put(
                        "tags",
                        JSONArray(listOf("Magic", if (i % 2 == 0) "Slow Burn" else "Academy")),
                    )
                    .put("categories", JSONArray(listOf("Fantasy", "Adventure")))
                    .put("publisher", "Harbor Press")
                    .put("titleLocked", i == 0)
                    .put("language", "en")
                    .put("pageCount", 312),
            )
    }

    fun books(n: Int = 14) = List(n) { Book(book(it)) }

    private val lines =
        listOf(
            "The lamps along the harbor went out one by one, as if someone were walking past them with a wet thumb.",
            "“Did you see that?” Mira asked. She did not lower her voice, because nobody ever came here after the tenth bell.",
            "Teo shook his head. “I saw the dark. It is not the same thing.”",
            "They climbed the stairs of the old tower, ninety-nine of them, and at the top the great lantern was cold. Mr. Alder had kept it burning for forty years; now the glass was clean, the oil was full, and the wick had been cut with something very sharp.",
            "“Clockwork,” Teo said, and he held up a tiny brass wheel between two fingers.",
            "Somewhere below them, a door that had been locked since the winter of the flood began to open.",
        )

    fun chapter(i: Int, paragraphs: Int = 24): String =
        "<html><head><title>x</title><link rel=\"stylesheet\" href=\"../s.css\"/></head><body><h2 id=\"c$i\">Chapter ${i + 1}: ${listOf("The Cold Lantern", "Brass and Rain", "What the Tide Kept")[i % 3]}</h2>" +
            (if (i == 1) "<p><img src=\"../img/map.png\" alt=\"map\"/></p>" else "") +
            List(paragraphs) { k ->
                    "<p>${lines[(k + i) % lines.size].let { if (k == 2) it.replace("dark", "<i>dark</i>") else it }}${if (k == 1) "<a href=\"notes.xhtml#n1\"><sup>1</sup></a>" else ""}</p>"
                }
                .joinToString("") +
            "</body></html>"

    val source =
        object : Source {
            override suspend fun contents(id: Long) = contents

            override suspend fun file(id: Long, path: String): ByteArray =
                when {
                    path.endsWith(".css") ->
                        "p{text-indent:1.5em}h2{text-align:center}".toByteArray()
                    path.endsWith(".png") -> picture(0)
                    path.contains("notes") ->
                        "<html><body><p id=\"n1\">A bell tower in the old quarter.</p></body></html>"
                            .toByteArray()
                    else -> chapter(path.filter { it.isDigit() }.toInt()).toByteArray()
                }

            override suspend fun savePlace(book: Book, cfi: String, href: String, percent: Float) {}
        }
    val contents =
        Contents(
            JSONObject()
                .put(
                    "manifest",
                    JSONArray(
                        List(12) {
                            JSONObject()
                                .put("href", "t/c$it.xhtml")
                                .put("mediaType", "application/xhtml+xml")
                                .put("size", 9000)
                        } +
                            JSONObject()
                                .put("href", "s.css")
                                .put("mediaType", "text/css")
                                .put("size", 40) +
                            JSONObject()
                                .put("href", "img/map.png")
                                .put("mediaType", "image/png")
                                .put("size", 4000) +
                            JSONObject()
                                .put("href", "t/notes.xhtml")
                                .put("mediaType", "application/xhtml+xml")
                                .put("size", 90)
                    ),
                )
                .put(
                    "spine",
                    JSONArray(
                        List(12) { JSONObject().put("href", "t/c$it.xhtml").put("linear", true) } +
                            JSONObject().put("href", "t/notes.xhtml").put("linear", true)
                    ),
                )
                .put(
                    "toc",
                    JSONObject()
                        .put(
                            "children",
                            JSONArray(
                                List(12) {
                                    JSONObject()
                                        .put(
                                            "label",
                                            "Chapter ${it + 1}: ${listOf("The Cold Lantern", "Brass and Rain", "What the Tide Kept")[it % 3]}",
                                        )
                                        .put("href", "t/c$it.xhtml")
                                }
                            ),
                        ),
                )
        )

    fun picture(i: Int): ByteArray {
        val b = Bitmap.createBitmap(300, 440, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val h = (i * 47) % 360f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader =
            LinearGradient(
                0f,
                0f,
                200f,
                440f,
                Color.HSVToColor(floatArrayOf(h, .6f, .8f)),
                Color.HSVToColor(floatArrayOf((h + 60) % 360, .7f, .25f)),
                Shader.TileMode.CLAMP,
            )
        c.drawRect(0f, 0f, 300f, 440f, p)
        p.shader = null
        p.color = 0x66FFFFFF
        c.drawCircle(80f + i * 13 % 140, 130f, 60f, p)
        p.color = Color.WHITE
        p.textSize = 30f
        names[i % names.size].split(' ').chunked(2).forEachIndexed { k, w ->
            c.drawText(w.joinToString(" "), 24f, 300f + k * 36, p)
        }
        return ByteArrayOutputStream()
            .also { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
            .toByteArray()
    }

    fun save(b: Bitmap, name: String) {
        val f = File(System.getProperty("bookcradle.pictures") ?: "build/pictures")
        f.mkdirs()
        File(f, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
}
