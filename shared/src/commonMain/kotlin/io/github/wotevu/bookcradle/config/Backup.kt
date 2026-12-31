package io.github.wotevu.bookcradle.config

import io.github.wotevu.bookcradle.core.Aloud
import io.github.wotevu.bookcradle.core.Rules
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Session
import io.github.wotevu.bookcradle.json.JSONException
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.time.today

/** Settings, page themes and replacement rules in one file. The sign-in is never included. */
object Backup {
    fun name() = "book-cradle-${today()}.json"

    fun write(): ByteArray =
        JSONObject()
            .put("app", "Book Cradle")
            .put("settings", JSONObject(S.export()))
            .put("rules", Rules.export())
            .toString(1)
            .encodeToByteArray()

    class Read(private val settings: JSONObject, private val rules: JSONObject) {
        /** Replaces everything a backup contains. */
        fun put() {
            // Whether this device uses a server is not restored from a backup.
            val alone = S.noServer()
            S.restore(settings.toString())
            S.noServer.set(alone)
            Rules.import(rules)
            // The open book, which text-to-speech may be reading, is re-split with the new rules.
            Session.open?.forget()
            Rules.changed(Rules.Kind.PAGE)
            Aloud.rebuild()
        }
    }

    /**
     * Null if the file is not a backup. Nothing is changed, even if only one of the lists in it is
     * damaged.
     */
    fun read(file: ByteArray): Read? =
        try {
            val o = JSONObject(file.decodeToString())
            val rules = o.getJSONObject("rules")
            for (list in rules.keys()) Rules.parse(rules.getString(list))
            Read(o.getJSONObject("settings"), rules)
        } catch (_: JSONException) {
            null
        }
}
