package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.res.*
import io.ktor.http.HttpHeaders
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okio.HashingSource
import okio.IOException
import okio.Path
import okio.blackholeSink
import okio.buffer
import okio.use
import org.jetbrains.compose.resources.StringResource

/**
 * The dictionaries on this device, and those that can be downloaded. [Fetcher] decides when that
 * happens; a download that was interrupted goes on where it ended.
 */
object Dictionaries {
    /** One that can be downloaded. [sum]: the SHA-256 of its file. */
    class Offer(
        val id: String,
        val name: String,
        val about: StringResource,
        val license: StringResource,
        val bytes: Long,
        internal val sum: String,
    )

    /** Made by tools/dictionaries.py, which prints the sizes and sums. */
    var offers: List<Offer> =
        listOf(
            Offer(
                "wiktionary",
                "Wiktionary",
                Res.string.dictionary_wiktionary,
                Res.string.dictionary_by_sa,
                37_365_071,
                "81422dc26cb84aad0fce3bd9fadaec201fa21c4dc099dbe1a47aee09ce1edb01",
            ),
            Offer(
                "wordnet",
                "WordNet",
                Res.string.dictionary_wordnet,
                Res.string.dictionary_by,
                7_765_872,
                "4d477254a6c3bacaecf63ad6c1f20966c637c933a1b0441ea14a711d4758298f",
            ),
            Offer(
                "websters-1913",
                "Webster’s 1913",
                Res.string.dictionary_websters,
                Res.string.dictionary_free,
                8_115_905,
                "2af848ba89741267958d5706abc7b299c1c43bc6e5c98a69b0646ff8c38be81f",
            ),
        )
        internal set

    /** Where the files of [offers] are. A build for trying things out can have another place. */
    var home = "https://github.com/wotevu/book-cradle/releases/download/dictionaries-1/"

    /** One on this device; [own]: from a file of the user. */
    data class Kept(val id: String, val name: String, val bytes: Long, val own: Boolean)

    enum class Trouble {
        /** It goes on by itself. */
        OFFLINE,
        GONE,
        DAMAGED,
        ROOM,
    }

    /** A download: how much is here (0 to 1), and what keeps it from going on. */
    data class Coming(val part: Float, val trouble: Trouble? = null)

    data class State(
        val kept: List<Kept> = emptyList(),
        val coming: Map<String, Coming> = emptyMap(),
    )

    private val lock = SynchronizedObject()
    private val now = MutableStateFlow(State())
    val state: StateFlow<State> = now.asStateFlow()
    private val open = HashMap<String, Dictionary>()

    /** The name of one of the user's own is in its file. */
    internal const val NAME = "name.txt"
    private const val OWN = "own-"

    private val folder
        get() = Folders.files / "dictionaries"

    private fun file(id: String) = folder / "$id.zip"

    /** A download that is wanted. Without one there is nothing of it, not even an empty file. */
    private fun part(id: String) = folder / "$id.part"

    private fun change(what: (State) -> State) = synchronized(lock) { now.value = what(now.value) }

    /** Looks what is on this device. */
    fun open() {
        close()
        val files = disk.listOrNull(folder).orEmpty()
        change { State() }
        for (o in offers) {
            if (file(o.id) in files) put(o.id, o.name)
            else if (part(o.id) in files)
                change { it.copy(coming = it.coming + (o.id to Coming(have(o)))) }
        }
        files
            .filter { it.name.startsWith(OWN) && it.name.endsWith(".zip") }
            .sortedBy { it.name.filter(Char::isDigit).toIntOrNull() }
            .forEach { f ->
                try {
                    val zip = Zip(disk, f)
                    val name =
                        try {
                            zip.read(NAME)?.decodeToString()
                        } finally {
                            zip.close()
                        }
                    if (name != null) put(f.name.removeSuffix(".zip"), name)
                } catch (_: IOException) {}
            }
    }

    /** Lets go of all files. */
    fun close() =
        synchronized(lock) {
            open.values.forEach { it.close() }
            open.clear()
        }

    private fun have(o: Offer) = (part(o.id).length.toFloat() / o.bytes).coerceIn(0f, 1f)

    private fun put(id: String, name: String) = change { s ->
        val k = Kept(id, name, file(id).length, id.startsWith(OWN))
        val all = s.kept.filter { it.id != id } + k
        // Those of the list stand in its order, the user's own ones below.
        s.copy(
            kept =
                all.sortedBy { x ->
                    offers.indexOfFirst { it.id == x.id }.let { if (it < 0) 99 else it }
                },
            coming = s.coming - id,
        )
    }

    // ---- Look-up

    /** What a dictionary says about a word. */
    class Found(val id: String, val name: String, val entries: List<Dictionary.Entry>)

