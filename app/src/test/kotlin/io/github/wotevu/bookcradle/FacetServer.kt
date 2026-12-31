package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import okhttp3.HttpUrl

/**
 * The filters of a pretend Grimmory, by the rules of the real one: several values of one filter
 * mean any of them, "+" requires a value, "-" leaves it out, and different filters narrow each
 * other. "Aura" is a filter this app has never heard of.
 */
object FacetServer {
    private val titles =
        linkedMapOf(
            "author" to "Authors",
            "genre" to "Genre",
            "tag" to "Tags",
            "series" to "Series",
            "publisher" to "Publisher",
            "language" to "Language",
            "file_type" to "File Type",
            "page_count" to "Page Count",
            "library" to "Library",
            "shelf" to "Shelf",
            "read_status" to "Read Status",
            "aura" to "Aura",
        )
    private val searchable = setOf("author", "genre", "tag", "series", "publisher", "language")

    private fun list(o: JSONObject, key: String) =
        o.optJSONArray(key)?.let { a -> List(a.length()) { a.get(it) } } ?: emptyList()

    private fun values(b: JSONObject, key: String): List<String> {
        val m = b.getJSONObject("metadata")
        fun one(o: JSONObject, name: String) =
            listOfNotNull(o.opt(name)?.takeIf { it != JSONObject.NULL }?.toString())
        return when (key) {
            "author" -> list(m, "authors").map { "$it" }
            "genre" -> list(m, "categories").map { "$it" }
            "tag" -> list(m, "tags").map { "$it" }
            "series" -> one(m, "seriesName")
            "publisher",
            "language" -> one(m, key)
            "file_type" -> one(b.getJSONObject("primaryFile"), "bookType")
            "page_count" -> one(m, "pageCount")
            "library" -> one(b, "libraryId")
            "shelf" -> list(b, "shelves").map { "${(it as JSONObject).getLong("id")}" }
            "read_status" -> one(b, "readStatus")
            else -> one(m, key)
        }
    }

    private fun fits(b: JSONObject, key: String, value: String): Boolean {
        if (".." !in value) return values(b, key).any { it.equals(value, true) }
        val n = values(b, key).firstOrNull()?.toLong() ?: return false
        val (from, to) = value.split("..")
        return (from == "*" || n >= from.toLong()) && (to == "*" || n <= to.toLong())
    }

    private fun matching(books: Collection<JSONObject>, asked: List<String>, without: String?) =
        asked
            .map { it.substringBefore(':') to it.substringAfter(':') }
            .groupBy({ it.first }, { it.second })
            .filterKeys { it != without }
            .entries
            .fold(books.toList()) { l, (key, values) ->
                val name = key.trimStart('+', '-')
                require(name in titles) { "Unknown facet: $name" }
                l.filter { b ->
                    when (key[0]) {
                        '+' -> values.all { fits(b, name, it) }
                        '-' -> values.none { fits(b, name, it) }
                        else -> values.any { fits(b, name, it) }
                    }
                }
            }

    /** The answer to a question about filters; null if it is about something else. */
    fun answer(url: HttpUrl, books: Collection<JSONObject>): String? {
        val path = url.encodedPath
        val asked = url.queryParameterValues("facet").filterNotNull()
        // The real server splits a single value at its commas.
        require(asked.size != 1 || ',' !in asked[0])
        return when {
            path == "/api/v1/books/ids" ->
                JSONArray(matching(books, asked, null).map { it.getLong("id") }).toString()
            path == "/api/v1/books/facets" ->
                JSONObject()
                    .put("links", JSONArray())
                    .put(
                        "facets",
                        JSONArray(
                            listOf(group("sort", "sort", "Sort", true, JSONArray())) +
                                titles.map { (key, title) ->
                                    val some =
                                        matching(books, asked, key).any {
                                            values(it, key).isNotEmpty()
                                        }
                                    group("facet", key, title, some, JSONArray())
                                }
                        ),
                    )
                    .toString()
            path.startsWith("/api/v1/books/facets/") -> {
                val key = url.pathSegments.last()
                val term = url.queryParameter("search")
                require(term == null || key in searchable) { "Facet cannot be searched: $key" }
                val here = matching(books, asked, key)
                val size = url.queryParameter("size")!!.toInt()
                val page = url.queryParameter("page")!!.toInt()
                val all =
                    if (key == "page_count") emptyList()
                    else
                        here
                            .flatMap { values(it, key).distinct() }
                            .filter { term == null || it.contains(term, true) }
                            .groupingBy { it }
                            .eachCount()
                            .toList()
                            .sortedWith(compareBy({ -it.second }, { it.first }))
                val links =
                    all.drop(if (key in searchable) page * size else 0).take(size).map { (v, n) ->
                        JSONObject()
                            .put(
                                "rel",
                                if ("$key:$v" in asked) JSONArray(listOf("self", "facet"))
                                else "facet",
                            )
                            .put("title", v)
                            .put("value", v)
                            .put("properties", JSONObject().put("numberOfItems", n))
                    }
                val numbers = here.mapNotNull { values(it, key).firstOrNull()?.toIntOrNull() }
                val range =
                    if (key == "page_count" && numbers.isNotEmpty())
                        listOf(
                            JSONObject()
                                .put("rel", "facet")
                                .put("templated", true)
                                .put("title", "Page Count")
                                .put(
                                    "properties",
                                    JSONObject()
                                        .put("min", numbers.min())
                                        .put("max", numbers.max()),
                                )
                        )
                    else emptyList()
                val self = if (key in searchable) "$path?page=$page&size=$size" else path
                val next =
                    if (key in searchable && all.size > (page + 1) * size)
                        listOf(
                            JSONObject()
                                .put("rel", "next")
                                .put("href", "$path?page=${page + 1}&size=$size")
                        )
                    else emptyList()
                JSONObject()
                    .put(
                        "links",
                        JSONArray(listOf(JSONObject().put("rel", "self").put("href", self)) + next),
                    )
                    .put(
                        "facets",
                        JSONArray(
                            listOf(
                                group("facet", key, titles[key]!!, null, JSONArray(range + links))
                            )
                        ),
                    )
                    .toString()
            }
            else -> null
        }
    }

    private fun group(rel: String, key: String, title: String, some: Boolean?, links: JSONArray) =
        JSONObject()
            .put(
                "metadata",
                JSONObject()
                    .put("rel", rel)
                    .put("key", key)
                    .put("title", title)
                    .putOpt("hasItems", some),
            )
            .put("links", links)
}
