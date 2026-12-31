package io.github.wotevu.bookcradle.config

import androidx.compose.ui.graphics.vector.ImageVector
import io.github.wotevu.bookcradle.core.Act
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.res.*
import org.jetbrains.compose.resources.StringResource

/**
 * Labels and icon of an action: name, a shorter name for the tap zone diagram, and an optional
 * description.
 */
class ActWords(
    val name: StringResource,
    val icon: ImageVector,
    val short: StringResource = name,
    val about: StringResource? = null,
)

val Act.words: ActWords
    get() =
        when (this) {
            Act.PAGE_UP -> ActWords(Res.string.act_page_up, Icons.back)
            Act.PAGE_DOWN -> ActWords(Res.string.act_page_down, Icons.next)
            Act.LINE_UP -> ActWords(Res.string.act_line_up, Icons.up)
            Act.LINE_DOWN -> ActWords(Res.string.act_line_down, Icons.down)
            Act.PRIOR_CHAPTER -> ActWords(Res.string.act_prior_chapter, Icons.prev1)
            Act.NEXT_CHAPTER -> ActWords(Res.string.act_next_chapter, Icons.next1)
            Act.PRIOR_FILE ->
                ActWords(Res.string.act_prior_file, Icons.rew, about = Res.string.act_file_about)
            Act.NEXT_FILE ->
                ActWords(Res.string.act_next_file, Icons.ffw, about = Res.string.act_file_about)
            Act.AUTO_SCROLL -> ActWords(Res.string.act_auto_scroll, Icons.rolling)
            Act.MENU -> ActWords(Res.string.act_menu, Icons.tune, Res.string.act_menu_short)
            Act.CHAPTERS ->
                ActWords(Res.string.act_chapters, Icons.contents, Res.string.act_chapters_short)
            Act.SHOW_CHAPTERS ->
                ActWords(
                    Res.string.act_show_chapters,
                    Icons.contents,
                    Res.string.act_chapters_short,
                    Res.string.act_show_chapters_about,
                )
            Act.BOOKMARKS -> ActWords(Res.string.act_bookmarks, Icons.bookmark)
            Act.SEARCH -> ActWords(Res.string.act_search, Icons.search, Res.string.act_search_short)
            Act.BOOK_INFO -> ActWords(Res.string.act_book_info, Icons.info)
            Act.SELECT ->
                ActWords(Res.string.act_select, Icons.marker, about = Res.string.act_select_about)
            Act.SPEAK -> ActWords(Res.string.read_aloud, Icons.listen)
            Act.DAY_NIGHT -> ActWords(Res.string.act_day_night, Icons.moon)
            Act.THEME -> ActWords(Res.string.act_theme, Icons.image, Res.string.act_theme_short)
            Act.FONT_SIZE -> ActWords(Res.string.act_font_size, Icons.text)
            Act.BRIGHTNESS -> ActWords(Res.string.act_brightness, Icons.sun)
            Act.VISUAL -> ActWords(Res.string.set_font, Icons.text, Res.string.act_visual_short)
            Act.ORIENTATION ->
                ActWords(Res.string.act_orientation, Icons.rotate, Res.string.act_orientation_short)
            Act.DUAL -> ActWords(Res.string.act_dual, Icons.journal, about = Res.string.act_on_off)
            Act.RULER -> ActWords(Res.string.act_ruler, Icons.sort, about = Res.string.act_on_off)
            Act.TILT ->
                ActWords(
                    Res.string.act_tilt,
                    Icons.phone,
                    Res.string.act_tilt_short,
                    Res.string.act_on_off,
                )
            Act.CONTROL ->
                ActWords(
                    Res.string.set_taps,
                    Icons.touch,
                    Res.string.act_control_short,
                    Res.string.act_settings_about,
                )
            Act.MISC -> ActWords(Res.string.act_misc, Icons.tune, Res.string.settings)
            Act.SYNC_TO ->
                ActWords(Res.string.act_sync_to, Icons.send, Res.string.act_sync_to_short)
            Act.SYNC_FROM ->
                ActWords(Res.string.act_sync_from, Icons.download, Res.string.act_sync_from_short)
            Act.SHELF -> ActWords(Res.string.act_shelf, Icons.home, Res.string.tab_home)
            Act.CLOSE -> ActWords(Res.string.exit, Icons.x, Res.string.act_close_short)
            Act.NONE -> ActWords(Res.string.act_none, Icons.x, about = Res.string.act_none_about)
        }

/** All actions, grouped in the order a user would look for them. */
val actGroups: List<Pair<StringResource?, List<Act>>> =
    listOf(
        null to listOf(Act.NONE),
        Res.string.act_group_moving to
            listOf(
                Act.PAGE_DOWN,
                Act.PAGE_UP,
                Act.LINE_DOWN,
                Act.LINE_UP,
                Act.NEXT_CHAPTER,
                Act.PRIOR_CHAPTER,
                Act.NEXT_FILE,
                Act.PRIOR_FILE,
                Act.AUTO_SCROLL,
            ),
        Res.string.act_group_book to
            listOf(
                Act.MENU,
                Act.CHAPTERS,
                Act.SHOW_CHAPTERS,
                Act.BOOKMARKS,
                Act.SEARCH,
                Act.BOOK_INFO,
                Act.SELECT,
                Act.SPEAK,
            ),
        Res.string.act_group_look to
            listOf(
                Act.DAY_NIGHT,
                Act.THEME,
                Act.FONT_SIZE,
                Act.BRIGHTNESS,
                Act.VISUAL,
                Act.ORIENTATION,
                Act.DUAL,
                Act.RULER,
                Act.TILT,
            ),
        Res.string.act_group_rest to
            listOf(Act.CONTROL, Act.MISC, Act.SYNC_TO, Act.SYNC_FROM, Act.SHELF, Act.CLOSE),
    )
