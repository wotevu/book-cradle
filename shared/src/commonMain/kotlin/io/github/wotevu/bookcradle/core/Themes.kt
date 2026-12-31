package io.github.wotevu.bookcradle.core

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.time.now
import kotlinx.datetime.LocalTime

/**
 * A page theme. [all] holds every visual setting for user themes; built-in ones only set colours
 * and texture.
 */
class Theme(
    val name: String,
    val text: Int,
    val back: Int,
    val texture: String,
    val all: JSONObject? = null,
) {
    fun write(): JSONObject =
        JSONObject()
            .put("name", name)
            .put("text", text)
            .put("back", back)
            .put("texture", texture)
            .apply { all?.let { put("all", it) } }
}

object Themes {
    const val DAY = "Day Theme"
    const val NIGHT = "Night Theme"

    private fun c(l: Long) = l.toInt()

    private val ours =
        listOf(
            Theme(DAY, c(0xFF222222), c(0xFFF6F1E4), "day-paper"),
            Theme(NIGHT, c(0xFFCCCCCC), c(0xFF000000), "night-paper"),
            Theme("Night weave", c(0xFFCCCCCC), c(0xFF000000), "night-weave"),
            Theme("Pure white", c(0xFF000000), c(0xFFFFFFFF), ""),
            Theme("Old paper", c(0xFF2A2118), c(0xFFE9D9B5), "day-old"),
            Theme("Light weave", c(0xFF222222), c(0xFFE7E4DE), "day-weave"),
            Theme("True black", c(0xFFBBBBBB), c(0xFF000000), ""),
            Theme("Deep blue", c(0xFFA9B9CC), c(0xFF17202E), "night-blue"),
            Theme("Slate", c(0xFFC8C8C8), c(0xFF23282C), "night-slate"),
            Theme("Meadow", c(0xFF173F2A), c(0xFFCFE3C8), "day-green"),
            Theme("Rose", c(0xFF4A3A3A), c(0xFFF1DAD5), "day-rose"),
            Theme("Parchment", c(0xFF3B2F1C), c(0xFFE4CFA2), "day-parchment"),
            Theme("Leather", c(0xFFD8C7AE), c(0xFF2B2019), "night-leather"),
            Theme("Cradle night", c(0xFFEADFC9), c(0xFF1C1917), "night-leather"),
            Theme("Cradle day", c(0xFF2B2420), c(0xFFF6F1E8), "day-paper"),
        )

    private fun read(o: JSONObject) =
        Theme(
            o.getString("name"),
            o.getInt("text"),
            o.getInt("back"),
            o.getString("texture"),
            o.optJSONObject("all"),
        )

    private fun saved(): List<Theme> =
        if (S.themes().isEmpty()) emptyList() else JSONArray(S.themes()).objects().map { read(it) }

    /**
     * Saved themes replace built-in ones of the same name. Deleted built-ins are remembered by
     * name.
     */
    fun list(): List<Theme> {
        val mine = saved()
        val gone = S.strings(S.themesGone)
        return ours
            .map { o -> mine.firstOrNull { it.name == o.name } ?: o }
            .filter { it.name !in gone } + mine.filter { m -> ours.none { it.name == m.name } }
    }

    fun current(name: String) =
        Theme(
            name,
            S.fontColor(),
            S.backColor(),
            S.texture(),
            JSONObject().apply { for (p in S.visual) put(p.key, p()) },
        )

    private fun keep(l: List<Theme>) = S.themes.set(JSONArray(l.map { it.write() }).toString())

    fun save(t: Theme) {
        keep(saved().filter { it.name != t.name } + t)
        S.save(S.themesGone, S.strings(S.themesGone).filter { it != t.name })
    }

    fun drop(name: String) {
        keep(saved().filter { it.name != name })
        if (ours.any { it.name == name }) S.save(S.themesGone, S.strings(S.themesGone) + name)
    }

    fun export(): String = JSONArray(saved().map { it.write() }).toString(1)

    fun import(text: String): Int {
        val l = JSONArray(text).objects().map { read(it) }
        l.forEach { save(it) }
        return l.size
    }

    fun apply(t: Theme) {
        if (!S.themeColorsOnly()) t.all?.let { S.import(it.toString()) }
        S.fontColor.set(t.text)
        S.backColor.set(t.back)
        S.texture.set(t.texture)
        S.theme.set(t.name)
    }

    fun apply(name: String) {
        list().firstOrNull { it.name == name }?.let { apply(it) }
    }

    /** Day/night button: from any dark theme to the day theme and back. */
    fun swap() = apply(if (dark(S.fontColor())) DAY else NIGHT)

    fun dark(text: Int) = Color(text).luminance() > .3f

    private fun time(s: String): LocalTime =
        s.split(':').let {
            LocalTime(
                it[0].trim().toInt().coerceIn(0, 23),
                it.getOrElse(1) { "0" }.trim().toInt().coerceIn(0, 59),
            )
        }

    /**
     * "Automatic day night mode switch". Acts once when the time comes, so a manually chosen theme
     * stays until then. Returns the new brightness in percent, if one is wanted.
     */
    fun tick(now: LocalTime = now().time, system: Boolean? = null): Int? {
        val day =
            when {
                S.followSystem() && system != null -> !system
                !S.autoTheme() -> {
                    S.period.set("")
                    return null
                }
                else -> {
                    val a = time(S.dayTime())
                    val b = time(S.nightTime())
                    if (a < b) now >= a && now < b else now >= a || now < b
                }
            }
        val period = if (day) "day" else "night"
        if (S.period() == period) return null
        val first = S.period().isEmpty()
        S.period.set(period)
        if (S.followSystem() || (if (day) S.dayTimeOn() else S.nightTimeOn())) {
            if (!first || dark(S.fontColor()) == day) apply(if (day) DAY else NIGHT)
        } else return null
        return if (day) S.dayBright().takeIf { S.dayBrightOn() }
        else S.nightBright().takeIf { S.nightBrightOn() }
    }
}
