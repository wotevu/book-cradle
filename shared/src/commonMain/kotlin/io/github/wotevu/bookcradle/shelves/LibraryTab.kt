package io.github.wotevu.bookcradle.shelves

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wotevu.bookcradle.core.Library
import io.github.wotevu.bookcradle.library.Shelf
import io.github.wotevu.bookcradle.look.ButtonKind
import io.github.wotevu.bookcradle.look.CradleButton
import io.github.wotevu.bookcradle.look.DropLine
import io.github.wotevu.bookcradle.look.DropMenu
import io.github.wotevu.bookcradle.look.EDGE
import io.github.wotevu.bookcradle.look.IconAction
import io.github.wotevu.bookcradle.look.IconTap
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.PageHead
import io.github.wotevu.bookcradle.look.QuietPage
import io.github.wotevu.bookcradle.look.Rule
import io.github.wotevu.bookcradle.look.Shapes
import io.github.wotevu.bookcradle.look.TopBar
import io.github.wotevu.bookcradle.look.Word
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.Away
import io.github.wotevu.bookcradle.shell.BookItem
import io.github.wotevu.bookcradle.shell.Doors
import io.github.wotevu.bookcradle.shell.PAGE_END
import io.github.wotevu.bookcradle.shell.Sheet
import io.github.wotevu.bookcradle.shell.Tabs
import io.github.wotevu.bookcradle.shell.joined
import io.github.wotevu.bookcradle.shell.pullAcross
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Makes the headings of the Library's pages look like one that stays while the books below it
 * slide: each page moves its own back by as much as it is moved itself. [groups]: the scroll
 * position of the row of groupings, which they share.
 */
class Heading(private val tabs: Tabs, private val page: Int, internal val groups: ScrollState) {
    internal val stays = Modifier.graphicsLayer { translationX = tabs.shift(page) }

    internal val inFront
        get() = tabs.inFront(page)
}

/** One page of the Library: server books in one grouping, downloaded books or local files. */
@Composable
fun LibraryTab(
    spot: Spot,
    vm: ShelvesViewModel,
    files: FilesViewModel,
    doors: Doors,
    heading: Heading,
    onSheet: (Sheet) -> Unit,
) {
    val front by vm.state.collectAsStateWithLifecycle()
    val state = remember(front, spot) { front.at(spot) }
    val chosen by vm.chosen.collectAsStateWithLifecycle()
    val folder by files.state.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (!state.signedIn && !state.alone) {
                PageHead(stringResource(Res.string.tab_library)) { MenuButton(vm, files, doors) }
                // The sign-in screen also offers "Use without a server".
                QuietPage(
                    stringResource(Res.string.signed_out_title),
                    stringResource(Res.string.where_books_text),
                    Modifier.padding(bottom = PAGE_END),
                ) {
                    CradleButton(stringResource(Res.string.sign_in), doors::signIn)
                }
            } else
                when (state.side) {
                    Side.SERVER -> {
                        Box(heading.stays) { ServerHead(state, chosen, vm, files, doors) }
                        Rule(inset = 0.dp)
                        ServerAway(state, vm, heading)
                        ServerSide(state, chosen, vm, doors, heading, onSheet)
                    }
                    Side.PHONE -> CopiesSide(state, vm, files, doors, heading)
                    Side.FILES -> FilesSide(state, folder, vm, files, doors, heading, onSheet)
                }
        }
        if (state.signedIn && state.side == Side.SERVER)
            chosen?.let { ChooseBar { BookActions(vm, doors, null) } }
        if (state.side == Side.FILES && folder.chosen != null)
            ChooseBar { FileActions(vm, files, doors) }
    }
}

/** Belongs to the heading of every page of the server and stays like it. */
@Composable
internal fun ServerAway(state: LibraryState, vm: ShelvesViewModel, heading: Heading) {
    if (state.away && state.total > 0) Box(heading.stays) { Away(vm::refresh) }
}

/** The two header buttons of every page. */
@Composable
internal fun RowScope.HeadButtons(
    vm: ShelvesViewModel,
    files: FilesViewModel,
    doors: Doors,
    search: StringResource,
) {
    IconTap(Icons.search, stringResource(search), vm::search)
    MenuButton(vm, files, doors)
}

