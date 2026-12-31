package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.core.Act
import io.github.wotevu.bookcradle.core.ReadingMode
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.fixed
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Width of the overflow menu, equal on all its pages so nothing jumps. */
internal val MENU = 308.dp

/** The actions that turn something on or off. */
val switches = mapOf(Act.RULER to S.ruler, Act.DUAL to S.dualPage, Act.TILT to S.tilt)

/** Pages of the overflow menu. */
enum class MenuPage {
    FIRST,
    MORE,
    ROTATION,
}

/**
 * Overflow menu content. Buttons removed from the bottom bar appear here, so everything is in one
 * of the two. [onClose] closes it where the menu below stays.
 */
@Composable
fun ColumnScope.MenuRows(
    s: MenuState,
    act: MenuActions,
    start: MenuPage = MenuPage.FIRST,
    onClose: () -> Unit = {},
) {
    var page by remember { mutableStateOf(start) }
    @Composable
    fun item(a: Act, name: StringResource = a.word(s.dark), onClick: () -> Unit = { act.act(a) }) {
        if (a !in s.buttons) DropItem(stringResource(name), onClick, icon = a.sign(s.dark))
    }
    @Composable
    fun switch(a: Act, name: StringResource) {
        if (a in s.buttons) return
        val on = now(switches.getValue(a))
        DropItem(stringResource(name), { act.act(a) }, icon = a.sign(s.dark), chosen = on) {
            Toggle(on, null)
        }
    }
    when (page) {
        MenuPage.FIRST -> {
            for (a in listOf(Act.CHAPTERS, Act.SPEAK, Act.SEARCH, Act.AUTO_SCROLL)) item(a)
            DropItem(
                stringResource(Res.string.reading_mode),
                act::readingMode,
                icon = Icons.pages,
            ) {
                Text(
                    stringResource(modeName(fromSettings { ReadingMode.now })),
                    color = Look.colors.soft,
                    style = Look.type.small,
                )
            }
            item(Act.VISUAL)
            item(Act.THEME)
            item(Act.DAY_NIGHT)
            if (Act.FONT_SIZE !in s.buttons) SizeRow()
            if (Act.BRIGHTNESS !in s.buttons) BrightnessRow()
            DropLine()
            if (s.names) DropItem(stringResource(Res.string.names), act::names, icon = Icons.names)
            item(Act.BOOKMARKS, Res.string.menu_notes_all)
            item(Act.BOOK_INFO)
            DropLine()
            DropItem(stringResource(Res.string.menu_settings), act::settings, icon = Icons.tune)
            DropItem(
                stringResource(Res.string.menu_more),
                { page = MenuPage.MORE },
                icon = Icons.dots,
            ) {
                Icon(Icons.next, null, Modifier.size(18.dp), Look.colors.faint)
            }
        }
        MenuPage.MORE -> {
            DropItem(stringResource(Res.string.back), { page = MenuPage.FIRST }, icon = Icons.back)
            DropLine()
            // What belongs to a switch stands below it while it is on.
            val under = Modifier.padding(start = 34.dp)
            switch(Act.RULER, Res.string.ruler)
            OnlyIf(now(S.ruler)) {
                DropItem(stringResource(Res.string.ruler_look), act::ruler, under) {
                    Icon(Icons.next, null, Modifier.size(18.dp), Look.colors.faint)
                }
            }
            switch(Act.DUAL, Act.DUAL.word(s.dark))
            OnlyIf(now(S.dualPage)) {
                val wide = now(S.dualLandscapeOnly)
                DropItem(
                    stringResource(Res.string.look_two_wide),
                    { S.dualLandscapeOnly.set(!wide) },
                    under,
                    chosen = wide,
                ) {
                    Toggle(wide, null)
                }
            }
            switch(Act.TILT, Res.string.menu_tilt)
            if (Act.ORIENTATION !in s.buttons)
                DropItem(
                    stringResource(Res.string.look_rotation),
                    { page = MenuPage.ROTATION },
                    icon = Icons.rotate,
                ) {
                    Icon(Icons.next, null, Modifier.size(18.dp), Look.colors.faint)
                }
            DropLine()
            DropItem(
                stringResource(Res.string.book_before),
                { act.act(Act.PRIOR_FILE) },
                icon = Icons.rew,
            )
            DropItem(
                stringResource(Res.string.book_after),
                { act.act(Act.NEXT_FILE) },
                icon = Icons.ffw,
            )
            DropItem(stringResource(Res.string.menu_share), act::share, icon = Icons.share)
            item(Act.CONTROL)
            DropLine()
            DropItem(
                stringResource(Res.string.menu_buttons),
                {
                    onClose()
                    act.buttons()
                },
                icon = Icons.edit,
            )
        }
        MenuPage.ROTATION -> {
            DropItem(stringResource(Res.string.back), { page = MenuPage.MORE }, icon = Icons.back)
            DropLine()
            RotationRows(act)
        }
    }
}

/** Screen rotation options, seven in total. */
@Composable
fun ColumnScope.RotationRows(act: MenuActions) {
    val now = now(S.orientation)
    rotations.forEachIndexed { i, name ->
        DropItem(
            stringResource(name),
            {
                act.close()
                S.orientation.set(i)
            },
            chosen = i == now,
        )
    }
}

/** The page updates on each press and the menu stays open. */
@Composable
fun ColumnScope.SizeRow() =
    Named(Icons.letters, stringResource(Res.string.menu_size_short)) {
        Stepper(
            (now(S.fontSize) * 10).roundToInt(),
            { S.fontSize.set(it / 10f) },
            stringResource(Res.string.look_size),
            range = 60..600,
            step = 5,
        ) {
            (it / 10f).fixed(1)
        }
    }

/** Detailed brightness settings are in the appearance panel. */
@Composable
fun ColumnScope.BrightnessRow() {
    val now = now(S.brightness)
    Named(Icons.bright, stringResource(Res.string.brightness)) {
        if (now >= 0) Text("$now%", color = Look.colors.soft, style = Look.type.small)
        Chip(stringResource(Res.string.brightness_auto), chosen = now < 0, small = true) {
            S.brightness.set(if (now < 0) 50 else -1)
        }
    }
    SlideBar(
        if (now < 0) 50f else now.toFloat(),
        { S.brightness.set(it.roundToInt()) },
        stringResource(Res.string.brightness),
        Modifier.padding(start = 42.dp, end = 12.dp).height(34.dp),
        0f..100f,
    )
}

/** A row with its own control at the end. */
@Composable
private fun Named(icon: ImageVector, name: String, end: @Composable RowScope.() -> Unit) =
    Row(
        Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(start = 16.dp, end = 12.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), Look.colors.soft)
        Text(
            name,
            Modifier.weight(1f).padding(start = 4.dp),
            style = Look.type.strong,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        end()
    }
