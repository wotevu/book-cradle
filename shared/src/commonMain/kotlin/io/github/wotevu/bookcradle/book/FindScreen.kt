package io.github.wotevu.bookcradle.book

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wotevu.bookcradle.core.Api
import io.github.wotevu.bookcradle.core.Keep
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.text
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.Over
import io.github.wotevu.bookcradle.shell.PAGE_END
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun FindPage(vm: FindViewModel, ways: Ways) {
    val s by vm.state.collectAsStateWithLifecycle()
    var sites by remember { mutableStateOf(false) }
    LifecycleStartEffect(vm) { onStopOrDispose { if (S.askAtStart()) sites = false } }
    PageFrame {
        Column {
            TopBar(stringResource(Res.string.find_online), onBack = ways::back)
            if (NotNow(s.loaded, s.may, vm::load, ways)) return@PageFrame
            LazyColumn(
                Modifier.weight(1f),
                contentPadding =
                    PaddingValues(
                        bottom =
                            PAGE_END +
                                WindowInsets.navigationBars
                                    .asPaddingValues()
                                    .calculateBottomPadding()
                    ),
            ) {
                item("ask") { Ask(s, vm) { sites = true } }
                if (s.results.found.isNotEmpty())
                    item("filter") {
                        LazyRow(
                            Modifier.padding(top = 16.dp, bottom = 6.dp).selectableGroup(),
                            contentPadding = PaddingValues(horizontal = EDGE),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            item {
                                Word(
                                    stringResource(Res.string.all),
                                    s.only == null,
                                    { vm.only(null) },
                                    count = s.results.found.size,
                                )
                            }
                            items(s.results.found.groupBy { it.site }.toList(), { it.first }) {
                                (site, l) ->
                                Word(
                                    siteName(site),
                                    s.only == site,
                                    { vm.only(site) },
                                    count = l.size,
                                )
                            }
                        }
                        Rule()
                    }
                val best = s.best
                items(s.shown, { it.number }) { f ->
                    Result(f, f === best) {
                        vm.choose(f)
                        ways.compare(vm.id)
                    }
                }
                item("rest") { Rest(s, vm) }
            }
        }
        if (sites)
            BottomSheet({ sites = false }) {
                SheetTitle(stringResource(Res.string.find_sites))
                Text(
                    stringResource(Res.string.find_sites_text),
                    Modifier.padding(bottom = 6.dp),
                    Look.colors.soft,
                    style = Look.type.small,
                )
                for (x in s.sites) ListRow(
                    siteName(x),
                    Modifier.toggleable(x in s.on, role = Role.Switch) { vm.site(x, it) },
                ) {
                    Toggle(x in s.on, null)
                }
            }
    }
}

@Composable
private fun Ask(s: FindState, vm: FindViewModel, onSites: () -> Unit) =
    Column(Modifier.padding(horizontal = EDGE)) {
        val title = stringResource(Res.string.field_title)
        val author = stringResource(Res.string.field_author)
        val isbn = stringResource(Res.string.field_isbn)
        Labelled(title) {
            Field(
                s.title,
                vm::title,
                stringResource(Res.string.edit_none),
                name = title,
                action = ImeAction.Search,
                onAction = vm::search,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Labelled(author, Modifier.weight(1f)) {
                Field(
                    s.author,
                    vm::author,
                    stringResource(Res.string.edit_none),
                    name = author,
                    action = ImeAction.Search,
                    onAction = vm::search,
                )
            }
            Labelled(isbn, Modifier.width(132.dp)) {
                Field(
                    s.isbn,
                    vm::isbn,
                    stringResource(Res.string.find_isbn_hint),
                    name = isbn,
                    action = ImeAction.Search,
                    onAction = vm::search,
                    keyboard = KeyboardType.Ascii,
                )
            }
        }
        Link(
            pluralStringResource(Res.plurals.find_on, s.on.size, s.on.size),
            onSites,
            Modifier.padding(top = 6.dp),
            Icons.globe,
        )
        CradleButton(
            stringResource(
                if (s.asked.isEmpty()) Res.string.find_search else Res.string.find_again
            ),
            vm::search,
            Modifier.fillMaxWidth().padding(top = 8.dp),
            icon = Icons.search,
            enabled = s.on.isNotEmpty(),
        )
    }

/** A search result row. The best match has an accent stripe on the left. */
@Composable
private fun Result(f: Found, best: Boolean, onClick: () -> Unit) = Column {
    val accent = Look.colors.accent
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .drawBehind {
                if (best)
                    drawRect(
                        accent,
                        Offset(0f, 14.dp.toPx()),
                        Size(3.dp.toPx(), size.height - 28.dp.toPx()),
                    )
            }
            .padding(horizontal = EDGE, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Outside(f.cover, Modifier.size(52.dp, 78.dp))
        Column(Modifier.weight(1f)) {
            Text(
                f.title.ifEmpty { stringResource(Res.string.find_no_title) },
                style = Look.type.strong,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOf(f.authors, f.year).filter { it.isNotEmpty() }.joinToString(" · "),
                color = Look.colors.soft,
                style = Look.type.tiny,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                has(f),
                Modifier.padding(top = 4.dp),
                Look.colors.text.copy(alpha = .7f),
                style = Look.type.tiny,
            )
        }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                siteName(f.site),
                color = if (best) accent else Look.colors.soft,
                style = Look.type.smallStrong,
                maxLines = 1,
            )
            Icon(Icons.next, null, Modifier.size(17.dp), Look.colors.faint)
        }
    }
    Rule()
}

