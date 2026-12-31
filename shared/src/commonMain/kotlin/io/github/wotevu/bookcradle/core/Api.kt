package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONException
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.time.utc
import io.ktor.client.request.forms.ChannelProvider
import io.ktor.client.request.forms.FormBuilder
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.content.OutgoingContent
import io.ktor.http.encodeURLParameter
import io.ktor.http.headers
import io.ktor.utils.io.readLine
import io.ktor.utils.io.writeFully
import io.ktor.utils.io.writer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.withTimeoutOrNull
import okio.BufferedSink
import okio.IOException
import okio.Source
import okio.buffer
import okio.use

/** Grimmory API client. Call it from [Work.run]. */
class Api(val server: String) {
    private val base = server.trimEnd('/')

    private fun request(
        method: String,
        path: String,
        body: OutgoingContent?,
        bare: Boolean = false,
    ) = Web.request(method, base + path, body, bare)

    suspend fun call(
        method: String,
        path: String,
        body: ByteArray? = null,
        type: String = "application/json",
    ): ByteArray = call(method, path, body?.let { ByteArrayContent(it, ContentType.parse(type)) })

    private suspend fun call(method: String, path: String, body: OutgoingContent?): ByteArray {
        val r = Web.exchange(request(method, path, body))
        if (r.first == 401) throw SignedOut()
        return Web.answer(r)
    }

    suspend fun signIn(user: String, password: String) {
        Keep.access = ""
        val body = JSONObject().put("username", user).put("password", password)
        val r = Web.exchange(request("POST", "/api/v1/auth/login", Web.json(body), bare = true))
        if (r.first == 401 || r.first == 403 || r.first == 400) throw refused(r.first)
        val o =
            try {
                JSONObject(Web.answer(r).decodeToString())
            } catch (_: JSONException) {
                throw ServerError(r.first, "This address is not a Grimmory server")
            }
        Web.take(o)
        Keep.server = base
        Keep.user = user
    }

    /** Why a sign-in was refused. The server says it for single sign-on in another place. */
    private suspend fun refused(code: Int): ServerError {
        val s =
            try {
                JSONObject(
                    Web.exchange(request("GET", SETTINGS, null, bare = true))
                        .second
                        .decodeToString()
                )
            } catch (_: Exception) {
                JSONObject()
            }
        return ServerError(
            code,
            when {
                code == 403 && s.optBoolean("oidcForceOnlyMode") ->
                    "This server only allows single sign-on, which the app can’t do yet. Ask whoever runs it to allow passwords."
                s.optBoolean("oidcEnabled") || s.optBoolean("remoteAuthEnabled") ->
                    "Wrong name or password. The app can’t do single sign-on yet: if you use that, your account needs a password too."
                else -> "Wrong name or password"
            },
        )
    }

    /** Signs out on the server. The stored tokens are cleared by then, so they are passed in. */
    suspend fun signOut(access: String, refresh: String) {
        val body = Web.json(JSONObject().put("refreshToken", refresh))
        Web.exchange(
            request("POST", "/api/v1/auth/logout", body, bare = true).apply {
                headers[HttpHeaders.Authorization] = "Bearer $access"
            }
        )
    }

    /** Whether the server is there. Asked without signing in. */
    suspend fun answers(): Boolean =
        try {
            Web.exchange(request("GET", SETTINGS, null, bare = true)).first == 200
        } catch (_: IOException) {
            false
        }

    suspend fun get(path: String) = call("GET", path).decodeToString()

    suspend fun send(method: String, path: String, body: Any?) =
        call(method, path, (body ?: "").toString().encodeToByteArray()).decodeToString()

    suspend fun books(): String = get("/api/v1/books?withDescription=true")

    suspend fun book(id: Long) = Book(JSONObject(get("/api/v1/books/$id?withDescription=true")))

    /** [book] with a fallback available: times out after [patience] milliseconds. */
    suspend fun book(id: Long, patience: Long): Book =
        withTimeoutOrNull(patience) { book(id) }
            ?: throw Unreached(IOException("No answer within $patience ms"))