@Composable
private fun ServerHead(
    state: LibraryState,
    chosen: Set<Long>?,
    vm: ShelvesViewModel,
    files: FilesViewModel,
    doors: Doors,
) {
    Head(
        usual = {
            SourceHead(state, vm, doors, { LibraryLine(state, vm, doors) }) {
                HeadButtons(vm, files, doors, Res.string.search_books)
            }
        },
        instead =
            if (chosen != null)
                ({
                    ChooseHead(
                        chosen.size,
                        stringResource(Res.string.lib_choose_hint),
                        { vm.toggle(state.books) },
                        vm::stop,
                    )
                })
            else if (state.finding)
                ({
                    SearchHead(
                        state.find,
                        stringResource(Res.string.lib_search_books),
                        vm::find,
                        vm::endSearch,
                    ) {
                        FilterButton(vm)
                    }
                })
            else null,
    )
}

/** Opens the advanced search from inside the search field; shows how many filters are chosen. */
@Composable
internal fun FilterButton(vm: ShelvesViewModel) {
    val s by vm.filter.state.collectAsStateWithLifecycle()
    val keys = LocalSoftwareKeyboardController.current
    val says =
        if (s.any) stringResource(Res.string.filter_open_n, s.count)
        else stringResource(Res.string.filter_open)
    Row(
        Modifier.clip(Shapes.tag)
            .clickable(role = Role.Button) {
                keys?.hide()
                vm.filters()
            }
            .heightIn(min = 40.dp)
            .padding(horizontal = 4.dp)
            .semantics(mergeDescendants = true) { contentDescription = says },
        Arrangement.spacedBy(4.dp),
        Alignment.CenterVertically,
    ) {
        val ink = if (s.any) Look.colors.accent else Look.colors.soft
        Icon(Icons.filter, null, Modifier.size(20.dp), ink)
        if (s.any)
            Text(
                "${s.count}",
                Modifier.clearAndSetSemantics {},
                ink,
                style = Look.type.smallStrong,
            )
    }
}

/** Bottom padding so the last item can scroll above the selection actions. */
@Composable
internal fun below(choosing: Boolean) =
    (if (choosing) 120.dp else PAGE_END) +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

@Composable
private fun ServerSide(
    state: LibraryState,
    chosen: Set<Long>?,
    vm: ShelvesViewModel,
    doors: Doors,
    heading: Heading,
    onSheet: (Sheet) -> Unit,
) {
    // What a search finds is a list of its own, which begins at its start.
    val usual = key(state.library) { rememberLazyGridState() }
    val found = rememberLazyGridState()
    LaunchedEffect(state.find) { found.scrollToItem(0) }
    Pull(state.asking, vm::refresh) {
        Shelf(
            state.showing,
            below(chosen != null),
            if (state.searched) found else usual,
        ) { width, n ->
            item("top", { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(bottom = 6.dp)) {
                    if (state.total > 0) {
                        if (state.filtered) {
                            val f by vm.filter.state.collectAsStateWithLifecycle()
                            ChosenFilters(f, vm.filter, Modifier.bleed().padding(top = 12.dp))
                        }
                        if (state.searched) Found(state.places.size)
                        else Groupings(state, vm, heading, Modifier.bleed(), chosen == null)
                        BooksView(
                            state.showing,
                            vm,
                            state.sorted || state.searched,
                            !state.every,
                        )
                    }
                }
            }
            if (state.places.isEmpty())
                item("quiet", { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().height(420.dp)) { Quiet(state, vm) }
                }
            places(
                state.places,
                width,
                n,
                state,
                chosen,
                false,
                vm,
                doors,
                state.library,
                onSheet,
            )
        }
    }
}

/** Books and stacks as grid cells. [number]: with each book's number in the series. */
private fun LazyGridScope.places(
    l: List<Place>,
    width: Dp,
    n: Int,
    state: LibraryState,
    chosen: Set<Long>?,
    number: Boolean,
    vm: ShelvesViewModel,
    doors: Doors,
    library: String,
    onSheet: (Sheet) -> Unit,
) =
    itemsIndexed(l, { _, p -> p.key }, contentType = { _, p -> p is Place.One }) { i, p ->
        key(state.covers) {
            when (p) {
                is Place.One ->
                    Tap(
                        p.book,
                        width,
                        state.showing,
                        state.coming,
                        chosen,
                        number,
                        i >= n,
                        vm,
                        doors,
                        onSheet,
                    )
                is Place.Many -> {
                    val open = { doors.shelf(p.pile.group, library = library) }
                    PileCell(
                        p.pile,
                        width,
                        state.showing,
                        chosen,
                        i >= n,
                        { if (chosen != null) vm.toggle(p.pile.books) else open() },
                        open,
                    )
                }
            }
        }
    }

