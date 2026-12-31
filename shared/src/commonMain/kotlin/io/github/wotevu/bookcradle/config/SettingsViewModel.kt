package io.github.wotevu.bookcradle.config

import androidx.lifecycle.ViewModel
import io.github.wotevu.bookcradle.core.Act
import io.github.wotevu.bookcradle.core.Pref
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.res.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.jetbrains.compose.resources.StringResource

/** Bottom sheets of the settings screens. */
sealed interface Ask {
    class Pick(val line: Setting.Choice) : Ask

    /** [now] is the slot's current action; [put] stores a new one. [place] names the slot. */
    class Action(val place: String, val now: Act, val put: (Act) -> Unit) : Ask

    class Type(val line: Setting.Words) : Ask

    class Figure(val line: Setting.Number) : Ask

    class Clock(val line: Setting.Time) : Ask

    class Order(val line: Setting.Order) : Ask

    /** Waits for a key press. */
    data object Key : Ask

    class Tell(val name: StringResource, val text: StringResource) : Ask

    class Sure(
        val name: StringResource,
        val text: StringResource,
        val yes: StringResource,
        val act: SettingsWays.() -> Unit,
    ) : Ask

    /** A long text, such as a license. */
    class Paper(val name: String, val text: String) : Ask

    data object Crash : Ask
}

/**
 * State of the settings screens: search, open sheet and highlighted row. Setting values are read
 * where they are displayed.
 */
class SettingsViewModel : ViewModel() {
    private val typed = MutableStateFlow("")
    val find: StateFlow<String> = typed.asStateFlow()
    private val hits = MutableStateFlow<List<Placed>>(emptyList())
    val found: StateFlow<List<Placed>> = hits.asStateFlow()

    fun search(words: String) {
        typed.value = words
        hits.value = Lines.search(words) { say(it) }
    }

    private val open = MutableStateFlow<Ask?>(null)
    val ask: StateFlow<Ask?> = open.asStateFlow()

    fun show(a: Ask?) {
        open.value = a
    }

    fun close() = show(null)

    /** Key of the row to scroll into view. */
    private val wanted = MutableStateFlow<String?>(null)
    val aim: StateFlow<String?> = wanted.asStateFlow()

    fun aimed() {
        wanted.value = null
    }

    fun look(page: Page, key: String?) {
        val p = key?.let { Lines.find(page, it) }?.let { Lines.seen(it) }
        p?.section?.side?.let { turned.value = it }
        wanted.value = p?.setting?.key
    }

    private var begun = false

    /**
     * The page the activity was asked to open. Applied once, so rotation does not scroll to the row
     * again.
     */
    fun begin(route: String, key: String?) {
        if (begun) return
        begun = true
        Page.entries.firstOrNull { it.route == route }?.let { look(it, key) }
    }

    /** A key pressed for the extra keys list is added at once, then its action is asked for. */
    fun key(code: Int) {
        val now = KeyMap.now()[code] ?: Act.NONE.also { KeyMap.put(code, it) }
        show(
            Ask.Action(say(Res.string.set_key_named, KeyMap.name(code)), now) {
                KeyMap.put(code, it)
            }
        )
    }

    // ---- Tap and swipe map

    private val turned = MutableStateFlow(Side.TAPS)
    val side: StateFlow<Side> = turned.asStateFlow()

    fun turn(to: Side) {
        turned.value = to
    }

    /** Selection in each diagram: a square, a zone or a swipe. */
    private val picked = MutableStateFlow(mapOf<Field, Int>())
    val square: StateFlow<Map<Field, Int>> = picked.asStateFlow()

    fun pick(field: Field, i: Int) = picked.update { it + (field to i) }

    /** The nine-square layout as it was before being turned off here. */
    private var nine = ""

    fun squares(on: Boolean) {
        if (on)
            S.grid.set(
                nine.ifEmpty {
                    io.github.wotevu.bookcradle.json
                        .JSONArray(Squares.first().map { it.name })
                        .toString()
                }
            )
        else {
            nine = S.grid()
            S.grid.set("")
        }
    }

    /** Selects a preset layout, which replaces the nine squares. */
    fun zones(i: Int) {
        if (S.grid().isNotEmpty()) squares(false)
        S.tapZones.set(i)
    }
}

/** A page's settings as they were when it was opened. Lives as long as the page. */
class Before : ViewModel() {
    private var was: Map<Pref<*>, Any>? = null

    fun note(prefs: List<Pref<*>>) {
        if (was == null) was = prefs.associateWith { it() }
    }

    fun changed(prefs: List<Pref<*>>) =
        was?.let { w -> prefs.any { it in w && it() != w[it] } } == true

    fun undo(lines: List<Setting>) {
        val w = was ?: return
        put(lines) { w[it] ?: it() }
    }

    companion object {
        /**
         * Sets each preference of these [lines] to [from], with the same side effects as a manual
         * change.
         */
        fun put(lines: List<Setting>, from: (Pref<*>) -> Any) {
            val then = ArrayList<() -> Unit>()
            for (l in lines) {
                var new = false
                for (p in l.prefs) if (from(p) != p()) {
                    new = true
                    p.take(from(p))
                }
                if (new) then += l.then
            }
            then.distinct().forEach { it() }
        }

        @Suppress("UNCHECKED_CAST") private fun Pref<*>.take(v: Any) = (this as Pref<Any>).set(v)

        fun asItCame(lines: List<Setting>) = put(lines) { it.default }
    }
}
