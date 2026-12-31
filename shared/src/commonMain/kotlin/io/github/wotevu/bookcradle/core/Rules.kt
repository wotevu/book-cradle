package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONException
import io.github.wotevu.bookcradle.json.JSONObject
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/** Replace [from] with [to]. */
data class Rule(val from: String, val to: String)

/**
 * Replacement lists. [Kind.PAGE] changes the displayed text (and so what is read aloud),
 * [Kind.SPEECH] only what is spoken. Each has a list for all books and one per book.
 */
object Rules {
    enum class Kind {
        PAGE,
        SPEECH,
    }

    private val lock = SynchronizedObject()
    private val lists = LinkedHashMap<Pair<Kind, Long?>, List<Rule>>()
    /**
     * Only accessed while locked: a chapter processed on another thread must not restore old rules
     * after a save.
     */
    private val compiled = HashMap<String, List<Swap>>()

    suspend fun open() {
        val rows = Db.ask { it.tables().rules() }.orEmpty()
        synchronized(lock) {
            lists.clear()
            for ((list, l) in rows.groupBy { Kind.valueOf(it.kind) to it.book }) lists[list] =
                l.map {
                    Rule(it.from, it.to)
                }
            compiled.clear()
        }
    }

    /** Called after a list was saved. */
    var changed: (Kind) -> Unit = {}
    /** For read aloud, which continues without a reader screen. */
    var spoken: () -> Unit = {}

    internal fun rows(kind: Kind, book: Long?, rules: List<Rule>) = rules.mapIndexed { i, r ->
        RuleRow(0, kind.name, book, i, r.from, r.to)
    }

    fun list(kind: Kind, book: Long?): List<Rule> =
        synchronized(lock) { lists[kind to book] ?: emptyList() }

    fun save(kind: Kind, book: Long?, rules: List<Rule>) = save(kind, mapOf(book to rules))

    /** Saves several lists: all are written before listeners are called. */
    fun save(kind: Kind, lists: Map<Long?, List<Rule>>) {
        keep(kind, lists)
        if (kind == Kind.SPEECH) spoken()
        changed(kind)
    }

    private fun keep(kind: Kind, saved: Map<Long?, List<Rule>>) =
        synchronized(lock) {
            val new = saved.mapValues { it.value.toList() }
            for ((book, rules) in new) lists[kind to book] = rules
            Db.write { t ->
                for ((book, rules) in new) {
                    t.dropRules(kind.name, book)
                    t.addRules(rows(kind, book, rules))
                }
            }
            compiled.clear()
        }

    // The names of the lists in a backup.

    private fun key(kind: Kind, book: Long?) = "${kind.name}:${book ?: "all"}"

    private fun list(key: String): Pair<Kind, Long?>? {
        val kind = Kind.entries.firstOrNull { it.name == key.substringBefore(':') } ?: return null
        val book = key.substringAfter(':', "")
        return if (book == "all") kind to null else book.toLongOrNull()?.let { kind to it }
    }

    /** All lists, for a backup. */
    fun export(): JSONObject =
        synchronized(lock) {
            JSONObject().apply {
                for ((list, rules) in lists) put(key(list.first, list.second), write(rules))
            }
        }

    /** Restores all lists from a backup; if one cannot be parsed, nothing changes. */
    fun import(o: JSONObject) {
        val new = LinkedHashMap<Pair<Kind, Long?>, List<Rule>>()
        for (k in o.keys()) {
            val rules = parse(o.getString(k))
            list(k)?.let { new[it] = rules }
        }
        synchronized(lock) {
            lists.clear()
            lists.putAll(new)
            Db.write { t ->
                t.noRules()
                for ((list, rules) in new) t.addRules(rows(list.first, list.second, rules))
            }
            compiled.clear()
        }
    }

    fun parse(text: String): List<Rule> =
        JSONArray(text).let { a ->
            List(a.length()) { i ->
                a.getJSONArray(i).let { Rule(it.getString(0), it.getString(1)) }
            }
        }

