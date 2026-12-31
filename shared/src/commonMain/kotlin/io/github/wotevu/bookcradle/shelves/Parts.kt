package io.github.wotevu.bookcradle.shelves

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.book.plain
import io.github.wotevu.bookcradle.core.fixed
import io.github.wotevu.bookcradle.library.Shelf
import io.github.wotevu.bookcradle.look.AppMark
import io.github.wotevu.bookcradle.look.Cover
import io.github.wotevu.bookcradle.look.EDGE
import io.github.wotevu.bookcradle.look.IconTap
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.MissingCover
import io.github.wotevu.bookcradle.look.NumberTag
import io.github.wotevu.bookcradle.look.SearchField
import io.github.wotevu.bookcradle.look.Shapes
import io.github.wotevu.bookcradle.look.Stars
import io.github.wotevu.bookcradle.look.atFoot
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.BookItem
import io.github.wotevu.bookcradle.shell.LocalArrived
import io.github.wotevu.bookcradle.shell.percentRead
import io.github.wotevu.bookcradle.shell.seriesLine
import io.github.wotevu.bookcradle.stage.BackHandler
import io.github.wotevu.bookcradle.time.localTime
import io.github.wotevu.bookcradle.time.today
import io.github.wotevu.bookcradle.time.until
import io.github.wotevu.bookcradle.time.words
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Gap between covers in a row. */
internal val GAP = 12.dp

/** Extends a row past the screen padding on both sides. */
internal fun Modifier.bleed(edge: Dp = EDGE) = layout { m, c ->
    val more = edge.roundToPx() * 2
    val p = m.measure(c.copy(minWidth = c.maxWidth + more, maxWidth = c.maxWidth + more))
    layout(c.maxWidth, c.constrainHeight(p.height)) { p.place(-more / 2, 0) }
}

// ---- Screen header

/**
 * The header of a page, or what takes its place: a search field or the selection. The [usual] one
 * is measured in both cases, so that nothing below it moves.
 */
@Composable
internal fun Head(usual: @Composable () -> Unit, instead: (@Composable () -> Unit)?) =
    Layout(
        listOf(
            {
                // Without its buttons for a screen reader or a keyboard while it is not seen.
                Box(
                    if (instead == null) Modifier
                    else Modifier.focusProperties { canFocus = false }.clearAndSetSemantics {}
                ) {
                    usual()
                }
            },
            instead ?: {},
        )
    ) { (a, b), c ->
        val one = a.map { it.measure(c) }
        val other = b.map { it.measure(c) }
        val high = (one + other).maxOf { it.height }
        layout(c.maxWidth, high) {
            for (p in if (instead == null) one else other) p.place(0, (high - p.height) / 2)
        }
    }

/** Search field replacing the header. Back ends the search. */
@Composable
internal fun SearchHead(
    text: String,
    hint: String,
    onFind: (String) -> Unit,
    onEnd: () -> Unit,
    inside: @Composable () -> Unit = {},
) {
    // The text is held locally, so the field never lags behind typing.
    var typed by rememberSaveable { mutableStateOf(text) }
    val focus = remember { FocusRequester() }
    val keys = LocalSoftwareKeyboardController.current
    val arrived = LocalArrived.current
    LaunchedEffect(Unit) {
        arrived()
        focus.requestFocus()
    }
    BackHandler(onBack = onEnd)
    Row(
        Modifier.fillMaxWidth().padding(start = EDGE, end = EDGE - 10.dp, bottom = 4.dp),
        Arrangement.spacedBy(2.dp),
        Alignment.CenterVertically,
    ) {
        SearchField(
            typed,
            {
                typed = it
                onFind(it)
            },
            hint,
            Modifier.weight(1f).focusRequester(focus),
            inside,
        ) {
            keys?.hide()
        }
        IconTap(Icons.x, stringResource(Res.string.lib_stop_search), onEnd)
    }
}

/** Multi-select header: count and close button. */
@Composable
internal fun ChooseHead(count: Int, hint: String, onAll: () -> Unit, onEnd: () -> Unit) {
    BackHandler(onBack = onEnd)
    Row(
        Modifier.fillMaxWidth().padding(start = EDGE - 12.dp, end = EDGE - 10.dp, bottom = 4.dp),
        Arrangement.spacedBy(4.dp),
        Alignment.CenterVertically,
    ) {
        IconTap(Icons.x, stringResource(Res.string.lib_stop_choosing), onEnd)
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(Res.string.lib_n_chosen, count),
                Modifier.semantics { heading() },
                style = Look.type.bar,
                maxLines = 1,
            )
            Text(
                hint,
                color = Look.colors.soft,
                style = Look.type.small,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconTap(
            Icons.check,
            stringResource(Res.string.lib_select_all),
            onAll,
            tint = Look.colors.accent,
        )
    }
}

