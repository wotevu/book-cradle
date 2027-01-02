package io.github.wotevu.bookcradle.book

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wotevu.bookcradle.core.Book
import io.github.wotevu.bookcradle.core.BookFile
import io.github.wotevu.bookcradle.core.BookNote
import io.github.wotevu.bookcradle.core.FileRole
import io.github.wotevu.bookcradle.core.Review
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.fixed
import io.github.wotevu.bookcradle.core.languageName
import io.github.wotevu.bookcradle.library.LocalFiles
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.*
import io.github.wotevu.bookcradle.time.localTime
import io.github.wotevu.bookcradle.time.monthName
import io.github.wotevu.bookcradle.time.now
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.number
import okio.Path.Companion.toPath
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Sections of the screen, each with a tab that scrolls to it. */
private enum class Section(val label: StringResource) {
    SERIES(Res.string.series),
    ABOUT(Res.string.book_about),
    NOTES(Res.string.book_notes),
    REVIEWS(Res.string.book_reviews),
    READING(Res.string.book_reading),
    FILES(Res.string.book_files),
}

private const val HEAD = "head"
private const val PARTS = "parts"
private const val SIMILAR = "similar"
private val BAR = 52.dp
private val WORDS = 44.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookPage(
    vm: BookViewModel,
    ways: Ways,
    onSheet: (Sheet) -> Unit,
    now: LocalDateTime = now(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val sheet by vm.sheet.collectAsStateWithLifecycle()
    // Bottom sheets are separate windows and would show above the app lock.
    LifecycleStartEffect(vm) {
        vm.shown()
        onStopOrDispose { if (S.askAtStart()) vm.close() }
    }
    PageFrame {
        val item = s.item
        if (item == null) {
            Unknown(s, vm, ways)
            return@PageFrame
        }
        val list = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val still = Look.still
        // Used as a negative scroll offset; section headings have their own top padding. The
        // coroutine scope is the screen's: the tabs leave the composition once scrolled away, which
        // would cancel their own scope.
        val room =
            WindowInsets.statusBars.getTop(LocalDensity.current) +
                with(LocalDensity.current) { (BAR + WORDS - 10.dp).roundToPx() }
        val go: (Int) -> Unit = { i ->
            scope.launch {
                if (still) list.scrollToItem(i, -room) else list.animateScrollToItem(i, -room)
            }
        }
        val pull = rememberPullToRefreshState()
        val similar = s.signedIn && !(s.similar is Part.Here && s.similar.value == null)
        val sections =
            Section.entries.filter {
                (it != Section.SERIES || (s.series?.places?.size ?: 0) > 1) &&
                    (it != Section.REVIEWS || s.signedIn)
            }
        // Item keys in list order.
        val order =
            listOf(HEAD, PARTS) +
                sections
                    .map { it.name }
                    .let { if (similar) it.dropLast(1) + SIMILAR + it.last() else it }
        // The section at the top of what is shown below the bar and the tabs.
        val from =
            WindowInsets.statusBars.getTop(LocalDensity.current) +
                with(LocalDensity.current) { (BAR + WORDS).toPx() }
        val at by
            remember(list, order, from) {
                derivedStateOf {
                    val key =
                        if (!list.canScrollForward) order.last()
                        else
                            list.layoutInfo.visibleItemsInfo
                                .lastOrNull { it.offset <= from + 1 }
                                ?.key as? String
                    sections.firstOrNull { it.name == key }
                        ?: if (key == SIMILAR) sections[sections.size - 2] else sections.first()
                }
            }
        // A swipe to the side goes to the next section, or back; before the first one to the top.
        val beside: (Int) -> Unit = { n ->
            val to = sections.indexOf(at) + n
            if (to < 0) go(0) else if (to < sections.size) go(order.indexOf(sections[to].name))
        }
        PullToRefreshBox(
            s.asking,
            vm::refresh,
            Modifier.fillMaxSize().swipes(beside),
            pull,
            Alignment.TopCenter,
            indicator = {
                PullToRefreshDefaults.IndicatorBox(
                    pull,
                    s.asking,
                    Modifier.align(Alignment.TopCenter).clockRoom(),
                    containerColor = Look.colors.card3,
                ) {
                    AppMark(22.dp, rocking = s.asking, ground = false)
                }
            },
        ) {
            LazyColumn(
                Modifier.fillMaxSize(),
                list,
                PaddingValues(
                    bottom =
                        PAGE_END +
                            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                ),
            ) {
                item(HEAD) { Head(s, item, vm, ways) }
                item(PARTS) { PartWords(sections, null) { go(order.indexOf(it.name)) } }
                for (k in order.drop(2)) item(k) {
                    // Cover rows run to the screen edge; everything else is inset.
                    Column(
                        if (k == Section.SERIES.name || k == SIMILAR) Modifier
                        else Modifier.padding(horizontal = EDGE)
                    ) {
                        when (k) {
                            Section.SERIES.name -> Series(s.series!!, item, ways, onSheet)
                            Section.ABOUT.name -> About(s, item, vm, ways)
                            Section.READING.name -> MyReading(s, vm, ways, now)
                            Section.NOTES.name -> Notes(s, item, vm, ways)
                            Section.REVIEWS.name -> Reviews(s, item, vm)
                            SIMILAR -> Similar(s, vm, ways, onSheet)
                            Section.FILES.name -> Files(s, item, vm, ways)
                        }
                    }
                }
            }
        }
        Top(s, item, list, sections, at, vm, ways) { go(order.indexOf(it.name)) }
        sheet?.let { OpenBookSheet(it, s, vm, ways) }
    }
}

/**
 * Calls [on] with 1 for a swipe to the left and -1 for one to the right. Rows that scroll sideways
 * keep theirs.
 */
@Composable
private fun Modifier.swipes(on: (Int) -> Unit): Modifier {
    val now by rememberUpdatedState(on)
    return pointerInput(Unit) {
        var far = 0f
        detectHorizontalDragGestures(
            onDragStart = { far = 0f },
            onDragEnd = { if (abs(far) > 48.dp.toPx()) now(if (far < 0) 1 else -1) },
        ) { e, d ->
            e.consume()
            far += d
        }
    }
}

/** Nothing is known about this book, neither locally nor, so far, from the server. */
@Composable
private fun Unknown(s: BookPageState, vm: BookViewModel, ways: Ways) =
    Box(Modifier.fillMaxSize().clockRoom()) {
        when {
            s.asking -> QuietPage(stringResource(Res.string.book_asking), "", rocking = true)
            s.trouble != null ->
                QuietPage(
                    stringResource(Res.string.book_unknown),
                    s.trouble.said ?: stringResource(Res.string.away_text),
                ) {
                    CradleButton(
                        stringResource(Res.string.try_again),
                        vm::refresh,
                        icon = Icons.refresh,
                    )
                }
            s.ofServer && !s.signedIn ->
                QuietPage(
                    stringResource(Res.string.book_unknown),
                    stringResource(Res.string.book_unknown_signed_out),
                ) {
                    CradleButton(stringResource(Res.string.sign_in), ways::signIn)
                }
            else ->
                QuietPage(
                    stringResource(Res.string.book_unknown),
                    stringResource(Res.string.book_unknown_text),
                )
        }
        TopBar("", onBack = ways::back)
    }

/**
 * Top bar. Transparent over the header; gets a background, the title and the section tabs once
 * those have scrolled away.
 */
@Composable
private fun Top(
    s: BookPageState,
    item: BookItem,
    list: LazyListState,
    sections: List<Section>,
    at: Section,
    vm: BookViewModel,
    ways: Ways,
    onGo: (Section) -> Unit,
) {
    val bar = with(LocalDensity.current) { BAR.toPx() }
    val high = WindowInsets.statusBars.getTop(LocalDensity.current) + bar
    val solid by
        remember(list, bar) {
            derivedStateOf {
                list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > bar
            }
        }
    val parts by
        remember(list, high) {
            derivedStateOf {
                list.firstVisibleItemIndex > 1 ||
                    list.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.key == PARTS }
                        ?.let { it.offset < high } ?: false
            }
        }
    Column((if (solid) Modifier.background(Look.colors.bg) else Modifier).clockRoom()) {
        TopBar(if (solid) item.title else "", Modifier.height(BAR), onBack = ways::back) {
            IconTap(Icons.share, stringResource(Res.string.send_file), { ways.sendFile(item) })
            IconTap(Icons.more, stringResource(Res.string.more), { vm.show(BookSheet.Menu) })
        }
        if (parts) PartWords(sections, at, onGo)
    }
}

