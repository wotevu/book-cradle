package io.github.wotevu.bookcradle.config

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.wotevu.bookcradle.core.Pref
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.res.*
import org.jetbrains.compose.resources.StringResource

/** Settings pages in order. [route] is each page's navigation route. */
enum class Page(
    val label: StringResource,
    val about: StringResource,
    val icon: ImageVector,
) {
    LOOK(Res.string.set_look, Res.string.set_look_about, Icons.moon),
    TAPS(Res.string.set_taps, Res.string.set_taps_about, Icons.touch),
    WORDS(Res.string.set_dictionaries, Res.string.set_dictionaries_about, Icons.library),
    STORED(Res.string.set_stored, Res.string.set_stored_about, Icons.phone),
    REMINDERS(Res.string.set_reminders, Res.string.set_reminders_about, Icons.clock),
    SERVER(Res.string.set_server, Res.string.set_server_about, Icons.server),
    LOCK(Res.string.set_lock, Res.string.set_lock_about, Icons.shield),
    ABOUT(Res.string.about_app, Res.string.set_about_about, Icons.info);

    val route
        get() = "settings/${name.lowercase()}"
}

/** The four tabs of "Taps, swipes and keys". */
enum class Side(val label: StringResource) {
    TAPS(Res.string.set_side_taps),
    SWIPES(Res.string.set_side_swipes),
    KEYS(Res.string.set_side_keys),
    SHAKE(Res.string.set_side_shake),
}

/**
 * One settings row. All rows are listed in [Lines], from which the pages, the search and reset to
 * defaults are built. [key] is its stable identifier: another screen can open the page with this
 * row in view.
 */
sealed class Setting(val key: String, val name: StringResource) {
    var about: StringResource? = null
        private set

    /** Extra search keywords. */
    var words: StringResource? = null
        private set

    /** Switches this row depends on; it is hidden while any of them is off. */
    var under: List<Pref<Boolean>> = emptyList()
        private set

    /** Whether the row is available at all; checked once per composition. */
    var there: () -> Boolean = { true }
        private set

    /** Extra work after a change, besides notifying settings listeners. */
    var then: () -> Unit = {}
        private set

    /** Preferences the row stores, used for undo and reset. */
    abstract val prefs: List<Pref<*>>

    val shown
        get() = under.all { it() }

    fun with(
        about: StringResource? = null,
        words: StringResource? = null,
        under: List<Pref<Boolean>> = emptyList(),
        there: () -> Boolean = { true },
        then: () -> Unit = {},
    ): Setting {
        this.about = about
        this.words = words
        this.under = under
        this.there = there
        this.then = then
        return this
    }

    class Switch(name: StringResource, val pref: Pref<Boolean>) : Setting(pref.key, name) {
        override val prefs = listOf(pref)

        fun set(on: Boolean) {
            pref.set(on)
            then()
        }
    }

    /** A choice among a few options. [beside]: all of them fit side by side. */
    class Choice(
        name: StringResource,
        val options: List<StringResource>,
        val pref: Pref<*>,
        val read: () -> Int,
        private val write: (Int) -> Unit,
        val beside: Boolean = false,
    ) : Setting(pref.key, name) {
        override val prefs = listOf(pref)
        val now
            get() = read().coerceIn(options.indices)

        fun set(i: Int) {
            write(i)
            then()
        }
    }

    /**
     * A number. [slide]: uses a slider, for large ranges. It can also be typed, in the displayed
     * unit divided by [parts].
     */
    class Number(
        name: StringResource,
        override val prefs: List<Pref<*>>,
        val range: IntRange,
        val step: Int,
        val slide: Boolean,
        val read: () -> Int,
        private val write: (Int) -> Unit,
        val show: @Composable (Int) -> String,
    ) : Setting(prefs[0].key, name) {
        fun set(v: Int) {
            write(v.coerceIn(range))
            then()
        }
    }

    /** A time of day, stored as "6:00". */
    class Time(name: StringResource, val pref: Pref<String>) : Setting(pref.key, name) {
        override val prefs = listOf(pref)
    }

    /** Text input. [fits] rejects invalid values. */
    class Words(
        name: StringResource,
        val pref: Pref<String>,
        val lines: Int = 1,
        val wrong: StringResource? = null,
        val fits: (String) -> Boolean = { true },
    ) : Setting(pref.key, name) {
        override val prefs = listOf(pref)
    }

    /** Action for a tap, swipe or key. [none] describes what happens when no action is set. */
    class Slot(name: StringResource, val pref: Pref<String>) : Setting(pref.key, name) {
        override val prefs = listOf(pref)
    }

    /** Which buttons are shown, and in what order. */
    class Order(
        name: StringResource,
        val pref: Pref<String>,
        val all: List<String>,
        val label: (String) -> StringResource,
    ) : Setting(pref.key, name) {
        override val prefs = listOf(pref)
    }

    /** Opens something or runs an action. [value] is a short description of the current state. */
    class Link(
        key: String,
        name: StringResource,
        val icon: ImageVector? = null,
        val leads: Boolean = true,
        val value: (@Composable () -> String?)? = null,
        val go: SettingsWays.() -> Unit,
    ) : Setting(key, name) {
        override val prefs = emptyList<Pref<*>>()
    }

    /** A row with custom content. */
    class Own(
        key: String,
        name: StringResource,
        override val prefs: List<Pref<*>> = emptyList(),
        val content: @Composable (Setting, SettingsWays) -> Unit,
    ) : Setting(key, name)
}

/**
 * Rows grouped under a name. [bare]: its single row is drawn edge to edge and handles the side
 * padding itself.
 */
class Section(
    val name: StringResource?,
    val lines: List<Setting>,
    val note: StringResource? = null,
    val side: Side? = null,
    val bare: Boolean = false,
)

/** A row together with its location. */
class Placed(val page: Page, val section: Section, val setting: Setting)
