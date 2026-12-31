package io.github.wotevu.bookcradle.shell

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.look.AppMark
import io.github.wotevu.bookcradle.look.ButtonKind
import io.github.wotevu.bookcradle.look.Chip
import io.github.wotevu.bookcradle.look.ClockVeil
import io.github.wotevu.bookcradle.look.Cover
import io.github.wotevu.bookcradle.look.CradleButton
import io.github.wotevu.bookcradle.look.EDGE
import io.github.wotevu.bookcradle.look.IconTap
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.ListRow
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Moon
import io.github.wotevu.bookcradle.look.NightBand
import io.github.wotevu.bookcradle.look.PageHead
import io.github.wotevu.bookcradle.look.QuietPage
import io.github.wotevu.bookcradle.look.Rule
import io.github.wotevu.bookcradle.look.SectionHead
import io.github.wotevu.bookcradle.look.SevenStars
import io.github.wotevu.bookcradle.look.clockRoom
import io.github.wotevu.bookcradle.res.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Maximum content width, so screens do not stretch across a tablet. */
val WIDEST = 640.dp

/**
 * Home screen: the current book under the night sky, then up next and recently added. The Library
 * is the next tab, a swipe to the left.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeState,
    doors: Doors,
    onRefresh: () -> Unit,
    onSheet: (Sheet) -> Unit,
    onLibrary: () -> Unit,
    onLater: () -> Unit,
    list: LazyListState = rememberLazyListState(),
) {
    if (!state.signedIn && !state.alone) {
        // The sign-in screen also offers "Use without a server".
        QuietPage(
            stringResource(Res.string.signed_out_title),
            stringResource(Res.string.where_books_text),
            Modifier.clockRoom(),
        ) {
            CradleButton(stringResource(Res.string.sign_in), doors::signIn)
        }
        return
    }
    // Without a server there is nothing to pull to refresh.
    if (state.alone) {
        HomeList(state, doors, onRefresh, onSheet, onLibrary, onLater, list)
        return
    }
    val pull = rememberPullToRefreshState()
    PullToRefreshBox(
        state.asking,
        onRefresh,
        Modifier.fillMaxSize(),
        pull,
        Alignment.TopCenter,
        indicator = {
            PullToRefreshDefaults.IndicatorBox(
                pull,
                state.asking,
                Modifier.align(Alignment.TopCenter).clockRoom(),
                containerColor = Look.colors.card3,
            ) {
                AppMark(22.dp, rocking = state.asking, ground = false)
            }
        },
    ) {
        HomeList(state, doors, onRefresh, onSheet, onLibrary, onLater, list)
    }
}

@Composable
private fun HomeList(
    state: HomeState,
    doors: Doors,
    onRefresh: () -> Unit,
    onSheet: (Sheet) -> Unit,
    onLibrary: () -> Unit,
    onLater: () -> Unit,
    list: LazyListState,
) {
    val bottom = PAGE_END + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val little = with(LocalDensity.current) { 10.dp.roundToPx() }
    // The sky extends behind the status bar until the screen is scrolled; after that the app name
    // would show through the status bar.
    val scrolled by
        remember(list, little) {
            derivedStateOf {
                list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > little
            }
        }
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = WIDEST).fillMaxSize(),
            list,
            contentPadding = PaddingValues(bottom = bottom),
        ) {
            item("sky") {
                NightBand(clock = true) {
                    Head(state, doors)
                    if (!state.empty) {
                        if (state.last != null) Continue(state.last, doors, onSheet)
                        else NothingOpen { if (state.alone) doors.files() else onLibrary() }
                    }
                }
            }
            if (state.away && !state.empty) item("away") { Away(onRefresh) }
            if (state.empty)
                item("quiet") {
                    Box(Modifier.fillParentMaxHeight(.72f).fillMaxWidth()) {
                        if (state.alone) NoFiles(doors) else Quiet(state, onRefresh)
                    }
                }
            else {
                state.series?.let { s -> item("series") { Series(s, doors, onSheet) } }
                if (state.recent.isNotEmpty())
                    item("recent") {
                        Books(
                            stringResource(Res.string.jump_back_in),
                            state.recent,
                            doors,
                            onSheet,
                            moons = true,
                            onAll =
                                if (state.alone) null else ({ doors.shelf(sort = Sort.RECENT) }),
                        )
                    }
                if (state.alone) {
                    // Downloaded server books can be read without the server.
                    if (state.onPhone.isNotEmpty())
                        item("stored") {
                            Books(
                                stringResource(Res.string.from_your_server),
                                state.onPhone,
                                doors,
                                onSheet,
                                moons = true,
                            ) {
                                onSheet(Sheet.OnPhone)
                            }
                        }
                    item("files") { OnlyHere(state, doors) }
                } else {
                    item("shelves") { Shelves(state, doors, onSheet, onLater) }
                    if (state.fresh.isNotEmpty())
                        item("fresh") {
                            Books(
                                stringResource(Res.string.new_on_server),
                                state.fresh,
                                doors,
                                onSheet,
                            ) {
                                doors.shelf(sort = Sort.ADDED)
                            }
                        }
                }
            }
        }
        ClockVeil(scrolled)
    }
}

/** No server and no books. */
@Composable
private fun NoFiles(doors: Doors) =
    QuietPage(stringResource(Res.string.no_books_title), stringResource(Res.string.no_files_text)) {
        CradleButton(stringResource(Res.string.open_my_files), doors::files, icon = Icons.folder)
        CradleButton(
            stringResource(Res.string.sign_in_to_server),
            doors::signIn,
            kind = ButtonKind.TONAL,
            icon = Icons.server,
        )
    }