/** Section tabs. The visible section's tab is brighter and underlined in the accent color. */
@Composable
private fun PartWords(sections: List<Section>, at: Section?, onGo: (Section) -> Unit) {
    val row = rememberLazyListState()
    val still = Look.still
    val now = at ?: sections.first()
    LaunchedEffect(now) {
        if (at != null)
            (sections.indexOf(now) - 1).coerceAtLeast(0).let {
                if (still) row.scrollToItem(it) else row.animateScrollToItem(it)
            }
    }
    val line = Look.colors.line
    val accent = Look.colors.accent
    // On e-ink both lines are black, so only thickness tells them apart.
    val thick = if (Look.colors.paper) 4.dp else 2.dp
    LazyRow(
        Modifier.fillMaxWidth()
            .height(WORDS)
            .drawBehind {
                drawRect(line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
            }
            .selectableGroup(),
        row,
        PaddingValues(horizontal = EDGE),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        items(sections) { x ->
            val on = x == now
            Box(
                Modifier.fillParentMaxHeight()
                    .selectable(on, role = Role.Tab) { onGo(x) }
                    .drawBehind {
                        if (on)
                            drawRect(
                                accent,
                                Offset(0f, size.height - thick.toPx()),
                                Size(size.width, thick.toPx()),
                            )
                    },
                Alignment.Center,
            ) {
                Text(
                    stringResource(x.label),
                    color = if (on) Look.colors.text else Look.colors.soft,
                    style = Look.type.body.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }
    }
}

// ---- Header

@Composable
fun statusName(status: String): String =
    stringResource(
        when (status) {
            "UNREAD" -> Res.string.status_unread
            "READING" -> Res.string.status_reading
            "RE_READING" -> Res.string.status_re_reading
            "READ" -> Res.string.finished
            "PARTIALLY_READ" -> Res.string.status_partly
            "PAUSED" -> Res.string.status_paused
            "WONT_READ" -> Res.string.status_wont
            "ABANDONED" -> Res.string.status_abandoned
            else -> Res.string.status_auto
        }
    )

/** With status UNSET, the label follows from the reading progress. */
@Composable
private fun statusNow(s: BookPageState, b: BookItem) =
    if (s.status != "UNSET") statusName(s.status)
    else
        stringResource(
            if (b.finished) Res.string.finished
            else if (b.percent > 0f) Res.string.status_reading else Res.string.not_started
        )

@Composable
private fun Head(s: BookPageState, b: BookItem, vm: BookViewModel, ways: Ways) {
    val c = Look.colors
    val cover = coverColor(b.book)
    val ground = if (cover == null || Look.still) c.bg else c.behind(cover)
    // Full width, extending behind the status bar.
    Column(
        Modifier.fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to ground,
                    .55f to androidx.compose.ui.graphics.lerp(ground, c.bg, .6f),
                    1f to c.bg,
                )
            )
            .clockRoom()
            .padding(start = EDGE, end = EDGE, top = BAR + 10.dp, bottom = 12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Cover(b.book, 118.dp)
            Column(Modifier.weight(1f).padding(top = 4.dp), Arrangement.spacedBy(4.dp)) {
                if (b.series.isNotEmpty()) {
                    val total = s.series?.books ?: 0
                    val n = b.number
                    val line =
                        if (n != null)
                            joined(
                                b.series,
                                if (total > 1) stringResource(Res.string.book_n_of, n, total)
                                else stringResource(Res.string.book_number, n),
                            )
                        else b.series
                    Text(
                        line.uppercase(),
                        Modifier.clip(Shapes.tag).clickable(role = Role.Button) {
                            ways.series(b.series)
                        },
                        c.accent,
                        style = Look.type.over,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    b.title,
                    Modifier.semantics { heading() },
                    style = Look.type.title.copy(fontSize = 23.sp, lineHeight = 27.sp),
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
                if (b.author.isNotEmpty())
                    Text(
                        b.author,
                        if (s.signedIn)
                            Modifier.clip(Shapes.tag).clickable(role = Role.Button) {
                                ways.shelf("author:${b.book.authors.first()}")
                            }
                        else Modifier,
                        c.soft,
                        style = Look.type.body.copy(fontSize = 14.5.sp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                if (s.signedIn)
                    Stars(s.rating, Modifier.offset(x = (-4).dp), 17.dp, onRate = vm::rate)
                else if (s.rating > 0) Stars(s.rating, Modifier.padding(vertical = 6.dp), 17.dp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Status(
                        statusNow(s, b),
                        if (s.signedIn) ({ vm.show(BookSheet.Status) }) else null,
                    )
                    if (b.onPhone)
                        Row(
                            Modifier.heightIn(min = 32.dp),
                            Arrangement.spacedBy(5.dp),
                            Alignment.CenterVertically,
                        ) {
                            Icon(Icons.phone, null, Modifier.size(14.dp), c.soft)
                            Text(
                                stringResource(Res.string.lib_downloaded),
                                color = c.soft,
                                style = Look.type.small,
                                maxLines = 1,
                            )
                        }
                }
            }
        }
        Row(
            Modifier.padding(top = 16.dp),
            Arrangement.spacedBy(10.dp),
            Alignment.CenterVertically,
        ) {
            Moon(b.part ?: 0f, 26.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val how = percentRead(b)
                    Text(
                        if (b.chapter.isEmpty() || b.finished) how else joined(how, b.chapter),
                        Modifier.weight(1f),
                        style = Look.type.chip.copy(fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    b.minutesLeft?.let {
                        Text(timeLeft(it), color = c.soft, style = Look.type.chip, maxLines = 1)
                    }
                }
                Bar(b.part ?: 0f)
            }
        }
        Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
            CradleButton(
                stringResource(
                    if (b.finished) Res.string.book_read_again
                    else if (b.percent > 0f) Res.string.continue_reading else Res.string.read
                ),
                { ways.read(b.id) },
                Modifier.weight(1f),
                icon = Icons.play,
            )
            IconTap(
                Icons.listen,
                stringResource(Res.string.read_aloud),
                { ways.read(b.id, aloud = true) },
                Modifier.size(46.dp),
            )
            if (s.signedIn)
                IconTap(
                    Icons.shelf,
                    stringResource(Res.string.shelves),
                    vm::shelves,
                    Modifier.size(46.dp),
                )
        }
        if (s.trouble != null)
            Notice(
                stringResource(
                    if (s.trouble.said == null) Res.string.away_title else Res.string.did_not_work
                ),
                s.trouble.said ?: stringResource(Res.string.book_away_text),
                stringResource(Res.string.try_again),
                vm::refresh,
            )
        if (s.ofServer && !s.signedIn)
            Notice(
                stringResource(Res.string.book_signed_out),
                stringResource(Res.string.book_signed_out_text),
                stringResource(Res.string.sign_in),
                ways::signIn,
            )
    }
}

/** Reading status as plain text, with an icon showing that it can be changed. */
@Composable
private fun Status(text: String, onClick: (() -> Unit)?) =
    Row(
        Modifier.clip(Shapes.tag)
            .then(
                if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick)
                else Modifier
            )
            .heightIn(min = 32.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        Text(text, style = Look.type.smallStrong, maxLines = 1)
        if (onClick != null) Icon(Icons.down, null, Modifier.size(13.dp), Look.colors.soft)
    }

/** A note about the whole page, below a divider. */
@Composable
private fun Notice(title: String, text: String, button: String, onClick: () -> Unit) =
    Column(Modifier.padding(top = 16.dp)) {
        Rule(inset = 0.dp)
        Row(
            Modifier.padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = Look.type.buttonSmall)
                Text(text, color = Look.colors.soft, style = Look.type.chipSmall)
            }
            CradleButton(button, onClick, kind = ButtonKind.TONAL, small = true)
        }
    }

// ---- The series

@Composable
private fun Series(x: SeriesPageState, b: BookItem, ways: Ways, onSheet: (Sheet) -> Unit) {
    SectionHead(
        stringResource(Res.string.book_in_series),
        Modifier.padding(horizontal = EDGE),
        link = stringResource(Res.string.book_all_n, x.books),
    ) {
        ways.series(x.name)
    }
    Row(
        Modifier.padding(horizontal = EDGE),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Text(
            x.name,
            Modifier.weight(1f),
            Look.colors.soft,
            style = Look.type.small,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        // Only as many moon icons as fit beside the name.
        if (x.places.size <= 8)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (p in x.places) Moon(p.item?.part ?: 0f, 13.dp)
            }
    }
    val here = x.places.indexOfFirst { it.item?.id == b.id }
    LazyRow(
        Modifier.padding(top = 7.dp),
        rememberLazyListState((here - 2).coerceAtLeast(0)),
        PaddingValues(start = EDGE + 2.dp, end = EDGE, top = 5.dp, bottom = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        itemsIndexed(x.places, { i, p -> p.item?.id ?: "missing $i" }) { _, p ->
            Place(p, x, b.id, ways, onSheet)
        }
    }
}

@Composable
private fun Place(
    p: SeriesPlace,
    x: SeriesPageState,
    here: Long,
    ways: Ways,
    onSheet: (Sheet) -> Unit,
) {
    val i = p.item
    val wide = 84.dp
    if (i == null) {
        Column(Modifier.width(wide), Arrangement.spacedBy(3.dp)) {
            MissingCover(wide, stringResource(Res.string.book_missing, p.number ?: "?"))
            Text(
                stringResource(Res.string.book_missing_short),
                Modifier.padding(top = 3.dp),
                Look.colors.soft,
                style = Look.type.tiny,
            )
        }
        return
    }
    val me = i.id == here
    Column(Modifier.width(wide).bookClicks(i, ways, onSheet), Arrangement.spacedBy(3.dp)) {
        Cover(i.book, wide, moon = i.part, number = p.number, dimmed = i.finished && !me, here = me)
        Text(
            apart(i.title, x.name),
            Modifier.padding(top = 3.dp),
            style = Look.type.smallStrong.copy(fontSize = 12.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val (text, color) =
            when {
                me -> stringResource(Res.string.book_you_are_here) to Look.colors.accent
                i.finished -> stringResource(Res.string.finished) to Look.colors.soft
                i.id == x.next -> stringResource(Res.string.book_next) to Look.colors.text
                else -> percentRead(i) to Look.colors.soft
            }
        Text(
            text,
            color = color,
            style =
                Look.type.tiny.let {
                    if (color == Look.colors.text) it.copy(fontWeight = FontWeight.Medium) else it
                },
            maxLines = 1,
        )
    }
}

// ---- About

/** With more labels than [MANY] only the first [FEW] are shown, until all are asked for. */
private const val MANY = 15
private const val FEW = 12

/** Genres, moods and tags. Only the server's books can be listed by genre or tag. */
@Composable
private fun Labels(b: Book, signedIn: Boolean, ways: Ways) {
    val labels =
        b.genres.map { "genre" to it } + b.moods.map { "mood" to it } + b.tags.map { "tag" to it }
    if (labels.isEmpty()) return
    var all by remember(b.id) { mutableStateOf(false) }
    val many = labels.size > MANY
    FlowRow(
        Modifier.padding(top = 12.dp),
        Arrangement.spacedBy(8.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        for ((kind, name) in if (many && !all) labels.take(FEW) else labels) Chip(
            name,
            small = true,
            outlined = kind != "genre",
            onClick = if (signedIn && kind != "mood") ({ ways.shelf("$kind:$name") }) else null,
        )
    }
    if (many)
        Link(
            if (all) stringResource(Res.string.book_less)
            else stringResource(Res.string.book_all_marks, labels.size),
            { all = !all },
        )
}

@Composable
private fun About(s: BookPageState, item: BookItem, vm: BookViewModel, ways: Ways) {
    val b = item.book
    val d = b.details
    fun of(key: String) = Fields.text(d, key)
    SectionHead(stringResource(Res.string.book_about))
    Column(Modifier.fillMaxWidth()) {
        val words = remember(b) { plain(b.description) }
        var all by remember(b.id) { mutableStateOf(false) }
        var cut by remember(b.id, words) { mutableStateOf(false) }
        if (words.isEmpty()) Empty(stringResource(Res.string.book_no_description))
        else {
            Text(
                words,
                color = Look.colors.text.copy(alpha = .86f),
                style = Look.type.body.copy(fontSize = 14.5.sp, lineHeight = 22.sp),
                maxLines = if (all) Int.MAX_VALUE else 5,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!all) cut = it.hasVisualOverflow },
            )
            if (cut || all)
                Link(
                    stringResource(if (all) Res.string.book_less else Res.string.book_more),
                    { all = !all },
                )
        }
        Labels(b, s.signedIn, ways)
    }
    val facts =
        listOf(
                Res.string.field_published to
                    of("publishedDate").let { t -> dayOf(t)?.let { longDay(it) } ?: t },
                Res.string.field_publisher to of("publisher"),
                Res.string.field_language to languageName(of("language")),
                Res.string.field_pages to of("pageCount"),
                Res.string.field_isbn to of("isbn13").ifEmpty { of("isbn10") },
                Res.string.field_age to of("ageRating").let { if (it.isEmpty()) it else "$it+" },
                Res.string.book_library to b.library,
                Res.string.book_added to if (b.added > 0) longDay(localTime(b.added).date) else "",
            )
            .filter { it.second.isNotEmpty() }
    if (facts.isEmpty() && !s.signedIn) return
    Rule(Modifier.padding(top = 18.dp, bottom = 16.dp), inset = 0.dp)
    Column(Modifier.fillMaxWidth()) {
        for ((k, pair) in facts.chunked(2).withIndex()) Row(
            Modifier.padding(top = if (k == 0) 0.dp else 12.dp),
            Arrangement.spacedBy(14.dp),
        ) {
            for ((name, value) in pair) Fact(stringResource(name), value, Modifier.weight(1f))
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
        if (s.signedIn) {
            if (facts.isNotEmpty())
                Rule(Modifier.padding(top = 16.dp, bottom = 14.dp), inset = 0.dp)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(Res.string.shelves),
                    Modifier.weight(1f),
                    Look.colors.soft,
                    style = Look.type.small,
                )
                FlowRow(
                    Modifier.weight(3f),
                    Arrangement.spacedBy(8.dp, Alignment.End),
                    Arrangement.spacedBy(8.dp),
                ) {
                    for (x in b.shelves) Chip(x, small = true) { ways.shelf("shelf:$x") }
                    Chip(
                        if (b.shelves.isEmpty()) stringResource(Res.string.book_put_on_shelf)
                        else stringResource(Res.string.edit),
                        icon = if (b.shelves.isEmpty()) Icons.plus else Icons.edit,
                        small = true,
                        outlined = true,
                        onClick = vm::shelves,
                    )
                }
            }
        }
    }
}

// ---- My reading

@Composable
private fun Stat(n: String, label: String, modifier: Modifier) =
    Column(modifier) {
        Text(n, style = Look.type.title, maxLines = 1)
        Text(label, color = Look.colors.soft, style = Look.type.tiny, maxLines = 1)
    }

@Composable
private fun MyReading(s: BookPageState, vm: BookViewModel, ways: Ways, now: LocalDateTime) {
    val r = s.reading
    val link =
        if (r.lines.size > 3)
            r.sessions?.let { pluralStringResource(Res.plurals.book_all_sessions, it, it) }
                ?: stringResource(Res.string.book_all_days)
        else null
    SectionHead(stringResource(Res.string.book_reading), link = link) { ways.sessions(vm.id) }
    Column(Modifier.fillMaxWidth()) {
        if (r.lines.isEmpty() && s.sessions !is Part.Waiting && s.sessions !is Part.Failed)
            Empty(stringResource(Res.string.book_never_read))
        else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(
                    duration(r.seconds),
                    stringResource(Res.string.book_time_so_far),
                    Modifier.weight(1f),
                )
                val days = r.lines.map { it.date }.distinct().size
                Stat(
                    "${r.sessions ?: days}",
                    if (r.sessions != null)
                        pluralStringResource(Res.plurals.book_sessions, r.sessions)
                    else pluralStringResource(Res.plurals.book_days_read, days),
                    Modifier.weight(1f),
                )
                // Only the device counts characters, not the server, so a book read elsewhere has
                // no reading speed.
                Stat(
                    if (r.words > 0) "${r.words}" else "–",
                    stringResource(Res.string.book_words_min),
                    Modifier.weight(1f),
                )
            }
            Text(
                stringResource(Res.string.book_last_days, Reading.DAYS),
                Modifier.padding(top = 16.dp, bottom = 8.dp),
                Look.colors.soft,
                style = Look.type.tiny,
            )
            DayBars(
                r.days,
                stringResource(
                    Res.string.book_last_days_says,
                    Reading.DAYS,
                    duration(r.days.sum()),
                ),
            )
            Rule(Modifier.padding(top = 16.dp), inset = 0.dp)
            when (s.sessions) {
                Part.Waiting -> Waiting(stringResource(Res.string.book_waiting))
                is Part.Failed ->
                    Trouble(
                        s.sessions.said ?: stringResource(Res.string.book_sessions_away),
                        vm::askSessions,
                    )
                is Part.Here ->
                    if (s.sessions.old)
                        Trouble(stringResource(Res.string.book_old), vm::askSessions)
                Part.NoServer -> {}
            }
            r.lines.take(3).forEachIndexed { i, l ->
                if (i > 0) Rule(inset = 0.dp)
                SessionRow(l, now)
            }
        }
        val end =
            r.finished?.let {
                stringResource(Res.string.book_finished_on, shortDay(it, now.date))
            }
                ?: r.finishBy?.let {
                    stringResource(Res.string.book_pace, shortDay(it, now.date))
                }
        if (r.started != null || end != null || s.item?.finished == true && s.signedIn) {
            Rule(Modifier.padding(top = if (r.lines.isEmpty()) 12.dp else 0.dp), inset = 0.dp)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp),
                Arrangement.SpaceBetween,
                Alignment.CenterVertically,
            ) {
                Text(
                    r.started?.let {
                        stringResource(Res.string.book_started, shortDay(it, now.date))
                    } ?: "",
                    color = Look.colors.soft,
                    style = Look.type.small,
                )
                if (s.item?.finished == true && s.signedIn)
                    Link(
                        end ?: stringResource(Res.string.book_set_finished),
                        { vm.show(BookSheet.Finished) },
                        icon = Icons.calendar,
                    )
                else if (end != null) Text(end, color = Look.colors.soft, style = Look.type.small)
            }
        }
    }
}