/** Cover grid. [content] receives the cover width and the column count. */
@Composable
private fun Shelf(
    s: Showing,
    bottom: Dp,
    list: LazyGridState = rememberLazyGridState(),
    content: LazyGridScope.(Dp, Int) -> Unit,
) =
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val n = inRow(s)
        val width = (maxWidth - EDGE * 2 - GAP * (n - 1)) / n
        LazyVerticalGrid(
            GridCells.Fixed(n),
            Modifier.fillMaxSize(),
            list,
            contentPadding = PaddingValues(start = EDGE, end = EDGE, bottom = bottom),
            horizontalArrangement = Arrangement.spacedBy(GAP),
        ) {
            content(width, n)
        }
    }

/**
 * One book: a tap reads it, a double tap opens its page, a long press its menu; during multi-select
 * it is only selected.
 */
@Composable
private fun Tap(
    b: BookItem,
    width: Dp,
    s: Showing,
    coming: Set<Long>,
    chosen: Set<Long>?,
    number: Boolean,
    line: Boolean,
    vm: ShelvesViewModel,
    doors: Doors,
    onSheet: (Sheet) -> Unit,
) =
    BookCell(
        b,
        width,
        s,
        b.id in coming,
        chosen?.let { b.id in it },
        number,
        line,
        { if (chosen != null) vm.toggle(listOf(b)) else doors.read(b.id) },
        { if (chosen != null) vm.toggle(listOf(b)) else onSheet(Sheet.Hold(b)) },
        if (chosen != null) null else ({ doors.page(b.id) }),
    )

/**
 * The groupings of the server's books, and at the end what is downloaded from there. The one shown
 * is brought to the middle, as far as the row can be moved. Without [free], while books are being
 * selected, only the groupings can be used.
 */
@Composable
internal fun Groupings(
    state: LibraryState,
    vm: ShelvesViewModel,
    heading: Heading,
    modifier: Modifier = Modifier,
    free: Boolean = true,
) {
    val row = heading.groups
    val still = Look.still
    val spots = if (state.finding) kinds.map { Spot(Side.SERVER, it.first) } else state.served
    // A single word would choose nothing.
    if (spots.size < 2) return
    val now = spots.indexOf(state.spot)
    val middles = remember(spots.size) { IntArray(spots.size) }
    LaunchedEffect(heading, now) {
        snapshotFlow { if (heading.inFront) row.viewportSize to row.maxValue else null }
            .filterNotNull()
            .collectLatest { (wide, most) ->
                // The words have their places after the first frame.
                withFrameNanos {}
                val to = middles.getOrElse(now) { 0 } - wide / 2
                if (still) row.scrollTo(to.coerceIn(0, most))
                else row.animateScrollTo(to.coerceIn(0, most))
            }
    }
    Row(
        modifier
            .then(heading.stays)
            .fillMaxWidth()
            .padding(top = 6.dp)
            .pullAcross(row)
            .padding(horizontal = EDGE)
            .selectableGroup(),
        Arrangement.spacedBy(18.dp),
    ) {
        spots.forEachIndexed { i, s ->
            val open = free || s.side == Side.SERVER
            Word(
                stringResource(s.label),
                i == now,
                if (open) ({ vm.go(s) }) else null,
                Modifier.alpha(if (open) 1f else .45f).onPlaced { p ->
                    middles[i] = (p.positionInParent().x + p.size.width / 2).toInt()
                },
                // A bolder word would be wider and move the ones behind it.
                bold = false,
            )
        }
    }
}

/** The number of books found, in the place of the groupings. */
@Composable
private fun Found(n: Int) =
    Box(Modifier.padding(top = 6.dp).heightIn(min = 34.dp), Alignment.CenterStart) {
        Text(
            pluralStringResource(Res.plurals.lib_found, n, n),
            style = Look.type.chip,
            maxLines = 1,
        )
    }

/**
 * The one button for how a list is shown. Its menu has a part for each: sort order, filter, layout.
 * [hiding]: how many filters leave something out.
 */