    /**
     * [Epub.contents] produces the same structure for local files. [beside]: the EPUB is not the
     * main file of the book ([Book.beside]).
     */
    suspend fun contents(id: Long, beside: Boolean = false): Contents {
        val o = JSONObject(get("/api/v1/epub/$id/info" + kind(beside)))
        val files = o.optJSONArray("manifest")?.objects() ?: emptyList()
        val list =
            files.firstOrNull { f ->
                f.optJSONArray("properties")?.let { p ->
                    (0 until p.length()).any { p.optString(it) == "nav" }
                } == true
            }
                ?: files.firstOrNull {
                    it.text("mediaType").contains("ncx") || it.text("href").endsWith(".ncx")
                }
        val own = list?.let {
            try {
                file(id, it.text("href"), beside).decodeToString()
            } catch (_: IOException) {
                null
            }
        }
        return Contents(o, own, list?.text("href") ?: "")
    }

    suspend fun file(id: Long, path: String, beside: Boolean = false): ByteArray =
        call(
            "GET",
            "/api/v1/epub/$id/file/" +
                path.split('/').joinToString("/") { encode(it) } +
                kind(beside),
        )

    private fun kind(beside: Boolean) = if (beside) "?bookType=${Book.EPUB}" else ""

    suspend fun cover(id: Long, small: Boolean = true): ByteArray =
        call("GET", coverPath(id, small))

    fun coverUrl(id: Long, small: Boolean = true) = base + coverPath(id, small)

    private fun coverPath(id: Long, small: Boolean) =
        "/api/v1/media/book/$id/" + if (small) "thumbnail" else "cover"

    suspend fun savePlace(book: Book, cfi: String, href: String, percent: Float) {
        val place =
            JSONObject()
                .put("bookFileId", book.fileId)
                .put("positionData", cfi)
                .put("positionHref", href)
                .put("progressPercent", percent.toDouble())
        send(
            "POST",
            "/api/v1/books/progress",
            JSONObject().put("bookId", book.id).put("fileProgress", place),
        )
    }

    suspend fun setStatus(ids: List<Long>, status: String) =
        send(
            "POST",
            "/api/v1/books/status",
            JSONObject().put("bookIds", JSONArray(ids)).put("status", status),
        )

    suspend fun forgetPlace(id: Long) =
        send("POST", "/api/v1/books/reset-progress?type=BOOKLORE", JSONArray(listOf(id)))

    suspend fun setRating(id: Long, stars: Int) =
        if (stars == 0) send("POST", "/api/v1/books/reset-personal-rating", JSONArray(listOf(id)))
        else
            send(
                "PUT",
                "/api/v1/books/personal-rating",
                JSONObject().put("ids", JSONArray(listOf(id))).put("rating", stars),
            )

    suspend fun session(book: Book, from: Long, to: Long, start: Float, end: Float) =
        session(book.id, book.fileType, from, to, start, end)

    /** [type] is the book's [Book.fileType]. */
    suspend fun session(book: Long, type: String, from: Long, to: Long, start: Float, end: Float) {
        val o =
            JSONObject()
                .put("bookId", book)
                .put("bookType", type)
                .put("startTime", utc(from))
                .put("endTime", utc(to))
                .put("durationSeconds", (to - from) / 1000)
                .put("startProgress", start.toDouble())
                .put("endProgress", end.toDouble())
                .put("progressDelta", (end - start).toDouble())
        send("POST", "/api/v1/reading-sessions", o)
    }

    // Metadata. Saving replaces everything on the server, so always start from the full, fresh
    // record.
    suspend fun details(id: Long): JSONObject =
        JSONObject(get("/api/v1/books/$id?withDescription=true"))

    /** Changes only the fields in [change] (JSON null clears one) and keeps the rest. */
    suspend fun saveDetails(id: Long, change: Map<String, Any>): Book {
        val full = details(id).getJSONObject("metadata")
        for ((k, v) in change) full.put(k, v)
        send(
            "PUT",
            "/api/v1/books/$id/metadata?replaceMode=REPLACE_ALL",
            JSONObject().put("metadata", full).put("clearFlags", JSONObject()),
        )
        return book(id)
    }

    suspend fun lockAll(ids: List<Long>, on: Boolean) =
        send(
            "PUT",
            "/api/v1/books/metadata/toggle-all-lock",
            JSONObject().put("bookIds", JSONArray(ids)).put("lock", if (on) "LOCK" else "UNLOCK"),
        )

