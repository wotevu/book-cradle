package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.json.JSONException
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.res.Res
import io.github.wotevu.bookcradle.res.server_away_home
import io.github.wotevu.bookcradle.res.server_not_safe
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.Url
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.content.OutgoingContent
import io.ktor.http.contentLength
import io.ktor.http.parseUrl
import io.ktor.util.AttributeKey
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.BufferedSink
import okio.IOException
import org.jetbrains.compose.resources.StringResource

class ServerError(val code: Int, message: String) : IOException(message) {
    /** The request was refused; retrying will not help. */
    val final
        get() = code in 400..499 && code != 401 && code != 408 && code != 429
}

class SignedOut : IOException("Please sign in again")

/** No answer at all: the server is off, the device cannot reach it, or the connection broke. */
class Unreached(cause: Throwable) : IOException(cause.message ?: "The server did not answer", cause)

/** A server book that is not stored locally, while the server is unreachable. */
class Away(cause: Exception) :
    IOException(
        "This book is not on this phone, and the server cannot be reached right now.\n\nBooks you have downloaded can be read anywhere. This one opens again as soon as the server answers.",
        cause,
    )

fun unreachable(e: Exception) =
    e is Unreached ||
        // A reverse proxy returns these when the server behind it is down.
        e is ServerError && e.code in 502..504

/** The message for a server that gave no answer; null for other failures. */
fun why(e: Exception): StringResource? =
    when {
        e !is Unreached -> null
        distrusted(e) -> Res.string.server_not_safe
        else -> Res.string.server_away_home
    }

/**
 * The single HTTP client for the app: API calls and cover images share connections, sign-in and
 * token renewal. No disk cache on purpose: only the downloaded books decide what is stored.
 */
object Web {
    /**
     * For what is asked without a sign-in, and for signing in and token renewal, where a 401 is the
     * result and must not trigger a renewal.
     */
    private val plain = AttributeKey<Boolean>("plain")

    private val own =
        createClientPlugin("Own") {
            on(Send) { request ->
                val url = request.url.build()
                if (!ours(url)) return@on proceed(request)
                // Without a sign-in nothing is sent to the server, except what needs none.
                if (!Keep.known && !request.attributes.contains(plain)) throw SignedOut()
                // Send the token only to the own server, whatever else this client fetches.
                val used = Keep.access
                if (request.headers[HttpHeaders.Authorization] == null && used.isNotEmpty())
                    request.headers[HttpHeaders.Authorization] = "Bearer $used"
                val call = proceed(request)
                if (call.response.status.value != 401 || request.attributes.contains(plain))
                    return@on call
                // The access token lasts two hours; it is renewed once and the request repeated.
                renew(used)
                request.headers[HttpHeaders.Authorization] = "Bearer ${Keep.access}"
                proceed(request)
            }
        }

    val client: HttpClient by lazy {
        HttpClient(engine()) {
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 60_000
            }
            install(own)
        }
    }

    private fun ours(url: Url): Boolean {
        val own = parseUrl(Keep.server)
        return own != null &&
            own.protocol == url.protocol &&
            own.host == url.host &&
            own.port == url.port
    }

    fun json(o: Any): OutgoingContent =
        ByteArrayContent(o.toString().encodeToByteArray(), ContentType.Application.Json)

    fun request(method: String, address: String, body: OutgoingContent?, bare: Boolean = false) =
        HttpRequestBuilder().apply {
            if ("://" !in address || parseUrl(address) == null)
                throw IOException("This is not a web address")
            url(address)
            this.method = HttpMethod.parse(method)
            headers[HttpHeaders.Accept] = "*/*"
            if (body != null) setBody(body)
            if (bare) attributes.put(plain, true)
        }

    /**
     * Sends [request] and hands the answer to [read]. A failure of the network is [Unreached];
     * [read] marks its own ones with [net], since it can also fail otherwise, at a full disk for
     * example.
     */
    suspend fun <T> ask(request: HttpRequestBuilder, read: suspend (HttpResponse) -> T): T {
        // What goes wrong in [read] stays what it is; all else is the connection, also when it ends
        // after the answer has begun.
        var own: Throwable? = null
        try {
            return client.prepareRequest(request).execute {
                try {
                    read(it)
                } catch (e: Throwable) {
                    own = e
                    throw e
                }
            }
        } catch (e: Throwable) {
            val it = own ?: e
            // Ktor also ends its own work this way when the connection breaks; nobody stopped us.
            if (it is CancellationException && currentCoroutineContext().isActive)
                throw Unreached(it)
            throw own ?: unreached(e)
        }
    }

    internal inline fun <T> net(work: () -> T): T =
        try {
            work()
        } catch (e: Throwable) {
            throw unreached(e)
        }

    internal fun unreached(e: Throwable): Throwable =
        when (e) {
            is CancellationException,
            is ServerError,
            is SignedOut,
            is Unreached -> e
            else -> Unreached(e)
        }

    suspend fun read(r: HttpResponse): Pair<Int, ByteArray> =
        r.status.value to net { r.readRawBytes() }

    /**
     * Writes the answer into [to] while it comes. [progress] gets bytes so far and total, or -1.
     */
    suspend fun pour(r: HttpResponse, to: BufferedSink, progress: (Long, Long) -> Unit) {
        val all = r.contentLength() ?: -1
        val from = net { r.bodyAsChannel() }
        val piece = ByteArray(64 * 1024)
        var have = 0L
        while (true) {
            val n = net { from.readAvailable(piece, 0, piece.size) }
            if (n < 0) break
            to.write(piece, 0, n)
            have += n
            progress(have, all)
        }
        // Not every system says that a connection broke off. Of a packed answer the length is that
        // of the packed bytes.
        if (have < all && r.headers[HttpHeaders.ContentEncoding] == null)
            throw Unreached(IOException("It ended too early"))
        to.flush()
    }

    suspend fun exchange(request: HttpRequestBuilder): Pair<Int, ByteArray> = ask(request, ::read)

    fun answer(r: Pair<Int, ByteArray>): ByteArray {
        if (r.first < 400) return r.second
        val said =
            try {
                JSONObject(r.second.decodeToString()).text("message")
            } catch (_: Exception) {
                ""
            }
        throw ServerError(r.first, said.ifEmpty { "The server answered ${r.first}" })
    }

    fun take(o: JSONObject) {
        Keep.access = o.getString("accessToken")
        o.text("refreshToken").let { if (it.isNotEmpty()) Keep.refresh = it }
    }

    private val renewing = Mutex()
    private val beyond = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Several requests can fail at once: the first renews the token, the others reuse it. The work
     * goes on when the request that asked for it is given up: with its answer the old token has
     * ended, so an answer that is lost would mean signing in again.
     */
    private suspend fun renew(used: String) =
        beyond.async { renewing.withLock { renewed(used) } }.await()

    private suspend fun renewed(used: String) {
        if (Keep.access != used && Keep.access.isNotEmpty()) return
        val token = Keep.refresh
        if (token.isEmpty()) throw SignedOut()
        val r =
            exchange(
                request(
                    "POST",
                    Keep.server.trimEnd('/') + "/api/v1/auth/refresh",
                    json(JSONObject().put("refreshToken", token)),
                    bare = true,
                )
            )
        // The server is busy or away; the sign-in itself was not refused.
        if (r.first >= 500 || r.first == 408 || r.first == 429) answer(r)
        if (r.first >= 400) {
            Keep.forget()
            throw SignedOut()
        }
        try {
            take(JSONObject(r.second.decodeToString()))
        } catch (_: JSONException) {
            throw ServerError(r.first, "The sign-in could not be renewed")
        }
    }
}