@Composable
internal fun ViewButton(
    text: String,
    modifier: Modifier = Modifier,
    hiding: Int = 0,
    rows: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) =
    Box(modifier.padding(top = 6.dp, bottom = 4.dp)) {
        var open by remember { mutableStateOf(false) }
        val c = Look.colors
        Row(
            Modifier.clip(Shapes.choice)
                .border(1.dp, if (open || hiding > 0) c.accent else c.frame, Shapes.choice)
                .clickable(role = Role.Button) { open = true }
                .heightIn(min = 36.dp)
                .padding(horizontal = 12.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            Icon(Icons.sort, null, Modifier.size(16.dp), c.text)
            Text(text, style = Look.type.smallStrong, maxLines = 1)
            if (hiding > 0) {
                val says = pluralStringResource(Res.plurals.lib_filters_on, hiding, hiding)
                Box(
                    Modifier.size(18.dp).clip(Shapes.tag).background(c.accent).semantics {
                        contentDescription = says
                    },
                    Alignment.Center,
                ) {
                    Text(
                        "$hiding",
                        Modifier.clearAndSetSemantics {},
                        c.onAccent,
                        style = Look.type.tag,
                    )
                }
            } else Icon(Icons.down, null, Modifier.size(12.dp), c.soft)
        }
        DropMenu(open, { open = false }) { rows { open = false } }
    }

/** [sorts]: the order can be chosen, as wherever books are listed and not only stacks. */
@Composable
private fun BooksView(s: Showing, vm: ShelvesViewModel, sorts: Boolean, filters: Boolean = true) =
    ViewButton(
        stringResource(
            if (sorts && filters) Res.string.lib_sort_filter
            else if (sorts) Res.string.lib_sort else Res.string.lib_filter
        ),
        hiding =
            if (filters) listOf(!s.unread, !s.reading, !s.finished, s.here).count { it } else 0,
    ) { close ->
        if (sorts) SortRows(close)
        if (filters) {
            if (sorts) DropLine()
            FilterRows()
        }
        DropLine()
        LayoutRow {
            close()
            vm.show(Over.Layout)
        }
    }

/** Empty state: loading, server unreachable, no books, or all filtered out. */
@Composable
private fun Quiet(state: LibraryState, vm: ShelvesViewModel) =
    when {
        state.total == 0 && state.asking ->
            QuietPage(
                stringResource(Res.string.loading_title),
                stringResource(Res.string.loading_text),
                rocking = true,
            )
        state.total == 0 && state.away ->
            QuietPage(stringResource(Res.string.away_title), stringResource(Res.string.away_text)) {
                CradleButton(
                    stringResource(Res.string.try_again),
                    vm::refresh,
                    icon = Icons.refresh,
                )
            }
        state.total == 0 ->
            QuietPage(
                stringResource(Res.string.no_books_title),
                stringResource(Res.string.no_books_text),
            ) {
                CradleButton(
                    stringResource(Res.string.look_again),
                    vm::refresh,
                    kind = ButtonKind.TONAL,
                    icon = Icons.refresh,
                )
            }
        state.filtered && vm.filter.state.value.failed != null ->
            QuietPage(stringResource(Res.string.away_title), stringResource(Res.string.away_text)) {
                CradleButton(
                    stringResource(Res.string.try_again),
                    vm.filter::retry,
                    icon = Icons.refresh,
                )
            }
        state.searched ->
            QuietPage(
                stringResource(Res.string.lib_none_found_title),
                stringResource(Res.string.lib_none_found_text),
            ) {
                if (hides(state.showing)) ShowAll(vm)
            }
        // Nothing is filtered out, so no book has a series, tag or whatever this view groups by.
        !hides(state.showing) ->
            QuietPage(
                stringResource(Res.string.lib_no_piles_title),
                stringResource(Res.string.lib_no_piles_text),
            )
        else ->
            QuietPage(
                stringResource(Res.string.lib_hidden_title),
                stringResource(Res.string.lib_hidden_text),
            ) {
                ShowAll(vm)
            }
    }

private fun hides(s: Showing) = !s.unread || !s.reading || !s.finished || s.here

@Composable
private fun ShowAll(vm: ShelvesViewModel) =
    CradleButton(
        stringResource(Res.string.lib_show_all),
        vm::showAll,
        kind = ButtonKind.TONAL,
        icon = Icons.eye,
    )

/** Actions for the selected books. [shelf]: the shelf being viewed, if any. */
@Composable
private fun RowScope.BookActions(vm: ShelvesViewModel, doors: Doors, shelf: String?) {
    val each = Modifier.weight(1f)
    fun books() = vm.picked()?.mapNotNull { Library.find(it) }
    IconAction(
        Icons.shelf,
        stringResource(Res.string.lib_shelves),
        { vm.picked()?.let(vm::shelves) },
        each,
    )
    IconAction(
        Icons.check,
        stringResource(Res.string.lib_mark),
        { vm.picked()?.let { vm.show(Over.Mark(it)) } },
        each,
    )
    IconAction(
        Icons.download,
        stringResource(Res.string.download),
        {
            books()?.let {
                vm.stop()
                doors.download(it)
            }
        },
        each,
    )
    IconAction(
        Icons.share,
        stringResource(Res.string.lib_send),
        {
            books()?.let { l ->
                vm.stop()
                doors.sendBooks(l.map { BookItem.of(it, emptySet(), emptySet()) })
            }
        },
        each,
    )
    IconAction(
        Icons.dots,
        stringResource(Res.string.more),
        { vm.picked()?.let { vm.show(Over.Rest(it, shelf)) } },
        each,
    )
}

/**
 * Screen for one group. Series are in reading order. The full series screen replaces this one for
 * series.
 */
@Composable
fun PilePage(
    group: String,
    library: String,
    vm: ShelvesViewModel,
    doors: Doors,
    onSheet: (Sheet) -> Unit,
    onBack: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val chosen by vm.chosen.collectAsStateWithLifecycle()
    var finding by rememberSaveable { mutableStateOf(false) }
    var find by rememberSaveable { mutableStateOf("") }
    val kind = Shelf.kind(group)
    val name = group.substringAfter(':')
    val shelf = name.takeIf { kind == Shelf.Kind.FAVORITES }
    // The state is recreated on every change, and the list with it.
    val places = remember(state, group, find) { vm.places(group, find, library) }
    val books = remember(places) { places.books() }
    val folders = places.count { it is Place.Many }
    val done = books.count { it.finished }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            val count =
                listOfNotNull(
                        if (folders == 0) null
                        else pluralStringResource(Res.plurals.lib_n_folders, folders, folders),
                        pluralStringResource(Res.plurals.books, books.size, books.size),
                    )
                    .joinToString(" · ")
            Head(
                usual = {
                    TopBar(
                        pileName(kind, name),
                        Modifier.padding(top = 4.dp, bottom = 4.dp),
                        if (done > 0) joined(count, stringResource(Res.string.lib_n_finished, done))
                        else count,
                        onBack,
                    ) {
                        IconTap(
                            Icons.search,
                            stringResource(Res.string.search_books),
                            { finding = true },
                        )
                        IconTap(
                            Icons.check,
                            stringResource(Res.string.lib_select_books),
                            vm::choose,
                        )
                    }
                },
                instead =
                    chosen?.let { c ->
                        { ChooseHead(c.size, pileName(kind, name), { vm.toggle(books) }, vm::stop) }
                    }
                        ?: if (!finding) null
                        else
                            ({
                                SearchHead(
                                    find,
                                    stringResource(Res.string.lib_search_books),
                                    { find = it },
                                    {
                                        finding = false
                                        find = ""
                                    },
                                )
                            }),
            )
            Pull(state.asking, vm::refresh) {
                Shelf(state.showing, below(chosen != null)) { width, n ->
                    item("top", { GridItemSpan(maxLineSpan) }) {
                        // Series stay in reading order.
                        BooksView(state.showing, vm, sorts = kind != Shelf.Kind.SERIES)
                    }
                    if (books.isEmpty())
                        item("quiet", { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.fillMaxWidth().height(420.dp)) {
                                QuietPage(
                                    stringResource(
                                        if (find.isBlank()) Res.string.lib_hidden_title
                                        else Res.string.lib_none_found_title
                                    ),
                                    stringResource(
                                        if (find.isNotBlank()) Res.string.lib_none_found_text
                                        else if (hides(state.showing)) Res.string.lib_hidden_text
                                        else Res.string.lib_empty_pile
                                    ),
                                ) {
                                    if (hides(state.showing)) ShowAll(vm)
                                }
                            }
                        }
                    places(
                        places,
                        width,
                        n,
                        state,
                        chosen,
                        kind == Shelf.Kind.SERIES,
                        vm,
                        doors,
                        library,
                    ) { s ->
                        onSheet(if (s is Sheet.Hold) s.copy(shelf = shelf) else s)
                    }
                }
            }
        }
        if (chosen != null) ChooseBar { BookActions(vm, doors, shelf) }
    }
}

/** Actions for the selected files. */
@Composable
private fun RowScope.FileActions(vm: ShelvesViewModel, files: FilesViewModel, doors: Doors) {
    IconAction(
        Icons.send,
        stringResource(Res.string.send_to_server),
        {
            files.picked()?.let {
                files.stop()
                doors.sendFiles(it)
            }
        },
        Modifier.weight(1f),
    )
    IconAction(
        Icons.trash,
        stringResource(Res.string.delete),
        { files.picked()?.let { vm.show(Over.Delete(it)) } },
        Modifier.weight(1f),
    )
}