/** Text summary of what a result offers. */
@Composable
private fun has(f: Found): String {
    val l =
        listOf(
                Detail.DESCRIPTION to Res.string.find_has_description,
                Detail.SERIES to Res.string.find_has_series,
                Detail.GENRES to Res.string.find_has_genres,
                Detail.MOODS to Res.string.find_has_moods,
                Detail.TAGS to Res.string.find_has_tags,
                Detail.PUBLISHER to Res.string.find_has_publisher,
            )
            .filter { f.has(it.first) }
            .map { stringResource(it.second) } +
            listOfNotNull(
                held(f.json, Detail.PAGES)
                    .takeIf { !it.empty }
                    ?.text
                    ?.toIntOrNull()
                    ?.let { pluralStringResource(Res.plurals.book_pages, it, it) },
                if (f.has(Detail.ISBN13) || f.has(Detail.ISBN10))
                    stringResource(Res.string.field_isbn)
                else null,
                if (f.cover != null) stringResource(Res.string.find_has_cover) else null,
            )
    return if (l.isEmpty()) stringResource(Res.string.find_has_nothing)
    else stringResource(Res.string.find_has, l.joinToString())
}

@Composable
private fun Rest(s: FindState, vm: FindViewModel) =
    Column(
        Modifier.fillMaxWidth().padding(start = EDGE, end = EDGE, top = 18.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterHorizontally,
    ) {
        val r = s.results
        if (r.running)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppMark(30.dp, rocking = true)
                val silent = s.silent
                Text(
                    if (silent.size in 1..3)
                        stringResource(
                            Res.string.find_waiting_for,
                            silent.joinToString { siteName(it) },
                        )
                    else stringResource(Res.string.find_waiting),
                    color = Look.colors.soft,
                    style = Look.type.small,
                )
            }
        else if (r.failed != null) {
            Text(
                r.failed.said ?: stringResource(Res.string.away_title),
                color = Look.colors.soft,
                style = Look.type.small,
            )
            CradleButton(
                stringResource(Res.string.try_again),
                vm::search,
                kind = ButtonKind.TONAL,
                small = true,
            )
        } else if (s.on.isEmpty())
            Text(
                stringResource(Res.string.find_no_sites),
                color = Look.colors.soft,
                style = Look.type.small,
            )
        else if (r.found.isEmpty())
            Text(
                stringResource(Res.string.find_nothing),
                color = Look.colors.soft,
                style = Look.type.small,
            )
    }

// ---- Comparison

@Composable
fun ComparePage(vm: FindViewModel, ways: Ways) {
    val s by vm.state.collectAsStateWithLifecycle()
    PageFrame {
        val f = s.chosen
        val b = s.book
        Column {
            TopBar(stringResource(Res.string.compare_title), onBack = ways::back)
            // Results are lost if Android kills the process; the screen below then searches again.
            if (f == null || b == null) {
                QuietPage(
                    stringResource(Res.string.compare_gone),
                    stringResource(Res.string.compare_gone_text),
                ) {
                    CradleButton(stringResource(Res.string.back), ways::back)
                }
                return@PageFrame
            }
            LazyColumn(
                Modifier.weight(1f),
                contentPadding =
                    PaddingValues(
                        start = EDGE,
                        end = EDGE,
                        top = 2.dp,
                        bottom =
                            FOOT +
                                WindowInsets.navigationBars
                                    .asPaddingValues()
                                    .calculateBottomPadding(),
                    ),
            ) {
                item("buttons") {
                    Row(Modifier.padding(bottom = 18.dp), Arrangement.spacedBy(10.dp)) {
                        CradleButton(
                            stringResource(Res.string.compare_missing),
                            vm::takeMissing,
                            Modifier.weight(1f),
                            ButtonKind.TONAL,
                            small = true,
                        )
                        CradleButton(
                            stringResource(Res.string.compare_all),
                            vm::takeAll,
                            Modifier.weight(1f),
                            ButtonKind.TONAL,
                            small = true,
                        )
                    }
                }
                item("table") {
                    Column {
                        Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(12.dp)) {
                            Text(
                                stringResource(Res.string.compare_now).uppercase(),
                                Modifier.weight(1f),
                                Look.colors.soft,
                                style = Look.type.over,
                            )
                            Over(
                                stringResource(Res.string.compare_found, siteName(f.site)),
                                Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(24.dp))
                        }
                        if (f.cover != null) CoverLine(s, f, vm)
                        for (r in s.rows) CompareLine(r, r.id in s.taken) { vm.take(r) }
                    }
                }
            }
        }
        if (f != null && b != null)
            Foot(
                stringResource(Res.string.back),
                ways::back,
                if (s.ticked == 0) stringResource(Res.string.compare_none)
                else stringResource(Res.string.compare_take, s.ticked),
                { vm.save(ways::leaveFind) },
                s.ticked > 0 && !s.saving,
            )
    }
}