@Composable
private fun Waiting(text: String) = Box(Modifier.padding(vertical = 12.dp)) { Empty(text) }

@Composable
private fun Trouble(text: String, onAgain: () -> Unit) = Column {
    Row(
        Modifier.padding(vertical = 10.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), Look.colors.soft, style = Look.type.small)
        CradleButton(
            stringResource(Res.string.try_again),
            onAgain,
            kind = ButtonKind.TONAL,
            small = true,
        )
    }
    Rule(inset = 0.dp)
}

@Composable
fun SessionRow(l: ReadLine, now: LocalDateTime) =
    Row(
        Modifier.padding(vertical = 11.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        // Grimmory does not record whether text was read or listened to (text-to-speech), so only
        // audiobooks get their own icon.
        Icon(
            if (l.listened) Icons.listen else if (l.start == null) Icons.calendar else Icons.clock,
            null,
            Modifier.size(18.dp),
            Look.colors.accent,
        )
        Column(Modifier.weight(1f)) {
            Text(whenRead(l, now), style = Look.type.body)
            val far =
                if (l.from != null && l.to != null)
                    stringResource(Res.string.book_from_to, l.from.toInt(), l.to.toInt())
                else l.to?.let { stringResource(Res.string.book_up_to, it.toInt()) }
            val how =
                when {
                    l.waiting -> stringResource(Res.string.book_not_sent)
                    l.start == null -> stringResource(Res.string.book_file_kept)
                    l.listened -> stringResource(Res.string.book_listened)
                    else -> null
                }
            val line = listOfNotNull(far, how).joinToString(" · ")
            if (line.isNotEmpty()) Text(line, color = Look.colors.soft, style = Look.type.tiny)
        }
        Text(duration(l.seconds), style = Look.type.strong)
    }

/** All reading sessions of a book. */
@Composable
fun SessionsPage(vm: BookViewModel, ways: Ways, now: LocalDateTime = now()) {
    val s by vm.state.collectAsStateWithLifecycle()
    PageFrame {
        Column {
            TopBar(
                stringResource(Res.string.book_reading),
                about = s.item?.title,
                onBack = ways::back,
            )
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding =
                    PaddingValues(
                        start = EDGE,
                        end = EDGE,
                        top = 6.dp,
                        bottom =
                            PAGE_END +
                                WindowInsets.navigationBars
                                    .asPaddingValues()
                                    .calculateBottomPadding(),
                    ),
            ) {
                itemsIndexed(s.reading.lines) { i, l ->
                    if (i > 0) Rule(inset = 0.dp)
                    SessionRow(l, now)
                }
            }
        }
    }
}