/** Selection actions over the bottom of the screen; [below] reserves their space. */
@Composable
internal fun BoxScope.ChooseBar(content: @Composable RowScope.() -> Unit) =
    Row(
        Modifier.align(Alignment.BottomCenter)
            .atFoot()
            .fillMaxWidth()
            .clip(Shapes.sheet)
            .background(Look.colors.card)
            .border(1.dp, Look.colors.edge, Shapes.sheet)
            .navigationBarsPadding()
            .padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 14.dp),
        Arrangement.spacedBy(4.dp),
        Alignment.Top,
        content,
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Pull(
    asking: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val pull = rememberPullToRefreshState()
    PullToRefreshBox(
        asking,
        onRefresh,
        modifier.fillMaxSize(),
        pull,
        Alignment.TopCenter,
        indicator = {
            PullToRefreshDefaults.IndicatorBox(
                pull,
                asking,
                Modifier.align(Alignment.TopCenter),
                containerColor = Look.colors.card3,
            ) {
                AppMark(22.dp, rocking = asking, ground = false)
            }
        },
        content = content,
    )
}

// ---- Books and stacks

/** Covers per row; twice as many in landscape. */
@Composable
internal fun inRow(s: Showing): Int =
    (if (s.layout == Showing.GRID) s.perRow else 1).let { n ->
        LocalWindowInfo.current.containerSize.run { if (width > height) n * 2 else n }
    }

/**
 * Selection checkbox: a nearly square box with a tick on gold when selected. [onPage]: not on a
 * cover, so no dark backing is needed.
 */
@Composable
internal fun Mark(on: Boolean, modifier: Modifier = Modifier, onPage: Boolean = false) =
    Box(
        modifier
            .size(24.dp)
            .clip(Shapes.chosen)
            .background(
                if (on) Look.colors.accent
                else if (onPage) Color.Transparent else Look.colors.sky3.copy(alpha = .75f)
            )
            .border(
                1.5.dp,
                if (on) Look.colors.accent else if (onPage) Look.colors.soft else Look.colors.star,
                Shapes.chosen,
            ),
        Alignment.Center,
    ) {
        if (on) Icon(Icons.check, null, Modifier.size(16.dp), Look.colors.onAccent)
    }

/**
 * Tap and long press handling, with one content description replacing the cover's parts. [chosen]
 * is null outside multi-select.
 */
@Composable
internal fun Modifier.touch(
    says: String,
    chosen: Boolean?,
    tap: String,
    hold: String,
    onTap: () -> Unit,
    onHold: () -> Unit,
    onTwice: (() -> Unit)? = null,
) =
    combinedClickable(
            onClickLabel = if (chosen != null) stringResource(Res.string.lib_choose) else tap,
            onLongClickLabel = hold,
            onLongClick = onHold,
            onDoubleClick = onTwice,
            onClick = onTap,
        )
        .clearAndSetSemantics {
            contentDescription = says
            if (chosen != null) selected = chosen
        }

@Composable
private fun says(b: BookItem) =
    listOf(b.title, b.author, percentRead(b)).filter { it.isNotEmpty() }.joinToString()

/** A cover with the badges the user enabled. */
@Composable
private fun Signed(
    b: BookItem,
    width: Dp,
    s: Showing,
    coming: Boolean,
    chosen: Boolean?,
    number: Boolean,
) = Box {
    Cover(
        b.book,
        width,
        moon = if (s.progress) b.part else null,
        onPhone = b.onPhone,
        pinned = b.pinned && chosen == null && !(number && b.number != null),
        number = if (number) b.number else null,
        coming = coming,
        rating = if (s.rating) (b.book.rating + 1) / 2 else 0,
    )
    if (chosen == true)
        Box(
            Modifier.size(width, width * 1.5f)
                .clip(Shapes.tag)
                .background(Look.colors.accent.copy(alpha = .22f))
                .border(2.dp, Look.colors.accent, Shapes.tag)
        )
    if (chosen != null) Mark(chosen, Modifier.padding(width * .05f))
}

/**
 * A book in the chosen layout. [number]: show its series number. [line]: another book is above it,
 * so lists draw a divider.
 */
@Composable
internal fun BookCell(
    b: BookItem,
    width: Dp,
    s: Showing,
    coming: Boolean,
    chosen: Boolean?,
    number: Boolean,
    line: Boolean,
    onTap: () -> Unit,
    onHold: () -> Unit,
    onTwice: (() -> Unit)?,
) {
    val touch =
        Modifier.touch(
            says(b),
            chosen,
            stringResource(Res.string.read),
            stringResource(Res.string.book_menu),
            onTap,
            onHold,
            onTwice,
        )
    if (s.layout == Showing.GRID)
        Column(touch.width(width).padding(bottom = 16.dp), Arrangement.spacedBy(3.dp)) {
            Signed(b, width, s, coming, chosen, number)
            if (s.names) Names(b.title, b.author)
        }
    else BookLine(b, s, touch, line, coming, chosen)
}

