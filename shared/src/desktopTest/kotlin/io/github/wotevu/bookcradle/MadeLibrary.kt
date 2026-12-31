package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.BookRow
import io.github.wotevu.bookcradle.core.Db
import io.github.wotevu.bookcradle.core.Library
import io.github.wotevu.bookcradle.core.ShelfRow
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.time.two

/** Invented books, as a server would list them. */
object MadeLibrary {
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

    private fun book(i: Int): JSONObject {
        val file = JSONObject().put("id", 500 + i).put("bookType", "EPUB").put("fileSizeKb", 6287)
        val about =
            JSONObject()
                .put("title", names[i])
                .put("authors", JSONArray(listOf(people[i % 4])))
                .put("description", "<p>A made-up story about ${names[i].lowercase()}.</p>")
        if (i % 3 == 0)
            about.put("seriesName", "Tales of the Harbor").put("seriesNumber", i / 3 + 1)
        val b =
            JSONObject()
                .put("id", 100 + i)
                .put("title", names[i])
                .put("libraryName", if (i % 4 == 3) "Fanfiction" else "Novels")
                .put("addedOn", "2026-12-${two(1 + i)}T10:00:00Z")
                .put("readStatus", if (i < 4) "READING" else "UNSET")
                .put("shelves", JSONArray(emptyList<Any>()))
                .put("primaryFile", file.put("fileName", "${names[i]}.epub"))
                .put("metadata", about)
        if (i < 4) {
            b.put("lastReadTime", "2026-12-${two(28 - i)}T20:00:00Z")
            b.put(
                "epubProgress",
                JSONObject().put("percentage", 4.7 + i * 21).put("cfi", "").put("href", ""),
            )
        }
        return b
    }

    suspend fun put() {
        val books = Library.read(JSONArray(names.indices.map(::book)).toString())
        Db.write {
            it.noBooks()
            it.addBooks(books.mapIndexed { i, b -> BookRow.of(b, i) })
            it.noShelves()
            it.addShelves(listOf(ShelfRow(0, "Favorites", 2)))
        }
        Library.open()
    }
}
