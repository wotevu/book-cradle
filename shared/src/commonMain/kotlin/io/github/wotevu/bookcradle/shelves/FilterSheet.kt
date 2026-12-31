package io.github.wotevu.bookcradle.shelves

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.book.Part
import io.github.wotevu.bookcradle.book.statusName
import io.github.wotevu.bookcradle.core.Facet
import io.github.wotevu.bookcradle.core.FacetPage
import io.github.wotevu.bookcradle.core.Picks
import io.github.wotevu.bookcradle.core.languageName
import io.github.wotevu.bookcradle.look.AppMark
import io.github.wotevu.bookcradle.look.ButtonKind
import io.github.wotevu.bookcradle.look.CradleButton
import io.github.wotevu.bookcradle.look.EDGE
import io.github.wotevu.bookcradle.look.Field
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Rule
import io.github.wotevu.bookcradle.look.SearchField
import io.github.wotevu.bookcradle.look.Shapes
import io.github.wotevu.bookcradle.look.Words
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.RowAcross
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Filters with a name of their own, in the order shown. Others the server has follow behind, with
 * the server's name for them.
 */
private val named: Map<String, StringResource> =
    linkedMapOf(
        "read_status" to Res.string.filter_read_status,
        "genre" to Res.string.filter_genre,
        "tag" to Res.string.filter_tag,
        "library" to Res.string.filter_library,
        "shelf" to Res.string.filter_shelf,
        "author" to Res.string.filter_author,
        "series" to Res.string.filter_series,
        "publisher" to Res.string.filter_publisher,
        "file_type" to Res.string.filter_file_type,
        "language" to Res.string.filter_language,
        "mood" to Res.string.filter_mood,
        "personal_rating" to Res.string.filter_personal_rating,
        "published_year" to Res.string.filter_published_year,
        "page_count" to Res.string.filter_page_count,
        "age_rating" to Res.string.filter_age_rating,
        "content_rating" to Res.string.filter_content_rating,
        "shelf_status" to Res.string.filter_shelf_status,
        "file_size" to Res.string.filter_file_size,
        "match_score" to Res.string.filter_match_score,
    )

/** Filters of which a book has one value at most, so that asking for several at once finds none. */
private val single =
    setOf(
        "read_status",
        "library",
        "series",
        "publisher",
        "language",
        "narrator",
        "personal_rating",
        "published_year",
        "page_count",
        "age_rating",
        "content_rating",
        "shelf_status",
        "file_size",
        "match_score",
    )

/** How many values a filter shows before "Show all". */
private const val FEW = 12

private const val MEGABYTE = 1024L

private fun List<Facet>.inOrder(): List<Facet> {
    val at = named.keys.withIndex().associate { (i, k) -> k to i }
    return sortedBy { at[it.key] ?: Int.MAX_VALUE }
}

/** The advanced search: the server's filters, each with its values to include or leave out. */
@Composable
internal fun ColumnScope.FilterContent(
    s: FilterState,
    f: Filtering,
    books: Int,
    onDone: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = EDGE, end = EDGE - 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(Res.string.filter_title),
                Modifier.semantics { heading() },
                style = Look.type.title,
            )
            Text(
                stringResource(Res.string.filter_about),
                color = Look.colors.soft,
                style = Look.type.small,
            )
        }
        if (s.any)
            Text(
                stringResource(Res.string.filter_reset),
                Modifier.clip(Shapes.tag)
                    .clickable(role = Role.Button, onClick = f::reset)
                    .padding(10.dp),
                Look.colors.accent,
                style = Look.type.strong,
            )
    }
    Column(
        Modifier.weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(start = EDGE, end = EDGE, top = 8.dp, bottom = 12.dp)
    ) {
        when (val p = s.facets) {
            is Part.Here -> {
                // A chosen filter stays, even if the others leave it without a book.
                val gone = s.picks.keys - p.value.map { it.key }.toSet()
                val all = (p.value + gone.map { Facet(it, it) }).inOrder()
                if (all.isEmpty())
                    Text(
                        stringResource(Res.string.filter_none),
                        Modifier.padding(vertical = 24.dp),
                        Look.colors.soft,
                    )
                all.forEachIndexed { i, x ->
                    if (i > 0) Rule(inset = 0.dp)
                    Section(x, s, f)
                }
            }
            is Part.Failed -> Unreached(p, f::retry)
            else -> Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { Asking() }
        }
    }
    Column(Modifier.padding(start = EDGE, end = EDGE, top = 10.dp, bottom = 14.dp)) {
        s.failed?.let { Unreached(it, f::retry) }
        if (s.failed == null)
            CradleButton(
                pluralStringResource(Res.plurals.filter_show, books, books),
                onDone,
                Modifier.fillMaxWidth(),
                enabled = !s.asking,
            )
    }
}