// ---- Notes

@Composable
private fun Notes(s: BookPageState, item: BookItem, vm: BookViewModel, ways: Ways) {
    SectionHead(
        stringResource(Res.string.book_notes_head),
        link =
            if (s.signedIn || !s.ofServer) stringResource(Res.string.book_open_notebook) else null,
        onLink = { ways.notebook(item.id) },
    )
    PartOf(s.marks, vm::askMarks) { l ->
        if (l.isEmpty()) {
            Empty(stringResource(Res.string.book_no_marks))
            return@PartOf
        }
        FlowRow(
            Modifier.padding(bottom = 10.dp),
            Arrangement.spacedBy(18.dp),
            Arrangement.spacedBy(6.dp),
        ) {
            val high = l.count { it.color != null }
            val with = l.count { it.note.isNotEmpty() }
            val at = l.count { it.color == null }
            if (high > 0)
                Count(Icons.marker, pluralStringResource(Res.plurals.book_highlights, high, high))
            if (with > 0)
                Count(Icons.note, pluralStringResource(Res.plurals.book_with_note, with, with))
            if (at > 0)
                Count(Icons.bookmark, pluralStringResource(Res.plurals.book_bookmarks, at, at))
        }
        var all by remember { mutableStateOf(false) }
        for (m in if (all) l else l.take(4)) {
            Rule(inset = 0.dp)
            MarkRow(m) { ways.readAt(item.id, m.cfi) }
        }
        if (l.size > 4)
            Link(
                if (all) stringResource(Res.string.book_less)
                else stringResource(Res.string.book_all_marks, l.size),
                { all = !all },
            )
    }
    if (!s.signedIn) return
    Rule(
        Modifier.padding(top = if (s.marks.value.isNullOrEmpty()) 14.dp else 0.dp, bottom = 12.dp),
        inset = 0.dp,
    )
    PartOf(s.notes, vm::askNotes) { l ->
        for (n in l) {
            NoteRow(n, vm)
            Rule(Modifier.padding(top = 12.dp, bottom = 6.dp), inset = 0.dp)
        }
        Link(
            stringResource(Res.string.book_write_note),
            { vm.show(BookSheet.Note(null)) },
            icon = Icons.edit,
        )
    }
}

