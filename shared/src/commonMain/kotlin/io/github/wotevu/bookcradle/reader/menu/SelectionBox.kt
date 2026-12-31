package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.core.Dictionaries
import io.github.wotevu.bookcradle.core.Mark
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Stage
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Names of two actions that have no button in the settings. */
const val PARAGRAPH = "paragraph"
const val REPLACE = "replace"

/**
 * The selected text, its position and the available actions. [words] are the button names used by
 * the settings.
 */
data class Chosen(
    val box: Rect,
    val color: Int,
    val style: String,
    val words: List<String>,
    val mark: Mark?,
    /** A single word, and no dictionary yet that could explain it. */
    val offer: Boolean = false,
    /** What the dictionaries know about a single word. */
    val meaning: List<Dictionaries.Found> = emptyList(),
)

private fun sign(w: String): ImageVector =
    when (w) {
        "Copy" -> Icons.copy
        "Highlight" -> Icons.marker
        "Note" -> Icons.note
        "Dict." -> Icons.info
        "Speak" -> Icons.listen
        "Share" -> Icons.share
        "Search" -> Icons.search
        "Translate" -> Icons.globe
        "Delete" -> Icons.trash
        PARAGRAPH -> Icons.text
        else -> Icons.names
    }

private fun word(w: String): StringResource =
    when (w) {
        "Copy" -> Res.string.words_copy
        "Highlight" -> Res.string.words_mark
        "Note" -> Res.string.words_note
        "Dict." -> Res.string.words_look_up
        "Speak" -> Res.string.words_read
        "Share" -> Res.string.words_share
        "Search" -> Res.string.menu_search
        "Translate" -> Res.string.words_translate
        "Delete" -> Res.string.delete
        PARAGRAPH -> Res.string.words_paragraph
        else -> Res.string.words_replace
    }

private fun name(style: String): StringResource =
    when (style) {
        Mark.UNDER -> Res.string.mark_under
        Mark.STRIKE -> Res.string.mark_strike
        Mark.WAVE -> Res.string.mark_wave
        else -> Res.string.mark_filled
    }

private val colours =
    listOf(
        Res.string.mark_green,
        Res.string.mark_orange,
        Res.string.mark_pink,
        Res.string.mark_grey,
        Res.string.mark_blue,
    )

/** Placed above the text if there is room, else below; [top] is the bottom of the status bar. */
@Composable
fun SelectionBox(
    s: Chosen,
    top: Int,
    onStyle: (String) -> Unit,
    onColor: (Int) -> Unit,
    onAct: (String) -> Unit,
    onMore: () -> Unit,
) =
    Layout({ Buttons(s, onStyle, onColor, onAct, onMore) }, Modifier.fillMaxSize()) { l, c ->
        val edge = 8.dp.roundToPx()
        // The word stays in sight: the box takes the larger side of it, and scrolls if that is too
        // small for all meanings.
        val over = s.box.top.toInt() - 10.dp.roundToPx() - top
        val from = s.box.bottom.toInt() + 44.dp.roundToPx()
        val under = c.maxHeight - from - edge
        val p =
            l[0].measure(
                Constraints(
                    maxWidth = (c.maxWidth - 2 * edge).coerceAtMost(380.dp.roundToPx()),
                    maxHeight = maxOf(over, under, 220.dp.roundToPx()).coerceAtMost(c.maxHeight),
                )
            )
        layout(c.maxWidth, c.maxHeight) {
            val y =
                if (p.height <= over) top + over - p.height
                else if (p.height <= under) from else (c.maxHeight - p.height) / 2
            p.place(
                (s.box.center.x - p.width / 2)
                    .toInt()
                    .coerceIn(edge, maxOf(edge, c.maxWidth - p.width - edge)),
                y,
            )
        }
    }