/** Shown without a server: local folders, and how to set up a server. */
@Composable
private fun OnlyHere(state: HomeState, doors: Doors) =
    Column(Modifier.padding(horizontal = EDGE)) {
        SectionHead(stringResource(Res.string.lib_phone))
        ListRow(
            stringResource(Res.string.my_files),
            icon = Icons.folder,
            about =
                if (state.files == 0) stringResource(Res.string.my_files_about)
                else pluralStringResource(Res.plurals.files_opened, state.files, state.files),
            warm = true,
            onClick = doors::files,
        ) {
            Icon(Icons.next, null, Modifier.size(18.dp), Look.colors.faint)
        }
        Rule(inset = 0.dp)
        ListRow(
            stringResource(Res.string.sign_in_to_server),
            icon = Icons.server,
            about = stringResource(Res.string.sign_in_to_server_about),
            warm = true,
            onClick = doors::signIn,
        ) {
            Icon(Icons.next, null, Modifier.size(18.dp), Look.colors.faint)
        }
    }

/** App name below the sky, with a constellation beside it. */
@Composable
private fun Head(state: HomeState, doors: Doors) =
    PageHead(
        stringResource(Res.string.app_name),
        sign = {
            SevenStars(Modifier.padding(end = 6.dp).size(68.dp, 47.dp).alpha(.7f))
        },
    ) {
        // Search uses the shelf, which needs a server.
        if (!state.alone)
            IconTap(Icons.search, stringResource(Res.string.search_books), doors::search)
        IconTap(Icons.tune, stringResource(Res.string.settings), doors::options)
    }

/** No list: loading, server unreachable, or no books. */
@Composable
private fun Quiet(state: HomeState, onRefresh: () -> Unit) =
    when {
        state.asking ->
            QuietPage(
                stringResource(Res.string.loading_title),
                stringResource(Res.string.loading_text),
                rocking = true,
            )
        state.away ->
            QuietPage(stringResource(Res.string.away_title), stringResource(Res.string.away_text)) {
                CradleButton(stringResource(Res.string.try_again), onRefresh, icon = Icons.refresh)
            }
        else ->
            QuietPage(
                stringResource(Res.string.no_books_title),
                stringResource(Res.string.no_books_text),
            ) {
                CradleButton(
                    stringResource(Res.string.look_again),
                    onRefresh,
                    kind = ButtonKind.TONAL,
                    icon = Icons.refresh,
                )
            }
    }

/** Server unreachable, but the books from last time are shown. */
@Composable
fun Away(onRefresh: () -> Unit) = Column {
    Row(
        Modifier.padding(horizontal = EDGE, vertical = 10.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        AppMark(40.dp)
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.away_title), style = Look.type.buttonSmall)
            Text(
                stringResource(Res.string.away_list),
                color = Look.colors.soft,
                style = Look.type.chipSmall,
            )
        }
        CradleButton(
            stringResource(Res.string.try_again),
            onRefresh,
            kind = ButtonKind.OUTLINED,
            small = true,
        )
    }
}