@Composable
private fun CoverLine(s: FindState, f: Found, vm: FindViewModel) {
    val name = stringResource(Res.string.edit_cover)
    Row(
        Modifier.fillMaxWidth()
            .clip(Shapes.tile)
            .toggleable(s.cover, role = Role.Checkbox) { vm.takeCover() }
            .padding(bottom = 14.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.Bottom,
    ) {
        // The full-size server cover, because only that shows its real size.
        val stamp = s.book!!.coverStamp.filter { it.isDigit() }
        Sized(
            Api(Keep.server).coverUrl(s.book.id, small = false) +
                if (stamp.isEmpty()) "" else "?$stamp",
            62.dp,
            false,
            Modifier.weight(1f),
        )
        Sized(f.cover!!, 78.dp, true, Modifier.weight(1f))
        Column(
            Modifier.width(24.dp).align(Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (locked(s.book.details, EditViewModel.COVER)) Lock(name, true, null)
            Tick(s.cover)
        }
    }
}

@Composable
private fun Sized(url: String, width: Dp, strong: Boolean, modifier: Modifier) =
    Column(modifier, Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        var size by remember(url) { mutableStateOf<Pair<Int, Int>?>(null) }
        Outside(url, Modifier.size(width, width * 1.5f)) { w, h -> size = w to h }
        Text(
            size?.let { (w, h) -> stringResource(Res.string.book_width_height, w, h) } ?: "",
            color = if (strong) Look.colors.accent else Look.colors.soft,
            style = Look.type.tiny,
        )
    }

/** Joins parts into one line: "Tales of the Harbor · 3 of 7". */
@Composable
private fun shown(l: List<Held>): String =
    if (l.size == 1) l[0].text
    else {
        val (name, n, of) = l.map { it.text }
        listOf(
                name,
                if (n.isEmpty()) ""
                else if (of.isEmpty()) n else stringResource(Res.string.book_n_of_text, n, of),
            )
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
    }

@Composable
private fun CompareLine(r: Compared, on: Boolean, onTake: () -> Unit) =
    Column(if (r.same) Modifier else Modifier.toggleable(on, role = Role.Checkbox) { onTake() }) {
        val name =
            stringResource(
                if (r.id in Detail.scores) Res.string.compare_score
                else if (r.id in Detail.sites) Res.string.compare_id else Res.string.compare_plain,
                stringResource(r.label),
            )
        Rule(inset = 0.dp)
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 26.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(name, Modifier.weight(1f), Look.colors.soft, style = Look.type.tiny)
            if (r.locked) Lock(name, true, null)
        }
        Row(
            Modifier.padding(bottom = 12.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            // The value that will be kept is highlighted: the new one if selected, else the current
            // one.
            @Composable
            fun side(text: String, stays: Boolean) =
                Text(
                    text.ifEmpty { stringResource(Res.string.compare_empty) },
                    Modifier.weight(1f).align(Alignment.Top),
                    if (text.isEmpty()) Look.colors.faint
                    else if (stays) Look.colors.text else Look.colors.soft,
                    style =
                        Look.type.body.copy(
                            fontWeight = if (stays && on) FontWeight.Medium else FontWeight.Normal
                        ),
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
            side(shown(r.now), !on)
            side(shown(r.found), on || r.same)
            Box(Modifier.width(24.dp), Alignment.Center) {
                if (r.same) Text("=", color = Look.colors.faint, style = Look.type.tiny)
                else Tick(on)
            }
        }
    }
