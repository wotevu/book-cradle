package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.core.Pref
import io.github.wotevu.bookcradle.core.ReadingMode
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Stage
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Detailed page settings, one sheet per group. Any screen of the app can open them. */

// ---- Pictures

fun Stage.pictureSettings() =
    sheet(clear = true) {
        SheetBody(head = { SheetTitle(stringResource(Res.string.setting_pictures)) }) {
            Switch(stringResource(Res.string.set_dim), S.nightImages)
            OnlyIf(now(S.nightImages)) {
                Slide(
                    stringResource(Res.string.pictures_dim_by),
                    now(S.nightImagesDim),
                    5..90,
                    5,
                    { "$it%" },
                ) {
                    S.nightImagesDim.set(it)
                }
            }
            Switch(stringResource(Res.string.pictures_full), S.imageFull)
            Switch(stringResource(Res.string.pictures_white), S.imageWhite)
            Switch(stringResource(Res.string.pictures_clear), S.imageClear)
            Switch(stringResource(Res.string.pictures_fit), S.imageFit)
        }
    }

// ---- Day and night of the page

fun Stage.dayNightSettings() =
    sheet(clear = true) {
        SheetBody(
            head = {
                SheetTitle(
                    stringResource(Res.string.set_day_night),
                    stringResource(Res.string.day_night_page_note),
                )
            }
        ) {
            Switch(
                stringResource(Res.string.follow_phone),
                now(S.followSystem),
                stringResource(Res.string.set_follow_about),
            ) {
                S.followSystem.set(it)
                S.period.set("")
            }
            Switch(
                stringResource(Res.string.set_by_time),
                now(S.autoTheme),
                stringResource(Res.string.page_by_time_about),
            ) {
                S.autoTheme.set(it)
                S.period.set("")
            }
            Half(Res.string.day, S.dayTimeOn, S.dayTime, S.dayBrightOn, S.dayBright)
            Half(Res.string.night, S.nightTimeOn, S.nightTime, S.nightBrightOn, S.nightBright)
        }
    }

@Composable
private fun Over.Half(
    name: StringResource,
    on: Pref<Boolean>,
    time: Pref<String>,
    brightOn: Pref<Boolean>,
    bright: Pref<Int>,
) {
    Group(stringResource(name))
    Switch(stringResource(Res.string.set_time_on), on)
    OnlyIf(now(on)) {
        Further(stringResource(Res.string.page_begins), value = now(time)) {
            a.askTime(say(Res.string.page_begins), time)
        }
    }
    Switch(stringResource(Res.string.set_bright_on), brightOn)
    OnlyIf(now(brightOn)) {
        Slide(stringResource(Res.string.brightness), now(bright), 0..100, 1, { "$it%" }) {
            bright.set(it)
        }
    }
}

// Reading ruler

fun Stage.rulerSettings() =
    sheet(clear = true) {
        SheetBody(head = { SheetTitle(stringResource(Res.string.ruler)) }) {
            val line = stringResource(Res.string.ruler_line)
            val dark = stringResource(Res.string.ruler_dark)
            Segments(listOf(0, 1), now(S.rulerStyle), { S.rulerStyle.set(it) }) {
                if (it == 0) line else dark
            }
            Slide(stringResource(Res.string.ruler_lines), now(S.rulerSize), 1..12, 1, { "$it" }) {
                S.rulerSize.set(it)
            }
            Slide(stringResource(Res.string.ruler_clear), now(S.rulerAlpha), 0..95, 5, { "$it%" }) {
                S.rulerAlpha.set(it)
            }
            ColourLine(stringResource(Res.string.ruler_colour), S.rulerColor)
        }
    }

// ---- Reading mode

fun Stage.readingModeSettings() =
    sheet(clear = true) {
        SheetBody(.64f, head = { SheetTitle(stringResource(Res.string.reading_mode)) }) {
            ModeTiles()
            OneOf(
                if (fromSettings { ReadingMode.now.pages }) 1 else 0,
                {
                    Switch(
                        stringResource(Res.string.reading_endless),
                        S.endless,
                        stringResource(Res.string.reading_endless_about),
                    )
                },
                {
                    Group(stringResource(Res.string.reading_animation))
                    FlipTiles()
                    Switch(
                        stringResource(Res.string.turn_sound),
                        S.turnSound,
                        stringResource(Res.string.turn_sound_about),
                    )
                    OnlyIf(now(S.turnSound)) {
                        Slide(
                            stringResource(Res.string.turn_sound_level),
                            now(S.turnSoundLevel),
                            5..100,
                            5,
                            { "$it%" },
                        ) {
                            S.turnSoundLevel.set(it)
                        }
                    }
                },
            )
            Switch(
                stringResource(Res.string.turn_line),
                S.keepLine,
                stringResource(Res.string.turn_line_about),
            )
        }
    }

