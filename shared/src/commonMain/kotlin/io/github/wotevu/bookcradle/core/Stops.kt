package io.github.wotevu.bookcradle.core

import com.russhwolf.settings.Settings
import com.russhwolf.settings.set
import io.github.wotevu.bookcradle.json.JSONException
import io.github.wotevu.bookcradle.json.JSONObject
import kotlin.math.abs

/**
 * Where reading stopped: chapter name and amount left. Only an open book knows this, so it is saved
 * while open, for screens shown later. Optional: without it a book shows only its percentage.
 */
object Stops {
    /** [letters]: approximate characters left in the book. */
    class Stop(val chapter: String, val letters: Long, val percent: Float) {
        /** Minutes left at the user's reading speed. */
        fun minutes(): Int = (letters / Stats.perMinute()).toInt()
    }

    private const val MOST = 40
    private lateinit var store: Settings

    fun open(kept: Settings) {
        store = kept
    }

    /** Saves the position of the open book. */
    fun note(s: Session? = Session.open) {
        val p = s?.place ?: return
        if (p.spine !in 0 until s.count) return
        val chapter = if (s.contents.toc.isEmpty()) "" else s.chapterName(p.spine)
        val letters = s.lettersAfter(p.spine) + (s.lettersIn(p.spine) - p.letter).coerceAtLeast(0)
        store["${s.book.id}"] =
            JSONObject()
                .put("chapter", chapter)
                .put("letters", letters)
                .put("percent", p.percent.toDouble())
                .put("time", p.time)
                .toString()
        // Drop the oldest so this does not grow.
        if (store.size > MOST)
            store.keys
                .sortedBy {
                    try {
                        JSONObject(store.getString(it, "")).optLong("time")
                    } catch (_: JSONException) {
                        0L
                    }
                }
                .take(store.size - MOST)
                .forEach { store.remove(it) }
    }

    /** Null if unknown on this device, or if the book has since been read further elsewhere. */
    fun of(b: Book): Stop? {
        val o =
            try {
                JSONObject(store.getStringOrNull("${b.id}") ?: return null)
            } catch (_: JSONException) {
                return null
            }
        val s =
            Stop(o.text("chapter"), o.optLong("letters"), o.optDouble("percent", -1.0).toFloat())
        return s.takeIf { abs(it.percent - b.percent) < .5f }
    }
}