    suspend fun lockField(id: Long, field: String, on: Boolean) =
        send(
            "PUT",
            "/api/v1/books/metadata/toggle-field-locks",
            JSONObject()
                .put("bookIds", JSONArray(listOf(id)))
                .put(
                    "fieldActions",
                    JSONObject().put(field + "Locked", if (on) "LOCK" else "UNLOCK"),
                ),
        )

    /**
     * The server fetches metadata for these books with its own settings (providers, fields) in the
     * background.
     */
    suspend fun fetchDetails(ids: List<Long>) =
        send(
            "POST",
            "/api/v1/tasks/start",
            JSONObject()
                .put("taskType", "REFRESH_METADATA_MANUAL")
                .put(
                    "options",
                    JSONObject().put("refreshType", "BOOKS").put("bookIds", JSONArray(ids)),
                ),
        )

    suspend fun coverFromUrl(id: Long, url: String) =
        send("POST", "/api/v1/books/$id/metadata/cover/from-url", JSONObject().put("url", url))

    suspend fun coverAgain(id: Long) = send("POST", "/api/v1/books/$id/regenerate-cover", null)

    suspend fun coverFromText(id: Long) =
        send("POST", "/api/v1/books/$id/generate-custom-cover", null)

    suspend fun coverFromFile(id: Long, data: ByteArray, type: String) =
        upload(
            "/api/v1/books/$id/metadata/cover/upload",
            "cover.${type.substringAfter('/').take(4)}",
            data,
            type,
        )

    /** Uploads go to the server's bookdrop, to be reviewed before they join a library. */
    suspend fun addBook(name: String, data: ByteArray) =
        upload("/api/v1/files/upload/bookdrop", name, data, "application/octet-stream")

    /**
     * Sends a file of any size, which is read from [from] as it goes. [started] gets a way to stop
     * it; [progress] gets the bytes sent so far and the total.
     */
    suspend fun addBook(
        name: String,
        size: Long,
        from: () -> Source,
        started: (Transfer) -> Unit = {},
        progress: (Long, Long) -> Unit = { _, _ -> },
    ) {
        val file =
            ChannelProvider(size) {
                CoroutineScope(Dispatchers.Default)
                    .writer {
                        from().buffer().use { source ->
                            var have = 0L
                            val piece = ByteArray(PIECE)
                            while (true) {
                                val n = source.read(piece)
                                if (n < 0) break
                                channel.writeFully(piece, 0, n)
                                have += n
                                progress(have, size)
                            }
                        }
                    }
                    .channel
            }
        val body = form(name, "application/octet-stream") { append("file", file, it) }
        transfer(started) {
            Web.ask(request("POST", "/api/v1/files/upload/bookdrop", body)) { r ->
                if (r.status.value == 401) throw SignedOut()
                Web.answer(Web.read(r))
            }
        }
    }

    suspend fun download(id: Long): ByteArray = call("GET", "/api/v1/books/$id/download")

    /**
     * Downloads into [to], for any size. [started] gets a way to stop it; [progress] gets bytes so
     * far and total (-1 if unknown).
     */
    suspend fun download(
        id: Long,
        to: BufferedSink,
        started: (Transfer) -> Unit = {},
        progress: (Long, Long) -> Unit = { _, _ -> },
    ) = fetch("/api/v1/books/$id/download", to, started, progress)

    /** Streams any server file into [to]. */
    internal suspend fun fetch(
        path: String,
        to: BufferedSink,
        started: (Transfer) -> Unit,
        progress: (Long, Long) -> Unit,
    ) =
        transfer(started) {
            Web.ask(request("GET", path, null)) { r ->
                if (r.status.value == 401) throw SignedOut()
                if (r.status.value >= 400) Web.answer(Web.read(r))
                Web.pour(r, to, progress)
            }
        }

    internal suspend fun upload(
        path: String,
        name: String,
        data: ByteArray,
        type: String,
        fields: Map<String, String> = emptyMap(),
    ): ByteArray =
        call(
            "POST",
            path,
            form(name, type, fields) { append("file", data, it) },
        )

