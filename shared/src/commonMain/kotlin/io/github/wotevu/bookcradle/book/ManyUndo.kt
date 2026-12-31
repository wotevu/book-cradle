package io.github.wotevu.bookcradle.book

import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONException
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.Message
import io.github.wotevu.bookcradle.shell.ShellViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okio.IOException

/** What several books of one [server] had before they were changed together: [old], by book. */
class Before(
    val server: String,
    val wishes: Map<Detail, Wish>,
    val old: Map<Long, Map<Detail, Held>>,
) {
    val details
        get() = wishes.keys.toList()

    fun toJson() =
        JSONObject()
            .put("server", server)
            .put(
                "wishes",
                JSONObject().apply {
                    for ((d, w) in wishes) put(
                        d.name,
                        JSONObject().put("how", w.how.name).put("held", JSONArray(w.held.all)),
                    )
                },
            )
            .put(
                "books",
                JSONObject().apply {
                    for ((id, l) in old) put(
                        "$id",
                        JSONObject().apply { for ((d, h) in l) put(d.name, JSONArray(h.all)) },
                    )
                },
            )

    companion object {
        fun of(o: JSONObject): Before {
            fun held(a: JSONArray) = Held(List(a.length()) { a.getString(it) })
            val wishes = o.getJSONObject("wishes")
            val books = o.getJSONObject("books")
            return Before(
                o.getString("server"),
                wishes.keys().asSequence().associate { k ->
                    val w = wishes.getJSONObject(k)
                    Detail.valueOf(k) to
                        Wish(held(w.getJSONArray("held")), How.valueOf(w.getString("how")))
                },
                books.keys().asSequence().associate { id ->
                    val l = books.getJSONObject(id)
                    id.toLong() to
                        l.keys().asSequence().associate { k ->
                            Detail.valueOf(k) to held(l.getJSONArray(k))
                        }
                },
            )
        }
    }
}

/**
 * Takes back the last change of several books. The old details are written down before the first
 * request is sent, and stay until the next such change, also when the app is closed.
 */
object ManyUndo {
    private val file
        get() = Folders.files / "before-edit.json"

    private val kept = MutableStateFlow<Before?>(null)
    val last: StateFlow<Before?> = kept.asStateFlow()

    /** Reads what was written down; at the start of the app. */
    fun open() {
        kept.value =
            try {
                if (file.isFile) Before.of(JSONObject(disk.read(file) { readUtf8() })) else null
            } catch (_: IOException) {
                null
            } catch (_: JSONException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
    }

    /** Writes down what these books have now in the fields that are going to change. */
    suspend fun remember(a: Api, books: List<Book>, wishes: Map<Detail, Wish>) {
        val changed = wishes.filterValues { it.any }
        val old = books.associate { b ->
            // The server's list of books leaves this one out.
            val m = if (Detail.TOTAL in changed) a.book(b.id).details else b.details
            b.id to changed.keys.associateWith { held(m, it) }
        }
        val u = Before(a.server, changed, old)
        disk.write(file) { writeUtf8(u.toJson().toString()) }
        kept.value = u
    }

    private fun forget() {
        file.delete()
        kept.value = null
    }

    /**
     * What to send so that the books have their old details again: books that get the same ones
     * together. A field that has been changed once more since then is left alone.
     */
    fun steps(u: Before, books: List<Book>): Map<Map<Detail, Wish>, List<Long>> =
        books
            .mapNotNull { b ->
                val back =
                    u.old[b.id]
                        .orEmpty()
                        .filterKeys { d -> Many.has(b, mapOf(d to u.wishes.getValue(d))) }
                        .mapValues { (_, h) ->
                            if (h.empty) Wish(h, How.EMPTY) else Wish(h, How.SET)
                        }
                if (back.isEmpty()) null else back to b.id
            }
            .groupBy({ it.first }, { it.second })

    fun run(shell: ShellViewModel) {
        val a = shell.api ?: return
        val u = kept.value?.takeIf { it.server == a.server } ?: return
        fun failed(e: Exception) {
            shell.problem(e)
            if (e !is SignedOut) shell.refresh()
        }
        // The list as it is now: another device may have changed something.
        Library.refresh(a, ::failed) {
            val steps = steps(u, u.old.keys.mapNotNull { Library.find(it) })
            Work.run(
                {
                    for ((back, ids) in steps) for (part in ids.chunked(Many.PORTION)) for (r in
                        Many.requests(back)) a.editMany(part, r)
                },
                ::failed,
            ) {
                Library.refresh(a, ::failed) {
                    val done =
                        steps.entries.sumOf { (back, ids) ->
                            ids.count { id -> Library.find(id)?.let { Many.has(it, back) } == true }
                        }
                    if (done == steps.values.sumOf { it.size }) forget()
                    shell.tell(Message(Res.string.many_undone, with = arrayOf(done, u.old.size)))
                }
            }
        }
    }
}