    /** The word in every dictionary that knows it. */
    fun find(word: String): List<Found> =
        state.value.kept.mapNotNull { k ->
            try {
                val d = synchronized(lock) { open.getOrPut(k.id) { Dictionary(file(k.id)) } }
                Found(k.id, k.name, d.find(word)).takeIf { it.entries.isNotEmpty() }
            } catch (_: IOException) {
                // Damaged, or removed at this moment.
                null
            }
        }

    // ---- Changes

    /** Wants one of [offers]. */
    fun get(id: String) {
        val o = offers.first { it.id == id }
        disk.createDirectories(folder)
        if (!part(id).isFile) disk.write(part(id)) {}
        change { it.copy(coming = it.coming + (id to Coming(have(o)))) }
        Fetcher.resume()
    }

    /** Gives a download up. */
    fun stop(id: String) {
        val t =
            synchronized(lock) {
                now.value = now.value.let { it.copy(coming = it.coming - id) }
                transfer.takeIf { running == id }
            }
        // The one that writes the file deletes it.
        if (t != null) t.cancel() else part(id).delete()
    }

    fun remove(id: String) {
        synchronized(lock) {
            open.remove(id)?.close()
            now.value = now.value.let { s -> s.copy(kept = s.kept.filter { it.id != id }) }
        }
        file(id).delete()
    }

    /** Adds a file in the format of [StarDict]; gives its name. */
    fun add(data: ByteArray, file: String): String {
        disk.createDirectories(folder)
        val n =
            state.value.kept.mapNotNull { it.id.removePrefix(OWN).toIntOrNull() }.maxOrNull() ?: 0
        val id = "$OWN${n + 1}"
        val half = folder / "$id.half"
        try {
            val name = StarDict.convert(data, file.substringBeforeLast('.'), half)
            disk.atomicMove(half, file(id))
            put(id, name)
            return name
        } finally {
            half.delete()
        }
    }

    // ---- Downloading, for Fetcher

    @Volatile private var running: String? = null
    @Volatile private var transfer: Transfer? = null

    /** The downloads that are left, in order. */
    internal fun wanted(): List<Offer> =
        state.value.coming.let { c ->
            offers.filter { o ->
                c[o.id].let { it != null && (it.trouble ?: Trouble.OFFLINE) == Trouble.OFFLINE }
            }
        }

    /** Downloads the rest of [o]. True once it is not wanted any more; false: again later. */
    internal suspend fun load(o: Offer, tell: (Float) -> Unit): Boolean {
        fun coming(c: Coming) = change {
            if (o.id in it.coming) it.copy(coming = it.coming + (o.id to c)) else it
        }
        running = o.id
        try {
            coming(Coming(have(o)))
            fetch(o) { part ->
                coming(Coming(part))
                tell(part)
            }
            // Some systems do not say that a connection broke off; then the end is only missing.
            if (part(o.id).length < o.bytes) throw Unreached(IOException("It ended too early"))
            if (sum(part(o.id)) != o.sum) {
                part(o.id).delete()
                throw BadZip("Damaged")
            }
            disk.atomicMove(part(o.id), file(o.id))
            put(o.id, o.name)
            return true
        } catch (e: IOException) {
            if (o.id !in state.value.coming) {
                part(o.id).delete()
                return true
            }
            val trouble =
                when {
                    e is BadZip -> Trouble.DAMAGED
                    e is ServerError && e.final -> Trouble.GONE
                    e is ServerError || e is Unreached -> Trouble.OFFLINE
                    else -> Trouble.ROOM
                }
            coming(Coming(have(o), trouble))
            // What does not go on by itself waits until it is wanted again, also after a restart.
            if (trouble != Trouble.OFFLINE) part(o.id).delete()
            return trouble != Trouble.OFFLINE
        } finally {
            running = null
            transfer = null
        }
    }

    private suspend fun fetch(o: Offer, tell: (Float) -> Unit) {
        var from = part(o.id).length
        if (from == o.bytes) return
        if (from > o.bytes) from = 0
        val ask = Web.request("GET", "$home${o.id}.zip", null)
        if (from > 0) ask.headers[HttpHeaders.Range] = "bytes=$from-"
        transfer({ transfer = it }) {
            Web.ask(ask) { r ->
                if (r.status.value >= 400) throw ServerError(r.status.value, "No dictionary there")
                // Not every server can begin in the middle.
                if (r.status.value != 206) from = 0
                disk.openReadWrite(part(o.id)).use { f ->
                    f.resize(from)
                    var said = -1
                    f.sink(from).buffer().use { out ->
                        Web.pour(r, out) { have, _ ->
                            val part = (from + have).toFloat() / o.bytes
                            // The screen is drawn again for every step.
                            if ((part * 200).toInt() != said) {
                                said = (part * 200).toInt()
                                tell(part.coerceAtMost(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    private fun sum(file: Path): String =
        HashingSource.sha256(disk.source(file)).use { h ->
            h.buffer().use { it.readAll(blackholeSink()) }
            h.hash.hex()
        }
}
