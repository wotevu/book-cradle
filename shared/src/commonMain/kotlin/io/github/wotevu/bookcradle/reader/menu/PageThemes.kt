package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Theme
import io.github.wotevu.bookcradle.core.Themes
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Shapes
import io.github.wotevu.bookcradle.look.fromSettings
import io.github.wotevu.bookcradle.res.Res
import io.github.wotevu.bookcradle.res.reader_hold
import io.github.wotevu.bookcradle.res.theme_dark
import io.github.wotevu.bookcradle.res.theme_light
import io.github.wotevu.bookcradle.res.welcome_sample_1
import io.github.wotevu.bookcradle.res.welcome_sample_2
import org.jetbrains.compose.resources.stringResource

/** What the sample page says. */
@Composable
internal fun sampleText() =
    listOf(
        stringResource(Res.string.welcome_sample_1),
        stringResource(Res.string.welcome_sample_2),
    )

/** All color themes as squares, dark and light ones apart. [menu]: what holding one opens. */
@Composable
internal fun PageThemes(modifier: Modifier = Modifier, menu: ((Theme) -> (() -> Unit)?)? = null) {
    val kept = fromSettings { S.themes() + S.themesGone() }
    val chosen = fromSettings { S.theme() }
    val (dark, light) = remember(kept) { Themes.list().partition { Themes.dark(it.text) } }
    Column(modifier.fillMaxWidth().selectableGroup()) {
        for ((name, list) in
            listOf(Res.string.theme_dark to dark, Res.string.theme_light to light)) {
            if (list.isEmpty()) continue
            Text(
                stringResource(name),
                Modifier.padding(top = 14.dp, bottom = 8.dp).semantics { heading() },
                Look.colors.soft,
                style = Look.type.smallStrong,
            )
            BoxWithConstraints {
                val inRow = maxOf(6, ((maxWidth + GAP) / (WIDEST + GAP)).toInt())
                Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
                    for (some in list.chunked(inRow)) Row(
                        horizontalArrangement = Arrangement.spacedBy(GAP)
                    ) {
                        for (t in some) Square(t, t.name == chosen, menu?.invoke(t))
                        repeat(inRow - some.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** The name of the color theme in use. */
@Composable
internal fun ChosenTheme(modifier: Modifier = Modifier) =
    Text(
        themeName(fromSettings { S.theme() }),
        modifier,
        Look.colors.accent,
        style = Look.type.strong,
    )

private val GAP = 9.dp
private val WIDEST = 56.dp

/** A letter on the page's own paper; the name is only read out, and shown once it is chosen. */
@Composable
private fun RowScope.Square(
    t: Theme,
    on: Boolean,
    onHold: (() -> Unit)?,
) {
    val name = themeName(t.name)
    Box(
        Modifier.weight(1f)
            .aspectRatio(1f)
            .clip(Shapes.tag)
            .paper(t.texture, t.back)
            .border(
                if (on) 2.dp else 1.dp,
                if (on) Look.colors.accent else Look.colors.line,
                Shapes.tag,
            )
            .combinedClickable(
                role = Role.RadioButton,
                onLongClickLabel =
                    if (onHold != null) stringResource(Res.string.reader_hold) else null,
                onLongClick = onHold,
            ) {
                Themes.apply(t)
            }
            .semantics {
                selected = on
                contentDescription = name
            },
        Alignment.Center,
    ) {
        Text(
            "A",
            Modifier.clearAndSetSemantics {},
            Color(t.text or 0xFF000000.toInt()),
            style = Look.type.title.copy(fontSize = 18.sp),
        )
    }
}
