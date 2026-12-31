package io.github.wotevu.bookcradle.config

import androidx.compose.runtime.Composable
import io.github.wotevu.bookcradle.core.Act
import io.github.wotevu.bookcradle.core.Crashes
import io.github.wotevu.bookcradle.core.Fetcher
import io.github.wotevu.bookcradle.core.Keep
import io.github.wotevu.bookcradle.core.Pref
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Start
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.core.fixed
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.fromSettings
import io.github.wotevu.bookcradle.reader.Panels
import io.github.wotevu.bookcradle.reader.menu.word
import io.github.wotevu.bookcradle.res.*
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * All settings rows, page by page. What a menu in a book, the Library or the journal offers has no
 * row here.
 */
object Lines {
    private fun switch(name: StringResource, p: Pref<Boolean>) = Setting.Switch(name, p)

    private fun number(
        name: StringResource,
        p: Pref<Int>,
        range: IntRange,
        step: Int = 1,
        slide: Boolean = false,
        show: @Composable (Int) -> String = { "$it" },
    ) = Setting.Number(name, listOf(p), range, step, slide, { p() }, { p.set(it) }, show)

    private fun share(name: StringResource, p: Pref<Int>, range: IntRange, step: Int = 1) =
        number(name, p, range, step, true) { stringResource(Res.string.percent, it) }

    private fun choice(
        name: StringResource,
        p: Pref<Int>,
        options: List<StringResource>,
        beside: Boolean = false,
    ) = Setting.Choice(name, options, p, { p() }, { p.set(it) }, beside)

    /** A switch whose two sides both have a label; the first is "off". */
    private fun either(
        name: StringResource,
        p: Pref<Boolean>,
        off: StringResource,
        on: StringResource,
    ) =
        Setting.Choice(
            name,
            listOf(off, on),
            p,
            { if (p()) 1 else 0 },
            { p.set(it == 1) },
            beside = true,
        )

    /** A choice among a few numbers. */
    private fun oneOf(
        name: StringResource,
        p: Pref<Int>,
        values: List<Int>,
        labels: List<StringResource>,
    ) =
        Setting.Choice(
            name,
            labels,
            p,
            {
                values.indexOf(p()).let {
                    if (it < 0) values.indexOfFirst { v -> v >= p() }.coerceAtLeast(0) else it
                }
            },
            { p.set(values[it]) },
        )

    private fun slot(name: StringResource, p: Pref<String>) = Setting.Slot(name, p)

    // ---- Controls

