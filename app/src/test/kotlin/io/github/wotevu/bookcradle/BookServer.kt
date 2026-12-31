package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.Keep
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer

/**
 * A pretend Grimmory for the pages of a book: it keeps what it is told, and can refuse or fail at
 * any address. All books, people and reviews are made up.
 */
class BookServer {
    private val server = MockWebServer()
    val books =
        sortedMapOf<Long, JSONObject>().apply { for (i in 0..13) put(100L + i, Shown.book(i)) }
    val notes = CopyOnWriteArrayList<JSONObject>()
    /** "METHOD path?query body" of every request. */
    val asked = CopyOnWriteArrayList<String>()
    /** An answer other than 200 for a "METHOD path"; 0 is the usual. */
    @Volatile var fails: (String) -> Int = { 0 }
    /** Details this server does not change, whatever it is told. */
    @Volatile var stubborn = setOf<String>()
    @Volatile
    var rights: JSONObject =
        JSONObject()
            .put("canEditMetadata", true)
            .put("canBulkEditMetadata", true)
            .put("canDownload", true)
    @Volatile var sessions = JSONArray()
    @Volatile var marks = JSONArray()
    @Volatile var bookmarks = JSONArray()
    @Volatile var reviews = ""
    @Volatile var found = JSONArray()
    @Volatile var similarOn = true
    /** The sessions of each book; the same for every one unless a test says otherwise. */
    @Volatile var sessionsOf: (Long) -> JSONArray = { sessions }

    /**
     * Everything marked in all books, as the notebook of the server lists it: without places and
     * styles.
     */
    private fun notebook() =
        JSONArray(
            (0 until marks.length())
                .map { marks.getJSONObject(it) }
                .map { m ->
                    JSONObject()
                        .put("id", m.get("id"))
                        .put("type", m.optString("type", "HIGHLIGHT"))
                        .put("bookId", m.optLong("bookId", open))
                        .put("bookTitle", details(m.optLong("bookId", open)).getString("title"))
                        .put("text", m.get("text"))
                        .put("note", m.get("note"))
                        .put("color", m.get("color"))
                        .put("chapterTitle", m.get("chapterTitle"))
                        .put("createdAt", m.get("createdAt"))
                } +
                (0 until bookmarks.length())
                    .map { bookmarks.getJSONObject(it) }
                    .map { b ->
                        JSONObject()
                            .put("id", b.get("id"))
                            .put("type", "BOOKMARK")
                            .put("bookId", b.optLong("bookId", open))
                            .put("bookTitle", details(b.optLong("bookId", open)).getString("title"))
                            .put("text", b.get("title"))
                            .put("createdAt", b.get("createdAt"))
                    }
        )

    private fun without(l: JSONArray, id: Long) =
        JSONArray(
            (0 until l.length()).map { l.getJSONObject(it) }.filter { it.getLong("id") != id }
        )

    private fun change(l: JSONArray, id: Long, o: JSONObject) {
        for (i in 0 until l.length()) l.getJSONObject(i).let { m ->
            if (m.getLong("id") == id) for (k in o.keys()) m.put(k, o.get(k))
        }
    }

    private fun of(l: JSONArray, book: Long) =
        JSONArray(
            (0 until l.length())
                .map { l.getJSONObject(it) }
                .filter { it.optLong("bookId", open) == book }
        )

    val changes
        get() = asked.filter { !it.startsWith("GET") }

    val open = Shown.OPEN

    fun details(id: Long = open): JSONObject = books.getValue(id).getJSONObject("metadata")

    fun url(path: String) = "http://127.0.0.1:${server.port}$path"

