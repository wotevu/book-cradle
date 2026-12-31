package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject

/**
 * Page layout: font, size, spacing, indents and margins. The counterpart of a theme, which holds
 * the colours.
 */
class Layout(val name: String, val values: Map<String, Any>) {
    @Suppress("UNCHECKED_CAST") fun <T : Any> of(p: Pref<T>): T = values[p.key] as? T ?: p.default
}

object Layouts {
    /** The settings a layout consists of. */
    val prefs: List<Pref<*>> =
        listOf(
            S.fontName,
            S.fontSize,
            S.fontWeight,
            S.lineSpace,
            S.paragraphSpace,
            S.fontSpace,
            S.fontScale,
            S.indent,
            S.indentSize,
            S.justify,
            S.hyphenate,
            S.marginLeft,
            S.marginRight,
            S.marginTop,
            S.marginBottom,
        )

    private fun make(name: String, vararg v: Pair<Pref<*>, Any>) =
        Layout(
            name,
            prefs.associate { it.key to it.default } + v.associate { it.first.key to it.second },
        )

    private fun sides(n: Int) = arrayOf<Pair<Pref<*>, Any>>(S.marginLeft to n, S.marginRight to n)

    /** Built-in layouts. The first is the default. */
    val ours =
        listOf(
            make("Standard"),
            make(
                "Compact",
                S.fontSize to 15f,
                S.lineSpace to 0,
                S.indentSize to 1.2f,
                S.marginTop to 6,
                S.marginBottom to 0,
                *sides(14),
            ),
            make("Airy", S.lineSpace to 3, S.marginTop to 24, S.marginBottom to 14, *sides(34)),
            make(
                "Printed book",
                S.fontName to "Literata",
                S.fontSize to 17f,
                S.justify to true,
                S.hyphenate to true,
                S.marginTop to 20,
                S.marginBottom to 10,
                *sides(28),
            ),
            make(
                "Web novel",
                S.fontName to "Atkinson Hyperlegible",
                S.fontSize to 17f,
                S.indent to false,
                S.paragraphSpace to 80,
                *sides(18),
            ),
            make(
                "Large print",
                S.fontName to "Atkinson Hyperlegible",
                S.fontSize to 25f,
                S.fontWeight to 500,
                S.lineSpace to 2,
                S.indent to false,
                S.paragraphSpace to 50,
                *sides(18),
            ),
        )

    /** JSON may return another number type: convert to the type of the setting. */
    private fun fit(p: Pref<*>, v: Any?): Any? =
        when (p.default) {
            is Float -> (v as? Number)?.toFloat()
            is Int -> (v as? Number)?.toInt()
            is Boolean -> v as? Boolean
            else -> v as? String
        }

    fun mine(): List<Layout> =
        if (S.layouts().isEmpty()) emptyList()
        else
            JSONArray(S.layouts()).objects().map { o ->
                val v = o.getJSONObject("values")
                Layout(
                    o.getString("name"),
                    prefs.associate { it.key to (fit(it, v.opt(it.key)) ?: it.default) },
                )
            }

    fun list() = ours + mine()

    private fun keep(l: List<Layout>) =
        S.layouts.set(
            JSONArray(
                    l.map { JSONObject().put("name", it.name).put("values", JSONObject(it.values)) }
                )
                .toString()
        )

    fun now(name: String) = Layout(name, prefs.associate { it.key to it() })

    /** Saves the current settings under this name, replacing a user layout of the same name. */
    fun save(name: String) {
        val n = now(name)
        val m = mine()
        keep(if (m.any { it.name == name }) m.map { if (it.name == name) n else it } else m + n)
    }

    fun rename(from: String, to: String) =
        keep(
            mine()
                .filter { it.name != to || from == to }
                .map { if (it.name == from) Layout(to, it.values) else it }
        )

    fun drop(name: String) = keep(mine().filter { it.name != name })

    fun apply(l: Layout) {
        for (p in prefs) {
            @Suppress("UNCHECKED_CAST") (p as Pref<Any>).set(l.values.getValue(p.key))
        }
    }

    /** Whether the current settings match this layout exactly. */
    fun worn(l: Layout) = prefs.all { it() == l.values[it.key] }

    /**
     * Runs once: if the user had already changed page settings, keeps them and saves them as a
     * layout called [name].
     */
    fun welcome(name: String) {
        if (S.layouts.stored) return
        val used = prefs.any { it.stored }
        S.layouts.put("")
        if (used) for (p in listOf(S.marginTop, S.marginBottom)) if (!p.stored) p.put(0)
        if (used && ours.none { worn(it) }) save(name)
    }
}