    private val taps =
        listOf(
            Section(
                null,
                listOf(
                    Setting.Own(
                            "taps",
                            Res.string.set_map,
                            listOf(S.grid, S.tapZones, S.tapTop, S.tapBottom),
                        ) { _, w ->
                            TapsMap(w.vm)
                        }
                        .with(words = Res.string.set_map_words)
                ),
                side = Side.TAPS,
                bare = true,
            ),
            Section(
                Res.string.set_hold,
                listOf(
                    slot(Res.string.set_long_press, S.longTap)
                        .with(words = Res.string.set_long_press_words),
                    Setting.Number(
                            Res.string.set_long_time,
                            listOf(S.longTapTime),
                            20..150,
                            5,
                            true,
                            { (S.longTapTime() * 100).roundToInt() },
                            { S.longTapTime.set(it / 100f) },
                        ) {
                            stringResource(
                                Res.string.set_seconds,
                                (it / 100f).fixed(2),
                            )
                        }
                        .with(words = Res.string.set_long_press_words),
                    switch(Res.string.set_corner, S.tapBookmark)
                        .with(Res.string.set_corner_about, Res.string.set_corner_words),
                ),
                side = Side.TAPS,
            ),
            Section(
                Res.string.set_line,
                listOf(
                        slot(Res.string.set_bar_left, S.barLeft),
                        slot(Res.string.set_bar_middle, S.barMiddle),
                        slot(Res.string.set_bar_right, S.barRight),
                        slot(Res.string.set_bar_long_left, S.barLongLeft),
                        slot(Res.string.set_bar_long_middle, S.barLongMiddle),
                        slot(Res.string.set_bar_long_right, S.barLongRight),
                    )
                    .map { it.with(words = Res.string.set_bar_words) },
                side = Side.TAPS,
            ),
            Section(
                Res.string.set_dead,
                listOf(
                    switch(Res.string.set_dead_on, S.deadEdge)
                        .with(Res.string.set_dead_about, Res.string.set_dead_words),
                    share(Res.string.set_left, S.deadLeft, 0..25)
                        .with(under = listOf(S.deadEdge), words = Res.string.set_dead_words),
                    share(Res.string.set_right, S.deadRight, 0..25)
                        .with(under = listOf(S.deadEdge), words = Res.string.set_dead_words),
                    share(Res.string.set_top, S.deadTop, 0..25)
                        .with(under = listOf(S.deadEdge), words = Res.string.set_dead_words),
                    share(Res.string.set_bottom, S.deadBottom, 0..25)
                        .with(under = listOf(S.deadEdge), words = Res.string.set_dead_words),
                ),
                side = Side.TAPS,
            ),
            Section(
                Res.string.set_selected,
                listOf(
                    Setting.Order(
                            Res.string.set_selection,
                            S.selectionButtons,
                            Panels.selectionNames,
                        ) {
                            selection.getValue(it)
                        }
                        .with(Res.string.set_selection_about, Res.string.set_selection_words)
                ),
                side = Side.TAPS,
            ),
            Section(
                null,
                listOf(
                    Setting.Own(
                            "swipes",
                            Res.string.set_swipes_map,
                            listOf(S.swipeLeft, S.swipeRight, S.swipeDown, S.swipeUp),
                        ) { _, w ->
                            SwipesMap(w.vm)
                        }
                        .with(words = Res.string.set_swipes_words)
                ),
                side = Side.SWIPES,
                bare = true,
            ),
            Section(
                Res.string.set_edges,
                listOf(
                    switch(Res.string.set_edge_font, S.edgeFont),
                    Setting.Choice(
                            Res.string.set_edge_font_side,
                            listOf(Res.string.set_left, Res.string.set_right),
                            S.edgeFontLeft,
                            { if (S.edgeFontLeft()) 0 else 1 },
                            { S.edgeFontLeft.set(it == 0) },
                            beside = true,
                        )
                        .with(under = listOf(S.edgeFont)),
                    switch(Res.string.set_pinch, S.pinchFont)
                        .with(words = Res.string.set_pinch_words),
                ),
                side = Side.SWIPES,
            ),
            Section(
                Res.string.set_volume,
                listOf(
                    slot(Res.string.set_volume_up, S.keyVolumeUp),
                    slot(Res.string.set_volume_down, S.keyVolumeDown),
                ),
                note = Res.string.set_volume_note,
                side = Side.KEYS,
            ),
            Section(
                Res.string.set_headset,
                listOf(
                    slot(Res.string.set_headset_play, S.headsetPlay),
                    slot(Res.string.set_media_next, S.mediaNext),
                    slot(Res.string.set_media_previous, S.mediaPrevious),
                    slot(Res.string.set_media_pause, S.mediaPause),
                ),
                side = Side.KEYS,
            ),
            Section(
                Res.string.set_buttons,
                listOf(
                    slot(Res.string.set_key_back, S.keyBack),
                    slot(Res.string.set_key_menu, S.keyMenu),
                    slot(Res.string.set_key_search, S.keySearch),
                    slot(Res.string.set_key_camera, S.keyCamera),
                ),
                side = Side.KEYS,
            ),
            Section(
                Res.string.set_pad,
                listOf(
                        slot(Res.string.set_pad_up, S.padUp),
                        slot(Res.string.set_pad_down, S.padDown),
                        slot(Res.string.set_pad_left, S.padLeft),
                        slot(Res.string.set_pad_right, S.padRight),
                        slot(Res.string.set_pad_center, S.padCenter),
                    )
                    .map { it.with(words = Res.string.set_pad_words) },
                side = Side.KEYS,
            ),
            Section(
                Res.string.set_other_keys,
                listOf(
                    Setting.Own(S.keyMap.key, Res.string.set_other_keys, listOf(S.keyMap)) { _, w ->
                            OtherKeys(w.vm)
                        }
                        .with(words = Res.string.set_other_keys_words)
                ),
                side = Side.KEYS,
            ),
            Section(
                Res.string.set_shake,
                listOf(
                    slot(Res.string.set_shake_slot, S.shake),
                    number(Res.string.set_sense, S.shakeSense, 1..100, slide = true)
                        .with(Res.string.set_shake_sense_about),
                ),
                side = Side.SHAKE,
            ),
            Section(
                Res.string.set_tilt,
                listOf(
                    switch(Res.string.act_tilt, S.tilt).with(words = Res.string.set_tilt_words),
                    slot(Res.string.set_tilt_right, S.tiltDown).with(under = listOf(S.tilt)),
                    number(Res.string.set_tilt_right_sense, S.tiltSense, 1..100, slide = true)
                        .with(under = listOf(S.tilt)),
                    slot(Res.string.set_tilt_left, S.tiltUp).with(under = listOf(S.tilt)),
                    number(Res.string.set_tilt_left_sense, S.tiltUpSense, 1..100, slide = true)
                        .with(under = listOf(S.tilt)),
                ),
                side = Side.SHAKE,
            ),
        )

