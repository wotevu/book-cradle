package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.json.JSONException
import io.github.wotevu.bookcradle.json.JSONObject
import kotlin.concurrent.Volatile
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okio.IOException

// Finding a server from what was typed, and what it says about itself without a sign-in.

private const val HELLO = "/api/v1/healthcheck"
private const val NOT_GRIMMORY =
    "There is no Grimmory server at this address. If you have to sign in somewhere else first, " +
        "such as Authelia or Cloudflare Access, the app can’t get past that yet."

/** [version] is null if the server does not tell a number, as its test builds do. */
class Hello(val server: String, val version: String?)

/** Endings of names that are only used inside a home network. */
private val HOME = listOf("local", "lan", "home", "internal", "localdomain", "home.arpa")

/** Numbers, single words such as "nas", and names such as "nas.local". */
private fun atHome(host: String) =
    host.startsWith('[') ||
        host.matches(Regex("[0-9.]+")) ||
        '.' !in host ||
        HOME.any { host.endsWith(".$it") }

/** The full addresses a typed one can mean, best first. */
fun addresses(typed: String): List<String> {
    val t = typed.trim().trimEnd('/')
    if (t.isEmpty()) return emptyList()
    if ("://" in t) return listOf(t)
    val host =
        t.substringBefore('/').let { if (it.startsWith('[')) it else it.substringBefore(':') }
    // Servers at home often have no certificate. Any other one is only used without if the address
    // says so.
    return if (atHome(host.lowercase())) listOf("https://$t", "http://$t") else listOf("https://$t")
}

/** Whether the password could go to this address without encryption. */
fun maybeOpen(typed: String) = addresses(typed).any { it.startsWith("http://", true) }

/** Asks the server at [address] who it is. Throws if something else answers. */
private suspend fun hello(address: String): Hello =
    Web.ask(Web.request("GET", address + HELLO, null, bare = true)) { r ->
        val answer = Web.read(r)
        if (answer.first >= 500) Web.answer(answer)
        val data =
            try {
                JSONObject(answer.second.decodeToString()).optJSONObject("data")
            } catch (_: JSONException) {
                null
            }
        if (answer.first != 200 || data == null) throw ServerError(answer.first, NOT_GRIMMORY)
        // A server that sends http on to https would not do that with a sign-in.
        val at = r.call.request.url.toString()
        Hello(
            if (at.endsWith(HELLO)) at.removeSuffix(HELLO) else address,
            data.text("version").removePrefix("v").takeIf { numbers(it) != null },
        )
    }

/** The server that a typed address means. */
suspend fun findServer(typed: String): Hello = coroutineScope {
    val all = addresses(typed)
    val asked = all.map { a -> async { tried { hello(a) } } }
    val failed = ArrayList<Exception>()
    for (a in asked) {
        val (found, why) = a.await()
        if (found != null) {
            asked.forEach { it.cancel() }
            return@coroutineScope found
        }
        failed += why!!
    }
    if (all.isEmpty()) throw IOException("This is not a web address")
    if (!maybeOpen(typed) && "://" !in typed) {
        val open = tried { hello(all[0].replaceFirst("https://", "http://")) }.first
        if (open?.server?.startsWith("http://") == true)
            throw ServerError(
                0,
                "This server has no secure connection. To use it anyway, type http:// in front of the address.",
            )
    }
    // Something that answered says more than silence.
    throw failed.firstOrNull { it !is Unreached } ?: failed.firstOrNull(::distrusted) ?: failed[0]
}

private suspend fun tried(what: suspend () -> Hello): Pair<Hello?, Exception?> =
    try {
        what() to null
    } catch (e: IOException) {
        null to e
    }

private fun numbers(version: String): Pair<Int, Int>? =
    Regex("(\\d+)\\.(\\d+).*").matchEntire(version)?.destructured?.let { (a, b) ->
        a.toInt() to b.toInt()
    }

/** Whether a server with version [has] lacks what came with [needs]. */
fun older(has: String?, needs: String): Boolean {
    val (a, b) = has?.let(::numbers) ?: return false
    val (x, y) = numbers(needs)!!
    return a < x || a == x && b < y
}

/** What needs a newer server than the rest of the app: signing in and reading work from 2.2 on. */
enum class Needs(val version: String, internal val what: String) {
    FILTERS("3.6", "The filters need"),
    PROVIDERS("3.5", "Searching for details needs"),
}

/** Servers that were new enough for something when last asked. */
@Volatile private var enough = emptySet<Pair<String, Needs>>()

/** Throws, with a message that says so, if the server is too old for this. */
internal suspend fun Api.needs(it: Needs) {
    if (server to it in enough) return
    val has =
        try {
            version()
        } catch (_: ServerError) {
            null
        }
    if (older(has, it.version))
        throw ServerError(0, "${it.what} Grimmory ${it.version} or newer. This server has $has.")
    enough += server to it
}

suspend fun Api.version(): String? = hello(server.trimEnd('/')).version
