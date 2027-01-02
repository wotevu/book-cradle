package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** The advanced search without a server. */
class OwnFacetsTest {
    private fun book(id: Int, details: String, more: String = "") =
        Book(
            JSONObject(
                """{"id":$id,"metadata":{$details},"primaryFile":{"bookType":"EPUB","fileSizeKb":${id * 1000}}$more}"""
            )
        )

    private val books =
        listOf(
            book(
                1,
                """"title":"A","authors":["Ada Made"],"categories":["Fantasy","Isekai"],"language":"en-US","publishedDate":"2019-03-01","pageCount":300""",
                ""","readStatus":"READ"""",
            ),
            book(
                2,
                """"title":"B","authors":["Ada Made","Bo"],"categories":["fantasy"],"tags":["Long"],"language":"en","publishedDate":"2021"""",
            ),
            book(3, """"title":"C","authors":["Cy"],"categories":["Isekai"],"pageCount":120"""),
            book(4, """"title":"D""""),
        )
    private val f = OwnFacets { books }

    private fun found(vararg p: Pair<String, Picks>) = runBlocking { f.matching(mapOf(*p)) }

    private fun values(key: String, vararg p: Pair<String, Picks>, search: String = "") =
        runBlocking {
            f.values(key, mapOf(*p), search).values.map { it.value to it.count }
        }

    @Test
    fun onlyFiltersThatSaySomething() = runBlocking {
        val keys = f.facets(emptyMap()).map { it.key }
        assertEquals(
            listOf(
                "read_status",
                "genre",
                "tag",
                "author",
                "file_type",
                "language",
                "published_year",
                "page_count",
                "file_size",
            ),
            keys,
        )
        // Among the books of Cy nobody has a tag.
        val cy = mapOf("author" to Picks(include = listOf("Cy")))
        assertTrue("tag" !in f.facets(cy).map { it.key })
    }

    @Test
    fun includeExcludeAndAll() {
        assertEquals(setOf(1L, 2L), found("genre" to Picks(include = listOf("Fantasy"))))
        assertEquals(setOf(1L, 2L, 3L), found("genre" to Picks(listOf("Fantasy", "Isekai"))))
        assertEquals(setOf(1L), found("genre" to Picks(listOf("Fantasy", "Isekai"), all = true)))
        assertEquals(setOf(2L, 4L), found("genre" to Picks(exclude = listOf("Isekai"))))
        assertEquals(
            setOf(2L),
            found(
                "genre" to Picks(include = listOf("Fantasy")),
                "read_status" to Picks(exclude = listOf("READ")),
            ),
        )
        assertEquals(setOf(1L, 2L), found("language" to Picks(include = listOf("en"))))
    }

    @Test
    fun ranges() {
        assertEquals(setOf(1L), found("page_count" to Picks(from = 200)))
        assertEquals(setOf(3L), found("page_count" to Picks(to = 200)))
        assertEquals(setOf(1L, 2L), found("published_year" to Picks(from = 2019, to = 2021)))
        assertEquals(setOf(2L, 3L), found("file_size" to Picks(from = 1500, to = 3000)))
        val p = runBlocking { f.values("page_count", emptyMap()) }
        assertEquals(120.0 to 300.0, p.min to p.max)
    }

    @Test
    fun theCountsFollowTheOtherFilters() {
        assertEquals(listOf("Fantasy" to 2, "Isekai" to 2), values("genre"))
        // Its own choice does not take the other values away, a choice elsewhere does.
        val fantasy = "genre" to Picks(include = listOf("Fantasy"))
        assertEquals(listOf("Fantasy" to 2, "Isekai" to 2), values("genre", fantasy))
        assertEquals(listOf("Ada Made" to 2, "Bo" to 1), values("author", fantasy))
        assertEquals(listOf("Bo" to 1), values("author", search = "bo"))
    }

    @Test
    fun manyValuesComeInPages() = runBlocking {
        val many = OwnFacets {
            List(250) { book(it + 1, """"title":"x","authors":["Author ${it + 1}"]""") }
        }
        val first = many.values("author", emptyMap())
        assertTrue(first.more && first.searches && first.values.size == VALUES)
        assertEquals(50, many.values("author", emptyMap(), page = 2).values.size)
        assertEquals(1, many.values("author", emptyMap(), "Author 222").values.size)
    }

    /** Without a server a book has no status; its place says as much. */
    @Test
    fun theStatusOfAFile() {
        fun file(id: Int, percent: Float) =
            book(id, """"title":"x"""").also { it.percent = percent }
        val own = OwnFacets { listOf(file(-1, 0f), file(-2, 30f), file(-3, 100f)) }
        fun of(s: String) = runBlocking {
            own.matching(mapOf("read_status" to Picks(include = listOf(s))))
        }
        assertEquals(
            listOf(setOf(-1L), setOf(-2L), setOf(-3L)),
            listOf("UNREAD", "READING", "READ").map(::of),
        )
    }
}