@Composable private fun Asking() = AppMark(40.dp, rocking = true, ground = false)

@Composable
private fun Unreached(p: Part.Failed, onAgain: () -> Unit) =
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Text(
            p.said ?: stringResource(Res.string.away_title),
            Modifier.weight(1f),
            Look.colors.soft,
            style = Look.type.small,
        )
        CradleButton(
            stringResource(Res.string.try_again),
            onAgain,
            kind = ButtonKind.OUTLINED,
            small = true,
        )
    }

/** One filter: its name and what is chosen; opened, its values. */
@Composable
private fun Section(x: Facet, s: FilterState, f: Filtering) {
    val picks = s.of(x.key)
    val o = s.opened[x.key]
    val name = facetName(x)
    Row(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button) { f.toggle(x.key) }
            .heightIn(min = 50.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Text(name, style = Look.type.strong, maxLines = 1)
        Text(
            chosen(x.key, picks, s).joinToString(", "),
            Modifier.weight(1f),
            Look.colors.accent,
            style = Look.type.small,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            if (o != null) Icons.up else Icons.down,
            null,
            Modifier.size(16.dp),
            Look.colors.soft,
        )
    }
    if (o != null)
        Column(Modifier.padding(bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
            when (val p = o.part) {
                is Part.Here -> Values(x, name, p.value, o, picks, s, f)
                is Part.Failed -> Unreached(p, f::retry)
                else -> Asking()
            }
        }
}

@Composable
private fun Values(
    x: Facet,
    name: String,
    page: FacetPage,
    o: Opened,
    picks: Picks,
    s: FilterState,
    f: Filtering,
) {
    val min = page.min
    val max = page.max
    if (min != null && max != null) Range(x.key, name, min, max, picks, f)
    val names = s.names[x.key].orEmpty()
    val every = page.with(picks).map { it to valueName(x.key, it.value, names) }
    if (every.size > FEW || page.more || o.term.isNotEmpty())
        SearchField(o.term, { f.search(x.key, it) }, stringResource(Res.string.filter_find, name))
    // The server has searched already, but its names can differ from the ones shown here.
    val fits =
        if (o.term.isBlank() || page.searches) every
        else every.filter { (_, says) -> o.term.trim().lowercase() in says.lowercase() }
    if (picks.include.size > 1 && x.key !in single)
        Words(listOf(false, true), picks.all, { f.all(x.key, it) }) {
            stringResource(if (it) Res.string.filter_all else Res.string.filter_any)
        }
    if (fits.isEmpty() && o.term.isNotBlank())
        Text(
            stringResource(Res.string.filter_nothing),
            color = Look.colors.soft,
            style = Look.type.small,
        )
    val whole = o.whole || o.term.isNotBlank()
    val shown = fits.filterIndexed { i, (v, _) ->
        whole || i < FEW || v.value in picks.include || v.value in picks.exclude
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for ((v, says) in shown) Pick(
            says,
            v.count,
            when (v.value) {
                in picks.include -> true
                in picks.exclude -> false
                else -> null
            },
        ) {
            f.turn(x.key, v.value)
        }
    }
    val more =
        if (shown.size < fits.size)
            if (page.more) stringResource(Res.string.filter_more) to { f.whole(x.key) }
            else stringResource(Res.string.filter_whole, fits.size) to { f.whole(x.key) }
        else if (page.more) stringResource(Res.string.filter_more) to { f.more(x.key) } else null
    if (more != null)
        Text(
            more.first,
            Modifier.clip(Shapes.tag)
                .clickable(role = Role.Button, onClick = more.second)
                .padding(vertical = 6.dp),
            Look.colors.accent,
            style = Look.type.smallStrong,
        )
}

/** A value to include (true) or leave out (false). */
@Composable
private fun Pick(text: String, count: Int, state: Boolean?, onClick: () -> Unit) {
    val c = Look.colors
    val says =
        when (state) {
            true -> stringResource(Res.string.filter_included)
            false -> stringResource(Res.string.filter_left_out)
            null -> ""
        }
    Row(
        Modifier.clip(Shapes.chosen)
            .then(if (state == true) Modifier.background(c.accent) else Modifier)
            .border(
                1.dp,
                when (state) {
                    true -> c.accent
                    false -> c.red
                    null -> c.frame
                },
                Shapes.chosen,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { stateDescription = says }
            .heightIn(min = 36.dp)
            .padding(horizontal = 11.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        val ink =
            when (state) {
                true -> c.onAccent
                false -> c.red
                null -> c.text
            }
        if (state != null)
            Icon(if (state) Icons.check else Icons.x, null, Modifier.size(13.dp), ink)
        Text(
            text,
            Modifier.weight(1f, fill = false),
            ink,
            style =
                Look.type.chip.copy(
                    textDecoration = if (state == false) TextDecoration.LineThrough else null
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // Left out, it has no books to count.
        if (state != false)
            Text(
                "$count",
                color = if (state == true) c.onAccent.copy(alpha = .7f) else c.faint,
                style = Look.type.chipSmall,
            )
    }
}

/** A range of numbers; the hints are the lowest and the highest there is. */
@Composable
private fun Range(
    key: String,
    name: String,
    min: Double,
    max: Double,
    picks: Picks,
    f: Filtering,
) {
    // The server counts file sizes in kilobytes.
    val unit = if (key == "file_size") MEGABYTE else 1L
    var from by rememberSaveable(key) { mutableStateOf(picks.from?.let { "${it / unit}" } ?: "") }
    var to by rememberSaveable(key) { mutableStateOf(picks.to?.let { "${it / unit}" } ?: "") }
    // Emptied from outside, by "Reset" or by removing the filter.
    LaunchedEffect(picks.ranged) {
        if (!picks.ranged) {
            from = ""
            to = ""
        }
    }
    LaunchedEffect(from, to) {
        delay(500)
        val a = from.toLongOrNull()?.times(unit)
        val b = to.toLongOrNull()?.times(unit)
        // The server refuses a range that is the wrong way round, as happens while typing.
        if (a == null || b == null || a <= b) f.range(key, a, b)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        @Composable
        fun side(label: StringResource, text: String, hint: Long, onChange: (String) -> Unit) =
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                val says = stringResource(label)
                Text(says, color = Look.colors.soft, style = Look.type.chipSmall)
                Field(
                    text,
                    { t -> onChange(t.filter { it.isDigit() }.take(9)) },
                    "$hint",
                    name = "$name, $says",
                    keyboard = KeyboardType.Number,
                )
            }
        side(Res.string.filter_from, from, floor(min / unit).toLong()) { from = it }
        side(Res.string.filter_to, to, ceil(max / unit).toLong()) { to = it }
    }
}

// ---- Names

@Composable
private fun facetName(x: Facet): String =
    named[x.key]?.let { stringResource(it) } ?: x.title.ifEmpty { x.key }

/** A server word like "PARTIALLY_READ", made readable. */
private fun plain(value: String) =
    value.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }

/** How a value reads. The server sends some as codes or numbers. */
@Composable
private fun valueName(key: String, value: String, names: Map<String, String>): String {
    names[value]?.let {
        return it
    }
    if (".." in value) return rangeName(value)
    return when (key) {
        "read_status" ->
            when (value) {
                "UNSET" -> stringResource(Res.string.filter_status_none)
                in known -> statusName(value)
                else -> plain(value)
            }
        "shelf_status" ->
            when (value) {
                "shelved" -> stringResource(Res.string.filter_shelved)
                "unshelved" -> stringResource(Res.string.filter_unshelved)
                else -> plain(value)
            }
        "personal_rating" -> stringResource(Res.string.filter_of_ten, value)
        "age_rating" ->
            if (value == "0") stringResource(Res.string.filter_all_ages)
            else stringResource(Res.string.filter_age, value)
        "language" -> languageName(value)
        "file_type" -> if (value.length > 4) plain(value) else value
        "content_rating" -> plain(value)
        else -> value
    }
}

private val known = io.github.wotevu.bookcradle.book.STATUSES.toSet()

/** "4..<4.5" becomes "4 to 4.5", "95..*" becomes "95 and up". */
@Composable
private fun rangeName(value: String): String {
    val from = value.substringBefore("..")
    val to = value.substringAfter("..").removePrefix("<")
    return when {
        to == "*" -> stringResource(Res.string.filter_at_least, from)
        from == "*" -> stringResource(Res.string.filter_at_most, to)
        else -> stringResource(Res.string.filter_range, from, to)
    }
}

@Composable
private fun ranged(key: String, p: Picks): String {
    val unit = if (key == "file_size") MEGABYTE else 1L
    fun side(n: Long?) = n?.let { "${it / unit}" } ?: "*"
    return rangeName("${side(p.from)}..${side(p.to)}")
}

/** What is chosen in a filter, in words. */
@Composable
private fun chosen(key: String, p: Picks, s: FilterState): List<String> {
    val names = s.names[key].orEmpty()
    return p.include.map { valueName(key, it, names) } +
        p.exclude.map { "−" + valueName(key, it, names) } +
        if (p.ranged) listOf(ranged(key, p)) else emptyList()
}

/** The chosen filters under the search field; a tap takes one off. */
@Composable
internal fun ChosenFilters(s: FilterState, f: Filtering, modifier: Modifier = Modifier) {
    val titles = (s.facets as? Part.Here)?.value.orEmpty().associateBy { it.key }
    val all =
        s.picks.entries.flatMap { (key, p) ->
            p.include.map { Triple(key, it, true) } +
                p.exclude.map { Triple(key, it, false) } +
                if (p.ranged) listOf(Triple(key, "", true)) else emptyList()
        }
    RowAcross(
        modifier,
        contentPadding = PaddingValues(horizontal = EDGE),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(all, { "${it.first}:${it.second}" }) { (key, value, on) ->
            val p = s.of(key)
            val name = facetName(titles[key] ?: Facet(key, key))
            val says =
                if (value.isEmpty()) ranged(key, p)
                else valueName(key, value, s.names[key].orEmpty())
            val text =
                stringResource(
                    if (on) Res.string.filter_chosen else Res.string.filter_chosen_not,
                    name,
                    says,
                )
            val remove = stringResource(Res.string.filter_remove, text)
            Row(
                Modifier.clip(Shapes.chosen)
                    .border(1.dp, if (on) Look.colors.accent else Look.colors.red, Shapes.chosen)
                    .clickable(onClickLabel = remove, role = Role.Button) {
                        if (value.isEmpty()) f.range(key, null, null) else f.drop(key, value)
                    }
                    .heightIn(min = 30.dp)
                    .padding(horizontal = 9.dp),
                Arrangement.spacedBy(6.dp),
                Alignment.CenterVertically,
            ) {
                Text(text, style = Look.type.chipSmall, maxLines = 1)
                Icon(Icons.x, null, Modifier.size(11.dp), Look.colors.soft)
            }
        }
    }
}