@Composable
private fun Names(title: String, about: String) {
    Text(
        title,
        Modifier.padding(top = 3.dp),
        style = Look.type.smallStrong,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    if (about.isNotEmpty())
        Text(
            about,
            color = Look.colors.soft,
            style = Look.type.tiny,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
}

/** List row, with a divider above unless first. */
@Composable
private fun Modifier.lined(line: Boolean): Modifier {
    val c = Look.colors.line
    return fillMaxWidth().drawBehind { if (line) drawRect(c, size = Size(size.width, 1.dp.toPx())) }
}

/** A full-width book: list row, or large cover with description. */
@Composable
private fun BookLine(
    b: BookItem,
    s: Showing,
    modifier: Modifier,
    line: Boolean,
    coming: Boolean,
    chosen: Boolean?,
) {
    val large = s.layout == Showing.LARGE
    Row(
        modifier.lined(line).padding(vertical = if (large) 14.dp else 9.dp),
        Arrangement.spacedBy(14.dp),
        if (large) Alignment.Top else Alignment.CenterVertically,
    ) {
        if (large) Signed(b, 118.dp, s, coming, chosen, false)
        else
            Box {
                Cover(b.book, 46.dp)
                if (chosen != null) Mark(chosen, Modifier.align(Alignment.TopEnd).padding(2.dp))
            }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(
                b.title,
                style = if (large) Look.type.card else Look.type.strong,
                maxLines = if (large) 3 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (b.author.isNotEmpty())
                Text(
                    b.author,
                    color = Look.colors.soft,
                    style = Look.type.small,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            seriesLine(b)?.let {
                Text(
                    it,
                    color = Look.colors.accent,
                    style = Look.type.tiny,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (large) {
                val about = remember(b.book) { plain(b.book.description) }
                if (about.isNotEmpty())
                    Text(
                        about,
                        Modifier.padding(top = 2.dp),
                        Look.colors.soft,
                        style = Look.type.small,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                    )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(percentRead(b), color = Look.colors.soft, style = Look.type.tiny)
                if (b.book.rating > 0) Stars((b.book.rating + 1) / 2, size = 12.dp)
                if (!large && b.onPhone)
                    Icon(
                        Icons.check,
                        stringResource(Res.string.lib_downloaded),
                        Modifier.size(14.dp),
                        Look.colors.green,
                    )
                if (!large && b.pinned)
                    Icon(Icons.pin, null, Modifier.size(13.dp), Look.colors.accent)
            }
        }
    }
}

/** Display name of a group. */
@Composable
internal fun pileName(kind: Shelf.Kind, name: String) =
    if (kind == Shelf.Kind.RATINGS)
        name.toIntOrNull().let { n ->
            if (n == null || n == 0) stringResource(Res.string.lib_not_rated)
            else pluralStringResource(Res.plurals.lib_stars, n, n)
        }
    else Shelf.label(kind, name).ifEmpty { stringResource(Res.string.lib_no_name) }

/** How far each book behind peeks out of a stack, and so how much lower the front one sits. */
private fun step(width: Dp) = (width * .05f).coerceIn(2.dp, 6.dp)

private fun lower(p: Pile, width: Dp) = if (p.books.size < 2) 0.dp else step(width) * 2

/**
 * A stack occupies one cover's bounds, to align with neighbouring covers: the first book in front,
 * slightly lower, with the edges of the two behind it above. Nothing extends into a neighbour's
 * space.
 */
@Composable
private fun Covers(p: Pile, width: Dp, tag: Boolean = true) =
    Box(Modifier.size(width, width * 1.5f)) {
        val behind = p.books.drop(1).take(2)
        val step = step(width)
        val low = lower(p, width)
        @Composable
        fun edge(b: BookItem, part: Float, y: Dp, dark: Float) =
            Box(Modifier.align(Alignment.TopCenter).offset(y = y)) {
                Cover(b.book, width * part)
                Box(
                    Modifier.matchParentSize()
                        .clip(RoundedCornerShape(minOf(width * part * .045f, 4.dp)))
                        .background(Look.colors.bg.copy(alpha = dark))
                )
            }
        if (behind.size == 2) {
            edge(behind[1], .84f, 0.dp, .45f)
            edge(behind[0], .92f, step, .25f)
        } else if (behind.size == 1) edge(behind[0], .9f, 0.dp, .35f)
        // The front cover keeps the full width and loses some height.
        val front = Modifier.align(Alignment.BottomCenter).size(width, width * 1.5f - low)
        if (p.books.isEmpty()) MissingCover(width, stringResource(Res.string.lib_empty_pile), front)
        else Cover(p.books[0].book, width, front)
        if (tag)
            NumberTag(
                if (width < 90.dp) "${p.books.size}"
                else pluralStringResource(Res.plurals.books, p.books.size, p.books.size),
                Modifier.offset(y = low + width * .12f),
            )
    }

@Composable
internal fun PileCell(
    p: Pile,
    width: Dp,
    s: Showing,
    chosen: Set<Long>?,
    line: Boolean,
    onTap: () -> Unit,
    onHold: () -> Unit,
) {
    val name = pileName(p.kind, p.name)
    val count = pluralStringResource(Res.plurals.books, p.books.size, p.books.size)
    val done = if (p.finished == 0) null else stringResource(Res.string.lib_n_finished, p.finished)
    val about =
        if (p.kind == Shelf.Kind.SERIES)
            (if (done == null) stringResource(Res.string.lib_series_word)
            else stringResource(Res.string.lib_series_finished, p.finished))
        else done ?: ""
    val on = chosen?.let { c -> p.books.count { it.id in c } } ?: 0
    val all = on > 0 && on == p.books.size
    val open = stringResource(Res.string.lib_open_pile)
    val touch =
        Modifier.touch(
            listOfNotNull(name, count, done).joinToString(),
            if (chosen == null) null else all,
            open,
            open,
            onTap,
            onHold,
        )
    if (s.layout == Showing.GRID)
        Column(touch.width(width).padding(bottom = 16.dp), Arrangement.spacedBy(3.dp)) {
            Box {
                Covers(p, width)
                if (chosen != null)
                    PileMark(
                        on,
                        all,
                        Modifier.align(Alignment.TopEnd)
                            .padding(top = lower(p, width) + width * .05f, end = width * .05f),
                    )
            }
            // A stack without a name would be unidentifiable.
            Names(name, if (s.names) about else "")
        }
    else
        Row(
            touch.lined(line).padding(vertical = if (s.layout == Showing.LARGE) 14.dp else 9.dp),
            Arrangement.spacedBy(14.dp),
            Alignment.CenterVertically,
        ) {
            val w = if (s.layout == Showing.LARGE) 118.dp else 46.dp
            // A small cover has no room for both the checkbox and the number, and the number is in
            // the text beside it.
            Box {
                Covers(p, w, chosen == null || w > 90.dp)
                if (chosen != null)
                    PileMark(
                        on,
                        all,
                        Modifier.align(Alignment.TopEnd)
                            .padding(top = lower(p, w) + 2.dp, end = 2.dp),
                    )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    style = if (s.layout == Showing.LARGE) Look.type.card else Look.type.strong,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOf(count, about).filter { it.isNotEmpty() }.joinToString(" · "),
                    color = Look.colors.soft,
                    style = Look.type.small,
                )
            }
            Icon(Icons.next, null, Modifier.size(18.dp), Look.colors.faint)
        }
}

/**
 * A partly selected stack shows how many are selected, on the right because the book count is on
 * the left.
 */
@Composable
private fun PileMark(on: Int, all: Boolean, modifier: Modifier) =
    if (on == 0 || all) Mark(all, modifier)
    else
        Box(
            modifier.size(24.dp).clip(Shapes.chosen).background(Look.colors.accent),
            Alignment.Center,
        ) {
            Text("$on", color = Look.colors.onAccent, style = Look.type.badge)
        }

// ---- Sizes and dates

/** 1200000000 becomes "1.2 GB". */
internal fun room(bytes: Long): String =
    if (bytes >= 1_000_000_000) (bytes / 1e9).fixed(if (bytes >= 100_000_000_000) 0 else 1) + " GB"
    else if (bytes < 1_000_000) "${(bytes + 999) / 1000} KB" else (bytes / 1e6).fixed(1) + " MB"

private fun day(ms: Long): LocalDate = localTime(ms).date

private fun written(d: LocalDate) = d.words(year = d.year != today().year)

/** File modification date: "today", "21 Dec". */
@Composable
internal fun changed(ms: Long): String =
    day(ms).let { d ->
        when (d.until(today())) {
            0L -> stringResource(Res.string.lib_today)
            1L -> stringResource(Res.string.lib_yesterday)
            else -> written(d)
        }
    }

@Composable
internal fun opened(ms: Long): String {
    if (ms == 0L) return stringResource(Res.string.lib_opened_never)
    val d = day(ms)
    val ago = d.until(today())
    return when {
        ago <= 0 -> stringResource(Res.string.lib_opened_today)
        ago == 1L -> stringResource(Res.string.lib_opened_yesterday)
        ago < 7 -> stringResource(Res.string.lib_opened_days, ago.toInt())
        else -> stringResource(Res.string.lib_opened_on, written(d))
    }
}