    private val selection =
        mapOf(
            "Copy" to Res.string.set_sel_copy,
            "Highlight" to Res.string.set_sel_highlight,
            "Note" to Res.string.set_sel_note,
            "Dict." to Res.string.set_sel_dict,
            "Speak" to Res.string.read_aloud,
            "Share" to Res.string.set_sel_share,
            "Search" to Res.string.set_sel_search,
            "Translate" to Res.string.set_sel_translate,
        )

    // ---- Dictionaries

    private val dictionaries =
        listOf(
            Section(
                null,
                listOf(
                    Setting.Own("dictionaries", Res.string.set_dictionaries) { _, w ->
                            DictionaryRows(w::removeDictionary)
                        }
                        .with(words = Res.string.set_dictionary_words),
                    Setting.Link(
                            "addDictionary",
                            Res.string.dictionary_add,
                            Icons.plus,
                            leads = false,
                        ) {
                            addDictionary()
                        }
                        .with(Res.string.dictionary_add_about, Res.string.set_dictionary_words),
                    Setting.Own(
                            S.dictionaryGoogle.key,
                            Res.string.dictionary_google,
                            listOf(S.dictionaryGoogle),
                        ) { _, _ ->
                            GoogleRow()
                        }
                        .with(
                            Res.string.dictionary_google_about,
                            Res.string.set_dictionary_words,
                            there = { S.dictionary() == 0 },
                        ),
                ),
            ),
            Section(
                Res.string.set_dictionary_hold,
                listOf(
                    choice(
                            Res.string.set_dictionary,
                            S.dictionary,
                            listOf(
                                Res.string.set_dictionary_own,
                                Res.string.set_dictionary_app,
                                Res.string.set_dictionary_web,
                            ),
                        )
                        .with(words = Res.string.set_dictionary_words),
                    Setting.Words(
                            Res.string.set_dictionary_url,
                            S.dictionaryUrl,
                            wrong = Res.string.set_dictionary_wrong,
                        ) {
                            "%s" in it
                        }
                        .with(Res.string.set_dictionary_url_about, there = { S.dictionary() == 2 }),
                    switch(Res.string.set_meaning, S.meaning)
                        .with(
                            Res.string.set_meaning_about,
                            Res.string.set_dictionary_words,
                            there = { S.dictionary() == 0 },
                        ),
                    switch(Res.string.set_dictionary_now, S.dictionaryAtOnce)
                        .with(
                            words = Res.string.set_dictionary_words,
                            there = { S.dictionary() != 0 },
                        ),
                ),
            ),
        )

    // ---- Library

    private val signedIn = { Keep.signedIn }
    private val trim: () -> Unit = { Work.run({ Fetcher.trim() }) }
    private val stored =
        listOf(
            Section(
                null,
                listOf(
                    Setting.Own("room", Res.string.set_room) { _, _ -> Room() },
                    Setting.Link("onPhone", Res.string.set_stored, Icons.phone) { onPhone() }
                        .with(Res.string.set_on_phone_about),
                ),
            ),
            Section(
                Res.string.lib_kept,
                listOf(
                    switch(Res.string.set_keep_read, S.cacheBooks)
                        .with(
                            Res.string.set_keep_read_about,
                            Res.string.set_cache_words,
                            there = signedIn,
                        ),
                    oneOf(
                            Res.string.set_keep_count,
                            S.cacheCount,
                            listOf(1, 2, 3, 5, 10, 20, 50),
                            listOf(
                                Res.string.set_n1,
                                Res.string.set_n2,
                                Res.string.set_n3,
                                Res.string.set_n5,
                                Res.string.set_n10,
                                Res.string.set_n20,
                                Res.string.set_n50,
                            ),
                        )
                        .with(
                            words = Res.string.set_cache_words,
                            under = listOf(S.cacheBooks),
                            there = signedIn,
                            then = trim,
                        ),
                    oneOf(
                            Res.string.set_keep_room,
                            S.cacheSize,
                            listOf(100, 250, 500, 1000, 2000, 5000),
                            listOf(
                                Res.string.set_mb100,
                                Res.string.set_mb250,
                                Res.string.set_mb500,
                                Res.string.set_gb1,
                                Res.string.set_gb2,
                                Res.string.set_gb5,
                            ),
                        )
                        .with(
                            words = Res.string.set_cache_words,
                            under = listOf(S.cacheBooks),
                            there = signedIn,
                            then = trim,
                        ),
                    switch(Res.string.set_wifi, S.cacheWifi)
                        .with(
                            Res.string.set_wifi_about,
                            Res.string.set_cache_words,
                            under = listOf(S.cacheBooks),
                            there = signedIn,
                        ),
                    Setting.Link(
                            "clearCache",
                            Res.string.lib_clear_kept,
                            Icons.trash,
                            leads = false,
                        ) {
                            ask(
                                Ask.Sure(
                                    Res.string.lib_clear_kept,
                                    Res.string.lib_clear_kept_question,
                                    Res.string.remove,
                                ) {
                                    clearCache()
                                }
                            )
                        }
                        .with(words = Res.string.set_cache_words, there = signedIn),
                ),
            ),
            Section(
                null,
                listOf(
                    Setting.Link("signInStored", Res.string.sign_in_to_server, Icons.server) {
                            signIn()
                        }
                        .with(Res.string.set_stored_sign_in, there = { !Keep.signedIn })
                ),
            ),
        )