/** A count with an icon; not clickable. */
@Composable
private fun Count(icon: ImageVector, text: String) =
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(15.dp), Look.colors.accent)
        Text(text, color = Look.colors.soft, style = Look.type.small, maxLines = 1)
    }

@Composable
private fun MarkRow(m: MarkLine, onClick: () -> Unit) =
    Row(
        Modifier.fillMaxWidth()
            .clip(Shapes.tag)
            .clickable(
                onClickLabel = stringResource(Res.string.book_open_there),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(vertical = 12.dp)
            .height(IntrinsicSize.Min),
        Arrangement.spacedBy(12.dp),
    ) {
        if (m.color != null)
            Box(Modifier.width(3.dp).fillMaxHeight().clip(Shapes.bar).background(Color(m.color)))
        else Icon(Icons.bookmark, null, Modifier.size(16.dp), Look.colors.accent)
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            val text = m.text.ifEmpty { m.chapter }.trim()
            if (m.color != null)
                Text(
                    stringResource(Res.string.book_quote, text),
                    style = Look.type.quote,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            else Text(text, style = Look.type.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (m.note.isNotEmpty())
                Text(
                    stringResource(Res.string.book_your_note, m.note),
                    style = Look.type.small,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
            val day = dayOf(m.time)?.let { shortDay(it) } ?: ""
            Text(
                listOf(if (m.color != null) m.chapter else "", day)
                    .filter { it.isNotEmpty() }
                    .joinToString(" · "),
                color = Look.colors.soft,
                style = Look.type.tiny,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

@Composable
private fun NoteRow(n: BookNote, vm: BookViewModel) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        Column(
            Modifier.weight(1f).clip(Shapes.tag).clickable(
                onClickLabel = stringResource(Res.string.edit),
                role = Role.Button,
            ) {
                vm.show(BookSheet.Note(n))
            },
            Arrangement.spacedBy(3.dp),
        ) {
            n.title?.takeIf { it.isNotBlank() }?.let { Text(it, style = Look.type.strong) }
            Text(plain(n.content), style = Look.type.body)
            val day = dayOf((n.updatedAt ?: n.createdAt ?: ""))?.let { shortDay(it) } ?: ""
            if (day.isNotEmpty()) Text(day, color = Look.colors.soft, style = Look.type.tiny)
        }
        IconTap(
            Icons.trash,
            stringResource(Res.string.book_drop_note),
            { vm.show(BookSheet.DropNote(n)) },
            Modifier.size(38.dp),
            Look.colors.soft,
        )
    }

// ---- Reviews

@Composable
private fun Reviews(s: BookPageState, item: BookItem, vm: BookViewModel) {
    SectionHead(
        stringResource(Res.string.book_reviews),
        link =
            if (s.may.mayEditDetails && s.reviews !is Part.Waiting)
                stringResource(Res.string.book_refresh)
            else null,
        onLink = vm::refreshReviews,
    )
    val scores =
        listOf("goodreads", "amazon", "hardcover", "ranobedb", "douban", "lubimyczytac")
            .mapNotNull { k ->
                item.book.details
                    .optDouble(k + "Rating")
                    .takeIf { !it.isNaN() && it > 0 }
                    ?.let { k to it }
            }
    if (scores.isNotEmpty())
        Column {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for ((site, n) in scores) Row(
                    Modifier,
                    Arrangement.spacedBy(6.dp),
                    Alignment.CenterVertically,
                ) {
                    Text(siteName(site), color = Look.colors.soft, style = Look.type.small)
                    Text(
                        n.fixed(1),
                        color = Look.colors.accent,
                        style = Look.type.smallStrong,
                    )
                }
            }
            Rule(Modifier.padding(top = 12.dp, bottom = 14.dp), inset = 0.dp)
        }
    PartOf(s.reviews, vm::askReviews) { l ->
        if (l.isEmpty()) {
            Empty(stringResource(Res.string.book_no_reviews))
            return@PartOf
        }
        var all by remember { mutableStateOf(false) }
        (if (all) l else l.take(3)).forEachIndexed { i, r ->
            if (i > 0) Rule(Modifier.padding(vertical = 14.dp), inset = 0.dp)
            ReviewRow(r)
        }
        if (l.size > 3)
            Link(
                if (all) stringResource(Res.string.book_less)
                else stringResource(Res.string.book_all_reviews, l.size),
                { all = !all },
            )
    }
}

@Composable
private fun ReviewRow(r: Review) = Column {
    val who = r.reviewer?.ifBlank { null } ?: stringResource(Res.string.book_someone)
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(who, style = Look.type.strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val day =
                r.date?.let {
                    localTime(it).date.let { d -> "${monthName(d.month.number, true)} ${d.year}" }
                }
            Text(
                listOfNotNull(r.provider?.let(::siteName), day).joinToString(" · "),
                color = Look.colors.soft,
                style = Look.type.tiny,
            )
        }
        r.rating?.let { Stars(it.roundToInt().coerceIn(0, 5), size = 13.dp) }
    }
    r.title
        ?.takeIf { it.isNotBlank() }
        ?.let { Text(it, Modifier.padding(top = 6.dp), style = Look.type.smallStrong) }
    val body = remember(r) { plain(r.body ?: "") }
    if (body.isEmpty()) return@Column
    var shown by remember(r) { mutableStateOf(r.spoiler != true) }
    var all by remember(r) { mutableStateOf(false) }
    var cut by remember(r) { mutableStateOf(false) }
    if (!shown)
        Row(
            Modifier.padding(top = 4.dp)
                .fillMaxWidth()
                .clip(Shapes.tag)
                .clickable(role = Role.Button) { shown = true }
                .heightIn(min = 40.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            Icon(Icons.eye, null, Modifier.size(17.dp), Look.colors.soft)
            Text(
                stringResource(Res.string.book_spoilers),
                color = Look.colors.soft,
                style = Look.type.small,
            )
        }
    else {
        Text(
            body,
            Modifier.padding(top = 6.dp),
            Look.colors.text.copy(alpha = .82f),
            style = Look.type.small.copy(lineHeight = 18.sp),
            maxLines = if (all) Int.MAX_VALUE else 8,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!all) cut = it.hasVisualOverflow },
        )
        if (cut || all)
            Link(
                stringResource(if (all) Res.string.book_less else Res.string.book_more),
                { all = !all },
            )
    }
}

// ---- Similar books and files

@Composable
private fun Similar(s: BookPageState, vm: BookViewModel, ways: Ways, onSheet: (Sheet) -> Unit) {
    SectionHead(stringResource(Res.string.book_similar), Modifier.padding(horizontal = EDGE))
    val l = s.similar.value
    if (s.similar is Part.Here && !l.isNullOrEmpty())
        LazyRow(
            contentPadding = PaddingValues(horizontal = EDGE, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(l, { it.id }) { BookTile(it, 92.dp, ways, onSheet) }
        }
    else
        Box(Modifier.padding(horizontal = EDGE)) {
            PartOf(s.similar, vm::askSimilar) { Empty(stringResource(Res.string.book_no_similar)) }
        }
}

private fun ending(b: Book) = b.fileName.substringAfterLast('.', "epub")

@Composable
private fun ColumnScope.Files(s: BookPageState, item: BookItem, vm: BookViewModel, ways: Ways) {
    SectionHead(stringResource(Res.string.book_files))
    Column(Modifier.fillMaxWidth()) {
        val own = s.own
        if (own != null) {
            val copied = remember(own) { LocalFiles.copied(own.path.toPath()) }
            FileRow(
                ending(item.book),
                true,
                item.book.fileName,
                joined(
                    size(own.bytes),
                    stringResource(
                        Res.string.book_changed,
                        shortDay(localTime(own.changed).date),
                    ),
                ),
            ) {}
            Text(
                if (copied) stringResource(Res.string.book_own_copy) else own.path,
                Modifier.padding(top = 8.dp),
                Look.colors.soft,
                style = Look.type.tiny,
            )
        } else {
            val files =
                s.files.ifEmpty {
                    listOf(
                        BookFile(
                            item.book.fileId,
                            FileRole.PRIMARY,
                            item.book.fileName,
                            item.book.fileType,
                            ending(item.book),
                            item.book.fileKb,
                            null,
                            null,
                            false,
                        )
                    )
                }
            files.forEachIndexed { i, f ->
                if (i > 0) Hairline()
                val main = f.id == item.book.fileId
                val where =
                    if (!main)
                        stringResource(
                            if (f.role == FileRole.EXTRA) Res.string.book_file_extra
                            else Res.string.book_file_format
                        )
                    else
                        when (s.copy.state) {
                            Copy.State.KEPT -> stringResource(Res.string.book_file_kept)
                            Copy.State.CACHED -> stringResource(Res.string.book_file_cached)
                            Copy.State.WAITING ->
                                s.copy.part?.let { stringResource(Res.string.book_file_coming, it) }
                                    ?: stringResource(Res.string.book_file_waiting)
                            Copy.State.NONE -> stringResource(Res.string.book_file_server)
                        }
                FileRow(
                    f.extension ?: f.type ?: "?",
                    main,
                    f.name ?: item.title,
                    f.sizeKb?.let { joined(size(it * 1024), where) } ?: where,
                ) {
                    if (main)
                        when (s.copy.state) {
                            Copy.State.KEPT ->
                                CradleButton(
                                    stringResource(Res.string.book_remove),
                                    vm::remove,
                                    kind = ButtonKind.OUTLINED,
                                    small = true,
                                )
                            Copy.State.WAITING ->
                                CradleButton(
                                    stringResource(Res.string.cancel),
                                    vm::remove,
                                    kind = ButtonKind.OUTLINED,
                                    small = true,
                                )
                            Copy.State.CACHED ->
                                CradleButton(
                                    stringResource(Res.string.book_keep),
                                    vm::keep,
                                    kind = ButtonKind.OUTLINED,
                                    icon = Icons.download,
                                    small = true,
                                )
                            Copy.State.NONE ->
                                if (s.may.mayDownload && item.book.readable)
                                    IconTap(
                                        Icons.download,
                                        stringResource(Res.string.download),
                                        { ways.download(listOf(item.book)) },
                                        tint = Look.colors.accent,
                                    )
                        }
                    else if (s.may.mayDownload && !f.folder)
                        IconTap(
                            Icons.download,
                            stringResource(Res.string.book_save_file, f.name ?: ""),
                            { ways.save(item.book, f) },
                            tint = Look.colors.accent,
                        )
                }
            }
        }
    }
    if (s.may.mayEditDetails && s.signedIn) {
        Rule(Modifier.padding(top = 16.dp, bottom = 6.dp), inset = 0.dp)
        ListRow(
            stringResource(Res.string.edit_details),
            icon = Icons.edit,
            about = stringResource(Res.string.edit_details_about),
            onClick = { ways.edit(vm.id) },
        )
        ListRow(
            stringResource(Res.string.find_online),
            icon = Icons.globe,
            about = stringResource(Res.string.find_online_about),
            onClick = { ways.findOnline(item) },
        )
        ListRow(
            stringResource(Res.string.book_server_fetch),
            icon = Icons.fetch,
            about = stringResource(Res.string.book_server_fetch_about),
            onClick = { vm.show(BookSheet.Fetch) },
        )
    }
}

@Composable
private fun FileRow(
    kind: String,
    main: Boolean,
    name: String,
    about: String,
    end: @Composable () -> Unit,
) =
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileTile(kind, main)
        Column(Modifier.weight(1f)) {
            Text(
                name,
                style = Look.type.strong.copy(fontSize = 14.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(about, color = Look.colors.soft, style = Look.type.tiny)
        }
        end()
    }
