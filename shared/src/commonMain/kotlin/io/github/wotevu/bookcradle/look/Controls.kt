package io.github.wotevu.bookcradle.look

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.res.*
import org.jetbrains.compose.resources.stringResource

enum class ButtonKind {
    GOLD,
    TONAL,
    OUTLINED,
}

/**
 * Text button, tall for a screen's main actions and [small] otherwise. At most one per screen is
 * filled ([ButtonKind.GOLD]); others are outlined, [ButtonKind.TONAL] with a faint fill.
 */
@Composable
fun CradleButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.GOLD,
    icon: ImageVector? = null,
    small: Boolean = false,
    enabled: Boolean = true,
) {
    val c = Look.colors
    val ink = if (kind == ButtonKind.GOLD) c.onAccent else c.text
    Row(
        modifier
            .clip(Shapes.button)
            .then(
                when (kind) {
                    ButtonKind.GOLD ->
                        Modifier.background(c.accent.copy(alpha = if (enabled) 1f else .5f))
                    ButtonKind.TONAL ->
                        Modifier.background(c.wash).border(1.dp, c.outline, Shapes.button)
                    ButtonKind.OUTLINED -> Modifier.border(1.dp, c.outline, Shapes.button)
                }
            )
            .clickable(enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = if (small) 38.dp else 44.dp)
            .padding(horizontal = if (small) 12.dp else 18.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        Alignment.CenterVertically,
    ) {
        if (icon != null)
            Icon(
                icon,
                null,
                Modifier.size(if (small) 17.dp else if (icon === Icons.play) 17.dp else 19.dp),
                ink.copy(alpha = if (enabled) 1f else .5f),
            )
        Text(
            text,
            color = ink.copy(alpha = if (enabled || kind == ButtonKind.GOLD) 1f else .5f),
            style = if (small) Look.type.buttonSmall else Look.type.button,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Icon button without a background. [name] is its content description. */
@Composable
fun IconTap(
    icon: ImageVector,
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Look.colors.text,
) =
    Box(
        modifier.size(42.dp).clip(Shapes.pill).clickable(role = Role.Button, onClick = onClick),
        Alignment.Center,
    ) {
        Icon(icon, name, Modifier.size(23.dp), tint)
    }

/**
 * Icon with a label below, for the most frequent actions. [onHold]: what a long press does, and its
 * name. The label takes up to [lines] lines.
 */
@Composable
fun IconAction(
    icon: ImageVector,
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    chosen: Boolean = false,
    onHold: Pair<String, () -> Unit>? = null,
    lines: Int = 2,
) =
    Column(
        modifier
            .clip(Shapes.tile)
            .combinedClickable(
                role = Role.Button,
                onLongClickLabel = onHold?.first,
                onLongClick = onHold?.second,
                onClick = onClick,
            )
            .padding(top = 8.dp, bottom = 6.dp),
        Arrangement.spacedBy(7.dp),
        Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(24.dp), if (chosen) Look.colors.accent else Look.colors.text)
        Text(
            name,
            color = if (chosen) Look.colors.accent else Look.colors.soft,
            style = Look.type.tiny,
            textAlign = TextAlign.Center,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
        )
    }

/**
 * Small clickable label with a thin border: shelf, genre or tag. [count] follows the text in a
 * quieter colour. For single choice, see [Words].
 */
@Composable
fun Chip(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    count: Int? = null,
    chosen: Boolean = false,
    outlined: Boolean = false,
    small: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val c = Look.colors
    val ink = if (chosen) c.accent else if (outlined) c.soft else c.text
    val style =
        (if (small) Look.type.chipSmall else Look.type.chip).let {
            if (chosen) it.copy(fontWeight = Look.type.strong.fontWeight) else it
        }
    // A width limit is needed: a scrolling row gives unbounded width, and the text would get none.
    Row(
        modifier
            .widthIn(max = 280.dp)
            .clip(Shapes.chosen)
            .border(1.dp, if (chosen) c.accent else c.frame, Shapes.chosen)
            .then(
                if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick)
                else Modifier
            )
            .heightIn(min = if (small) 26.dp else 32.dp)
            .padding(horizontal = if (small) 8.dp else 11.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        if (icon != null)
            Icon(
                icon,
                null,
                Modifier.size(if (small) 13.dp else 16.dp),
                if (outlined) ink else c.accent,
            )
        Text(
            text,
            Modifier.weight(1f, fill = false),
            ink,
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (count != null) Text("$count", color = c.soft, style = style, maxLines = 1)
    }
}

/**
 * Single-choice row of words; the selected one is brighter and underlined. Used for list types,
 * filters and screen sections. [count] follows a word in a quieter colour. The row can scroll if
 * the words do not fit; pass [scroll] for that.
 */
@Composable
fun <T> Words(
    options: List<T>,
    chosen: T,
    onChoose: (T) -> Unit,
    modifier: Modifier = Modifier,
    gap: Dp = 20.dp,
    count: (T) -> Int? = { null },
    label: @Composable (T) -> String,
) =
    Row(modifier.selectableGroup(), Arrangement.spacedBy(gap), Alignment.CenterVertically) {
        for (o in options) Word(label(o), o == chosen, { onChoose(o) }, count = count(o))
    }

/**
 * One of the [Words], for rows built by hand. Without [onClick] it only marks the current position.
 */
@Composable
fun Word(
    text: String,
    chosen: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    count: Int? = null,
    icon: ImageVector? = null,
    bold: Boolean = chosen,
) {
    val c = Look.colors
    val ink = if (chosen) c.text else c.soft
    val under = c.under()
    Row(
        modifier
            .then(
                if (onClick != null) Modifier.selectable(chosen, role = Role.Tab, onClick = onClick)
                else Modifier
            )
            .heightIn(min = 34.dp)
            .drawBehind {
                if (chosen)
                    drawRect(
                        c.accent,
                        Offset(0f, size.height - under.toPx() - 3.dp.toPx()),
                        Size(size.width, under.toPx()),
                    )
            },
        Arrangement.spacedBy(5.dp),
        Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(15.dp), if (chosen) c.accent else c.soft)
        Text(
            text,
            color = ink,
            style =
                Look.type.chip.let {
                    if (bold) it.copy(fontWeight = FontWeight.SemiBold) else it
                },
            maxLines = 1,
        )
        if (count != null)
            Text(
                "$count",
                color = if (chosen) c.soft else c.faint,
                style = Look.type.chip,
                maxLines = 1,
            )
    }
}

/**
 * Thickness of the selection underline. On e-ink it has the same colour as other lines, so
 * thickness distinguishes it.
 */
fun Palette.under(): Dp = if (paper) 4.dp else 2.dp

/** A small gold label, such as "NEW". */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier) =
    Text(
        text,
        modifier
            .clip(Shapes.tag)
            .background(Look.colors.accent)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        Look.colors.onAccent,
        style = Look.type.tag,
        maxLines = 1,
    )

/**
 * Equal-width segments over a thin line. The selected one is brighter and underlined in the accent
 * colour.
 */
@Composable
fun <T> Segments(
    options: List<T>,
    chosen: T,
    onChoose: (T) -> Unit,
    modifier: Modifier = Modifier,
    icon: (T) -> ImageVector? = { null },
    label: @Composable (T) -> String,
) {
    val c = Look.colors
    val under = c.under()
    Row(
        modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(
                    c.line,
                    Offset(0f, size.height - 1.dp.toPx()),
                    Size(size.width, 1.dp.toPx()),
                )
            }
            .selectableGroup()
    ) {
        for (o in options) {
            val on = o == chosen
            val ink = if (on) c.text else c.soft
            Row(
                Modifier.weight(1f)
                    .selectable(on, role = Role.Tab) { onChoose(o) }
                    .heightIn(min = 40.dp)
                    .drawBehind {
                        if (on)
                            drawRect(
                                c.accent,
                                Offset(0f, size.height - under.toPx()),
                                Size(size.width, under.toPx()),
                            )
                    }
                    .padding(horizontal = 4.dp),
                Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                Alignment.CenterVertically,
            ) {
                icon(o)?.let { Icon(it, null, Modifier.size(16.dp), if (on) c.accent else ink) }
                Text(
                    label(o),
                    color = ink,
                    style =
                        Look.type.chip.let {
                            if (on) it.copy(fontWeight = Look.type.strong.fontWeight) else it
                        },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * List row: icon, title, description and trailing content. [warm] marks the primary row with an
 * accent-coloured icon.
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    about: String? = null,
    warm: Boolean = false,
    onClick: (() -> Unit)? = null,
    end: @Composable RowScope.() -> Unit = {},
) =
    Row(
        modifier
            .fillMaxWidth()
            .clip(Shapes.tile)
            .then(
                if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick)
                else Modifier
            )
            .padding(horizontal = 4.dp, vertical = 11.dp)
            .defaultMinSize(minHeight = 30.dp),
        Arrangement.spacedBy(15.dp),
        Alignment.CenterVertically,
    ) {
        if (icon != null)
            Icon(
                icon,
                null,
                Modifier.padding(horizontal = 3.dp).size(22.dp),
                if (warm) Look.colors.accent else Look.colors.soft,
            )
        Column(Modifier.weight(1f)) {
            Text(title, style = Look.type.strong)
            if (about != null)
                Text(about, Modifier.padding(top = 1.dp), Look.colors.soft, style = Look.type.small)
        }
        end()
    }

/** Switch. Where the whole row is clickable, [onChange] is null and the row handles it. */
@Composable
fun Toggle(on: Boolean, onChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    val c = Look.colors
    val x by
        animateDpAsState(
            if (on) 21.dp else 3.dp,
            if (Look.still) snap() else spring(stiffness = 900f),
            label = "knob",
        )
    Box(
        modifier
            .then(
                if (onChange != null)
                    Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange)
                else Modifier
            )
            .size(44.dp, 26.dp)
            .clip(Shapes.pill)
            .background(if (on) c.accent2 else c.card3)
    ) {
        // The knob is muted when off. When on it uses the light colour: onAccent in light themes,
        // the text colour in dark ones.
        Box(
            Modifier.offset(x, 3.dp)
                .size(20.dp)
                .clip(Shapes.pill)
                .background(
                    if (c.light) (if (on) c.onAccent else c.card)
                    else if (on) c.star else c.text.copy(alpha = .78f)
                )
        )
    }
}

/** A slider. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlideBar(
    value: Float,
    onChange: (Float) -> Unit,
    name: String,
    modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onDone: () -> Unit = {},
) {
    val c = Look.colors
    val state =
        remember(range, steps) { SliderState(value, steps, trackRange = range) }
            .also { it.value = value }
    Slider(
        state,
        onChange,
        modifier.semantics { contentDescription = name },
        onValueChangeFinished = onDone,
        thumb = {
            Box(
                Modifier.size(18.dp)
                    .shadow(if (Look.still) 0.dp else 3.dp, Shapes.pill)
                    .background(c.accent, Shapes.pill)
            )
        },
        track = { s ->
            Box(Modifier.fillMaxWidth().height(4.dp).clip(Shapes.pill).background(c.card3)) {
                Box(
                    Modifier.fillMaxWidth(s.coercedValueAsFraction)
                        .fillMaxHeight()
                        .background(c.accent)
                )
            }
        },
    )
}

/** A number with minus and plus buttons. [show] formats it, with its unit if any. */
@Composable
fun Stepper(
    value: Int,
    onChange: (Int) -> Unit,
    name: String,
    modifier: Modifier = Modifier,
    range: IntRange = 0..100,
    step: Int = 1,
    show: @Composable (Int) -> String = { "$it" },
) =
    Row(
        modifier
            .clip(Shapes.tile)
            .border(1.dp, Look.colors.frame, Shapes.tile)
            .heightIn(min = 36.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        @Composable
        fun button(sign: String, says: String, to: Int, color: Color) =
            Box(
                Modifier.width(36.dp)
                    .heightIn(min = 36.dp)
                    .clickable(value != to, role = Role.Button) { onChange(to) }
                    .semantics { contentDescription = says },
                Alignment.Center,
            ) {
                Text(
                    sign,
                    color = if (value == to) color.copy(alpha = .4f) else color,
                    style = Look.type.strong.copy(fontSize = Look.type.section.fontSize),
                )
            }
        val now = show(value)
        button(
            "−",
            stringResource(Res.string.stepper_less, name),
            (value - step).coerceIn(range),
            Look.colors.soft,
        )
        Text(
            now,
            Modifier.widthIn(min = 34.dp).semantics {
                contentDescription = name
                stateDescription = now
            },
            style = Look.type.strong.copy(fontSize = Look.type.body.fontSize),
            textAlign = TextAlign.Center,
        )
        button(
            "+",
            stringResource(Res.string.stepper_more, name),
            (value + step).coerceIn(range),
            Look.colors.accent,
        )
    }

/**
 * Outlined text field. [hint] is shown while empty and names the field for screen readers unless
 * [name] does. With [lines] above one it grows with the text. [hidden] masks a password.
 */
@Composable
fun Field(
    text: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    action: ImeAction = ImeAction.Done,
    onAction: () -> Unit = {},
    name: String = hint,
    lines: Int = 1,
    keyboard: KeyboardType = KeyboardType.Text,
    wrong: Boolean = false,
    hidden: Boolean = false,
    end: @Composable () -> Unit = {},
) {
    val c = Look.colors
    BasicTextField(
        text,
        onChange,
        modifier.fillMaxWidth().semantics { contentDescription = name },
        singleLine = lines == 1,
        minLines = lines,
        textStyle = Look.type.body.copy(color = c.text),
        cursorBrush = SolidColor(c.accent),
        visualTransformation =
            if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions =
            KeyboardOptions(
                keyboardType = keyboard,
                imeAction = if (lines == 1) action else ImeAction.Default,
                capitalization =
                    if (lines == 1) KeyboardCapitalization.None
                    else KeyboardCapitalization.Sentences,
            ),
        keyboardActions = KeyboardActions { onAction() },
        decorationBox = { inner ->
            Row(
                Modifier.clip(Shapes.tile)
                    .border(1.dp, if (wrong) c.red else c.outline, Shapes.tile)
                    .heightIn(min = 42.dp)
                    .padding(
                        PaddingValues(
                            horizontal = 13.dp,
                            vertical = if (lines == 1) 0.dp else 10.dp,
                        )
                    ),
                Arrangement.spacedBy(10.dp),
                if (lines == 1) Alignment.CenterVertically else Alignment.Top,
            ) {
                if (icon != null) Icon(icon, null, Modifier.size(19.dp), c.faint)
                Box(Modifier.weight(1f)) {
                    if (text.isEmpty()) Text(hint, color = c.faint, maxLines = 1)
                    inner()
                }
                end()
            }
        },
    )
}

/** Search field with a search icon and a clear button. */
@Composable
fun SearchField(
    text: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    end: @Composable () -> Unit = {},
    onSearch: () -> Unit = {},
) =
    Field(
        text,
        onChange,
        hint,
        modifier,
        Icons.search,
        action = ImeAction.Search,
        onAction = onSearch,
    ) {
        if (text.isNotEmpty())
            Icon(
                Icons.x,
                stringResource(Res.string.clear_text),
                Modifier.size(20.dp).clip(Shapes.pill).clickable(role = Role.Button) {
                    onChange("")
                },
                Look.colors.soft,
            )
        end()
    }

/**
 * Star rating, one to five. With [onRate] the stars are tappable; tapping the last lit one clears
 * the rating (0).
 */
@Composable
fun Stars(
    rating: Int,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    of: Int = 5,
    onRate: ((Int) -> Unit)? = null,
) {
    val says =
        if (rating == 0) stringResource(Res.string.no_rating)
        else stringResource(Res.string.rating_says, rating, of)
    Row(modifier.semantics { contentDescription = says }, Arrangement.spacedBy(1.dp)) {
        for (i in 1..of) {
            val name = if (onRate != null) stringResource(Res.string.rating_says, i, of) else null
            Icon(
                Icons.star,
                name,
                Modifier.then(
                        if (onRate != null)
                            Modifier.clip(Shapes.pill)
                                .clickable(role = Role.Button) { onRate(if (i == rating) 0 else i) }
                                .padding(horizontal = 4.dp, vertical = 8.dp)
                        else Modifier
                    )
                    .size(size),
                if (i <= rating) Look.colors.accent else Look.colors.card3,
            )
        }
    }
}
