package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONException
import io.github.wotevu.bookcradle.json.JSONObject

/**
 * Who answers the questions of the advanced search: the server, or the device for its own books.
 */
interface Facets {
    /** The filters for which a matching book has a value. */
    suspend fun facets(filters: Map<String, Picks>): List<Facet>

    /** The values of one filter among the books that match the others, most frequent first. */
    suspend fun values(
        key: String,
        filters: Map<String, Picks>,
        search: String = "",
        page: Int = 0,
    ): FacetPage

    /** The books that match all [filters]. */
    suspend fun matching(filters: Map<String, Picks>): Set<Long>

    /** Names for values that are ids. */
    suspend fun names(key: String): Map<String, String> = emptyMap()
}

/**
 * The filters of the server's book list. The server says which filters there are, which values each
 * has and which books match, so new tags, and new kinds of filters, appear here without a change.
 */
class ServerFacets(private val api: Api) : Facets {
    override suspend fun facets(filters: Map<String, Picks>) = api.facets(filters)

    override suspend fun values(
        key: String,
        filters: Map<String, Picks>,
        search: String,
        page: Int,
    ) = api.facet(key, filters, search, page)

    override suspend fun matching(filters: Map<String, Picks>) = api.matching(filters)

    override suspend fun names(key: String) =
        when (key) {
            "shelf" -> api.shelfNames()
            "library" -> Library.books.associate { it.json.optString("libraryId") to it.library }
            else -> emptyMap()
        }
}

/** A filter. [key] is its name in requests, [title] what the server calls it. */
data class Facet(val key: String, val title: String)

/** A value of a filter, with the number of books that have it. */
data class FacetValue(val value: String, val count: Int)

/**
 * Values of a filter. [min] and [max]: the lowest and highest number, if a range can be asked for.
 * [searches]: the server can search in the values. [more]: there is another page.
 */
data class FacetPage(
    val values: List<FacetValue>,
    val min: Double?,
    val max: Double?,
    val searches: Boolean,
    val more: Boolean,
)

/**
 * What is chosen in one filter. [all]: a book needs every value of [include], not just one. [from]
 * and [to]: a range of numbers, open at a side that is null.
 */
data class Picks(
    val include: List<String> = emptyList(),
    val exclude: List<String> = emptyList(),
    val all: Boolean = false,
    val from: Long? = null,
    val to: Long? = null,
) {
    val ranged
        get() = from != null || to != null

    val count
        get() = include.size + exclude.size + if (ranged) 1 else 0

    val any
        get() = count > 0
}

/** The largest page of values the server sends. */
internal const val VALUES = 100

private const val TYPE = "file_type"

/**
 * Only books this app can open are counted and found, so some format is always asked for. More than
 * one parameter also keeps the server from splitting a single value at its commas.
 */
private fun asked(filters: Map<String, Picks>): String =
    ((if (filters[TYPE]?.include.isNullOrEmpty()) Book.READ.map { "$TYPE:$it" } else emptyList()) +
            filters.flatMap { (key, p) ->
                p.include.map { (if (p.all) "+" else "") + "$key:$it" } +
                    p.exclude.map { "-$key:$it" } +
                    if (p.ranged) listOf("$key:${p.from ?: "*"}..${p.to ?: "*"}") else emptyList()
            })
        .joinToString("&") { "facet=" + Api.encode(it) }

private fun JSONObject.rels(): List<String> =
    when (val r = opt("rel")) {
        is JSONArray -> List(r.length()) { r.optString(it) }
        null -> emptyList()
        else -> listOf(r.toString())
    }

/** The filters for which a matching book has a value, in the server's order. */
suspend fun Api.facets(filters: Map<String, Picks>): List<Facet> {
    needs(Needs.FILTERS)
    return (JSONObject(get("/api/v1/books/facets?${asked(filters)}")).optJSONArray("facets")
            ?: JSONArray())
        .objects()
        .mapNotNull { it.optJSONObject("metadata") }
        .filter { it.text("rel") == "facet" && it.optBoolean("hasItems", true) }
        .map { Facet(it.text("key"), it.text("title")) }
}

/** The values of one filter among the books that match the others, most frequent first. */
suspend fun Api.facet(
    key: String,
    filters: Map<String, Picks>,
    search: String = "",
    page: Int = 0,
): FacetPage {
    val o =
        JSONObject(
            get(
                "/api/v1/books/facets/${Api.encode(key)}?${asked(filters)}&page=$page&size=$VALUES" +
                    if (search.isBlank()) "" else "&search=${Api.encode(search.trim())}"
            )
        )
    val links = o.optJSONArray("links")?.objects().orEmpty()
    val values =
        o.optJSONArray("facets")?.optJSONObject(0)?.optJSONArray("links")?.objects().orEmpty()
    val range = values.firstOrNull { it.optBoolean("templated") }?.optJSONObject("properties")
    return FacetPage(
        values
            .filter { !it.optBoolean("templated") && !it.isNull("value") }
            .map {
                FacetValue(
                    it.getString("value"),
                    it.optJSONObject("properties")?.optInt("numberOfItems") ?: 0,
                )
            }
            .filter { key != TYPE || it.value in Book.READ },
        range?.number("min"),
        range?.number("max"),
        links.any { "page=" in it.text("href") },
        links.any { "next" in it.rels() },
    )
}

/** The books that match all [filters]. */
suspend fun Api.matching(filters: Map<String, Picks>): Set<Long> =
    JSONArray(get("/api/v1/books/ids?${asked(filters)}")).let { a ->
        List(a.length()) { a.getLong(it) }.toSet()
    }

/**
 * Names of the shelves by the value they have as a filter, including shelves that fill by rule. A
 * server without those still has the others.
 */
suspend fun Api.shelfNames(): Map<String, String> =
    shelves().associate { "${it.getLong("id")}" to it.text("name") } +
        try {
            JSONArray(get("/api/magic-shelves")).objects().associate {
                "magic:${it.getLong("id")}" to it.text("name")
            }
        } catch (_: ServerError) {
            emptyMap()
        } catch (_: JSONException) {
            emptyMap()
        }
