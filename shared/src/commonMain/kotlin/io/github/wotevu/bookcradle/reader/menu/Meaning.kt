package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wotevu.bookcradle.core.Dictionaries
import io.github.wotevu.bookcradle.core.Dictionary
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Stage
import org.jetbrains.compose.resources.stringResource

/** Null if the dictionary does not say. */
@Composable
private fun name(p: Dictionary.Part): String? =
    when (p) {
        Dictionary.Part.NOUN -> Res.string.part_noun
        Dictionary.Part.VERB -> Res.string.part_verb
        Dictionary.Part.ADJECTIVE -> Res.string.part_adjective
        Dictionary.Part.ADVERB -> Res.string.part_adverb
        Dictionary.Part.PRONOUN -> Res.string.part_pronoun
        Dictionary.Part.PREPOSITION -> Res.string.part_preposition
        Dictionary.Part.CONJUNCTION -> Res.string.part_conjunction
        Dictionary.Part.INTERJECTION -> Res.string.part_interjection
        Dictionary.Part.DETERMINER -> Res.string.part_determiner
        Dictionary.Part.NUMBER -> Res.string.part_number
        Dictionary.Part.PHRASE -> Res.string.part_phrase
        Dictionary.Part.OTHER -> null
    }?.let { stringResource(it) }

/** What can be done with a word beside reading about it; what is null is not offered. */
class WordWays(
    val copy: () -> Unit,
    val say: (() -> Unit)?,
    val google: (() -> Unit)?,
)

/** The dictionary chosen last, if it knows the word. */
private fun first(found: List<Dictionaries.Found>) =
    (found.firstOrNull { it.id == S.dictionaryFirst() } ?: found.firstOrNull())?.id

@Composable
private fun Tabs(
    found: List<Dictionaries.Found>,
    tab: String?,
    modifier: Modifier = Modifier,
    onTab: (String) -> Unit,
) =
    Row(
        modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
        Arrangement.spacedBy(20.dp),
    ) {
        for (f in found) Word(
            f.name,
            f.id == tab,
            {
                onTab(f.id)
                S.dictionaryFirst.set(f.id)
            },
            bold = false,
        )
    }

/**
 * The meanings of a held word, for the box above the buttons: about three are in sight, the others
 * scroll. "Look up" shows all of them in full.
 */
@Composable
internal fun Meanings(found: List<Dictionaries.Found>, modifier: Modifier = Modifier) =
    Column(modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
        var tab by remember(found) { mutableStateOf(first(found)) }
        val now = found.first { it.id == tab }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Headword(now.entries.first(), Modifier.weight(1f))
            if (found.size > 1) Which(found, now) { tab = it }
        }
        key(tab) {
            val scroll = rememberScrollState()
            Box(Modifier.weight(1f, fill = false)) {
                Column(
                    Modifier.heightIn(max = 116.dp).verticalScroll(scroll).padding(top = 3.dp),
                    Arrangement.spacedBy(3.dp),
                ) {
                    now.entries.forEachIndexed { i, e ->
                        if (i > 0) Headword(e, Modifier.padding(top = 4.dp))
                        for ((part, l) in e.meanings.groupBy { it.part }) {
                            val said = name(part)
                            l.forEachIndexed { n, m ->
                                Short(
                                    (n + 1).takeIf { said != null && l.size > 1 },
                                    said.takeIf { n == 0 },
                                    m.text,
                                )
                            }
                        }
                    }
                }
                if (scroll.canScrollForward) MoreBelow(Modifier.align(Alignment.BottomCenter))
            }
        }
    }

/** The text fades out where it goes on. */
@Composable
private fun MoreBelow(modifier: Modifier) {
    val c = Look.colors.card
    Box(
        modifier
            .fillMaxWidth()
            .height(24.dp)
            .background(Brush.verticalGradient(0f to c.copy(alpha = 0f), .75f to c)),
        Alignment.BottomCenter,
    ) {
        Icon(Icons.down, null, Modifier.size(14.dp), Look.colors.soft)
    }
}

/** "harbor ˈhɑɹbɚ" on one line. */
@Composable
private fun Headword(e: Dictionary.Entry, modifier: Modifier = Modifier) =
    Row(modifier, Arrangement.spacedBy(8.dp)) {
        Text(
            e.word,
            Modifier.weight(1f, fill = false).alignByBaseline(),
            style = Look.type.strong,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (e.said.isNotEmpty())
            Text(
                e.said,
                Modifier.alignByBaseline(),
                Look.colors.soft,
                style = Look.type.tiny,
                maxLines = 1,
            )
    }

/** The dictionary in use; a tap offers the others. */
@Composable
private fun Which(
    found: List<Dictionaries.Found>,
    now: Dictionaries.Found,
    onChoose: (String) -> Unit,
) = Box {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.clip(Shapes.tile)
            .clickable(role = Role.DropdownList) { open = true }
            .padding(horizontal = 4.dp, vertical = 5.dp),
        Arrangement.spacedBy(3.dp),
        Alignment.CenterVertically,
    ) {
        Text(now.name, color = Look.colors.soft, style = Look.type.tiny, maxLines = 1)
        Icon(Icons.down, null, Modifier.size(12.dp), Look.colors.soft)
    }
    DropMenu(open, { open = false }) {
        for (f in found) DropItem(
            f.name,
            {
                open = false
                S.dictionaryFirst.set(f.id)
                onChoose(f.id)
            },
            chosen = f === now,
        )
    }
}

