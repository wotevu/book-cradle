package io.github.wotevu.bookcradle.look

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/**
 * Positions the menu below its anchor, aligned with the anchor's edge on that side of the screen;
 * above if there is no room below. Stays inside the window.
 */
private class Under(private val gap: Int, private val edge: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val toRight = anchorBounds.left + anchorBounds.width / 2 > windowSize.width / 2
        val x =
            (if (toRight) anchorBounds.right - popupContentSize.width else anchorBounds.left)
                .coerceIn(edge, maxOf(edge, windowSize.width - popupContentSize.width - edge))
        val below = anchorBounds.bottom + gap
        val above = anchorBounds.top - gap - popupContentSize.height
        val y =
            if (below + popupContentSize.height <= windowSize.height - edge || above < edge) below
            else above
        return IntOffset(
            x,
            y.coerceIn(edge, maxOf(edge, windowSize.height - popupContentSize.height - edge)),
        )
    }
}

/**
 * Small drop-down menu anchored to its parent; put it in the same box as the anchor. A tap outside
 * or Back closes it. No animation.
 */
@Composable
fun DropMenu(
    open: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!open) return
    // A popup is a separate window and would show above the app lock on return.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onClose() }
    val d = LocalDensity.current
    val place = remember(d) { with(d) { Under(4.dp.roundToPx(), 8.dp.roundToPx()) } }
    // A popup inherits the theme of where it was opened.
    Popup(place, onClose, PopupProperties(focusable = true)) { DropBox(modifier, content) }
}

/**
 * The appearance of [DropMenu] without the popup window: for previews, or for menus positioned
 * manually.
 */
@Composable
fun DropBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(
        modifier
            .padding(6.dp)
            .shadow(10.dp, Shapes.choice)
            .clip(Shapes.choice)
            .background(Look.colors.card2)
            .border(1.dp, Look.colors.line, Shapes.choice)
            .width(IntrinsicSize.Max)
            .widthIn(min = 196.dp, max = 320.dp)
            .heightIn(max = LocalWindowInfo.current.containerDpSize.height * .78f)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        content = content,
    )

/**
 * A [DropMenu] row. [chosen] is for single-choice or toggle rows; null for a plain row. A chosen
 * row uses the accent colour and has a tick at its end, unless [end] puts something else there.
 */
@Composable
fun DropItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    about: String? = null,
    chosen: Boolean? = null,
    end: (@Composable () -> Unit)? = null,
) =
    Row(
        modifier
            .fillMaxWidth()
            .then(if (chosen != null) Modifier.semantics { selected = chosen } else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 46.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        if (icon != null)
            Icon(
                icon,
                null,
                Modifier.size(20.dp),
                if (chosen == true) Look.colors.accent else Look.colors.soft,
            )
        Column(Modifier.weight(1f)) {
            Text(
                text,
                color = if (chosen == true) Look.colors.accent else Look.colors.text,
                style = Look.type.strong,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (about != null)
                Text(
                    about,
                    Modifier.padding(top = 1.dp),
                    Look.colors.soft,
                    style = Look.type.small,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
        }
        if (end != null) end()
        else if (chosen == true) Icon(Icons.check, null, Modifier.size(18.dp), Look.colors.accent)
        else if (chosen == false) Box(Modifier.size(18.dp))
    }

/** Divider between menu groups. */
@Composable
fun DropLine() =
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(Look.colors.line))

/** Menu group header. */
@Composable
fun DropHead(text: String) =
    Text(
        text,
        Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
        Look.colors.soft,
        style = Look.type.small,
    )