    fun write(rules: List<Rule>): String =
        JSONArray(rules.map { JSONArray(listOf(it.from, it.to)) }).toString()

    /**
     * Export format: one "from=to" per line. Lists that lines cannot represent ("=" in the search
     * text, tab, line break) are written as JSON, which [read] restores exactly.
     */
    fun file(rules: List<Rule>): String {
        val lines = rules.joinToString("\n") { "${it.from}=${it.to}" }
        return if (read(lines) == rules) lines else write(rules)
    }

    /** Reads an import file: the JSON format, or one "from=to" per line. */
    fun read(file: String): List<Rule> {
        val text = file.removePrefix("\uFEFF")
        // The JSON format is one array spanning the whole file. The JSON reader stops at the first
        // "]", so a first line "[]=" would swallow the file.
        val all = text.trim()
        if (all.startsWith("[") && all.endsWith("]"))
            try {
                val own = parse(all)
                if (own.isNotEmpty() || all.substring(1, all.length - 1).isBlank()) return own
            } catch (_: JSONException) {} // then it is a line like "[TN]="
        return text
            .lines()
            .filter { '=' in it || '\t' in it }
            .map { line ->
                line.split(if ('\t' in line) '\t' else '=', limit = 2).let { Rule(it[0], it[1]) }
            }
            .filter { it.from.isNotEmpty() }
    }

    /**
     * A rule starting with * is always plain text. An invalid regex is treated as plain text, so
     * one mistake does not break the rest.
     */
    fun compile(rules: List<Rule>, regex: Boolean): List<Swap> =
        rules
            .filter { it.from.isNotEmpty() && it.from != "*" }
            .map { r ->
                val from = if (regex) r.from.removePrefix("*") else r.from
                val find =
                    if (!regex || r.from.startsWith("*")) null
                    else
                        try {
                            Regex(from).takeIf { !it.matches("") }
                        } catch (_: IllegalArgumentException) {
                            null
                        }
                if (find == null) Swap(Regex.fromLiteral(from), r.to, false)
                else Swap(find, r.to, true)
            }

    /** This book's rules first, then the global ones. */
    fun active(kind: Kind, book: Long): List<Swap> =
        synchronized(lock) {
            compiled.getOrPut("${kind.name}:$book") {
                val regex = if (kind == Kind.PAGE) S.nameRegex() else S.speechRegex()
                compile(list(kind, book), regex) + compile(list(kind, null), regex)
            }
        }

    fun forget() = synchronized(lock) { compiled.clear() }

    fun apply(rules: List<Swap>, text: String): String =
        rules.fold(text) { s, rule ->
            var from = 0
            val out = StringBuilder()
            for (m in rule.matches(s)) {
                out.append(s, from, m.range.first).append(rule.with(m))
                from = m.range.last + 1
            }
            if (from == 0) s else out.append(s, from, s.length).toString()
        }
}

/** A rule ready for use: what to find, and what to put there. */
class Swap(private val find: Regex, private val to: String, private val groups: Boolean) {
    /** Empty matches replace nothing. */
    fun matches(text: String): Sequence<MatchResult> =
        find.findAll(text).filter { it.value.isNotEmpty() }

    /** `$1` stands for that group if the regex has it; any other `$` is an ordinary character. */
    fun with(m: MatchResult): String {
        if (!groups || '$' !in to) return to
        val last = m.groups.size - 1
        val out = StringBuilder()
        var i = 0
        while (i < to.length) {
            var group = if (to[i] == '$') to.getOrNull(i + 1)?.digitToIntOrNull() else null
            if (group == null || group > last) {
                out.append(to[i++])
                continue
            }
            i += 2
            while (i < to.length) {
                val longer = group!! * 10 + (to[i].digitToIntOrNull() ?: break)
                if (longer > last) break
                group = longer
                i++
            }
            out.append(m.groups[group!!]?.value ?: "")
        }
        return out.toString()
    }
}
