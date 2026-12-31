package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import io.github.wotevu.bookcradle.core.Layouts
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.Fonts
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Shapes
import io.github.wotevu.bookcradle.look.fromSettings

/** A piece of a page with the current theme and layout, close to how the reader draws it. */
@Composable
fun PagePreview(paragraphs: List<String>, modifier: Modifier = Modifier) {
    val l = fromSettings { Layouts.now("") }
    val texture = now(S.texture)
    val back = now(S.backColor)
    val ink = Color(now(S.fontColor) or 0xFF000000.toInt())
    val font = l.of(S.fontName)
    val weight = l.of(S.fontWeight)
    val family = Fonts.rememberFamily(font, weight)

    // The reader measures text in dp, so the preview ignores the system font scale as well.
    @Composable fun Dp.text() = with(LocalDensity.current) { this@text.toSp() }
    val size = l.of(S.fontSize)
    val line = size * 1.28f + 5 * l.of(S.lineSpace)
    val style =
        TextStyle(
            color = ink,
            fontFamily = family,
            fontWeight = FontWeight(weight.coerceIn(1, 1000)),
            fontSize = size.dp.text(),
            lineHeight = line.dp.text(),
            letterSpacing = (l.of(S.fontSpace) * .01f).em,
            textAlign = if (l.of(S.justify)) TextAlign.Justify else TextAlign.Start,
            hyphens = if (l.of(S.hyphenate)) Hyphens.Auto else Hyphens.None,
            textIndent =
                TextIndent(
                    firstLine =
                        (if (l.of(S.indent)) l.of(S.indentSize) * size * 1.07f else 0f).dp.text()
                ),
        )
    Box(
        modifier
            .clip(Shapes.card)
            .paper(texture, back)
            .border(androidx.compose.ui.unit.Dp.Hairline, Look.colors.line, Shapes.card)
    ) {
        Column(
            Modifier.unlimitedHeight()
                .padding(
                    start = l.of(S.marginLeft).dp,
                    end = l.of(S.marginRight).dp,
                    top = (l.of(S.marginTop) + 8).dp,
                )
        ) {
            for (p in paragraphs) Text(
                p,
                Modifier.padding(bottom = (line * l.of(S.paragraphSpace) / 100f).dp),
                style = style,
            )
        }
    }
}

/** Lets the text run past the lower edge, where it is clipped like on a page being scrolled. */
private fun Modifier.unlimitedHeight() = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    layout(p.width, constraints.constrainHeight(p.height)) { p.place(0, 0) }
}
