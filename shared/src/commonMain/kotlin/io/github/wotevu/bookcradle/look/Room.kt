package io.github.wotevu.bookcradle.look

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp

/*
 * The height of a sheet.
 *
 * A sheet stands on the bottom edge of the screen. If its height simply followed its content, every
 * row that appears would push all rows above it up, also the switch that was just pressed. If it
 * kept room for everything that can appear, it would be half empty. So:
 *
 * - It opens as high as its content. Room is kept only for a few rows that would appear below its
 *   last one, where one would not see them otherwise.
 * - A switch ([OnlyIf]) never changes the height. What no longer fits is scrolled to.
 * - A choice between different contents ([OneOf]) gives the sheet the height the new one needs.
 */

/** The most room that is kept below the last row. */
private val FEW = 96.dp

private class Room {
    /** How high the sheet was drawn last. */
    var height = 0
    /** The height it keeps; null while it follows its content. */
    var kept: Int? = null
    /** How far down one can scroll in it. */
    var rows = 0
}

private val LocalRoom = staticCompositionLocalOf<Room?> { null }

/** Where the rows would end if the hidden ones were shown, for a few of them. */
private val OpenEnd = HorizontalAlignmentLine(::maxOf)

/**
 * The content of a sheet, which gets [frame] for the part of it that scrolls, and puts its rows
 * into [Rows].
 */
@Composable
fun SheetRoom(content: @Composable (frame: Modifier) -> Unit) {
    val room = remember { Room() }
    val frame =
        remember(room) {
            Modifier.layout { m, c ->
                val high = room.kept?.let { c.constrainHeight(it) }
                val p =
                    m.measure(if (high == null) c else c.copy(minHeight = high, maxHeight = high))
                if (high == null) room.height = p.height
                layout(p.width, p.height) { p.place(0, 0) }
            }
        }
    CompositionLocalProvider(LocalRoom provides room) { content(frame) }
}

/** The rows of a sheet, with room for those that would appear below the last one. */
@Composable
fun Rows(rows: @Composable ColumnScope.() -> Unit) {
    val room = LocalRoom.current
    Column(
        Modifier.layout { m, c ->
            val p = m.measure(c)
            // At its end the content would slide down if it became shorter.
            val least = if (room?.kept == null) 0 else room.rows
            val high = c.constrainHeight(maxOf(p.height, p[OpenEnd], least))
            room?.rows = high
            layout(p.width, high) { p.place(0, 0) }
        },
        content = rows,
    )
}

/** Rows that a switch above them shows and hides. */
@Composable
fun OnlyIf(on: Boolean, rows: @Composable () -> Unit) {
    val room = LocalRoom.current
    if (room == null) {
        if (on) Column { rows() }
        return
    }
    OnChange(on) { room.kept = room.kept ?: room.height }
    val few = with(LocalDensity.current) { FEW.roundToPx() }
    Layout({
        Column(
            if (on) Modifier
            else Modifier.focusProperties { canFocus = false }.clearAndSetSemantics {}
        ) {
            rows()
        }
    }) { all, c ->
        val p = all.first().measure(c)
        val high = if (on) p.height else 0
        layout(c.maxWidth, high, mapOf(OpenEnd to if (p.height <= few) p.height else high)) {
            if (on) p.place(0, 0)
        }
    }
}

/** The rows of one of several modes. */
@Composable
fun OneOf(shown: Int, vararg modes: @Composable () -> Unit) {
    val room = LocalRoom.current
    OnChange(shown) { room?.kept = null }
    Column { modes[shown]() }
}

/** Before the sheet is measured with the new [value]. */
@Composable
private fun OnChange(value: Any, act: () -> Unit) {
    val before = remember { arrayOf(value) }
    SideEffect {
        if (before[0] != value) act()
        before[0] = value
    }
}

/**
 * Never gets shorter again. For a page that scrolls: at its end it would slide down if rows below
 * the finger disappeared.
 */
@Composable
fun Modifier.neverShorter(): Modifier {
    val most = remember { intArrayOf(0) }
    return layout { m, c ->
        val p = m.measure(c)
        most[0] = maxOf(most[0], p.height)
        layout(p.width, most[0]) { p.place(0, 0) }
    }
}