// ---- Autoscroll

val scrollNames =
    listOf(
        Res.string.scroll_blind,
        Res.string.scroll_blind_lines,
        Res.string.scroll_glide,
        Res.string.scroll_lines,
        Res.string.scroll_pages,
        Res.string.scroll_words,
    )

/**
 * Autoscroll options. With [start], autoscroll begins when the sheet is confirmed. Nothing is saved
 * before that.
 */
fun Stage.scrollPanel(start: Boolean, go: () -> Unit) = sheet {
    var mode by remember { androidx.compose.runtime.mutableIntStateOf(S.scrollMode()) }
    var speed by remember { androidx.compose.runtime.mutableIntStateOf(S.scrollSpeed()) }
    var ask by remember { androidx.compose.runtime.mutableStateOf(S.scrollAsk()) }
    SheetBody(
        head = {
            SheetTitle(
                stringResource(Res.string.autoscroll),
                stringResource(Res.string.autoscroll_about),
            )
        },
        foot = {
            NoYes(
                stringResource(Res.string.cancel),
                ::close,
                stringResource(if (start) Res.string.reader_start else Res.string.save),
                {
                    then {
                        S.scrollMode.set(mode)
                        S.scrollSpeed.set(speed)
                        S.scrollAsk.set(ask)
                        if (start) go()
                    }
                },
            )
        },
    ) {
        Column(Modifier.selectableGroup()) {
            scrollNames.forEachIndexed { i, n -> Choice(stringResource(n), i == mode) { mode = i } }
        }
        Slide(stringResource(Res.string.reader_speed), speed, 1..100, 1, { "$it" }) { speed = it }
        Switch(stringResource(Res.string.scroll_ask), ask) { ask = it }
    }
}

// Status line

fun Stage.bottomLineSettings() =
    sheet(clear = true) {
        SheetBody(
            .64f,
            full = true,
            head = { SheetTitle(stringResource(Res.string.setting_bottom)) },
        ) {
            Switch(stringResource(Res.string.set_bar), S.miniBar)
            OnlyIf(now(S.miniBar)) {
                val low = stringResource(Res.string.edge_bottom)
                val high = stringResource(Res.string.edge_top)
                Line(stringResource(Res.string.bar_where)) {
                    Segments(
                        listOf(true, false),
                        now(S.barOnTop),
                        { S.barOnTop.set(it) },
                        Modifier.width(170.dp),
                    ) {
                        if (it) high else low
                    }
                }
                Switch(stringResource(Res.string.bar_clock), S.barBattery)
                Switch(stringResource(Res.string.bar_12), S.clock12)
                Switch(stringResource(Res.string.bar_percent), S.barProgress)
                Switch(stringResource(Res.string.bar_chapter_pages), S.barChapterPages)
                Switch(stringResource(Res.string.bar_total_pages), S.barTotalPages)
                Switch(stringResource(Res.string.bar_chapter), S.barChapter)
                OnlyIf(now(S.barChapter)) {
                    Line(stringResource(Res.string.bar_chapter_where)) {
                        Segments(
                            listOf(true, false),
                            now(S.barChapterTop),
                            { S.barChapterTop.set(it) },
                            Modifier.width(170.dp),
                        ) {
                            if (it) high else low
                        }
                    }
                    val sides =
                        listOf(Res.string.side_left, Res.string.side_middle, Res.string.side_right)
                    Segments(
                        listOf(0, 1, 2),
                        now(S.barChapterAlign),
                        { S.barChapterAlign.set(it) },
                    ) {
                        stringResource(sides[it])
                    }
                    Number(stringResource(Res.string.bar_chapter_room), S.barChapterMargin, 0..60)
                }
                Number(stringResource(Res.string.bar_room), S.barMargin, 0..40)
                ColourLine(stringResource(Res.string.bar_colour), S.barBack, alpha = true)
            }
            Hairline()
            Switch(
                stringResource(Res.string.bar_time_left),
                S.timeLeft,
                stringResource(Res.string.bar_time_left_about),
            )
            OnlyIf(now(S.timeLeft)) {
                Switch(stringResource(Res.string.bar_time_only), S.timeLeftBarOnly)
            }
            Resets(
                stringResource(Res.string.look_reset_bar),
                S.miniBar,
                S.barOnTop,
                S.barBattery,
                S.barProgress,
                S.barChapterPages,
                S.barTotalPages,
                S.barChapter,
                S.barChapterTop,
                S.barChapterAlign,
                S.barChapterMargin,
                S.barBack,
                S.clock12,
                S.barMargin,
                S.timeLeft,
                S.timeLeftBarOnly,
            )
        }
    }