    private val reminders =
        listOf(
            Section(
                null,
                listOf(
                    switch(Res.string.set_remind_long, S.remindLong)
                        .with(words = Res.string.set_remind_words),
                    number(Res.string.set_timer_minutes, S.remindLongMinutes, 5..240, 5) {
                            stringResource(Res.string.set_minutes, it)
                        }
                        .with(under = listOf(S.remindLong)),
                    Setting.Words(Res.string.set_remind_text, S.remindLongText, 2)
                        .with(under = listOf(S.remindLong)),
                    switch(Res.string.set_remind_at, S.remindAt)
                        .with(words = Res.string.set_remind_words),
                    Setting.Time(Res.string.set_remind_time, S.remindAtTime)
                        .with(under = listOf(S.remindAt)),
                    Setting.Words(Res.string.set_remind_at_text, S.remindAtText, 2)
                        .with(under = listOf(S.remindAt)),
                ),
                note = Res.string.set_reminders_note,
            )
        )

    // ---- App

    /** The buttons of the reader's menu. They are chosen there. */
    val menuButtons =
        Setting.Order(Res.string.set_bar_buttons, S.barButtons, Panels.barNames.map { it.name }) {
                // The names they have in the menu.
                val a = Act.of(it)
                if (a == Act.DAY_NIGHT) a.words.name else a.word(false)
            }
            .apply { with(Res.string.set_selection_about) }

    private val look =
        listOf(
            Section(
                null,
                listOf(
                    Setting.Link(
                            "theme",
                            Res.string.theme,
                            Icons.moon,
                            value = { stringResource(fromSettings { AppThemes.chosen() }.name) },
                        ) {
                            colors()
                        }
                        .with(Res.string.colors_about, Res.string.set_theme_words)
                ),
            ),
            Section(
                Res.string.set_start,
                listOf(
                    choice(
                            Res.string.set_start_with,
                            S.startWith,
                            Start.entries.map {
                                when (it) {
                                    Start.WHERE_LEFT -> Res.string.start_where_left
                                    Start.LAST_BOOK -> Res.string.start_last_book
                                    Start.HOME -> Res.string.tab_home
                                    Start.LIBRARY -> Res.string.tab_library
                                }
                            },
                        )
                        .with(Res.string.set_start_with_about, Res.string.set_start_words),
                    switch(Res.string.set_animation, S.openAnimation)
                        .with(Res.string.set_animation_about),
                ),
            ),
            Section(
                Res.string.set_reader_menu,
                listOf(
                    switch(Res.string.set_show_recent, S.showRecent)
                        .with(Res.string.set_show_recent_about, Res.string.set_show_recent_words),
                    switch(Res.string.set_publisher, S.publisherButton)
                        .with(Res.string.set_publisher_about, Res.string.set_publisher_words),
                ),
            ),
        )

