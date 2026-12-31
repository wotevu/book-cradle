package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.library.Shelf
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ShelfTest {
    @Before
    fun clean() {
        S.store.clear()
    }

    private fun book(
        id: Int,
        title: String,
        author: String = "",
        series: String = "",
        number: Double? = null,
        added: String = "2026-01-01",
        read: String = "",
        status: String = "",
        rating: Int = 0,
    ): Book {
        val m =
            JSONObject()
                .put("title", title)
                .put("authors", JSONArray(listOf(author).filter { it.isNotEmpty() }))
                .put("seriesName", series)
        number?.let { m.put("seriesNumber", it) }
        val o =
            JSONObject()
                .put("id", id)
                .put("metadata", m)
                .put("addedOn", "${added}T00:00:00Z")
                .put("libraryName", "Novels")
                .put("personalRating", rating)
        if (read.isNotEmpty()) o.put("lastReadTime", "${read}T00:00:00Z")
        if (status.isNotEmpty()) o.put("readStatus", status)
        return Book(o)
    }

    private val all =
        listOf(
            book(1, "The Zebra", "beth Ray", "Moon", 10.0, "2026-03-01", rating = 9),
            book(
                2,
                "apple",
                "Carl Dun",
                "Moon",
                2.0,
                "2026-01-01",
                read = "2026-05-01",
                status = "READING",
                rating = 10,
            ),
            book(
                3,
                "A Mango",
                "Abe Low",
                "Moon",
                1.5,
                "2026-02-01",
                read = "2026-06-01",
                status = "READ",
                rating = 1,
            ),
            book(4, "Kiwi", "", "Moon", null, "2026-04-01"),
        )

    private fun ids(group: String = "all", find: String = "") =
        Shelf.books(group, find, all).map { it.id.toInt() }

    private fun by(n: Int) = run {
        S.shelfSort.set(n)
        ids()
    }

    @Test
    fun sorts() {
        assertEquals(listOf(2, 4, 3, 1), by(0))
        assertEquals(listOf(3, 1, 2, 4), by(1))
        assertEquals(listOf(4, 1, 3, 2), by(2))
        assertEquals(listOf(3, 2, 4, 1), by(4))
        S.shelfSort.set(0)
        S.shelfReverse.set(true)
        assertEquals(listOf(1, 3, 4, 2), ids())
    }

    @Test fun seriesByNumber() = assertEquals(listOf(3, 2, 1, 4), ids("series:Moon"))

    @Test
    fun filters() {
        S.shelfFinished.set(false)
        assertEquals(setOf(1, 2, 4), ids().toSet())
        S.shelfUnread.set(false)
        assertEquals(listOf(2), ids())
    }

    @Test
    fun pinnedFirst() {
        S.shelfSort.set(0)
        Shelf.pin(all[0], true)
        assertEquals(listOf(1, 2, 4, 3), ids())
        S.shelfReverse.set(true)
        assertEquals(1, ids().first())
        Shelf.pin(all[0], false)
        assertFalse(Shelf.pinned(all[0]))
    }

    @Test
    fun search() {
        assertEquals(listOf(1), ids(find = "  ZEB ray "))
        assertEquals(emptyList<Int>(), ids(find = "zebra carl"))
        assertEquals(4, ids(find = "moon").size)
        assertEquals(emptyList<Int>(), ids("author:Abe Low", "kiwi"))
    }

    @Test
    fun groups() {
        assertEquals(
            listOf("Abe Low" to 1, "beth Ray" to 1, "Carl Dun" to 1),
            Shelf.groups(Shelf.Kind.AUTHORS, all),
        )
        assertEquals(listOf("5" to 2, "1" to 1, "0" to 1), Shelf.groups(Shelf.Kind.RATINGS, all))
        assertEquals(setOf(1, 2), ids("rating:5").toSet())
        assertEquals("★★★★★", Shelf.title("rating:5"))
        assertEquals("No rating", Shelf.title("rating:0"))
        assertEquals("Re: Moon", Shelf.title("series:Re: Moon"))
    }
}