@Composable
private fun Buttons(
    s: Chosen,
    onStyle: (String) -> Unit,
    onColor: (Int) -> Unit,
    onAct: (String) -> Unit,
    onMore: () -> Unit,
) {
    val c = Look.colors
    Column(
        Modifier.shadow(if (Look.still) 0.dp else 10.dp, Shapes.card)
            .clip(Shapes.card)
            .background(c.card)
            .border(1.dp, if (c.paper) c.line else c.rim, Shapes.card)
            .pointerInput(Unit) {}
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        if (s.meaning.isNotEmpty()) {
            Meanings(s.meaning, Modifier.weight(1f, fill = false))
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(c.line))
        }
        if (s.offer) {
            Words(stringResource(Res.string.welcome_words), icon = Icons.library) { onAct("Dict.") }
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(c.line))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Mark.colors.forEachIndexed { i, m ->
                val says = stringResource(colours[i])
                val on = m == s.color
                Box(
                    Modifier.size(36.dp)
                        .clip(Shapes.pill)
                        .selectable(on, role = Role.RadioButton) { onColor(m) }
                        .semantics { contentDescription = says },
                    Alignment.Center,
                ) {
                    if (on) Box(Modifier.size(32.dp).border(2.dp, c.text, Shapes.pill))
                    Box(Modifier.size(24.dp).clip(Shapes.pill).dot(Color(m), c.rim))
                }
            }
            Box(Modifier.size(1.dp, 24.dp).background(c.line))
            for (style in Mark.styles) StyleSign(style, style == s.style, Color(s.color)) {
                onStyle(style)
            }
        }
        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(c.line))
        val first = if (s.words.size > 4) s.words.take(4) else s.words
        Row(Modifier.fillMaxWidth()) {
            for (w in first) WordButton(sign(w), stringResource(word(w)), Modifier.weight(1f)) {
                onAct(w)
            }
            if (s.mark == null)
                WordButton(Icons.dots, stringResource(Res.string.more), Modifier.weight(1f), onMore)
        }
    }
}

@Composable
private fun WordButton(icon: ImageVector, name: String, modifier: Modifier, onClick: () -> Unit) =
    Column(
        modifier
            .clip(Shapes.tile)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 7.dp),
        Arrangement.spacedBy(4.dp),
        Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(20.dp), Look.colors.text)
        Text(
            name,
            color = Look.colors.soft,
            style = Look.type.tab,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }

/** A letter styled like the highlight would be. */
@Composable
private fun StyleSign(style: String, on: Boolean, color: Color, onClick: () -> Unit) {
    val says = stringResource(name(style))
    val c = Look.colors
    Box(
        Modifier.size(34.dp, 36.dp)
            .clip(Shapes.chosen)
            .then(if (on) Modifier.border(2.dp, c.text, Shapes.chosen) else Modifier)
            .selectable(on, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = says },
        Alignment.Center,
    ) {
        if (style == Mark.FILLED)
            Box(Modifier.size(18.dp, 22.dp).background(color.copy(alpha = .75f)))
        Text("A", style = Look.type.section)
        if (style != Mark.FILLED)
            Canvas(Modifier.size(20.dp, 24.dp)) {
                val thick = 1.8.dp.toPx()
                val low = size.height - thick
                when (style) {
                    Mark.UNDER -> drawRect(color, Offset(0f, low), Size(size.width, thick))
                    Mark.STRIKE ->
                        drawRect(color, Offset(0f, size.height * .54f), Size(size.width, thick))
                    else -> {
                        val w = size.width / 6
                        val p =
                            Path().apply {
                                moveTo(0f, low - thick / 2)
                                repeat(6) {
                                    relativeQuadraticTo(w / 2, if (it % 2 == 0) -w else w, w, 0f)
                                }
                            }
                        drawPath(p, color, style = Stroke(thick))
                    }
                }
            }
    }
}

/** Actions that did not fit in the popup. */
fun Stage.moreForWords(text: String, act: (String) -> Unit) = sheet {
    val buttons = androidx.compose.runtime.remember { laterButtons() }
    SheetBody(
        head = {
            Text(
                text.trim(),
                Modifier.padding(bottom = 8.dp),
                Look.colors.soft,
                style = Look.type.quote,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    ) {
        for (w in buttons + PARAGRAPH + REPLACE) Further(
            stringResource(word(w)),
            icon = sign(w),
        ) {
            then { act(w) }
        }
    }
}

/** The chosen buttons after the first four. */
private fun laterButtons() =
    io.github.wotevu.bookcradle.core.S.selectionButtons()
        .split(',')
        .filter { it in io.github.wotevu.bookcradle.reader.Panels.selectionNames }
        .let { if (it.size > 4) it.drop(4) else emptyList() }