    private val server =
        listOf(
            Section(
                null,
                listOf(
                    Setting.Own("user", Res.string.set_signed_in) { _, _ -> SignedIn() }
                        .with(words = Res.string.set_server_words, there = signedIn),
                    Setting.Link("signOut", Res.string.set_sign_out, Icons.x, leads = false) {
                            ask(
                                Ask.Sure(
                                    Res.string.set_sign_out,
                                    Res.string.set_sign_out_question,
                                    Res.string.set_sign_out,
                                ) {
                                    signOut()
                                }
                            )
                        }
                        .with(
                            Res.string.set_sign_out_about,
                            Res.string.set_server_words,
                            there = signedIn,
                        ),
                    Setting.Link("signIn", Res.string.sign_in_to_server, Icons.server) { signIn() }
                        .with(
                            Res.string.sign_in_to_server_about,
                            Res.string.set_server_words,
                            there = { !Keep.signedIn },
                        ),
                ),
                note = Res.string.set_server_note,
            )
        )

    private val lock =
        listOf(
            Section(
                Res.string.set_lock_head,
                listOf(
                    switch(Res.string.set_lock_on, S.askAtStart)
                        .with(Res.string.set_lock_on_about, Res.string.set_lock_words)
                ),
            ),
            Section(
                Res.string.set_backup_head,
                listOf(
                    Setting.Link("backup", Res.string.set_backup, Icons.send, leads = false) {
                            backup()
                        }
                        .with(Res.string.set_backup_about, Res.string.set_backup_words),
                    Setting.Link("restore", Res.string.set_restore, Icons.download, leads = false) {
                            restore()
                        }
                        .with(Res.string.set_restore_about, Res.string.set_backup_words),
                ),
            ),
            Section(
                Res.string.set_statistics,
                listOf(
                    Setting.Link(
                            "clearStats",
                            Res.string.set_clear_stats,
                            Icons.trash,
                            leads = false,
                        ) {
                            ask(
                                Ask.Sure(
                                    Res.string.set_clear_stats,
                                    Res.string.set_clear_stats_question,
                                    Res.string.set_erase,
                                ) {
                                    clearStats()
                                }
                            )
                        }
                        .with(Res.string.set_clear_stats_about)
                ),
            ),
        )

    private val about =
        listOf(
            Section(
                null,
                listOf(
                    Setting.Own("about", Res.string.about_app) { _, w -> About(w) }
                        .with(words = Res.string.set_about_words)
                ),
                bare = true,
            ),
            Section(
                null,
                listOf(
                    Setting.Link("welcome", Res.string.welcome_again, Icons.moon) { welcome() }
                        .with(Res.string.welcome_again_about, Res.string.welcome_again_words),
                    Setting.Link("tips", Res.string.tips, Icons.info, leads = false) { tipsAgain() }
                        .with(Res.string.tips_about, Res.string.tips_words),
                    Setting.Link("crash", Res.string.crash_title, Icons.info, leads = false) {
                            ask(Ask.Crash)
                        }
                        .with(
                            Res.string.crash_row,
                            Res.string.crash_words,
                            there = { Crashes.last() != null },
                        ),
                ),
            ),
        )

    fun of(p: Page): List<Section> =
        when (p) {
            Page.LOOK -> look
            Page.TAPS -> taps
            Page.WORDS -> dictionaries
            Page.STORED -> stored
            Page.REMINDERS -> reminders
            Page.SERVER -> server
            Page.LOCK -> lock
            Page.ABOUT -> about
        }

    val all: List<Placed> by lazy {
        Page.entries.flatMap { p -> of(p).flatMap { s -> s.lines.map { Placed(p, s, it) } } }
    }

    fun find(page: Page, key: String) = all.firstOrNull { it.page == page && it.setting.key == key }

    /** For a hidden row, the switch that controls it. */
    fun seen(p: Placed): Placed =
        p.setting.under.firstOrNull { !it() }?.let { find(p.page, it.key) } ?: p

    /**
     * Rows matching every word in their name, description, search keywords, section or page name.
     * Name matches come first.
     */
    fun search(typed: String, word: (StringResource) -> String): List<Placed> {
        val parts = typed.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return emptyList()
        fun rank(p: Placed): Int {
            val s = p.setting
            val name = word(s.name).lowercase()
            val rest =
                listOfNotNull(s.about, s.words, p.section.name, p.page.label).joinToString(" ") {
                    word(it).lowercase()
                }
            return if (parts.any { it !in name && it !in rest }) -1
            else if (parts.all { it in name }) (if (name.startsWith(parts[0])) 0 else 1)
            else if (parts.any { it in name }) 2 else 3
        }
        return all.filter { it.setting.there() }
            .map { it to rank(it) }
            .filter { it.second >= 0 }
            .sortedBy { it.second }
            .map { it.first }
    }
}
