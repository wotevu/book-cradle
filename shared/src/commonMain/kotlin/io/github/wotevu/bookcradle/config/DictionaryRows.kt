package io.github.wotevu.bookcradle.config

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wotevu.bookcradle.core.Dictionaries
import io.github.wotevu.bookcradle.core.Dictionaries.Trouble
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.core.fileSize
import io.github.wotevu.bookcradle.look.Bar
import io.github.wotevu.bookcradle.look.ButtonKind
import io.github.wotevu.bookcradle.look.CradleButton
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.ListRow
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Shapes
import io.github.wotevu.bookcradle.look.Toggle
import io.github.wotevu.bookcradle.look.fromSettings
import io.github.wotevu.bookcradle.res.*
import org.jetbrains.compose.resources.stringResource

/** The dictionaries to choose from, and the user's own. [onRemove]: a tap on one that is here. */
@Composable
internal fun DictionaryRows(onRemove: ((Dictionaries.Kept) -> Unit)? = null) {
    val s by Dictionaries.state.collectAsStateWithLifecycle()
    Column {
        Dictionaries.offers.forEachIndexed { i, o ->
            if (i > 0) Between()
            val kept = s.kept.firstOrNull { it.id == o.id }
            val coming = s.coming[o.id]
            val going = coming != null && (coming.trouble ?: Trouble.OFFLINE) == Trouble.OFFLINE
            DictionaryRow(
                o.name,
                kept?.bytes ?: o.bytes,
                stringResource(o.about),
                coming?.trouble,
                coming?.part.takeIf { going },
                kept?.let { k -> onRemove?.let { { it(k) } } },
            ) {
                when {
                    kept != null -> Here()
                    going -> Percent(o.name, coming.part) { Work.run({ Dictionaries.stop(o.id) }) }
                    else ->
                        CradleButton(
                            stringResource(Res.string.dictionary_get),
                            { Work.run({ Dictionaries.get(o.id) }) },
                            kind = ButtonKind.OUTLINED,
                            small = true,
                        )
                }
            }
        }
        for (k in s.kept.filter { it.own }) {
            Between()
            DictionaryRow(
                k.name,
                k.bytes,
                stringResource(Res.string.dictionary_yours),
                onClick = onRemove?.let { { it(k) } },
            ) {
                Here()
            }
        }
    }
}

@Composable
private fun DictionaryRow(
    name: String,
    bytes: Long,
    about: String,
    trouble: Trouble? = null,
    part: Float? = null,
    onClick: (() -> Unit)? = null,
    end: @Composable RowScope.() -> Unit,
) =
    Row(
        Modifier.fillMaxWidth()
            .clip(Shapes.tile)
            .then(
                if (onClick != null)
                    Modifier.clickable(
                        onClickLabel = stringResource(Res.string.remove),
                        role = Role.Button,
                        onClick = onClick,
                    )
                else Modifier
            )
            .padding(horizontal = 4.dp, vertical = 14.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    name,
                    Modifier.weight(1f, fill = false).alignByBaseline(),
                    style = Look.type.strong,
                )
                Text(
                    fileSize(bytes),
                    Modifier.alignByBaseline(),
                    Look.colors.accent,
                    style = Look.type.tiny,
                )
            }
            Text(about, color = Look.colors.soft, style = Look.type.small)
            if (trouble != null)
                Text(
                    stringResource(
                        when (trouble) {
                            Trouble.OFFLINE -> Res.string.dictionary_offline
                            Trouble.GONE -> Res.string.dictionary_gone
                            Trouble.DAMAGED -> Res.string.dictionary_damaged
                            Trouble.ROOM -> Res.string.dictionary_room
                        }
                    ),
                    color = Look.colors.accent,
                    style = Look.type.small,
                )
            if (part != null) Bar(part, Modifier.padding(top = 5.dp))
        }
        end()
    }

@Composable private fun Here() = Icon(Icons.check, null, Modifier.size(20.dp), Look.colors.accent)

/** How far a download is; a tap gives it up. */
@Composable
private fun Percent(name: String, part: Float, onStop: () -> Unit) =
    Row(
        Modifier.clip(Shapes.tile)
            .clickable(
                onClickLabel = stringResource(Res.string.dictionary_stop, name),
                role = Role.Button,
                onClick = onStop,
            )
            .heightIn(min = 44.dp)
            .padding(horizontal = 6.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        Text(
            stringResource(Res.string.percent, (part * 100).toInt()),
            color = Look.colors.soft,
            style = Look.type.small,
        )
        Icon(Icons.x, null, Modifier.size(15.dp), Look.colors.soft)
    }

@Composable
internal fun GoogleRow() {
    val on = fromSettings { S.dictionaryGoogle() }
    ListRow(
        stringResource(Res.string.dictionary_google),
        icon = Icons.globe,
        about = stringResource(Res.string.dictionary_google_about),
        onClick = { S.dictionaryGoogle.set(!on) },
    ) {
        Toggle(on, null)
    }
}