    fun start() {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.url.encodedPath
                    val body = request.body?.utf8() ?: ""
                    val line = "${request.method} $path"
                    asked += line + (request.url.encodedQuery?.let { "?$it" } ?: "") + " " + body
                    fails(line).let {
                        if (it != 0)
                            return MockResponse.Builder()
                                .code(it)
                                .body("""{"message":"Not for you"}""")
                                .build()
                    }
                    if (path.endsWith(".png") || "/media/" in path)
                        return MockResponse.Builder()
                            .body(
                                Buffer()
                                    .write(
                                        Made.picture(
                                            (path.filter { it.isDigit() }.takeLast(2).toIntOrNull()
                                                ?: 0)
                                        )
                                    )
                            )
                            .build()
                    if (path.endsWith("/download"))
                        return MockResponse.Builder()
                            .body(
                                Buffer().write(MadeEpub.zip(MadeEpub.novel("Salt and Starlight")))
                            )
                            .build()
                    return MockResponse.Builder()
                        .body(synchronized(books) { answer(request.method, path, body) })
                        .build()
                }
            }
        server.start()
        Keep.server = "http://127.0.0.1:${server.port}"
    }

    fun close() = server.close()

    private fun answer(method: String, path: String, body: String): String {
        val id = Regex("/(\\d+)").find(path)?.groupValues?.get(1)?.toLong() ?: 0
        fun o() = JSONObject(body)
        fun ids(a: JSONArray) = List(a.length()) { a.getLong(it) }
        return when {
            path == "/api/v1/public-settings" -> "{}"
            path == "/api/v1/books" -> JSONArray(books.values).toString()
            path == "/api/v1/shelves" ->
                JSONArray(
                        listOf("Favorites", "Later", "Comfort reads").mapIndexed { i, n ->
                            JSONObject().put("id", i + 1).put("name", n)
                        }
                    )
                    .toString()
            path == "/api/v1/users/me" -> JSONObject().put("permissions", rights).toString()
            path == "/api/v1/settings" ->
                JSONObject().put("similarBookRecommendation", similarOn).toString()
            path == "/api/v1/metadata/providers" ->
                JSONArray(
                        listOf(
                                "GoodReads" to true,
                                "Google" to true,
                                "Hardcover" to true,
                                "Amazon" to true,
                                "Douban" to false,
                            )
                            .map { (n, on) -> JSONObject().put("name", n).put("enabled", on) }
                    )
                    .toString()
            path.endsWith("/recommendations") ->
                JSONArray(listOf(110L, 102L, 108L, 113L).map { books[it] }).toString()
            path.startsWith("/api/v1/reading-sessions/book") ->
                JSONObject()
                    .put("content", sessionsOf(id))
                    .put(
                        "page",
                        JSONObject()
                            .put("number", 0)
                            .put("totalPages", 1)
                            .put("totalElements", sessionsOf(id).length()),
                    )
                    .toString()
            path == "/api/v1/notebook/export" -> notebook().toString()
            path.startsWith("/api/v1/annotations/book") -> of(marks, id).toString()
            path.startsWith("/api/v1/bookmarks/book") -> of(bookmarks, id).toString()
            path.startsWith("/api/v1/annotations/") -> {
                if (method == "DELETE") marks = without(marks, id) else change(marks, id, o())
                "{}"
            }
            path.startsWith("/api/v1/bookmarks/") -> {
                if (method == "DELETE") bookmarks = without(bookmarks, id)
                else change(bookmarks, id, o())
                "{}"
            }
            path.startsWith("/api/v1/reviews/") -> reviews
            path.startsWith("/api/v1/book-notes") ->
                when (method) {
                    "GET" -> JSONArray(notes.filter { it.getLong("bookId") == id }).toString()
                    "DELETE" -> {
                        notes.removeAll { it.getLong("id") == id }
                        ""
                    }
                    else ->
                        o().let { n ->
                            if (n.has("id"))
                                notes.replaceAll {
                                    if (it.getLong("id") == n.getLong("id")) n else it
                                }
                            else notes += n.put("id", 70 + notes.size)
                            n.put("updatedAt", "2026-12-29T22:00:00").toString()
                        }
                }
            path.endsWith("/prospective") ->
                List(found.length()) { "data:${found[it]}\n\n" }.joinToString("")
            path.endsWith("/metadata/covers") ->
                List(5) {
                        "data:" +
                            JSONObject()
                                .put("url", url("/cover$it.png"))
                                .put("width", 600 + 100 * it)
                                .put("height", 900 + 150 * it) +
                            "\n\n"
                    }
                    .joinToString("")
            path == "/api/v1/books/status" -> {
                val s = o()
                for (i in ids(s.getJSONArray("bookIds"))) books[i]!!
                    .put("readStatus", s.getString("status"))
                    .apply { if (s.getString("status") != "READ") remove("dateFinished") }
                ""
            }
            path == "/api/v1/books/personal-rating" -> {
                val s = o()
                for (i in ids(s.getJSONArray("ids"))) books[i]!!.put(
                    "personalRating",
                    s.getInt("rating"),
                )
                ""
            }
            path == "/api/v1/books/reset-personal-rating" -> {
                for (i in ids(JSONArray(body))) books[i]!!.put("personalRating", JSONObject.NULL)
                ""
            }
            path == "/api/v1/books/progress" -> {
                val s = o()
                if (s.has("dateFinished"))
                    books[s.getLong("bookId")]!!.put("dateFinished", s.get("dateFinished"))
                ""
            }
            path.endsWith("/bulk-edit-metadata") -> {
                many(o())
                ""
            }
            path.endsWith("toggle-field-locks") -> {
                val a = o().getJSONObject("fieldActions")
                for (k in a.keys()) for (i in ids(o().getJSONArray("bookIds"))) details(i)
                    .put(k, a.getString(k) == "LOCK")
                ""
            }
            path.endsWith("/from-url") -> {
                details(id).put("coverUpdatedOn", "2026-12-29T22:00:0${asked.size % 10}Z")
                ""
            }
            path.endsWith("/metadata") && method == "PUT" -> {
                val m = o().getJSONObject("metadata")
                val old = details(id)
                for (k in stubborn) m.put(k, old.opt(k) ?: JSONObject.NULL)
                books[id]!!.put("metadata", m)
                ""
            }
            method == "GET" && path.matches(Regex(".*/books/\\d+")) -> books[id].toString()
            else -> "{}"
        }
    }

    /** Changes several books the way the server does, with its one flag for authors and genres. */
    private fun many(s: JSONObject) {
        fun list(o: JSONObject, key: String) =
            o.optJSONArray(key)?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList()
        for (id in list(s, "bookIds").map { it.toLong() }.filter { "$it" !in stubborn }) {
            val m = details(id)
            for ((ask, key, add) in
                listOf(
                    Triple("authors", "authors", "mergeCategories"),
                    Triple("genres", "categories", "mergeCategories"),
                    Triple("moods", "moods", "mergeMoods"),
                    Triple("tags", "tags", "mergeTags"),
                )) if (s.optBoolean("clear" + ask.replaceFirstChar { it.uppercase() }))
                m.put(key, JSONArray())
            else if (s.has(ask))
                m.put(
                    key,
                    JSONArray(
                        ((if (s.optBoolean(add)) list(m, key) else emptyList()) + list(s, ask))
                            .distinct()
                    ),
                )
            for (key in
                listOf("publisher", "language", "seriesName", "seriesTotal", "publishedDate")) {
                if (s.has(key)) m.put(key, s.get(key))
                if (s.optBoolean("clear" + key.replaceFirstChar { it.uppercase() }))
                    m.put(key, JSONObject.NULL)
            }
        }
    }

    /** The state the pictures show. */
    fun likeThePictures() {
        books[open]!!
            .put("personalRating", 8)
            .put("libraryName", "Novels")
            .put(
                "supplementaryFiles",
                JSONArray(
                    listOf(
                        JSONObject()
                            .put("id", 900)
                            .put("fileName", "Map of the harbor.pdf")
                            .put("extension", "pdf")
                            .put("fileSizeKb", 2400)
                    )
                ),
            )
            .put(
                "shelves",
                JSONArray(
                    listOf(
                        JSONObject().put("id", 1).put("name", "Favorites"),
                        JSONObject().put("id", 3).put("name", "Comfort reads"),
                    )
                ),
            )
        details()
            .put(
                "description",
                "<p>The winter fleet is late, and the harbor keeps its lamps lit for ships that may not come. Teo, who mends clocks, is asked to read a dead captain's star charts, and finds that someone has redrawn the coast.</p><p>What the charts show is a harbor that nobody has built yet, and a name on the last page that is his own. Before the ice comes he has to choose whom to tell.</p>",
            )
            .put("categories", JSONArray(listOf("Fantasy", "Mystery", "Seafaring")))
            .put("moods", JSONArray(listOf("Cozy", "Slow burn")))
            .put("tags", JSONArray(listOf("Found family")))
            .put("publishedDate", "2021-03-14")
            .put("pageCount", 412)
            .put("isbn13", "9780000000002")
            .put("ageRating", 13)
            .put("goodreadsRating", 4.2)
            .put("amazonRating", 4.5)
            .put("hardcoverRating", 4.0)
            .put("titleLocked", true)
            .put("coverLocked", true)
            .put("seriesNameLocked", true)
            .put("seriesNumberLocked", true)
        for ((i, stars, day) in listOf(Triple(0, 8, 2), Triple(1, 10, 17))) books[100L + i]!!
            .put("personalRating", stars)
            .put("dateFinished", "2026-12-%02dT12:00:00Z".format(day))
        fun s(from: String, minutes: Int, a: Int, b: Int) =
            JSONObject()
                .put("id", a)
                .put("bookType", "EPUB")
                .put("startTime", from)
                .put("endTime", from)
                .put("durationSeconds", minutes * 60)
                .put("startProgress", a)
                .put("endProgress", b)
        sessions =
            JSONArray(
                listOf(
                    s("2026-12-29T23:02:00Z", 38, 41, 46),
                    s("2026-12-28T22:10:00Z", 65, 33, 41),
                    s("2026-12-26T00:40:00Z", 38, 29, 33),
                    s("2026-12-24T21:00:00Z", 50, 22, 29),
                    s("2026-12-20T21:00:00Z", 80, 9, 22),
                )
            )
        fun m(id: Int, text: String, note: String, color: String, chapter: String, at: String) =
            JSONObject()
                .put("id", id)
                .put("cfi", "epubcfi(/6/$id!/4/2)")
                .put("text", text)
                .put("note", note)
                .put("color", color)
                .put("style", "highlight")
                .put("chapterTitle", chapter)
                .put("createdAt", at)
        marks =
            JSONArray(
                listOf(
                    m(
                        4,
                        "He wound the clock anyway. Somebody had to believe in tomorrow.",
                        "this is the whole book",
                        "#8BC34A",
                        "Chapter 11",
                        "2026-12-28T22:40:00",
                    ),
                    m(
                        2,
                        "A coast is only a promise the sea has not broken yet.",
                        "",
                        "#FFA726",
                        "Chapter 9",
                        "2026-12-26T01:00:00",
                    ),
                )
            )
        bookmarks =
            JSONArray(
                listOf(
                    JSONObject()
                        .put("id", 7)
                        .put("cfi", "epubcfi(/6/8!/4/6)")
                        .put("title", "The lighthouse keeper's tea")
                        .put("createdAt", "2026-12-24T21:30:00")
                )
            )
        notes +=
            JSONObject()
                .put("id", 60)
                .put("bookId", open)
                .put("content", "Read the third one again before the last.")
                .put("updatedAt", "2026-12-28T22:50:00")
        fun r(
            who: String,
            site: String,
            at: String,
            n: Int,
            text: String,
            spoiler: Boolean = false,
        ) =
            JSONObject()
                .put("reviewerName", who)
                .put("metadataProvider", site)
                .put("date", at)
                .put("rating", n)
                .put("body", text)
                .put("spoiler", spoiler)
        reviews =
            JSONArray(
                    listOf(
                        r(
                            "Noor",
                            "GOODREADS",
                            "2024-05-02T00:00:00Z",
                            5,
                            "Quiet, salty and kind. The middle is slow on purpose and the last hundred pages pay all of it back.",
                        ),
                        r(
                            "R. Castellan",
                            "AMAZON",
                            "2023-01-02T00:00:00Z",
                            3,
                            "The captain is alive.",
                            true,
                        ),
                        r(
                            "Imke",
                            "HARDCOVER",
                            "2022-08-02T00:00:00Z",
                            4,
                            "Better than the second book. Read it for the clockmaker and the lighthouse keeper arguing about tea.",
                        ),
                    )
                )
                .toString()
        fun f(site: String, date: String) =
            JSONObject()
                .put("provider", site)
                .put("title", "Salt and Starlight")
                .put("authors", JSONArray(listOf("Mira Holt")))
                .put("publishedDate", date)
                .put("thumbnailUrl", url("/cover4.png"))
        found =
            JSONArray(
                listOf(
                    f("GoodReads", "2021-03-14")
                        .put(
                            "description",
                            "The winter fleet is late, and the harbor keeps its lamps lit for ships that may not come.",
                        )
                        .put("seriesName", "Tales of the Harbor")
                        .put("seriesNumber", 3)
                        .put("seriesTotal", 7)
                        .put("categories", JSONArray(listOf("Fantasy", "Mystery", "Seafaring")))
                        .put("pageCount", 412),
                    f("Google", "2021-03-14")
                        .put("description", "The winter fleet is late.")
                        .put("publisher", "Harbor Press")
                        .put("isbn13", "9780000000002"),
                    f("Hardcover", "2022-05-01")
                        .put("pageCount", 428)
                        .put("moods", JSONArray(listOf("Cozy")))
                        .put("tags", JSONArray(listOf("Found family"))),
                )
            )
    }
}