/** One meaning on two lines at most; [part] stands in front of the first one of its kind. */
@Composable
private fun Short(number: Int?, part: String?, text: String) =
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (number != null)
            Text(
                "$number",
                Modifier.widthIn(min = 12.dp),
                Look.colors.soft,
                style = Look.type.small,
            )
        Text(
            buildAnnotatedString {
                if (part != null)
                    withStyle(SpanStyle(color = Look.colors.accent)) { append("$part  ") }
                append(text)
            },
            style = Look.type.small,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }

/** All meanings of a word, with a tab for each dictionary that knows it. */
fun Stage.meaningPanel(
    word: String,
    found: List<Dictionaries.Found>,
    ways: WordWays,
    closed: () -> Unit = {},
) =
    sheet(clear = true, closed) {
        var tab by rememberSaveable { mutableStateOf(first(found)) }
        val now = found.firstOrNull { it.id == tab }
        SheetBody(
            .64f,
            full = true,
            tab = tab,
            head = {
                val first = now?.entries?.first()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    WordTitle(
                        first?.word ?: word,
                        first?.said.orEmpty(),
                        Modifier.weight(1f).padding(end = 8.dp),
                    )
                    ways.say?.let {
                        IconTap(Icons.listen, stringResource(Res.string.meaning_say), it)
                    }
                    IconTap(Icons.copy, stringResource(Res.string.words_copy), ways.copy)
                }
                if (found.size > 1) Tabs(found, tab, Modifier.padding(top = 8.dp)) { tab = it }
            },
            foot =
                ways.google?.let { google ->
                    {
                        Column(Modifier.fillMaxWidth()) {
                            Rule(inset = 0.dp)
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(Shapes.tile)
                                    .clickable(role = Role.Button) { then(google) }
                                    .padding(vertical = 12.dp),
                                Arrangement.spacedBy(12.dp),
                                Alignment.CenterVertically,
                            ) {
                                Icon(Icons.globe, null, Modifier.size(20.dp), Look.colors.soft)
                                Text(
                                    stringResource(Res.string.dictionary_google),
                                    style = Look.type.strong,
                                )
                            }
                        }
                    }
                },
        ) {
            if (now == null)
                Text(
                    stringResource(Res.string.meaning_none),
                    Modifier.padding(top = 10.dp),
                    Look.colors.soft,
                    style = Look.type.body,
                )
            now?.entries?.forEachIndexed { i, e ->
                // The word a form belongs to: "leave" for "left".
                if (i > 0) {
                    Rule(Modifier.padding(top = 16.dp, bottom = 14.dp), 0.dp)
                    WordTitle(e.word, e.said)
                }
                for ((part, l) in e.meanings.groupBy { it.part }) {
                    val said = name(part)
                    if (said != null)
                        Text(
                            said,
                            Modifier.padding(top = 10.dp, bottom = 2.dp),
                            Look.colors.accent,
                            style = Look.type.smallStrong,
                        )
                    l.forEachIndexed { n, m -> One(n + 1, m, said != null && l.size > 1) }
                }
            }
        }
    }

@Composable
private fun WordTitle(word: String, said: String, modifier: Modifier = Modifier) =
    Column(modifier) {
        Text(
            word,
            Modifier.semantics { heading() },
            style = Look.type.page.copy(fontSize = 25.sp, lineHeight = 30.sp),
        )
        if (said.isNotEmpty()) Text(said, color = Look.colors.soft, style = Look.type.small)
    }

@Composable
private fun One(n: Int, m: Dictionary.Meaning, numbered: Boolean) =
    Row(Modifier.padding(vertical = 5.dp), Arrangement.spacedBy(8.dp)) {
        if (numbered)
            Text(
                "$n",
                Modifier.widthIn(min = 18.dp),
                Look.colors.soft,
                style = Look.type.small,
            )
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(m.text, style = Look.type.body)
            if (m.example.isNotEmpty())
                Text(
                    m.example,
                    color = Look.colors.soft,
                    style = Look.type.small.copy(fontStyle = FontStyle.Italic),
                )
            if (m.same.isNotEmpty())
                Text(
                    stringResource(Res.string.meaning_same, m.same.joinToString()),
                    color = Look.colors.soft,
                    style = Look.type.small,
                )
        }
    }