    /** A form with one file; [file] adds it with the headers it is given. */
    private fun form(
        name: String,
        type: String,
        fields: Map<String, String> = emptyMap(),
        file: FormBuilder.(Headers) -> Unit,
    ): OutgoingContent {
        val safe = name.replace('"', '\'').replace('\n', ' ').replace('\r', ' ')
        return MultiPartFormDataContent(
            formData {
                file(
                    headers {
                        append(HttpHeaders.ContentDisposition, "filename=\"$safe\"")
                        append(HttpHeaders.ContentType, type)
                    }
                )
                for ((k, v) in fields) append(k, v)
            }
        )
    }

    /** Streamed results, e.g. searches across several sites. [item] returns false to stop. */
    suspend fun stream(path: String, body: JSONObject, item: (JSONObject) -> Boolean) =
        Web.ask(request("POST", path, Web.json(body))) { response ->
            if (response.status.value >= 400)
                throw ServerError(
                    response.status.value,
                    "The server answered ${response.status.value}",
                )
            val lines = response.bodyAsChannel()
            val data = StringBuilder()
            fun whole(): JSONObject? =
                try {
                    JSONObject(data.toString())
                } catch (_: JSONException) {
                    null
                }
            while (true) {
                val l = Web.net { lines.readLine() } ?: break
                if (l.startsWith("data:")) data.append(l.substring(5))
                else if (l.isEmpty() && data.isNotEmpty()) {
                    val o = whole()
                    data.clear()
                    // Stop: leaving here ends the request instead of reading the rest.
                    if (o != null && !item(o)) return@ask
                }
            }
            if (data.isNotEmpty()) whole()?.let(item)
            Unit
        }

    suspend fun shelves(): List<JSONObject> = JSONArray(get("/api/v1/shelves")).objects()

    suspend fun addShelf(name: String) =
        JSONObject(
            send(
                "POST",
                "/api/v1/shelves",
                JSONObject().put("name", name).put("icon", "bookmark").put("iconType", "LUCIDE"),
            )
        )

    suspend fun putOnShelves(ids: List<Long>, on: List<Long>, off: List<Long>) =
        send(
            "POST",
            "/api/v1/books/shelves",
            JSONObject()
                .put("bookIds", JSONArray(ids))
                .put("shelvesToAssign", JSONArray(on))
                .put("shelvesToUnassign", JSONArray(off)),
        )

    /** Highlights, notes and bookmarks of all books. */
    suspend fun notebook(): List<JSONObject> =
        JSONArray(get("/api/v1/notebook/export?types=HIGHLIGHT,NOTE,BOOKMARK")).objects()

    suspend fun bookmarks(id: Long) = JSONArray(get("/api/v1/bookmarks/book/$id")).objects()

    suspend fun addBookmark(id: Long, cfi: String, title: String) =
        JSONObject(
            send(
                "POST",
                "/api/v1/bookmarks",
                JSONObject().put("bookId", id).put("cfi", cfi).put("title", title),
            )
        )

    suspend fun changeBookmark(id: Long, change: JSONObject) =
        send("PUT", "/api/v1/bookmarks/$id", change)

    suspend fun dropBookmark(id: Long) = send("DELETE", "/api/v1/bookmarks/$id", null)

    suspend fun marks(id: Long) = JSONArray(get("/api/v1/annotations/book/$id")).objects()

    suspend fun addMark(o: JSONObject) = JSONObject(send("POST", "/api/v1/annotations", o))

    suspend fun changeMark(id: Long, o: JSONObject) = send("PUT", "/api/v1/annotations/$id", o)

    suspend fun dropMark(id: Long) = send("DELETE", "/api/v1/annotations/$id", null)

    companion object {
        private const val PIECE = 64 * 1024
        private const val SETTINGS = "/api/v1/public-settings"

        fun encode(s: String): String = s.encodeURLParameter()
    }
}

/** A running download or upload that can be stopped. */
class Transfer internal constructor(private val job: Job) {
    internal var stopped = false
        private set

    fun cancel() {
        stopped = true
        job.cancel()
    }
}

/** Runs [work] so that it can be stopped alone, without whatever it is a part of. */
internal suspend fun transfer(started: (Transfer) -> Unit, work: suspend () -> Unit) {
    var own: Transfer? = null
    try {
        coroutineScope {
            own = Transfer(coroutineContext.job).also(started)
            work()
        }
    } catch (e: CancellationException) {
        if (own?.stopped == true) throw IOException("Canceled", e)
        throw e
    }
}