/** The current book, on the sky. */
@Composable
private fun Continue(b: BookItem, doors: Doors, onSheet: (Sheet) -> Unit) =
    Column(Modifier.padding(start = EDGE, end = EDGE, bottom = 22.dp)) {
        Row(
            Modifier.bookClicks(b, doors, onSheet).height(IntrinsicSize.Min),
            Arrangement.spacedBy(16.dp),
        ) {
            Cover(b.book, 108.dp)
            Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(3.dp)) {
                Over(stringResource(Res.string.continue_reading))
                Text(
                    b.title,
                    Modifier.padding(top = 3.dp),
                    style = Look.type.open,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                seriesLine(b)?.let {
                    Text(
                        it,
                        color = Look.colors.soft,
                        style = Look.type.small,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (b.chapter.isNotEmpty())
                    Text(
                        b.chapter,
                        color = Look.colors.soft,
                        style = Look.type.small,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                Spacer(Modifier.weight(1f))
                Progress(b, Modifier.padding(top = 6.dp), 22.dp)
            }
        }
        Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(10.dp)) {
            CradleButton(
                stringResource(Res.string.keep_reading),
                { doors.read(b.id) },
                Modifier.weight(1f),
                icon = Icons.play,
            )
            CradleButton(
                stringResource(Res.string.read_aloud),
                { doors.read(b.id, aloud = true) },
                Modifier.weight(1f),
                kind = ButtonKind.TONAL,
                icon = Icons.listen,
            )
        }
    }

@Composable
private fun NothingOpen(onChoose: () -> Unit) =
    Column(Modifier.padding(start = EDGE, end = EDGE, bottom = 22.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppMark(96.dp, ground = false)
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Text(stringResource(Res.string.nothing_open_title), style = Look.type.open)
                Text(
                    stringResource(Res.string.nothing_open_text),
                    color = Look.colors.soft,
                    style = Look.type.small,
                )
            }
        }
        CradleButton(
            stringResource(Res.string.choose_book),
            onChoose,
            Modifier.fillMaxWidth().padding(top = 14.dp),
            icon = Icons.library,
        )
    }

@Composable
private fun Series(s: SeriesState, doors: Doors, onSheet: (Sheet) -> Unit) = Column {
    SectionHead(
        stringResource(Res.string.next_in_series),
        Modifier.padding(horizontal = EDGE),
        link = stringResource(Res.string.series),
    ) {
        doors.shelf("series:${s.name}")
    }
    Row(
        Modifier.padding(start = EDGE, end = EDGE, bottom = 8.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        val done = stringResource(Res.string.series_finished, s.finished, s.total)
        Text(
            joined(
                s.name,
                if (s.openNumber != null)
                    joined(done, stringResource(Res.string.series_open, s.openNumber))
                else done,
            ),
            Modifier.weight(1f),
            Look.colors.soft,
            style = Look.type.small,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (s.author.isNotEmpty())
            Chip(s.author, Modifier.widthIn(max = 150.dp), outlined = true, small = true) {
                doors.shelf("author:${s.author}")
            }
    }
    val here = s.books.indexOfFirst { it.id == s.openId }
    // Initially scrolls to the current book, with the preceding ones to its left. Resets for
    // another series.
    key(s.name, here) {
        RowAcross(
            state = rememberLazyListState((here - 2).coerceAtLeast(0)),
            contentPadding =
                PaddingValues(start = EDGE + 2.dp, end = EDGE, top = 5.dp, bottom = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            items(s.books, { it.id }) { b ->
                val open = b.id == s.openId
                Cover(
                    b.book,
                    70.dp,
                    Modifier.bookClicks(b, doors, onSheet).says(b),
                    moon = if (open || b.part != null && !b.finished) b.part else null,
                    number = b.number,
                    dimmed = b.finished && !open,
                    here = open,
                )
            }
        }
    }
}

@Composable
private fun Books(
    title: String,
    books: List<BookItem>,
    doors: Doors,
    onSheet: (Sheet) -> Unit,
    moons: Boolean = false,
    onAll: (() -> Unit)?,
) = Column {
    SectionHead(
        title,
        Modifier.padding(horizontal = EDGE),
        link = if (onAll != null) stringResource(Res.string.all) else null,
        onLink = onAll ?: {},
    )
    RowAcross(
        contentPadding = PaddingValues(horizontal = EDGE, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(books, { it.id }) { b -> BookTile(b, 96.dp, doors, onSheet, moon = moons) }
    }
}

/** Cover with title and author below. */
@Composable
fun BookTile(
    b: BookItem,
    width: Dp,
    doors: Doors,
    onSheet: (Sheet) -> Unit,
    modifier: Modifier = Modifier,
    moon: Boolean = true,
) =
    Column(
        modifier.width(width).bookClicks(b, doors, onSheet).says(b),
        Arrangement.spacedBy(3.dp),
    ) {
        Cover(b.book, width, moon = if (moon) b.part else null)
        Text(
            b.title,
            Modifier.padding(top = 3.dp),
            style = Look.type.smallStrong,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (b.author.isNotEmpty())
            Text(
                b.author,
                color = Look.colors.soft,
                style = Look.type.tiny,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
    }

@Composable
private fun Shelves(state: HomeState, doors: Doors, onSheet: (Sheet) -> Unit, onLater: () -> Unit) =
    Column(Modifier.padding(horizontal = EDGE)) {
        SectionHead(
            stringResource(Res.string.your_shelves),
            link = stringResource(Res.string.edit),
            onLink = onLater,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (s in state.shelves) Chip(
                s.name,
                icon = if (s.favorite) Icons.heart else Icons.shelf,
                count = s.count,
            ) {
                doors.shelf("shelf:${s.name}")
            }
            Chip(
                stringResource(Res.string.lib_downloaded),
                icon = Icons.download,
                count = state.onPhone.size,
            ) {
                onSheet(Sheet.OnPhone)
            }
            if (state.files > 0)
                Chip(
                    stringResource(Res.string.my_files),
                    icon = Icons.folder,
                    count = state.files,
                ) {
                    doors.files()
                }
            Chip(stringResource(Res.string.new_shelf), icon = Icons.plus, outlined = true) {
                onSheet(Sheet.NewShelf(null))
            }
        }
    }

// ---- Small components shared with other book screens

/** Small caps line above a title. */
@Composable
fun Over(text: String, modifier: Modifier = Modifier) =
    Text(
        text.uppercase(),
        modifier,
        Look.colors.accent,
        style = Look.type.over,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )

/** Two values on one line, separated by a dot. */
@Composable fun joined(a: String, b: String) = stringResource(Res.string.two_things, a, b)

/** "Tales of the Harbor · Book 3"; null for a standalone book. */
@Composable
fun seriesLine(b: BookItem): String? =
    if (b.series.isEmpty()) null
    else b.number?.let { joined(b.series, stringResource(Res.string.book_number, it)) } ?: b.series

@Composable
fun percentRead(b: BookItem) =
    if (b.finished) stringResource(Res.string.finished)
    else if (!b.begun) stringResource(Res.string.not_started)
    else stringResource(Res.string.percent, b.percent.toInt())

@Composable
fun timeLeft(minutes: Int) =
    if (minutes < 60) stringResource(Res.string.minutes_left, minutes.coerceAtLeast(1))
    else stringResource(Res.string.hours_left, minutes / 60, minutes % 60)

/** Progress moon, percentage, and time left if known. */
@Composable
fun Progress(b: BookItem, modifier: Modifier = Modifier, moon: Dp = 17.dp, strong: Boolean = true) =
    Row(modifier, Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        Moon(b.part ?: 0f, moon)
        Text(
            percentRead(b),
            style =
                Look.type.small.let { if (strong) it.copy(fontWeight = FontWeight.Medium) else it },
            maxLines = 1,
        )
        b.minutesLeft?.let {
            Text(
                "· " + timeLeft(it),
                color = if (strong) Look.colors.soft else Look.colors.text,
                style = Look.type.small,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

/** A tap reads the book, a double tap opens its page, a long press its menu; used everywhere. */
@Composable
fun Modifier.bookClicks(b: BookItem, doors: Doors, onSheet: (Sheet) -> Unit) =
    combinedClickable(
        onClickLabel = stringResource(Res.string.read),
        onLongClickLabel = stringResource(Res.string.book_menu),
        onLongClick = { onSheet(Sheet.Hold(b)) },
        onDoubleClick = { doors.page(b.id) },
    ) {
        doors.read(b.id)
    }

/**
 * One content description replacing the cover's parts. Apply after [bookClicks], or it hides the
 * click actions too.
 */
@Composable
private fun Modifier.says(b: BookItem): Modifier {
    val s = listOf(b.title, b.author, percentRead(b)).filter { it.isNotEmpty() }.joinToString()
    return clearAndSetSemantics { contentDescription = s }
}
