package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.look.clockAtRest
import io.github.wotevu.bookcradle.reader.Finder
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Stage
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The sheet shape flipped, for a panel hanging from the top. */
private val under =
    Shapes.sheet.run {
        copy(
            topStart = CornerSize(0.dp),
            topEnd = CornerSize(0.dp),
            bottomEnd = topEnd,
            bottomStart = topStart,
        )
    }

/**
 * Book search: a small top panel that grows downward with results. With [typing] it starts at the
 * input field, otherwise it shows the results of [f].
 */
fun Stage.searchPanel(f: Finder, typing: Boolean, closed: () -> Unit) =
    hanging({
        f.stop()
        closed()
    }) { o ->
        val focus = LocalFocusManager.current
        val c = Look.colors
        BoxWithConstraints(Modifier.fillMaxWidth(), Alignment.TopCenter) {
            // Part of the page stays visible below, and the keyboard covers none of the list.
            val tall =
                minOf(
                    maxHeight * .9f,
                    maxHeight -
                        with(LocalDensity.current) { WindowInsets.ime.getBottom(this).toDp() } -
                        8.dp,
                )
            Column(
                Modifier.widthIn(max = WIDE)
                    .fillMaxWidth()
                    .heightIn(max = tall)
                    .clip(under)
                    .background(c.bg)
                    .border(1.dp, c.line, under)
                    .windowInsetsPadding(
                        WindowInsets.clockAtRest
                            .union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    )
            ) {
                TopBar(
                    stringResource(Res.string.act_search),
                    onBack = o::close,
                    about =
                        if (!f.asked) null
                        else if (f.busy)
                            pluralStringResource(
                                Res.plurals.search_so_far,
                                f.hits.size,
                                f.hits.size,
                            )
                        else
                            pluralStringResource(
                                Res.plurals.search_found,
                                f.hits.size,
                                f.hits.size,
                            ),
                ) {
                    if (f.busy)
                        AppMark(30.dp, Modifier.padding(end = 8.dp), rocking = true, ground = false)
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 10.dp),
                    Arrangement.spacedBy(4.dp),
                    Alignment.CenterVertically,
                ) {
                    var earlier by remember { mutableStateOf(false) }
                    var options by remember { mutableStateOf(false) }
                    Box {
                        IconTap(
                            Icons.clock,
                            stringResource(Res.string.search_earlier),
                            { earlier = true },
                        )
                        DropMenu(earlier, { earlier = false }) {
                            EarlierRows {
                                earlier = false
                                focus.clearFocus()
                                f.search(it)
                            }
                        }
                    }
                    SearchField(
                        f.word,
                        { f.word = it },
                        stringResource(Res.string.search_hint),
                        Modifier.weight(1f).then(if (typing) Modifier.typeHere() else Modifier),
                    ) {
                        focus.clearFocus()
                        f.search()
                    }
                    Box {
                        IconTap(
                            Icons.tune,
                            stringResource(Res.string.search_options),
                            { options = true },
                        )
                        DropMenu(options, { options = false }) { SearchOptionRows(f::rules) }
                    }
                }
                if (f.asked) Rule(inset = 0.dp)
                if (f.asked && !f.busy && f.hits.isEmpty())
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 26.dp),
                        Arrangement.spacedBy(6.dp),
                        Alignment.CenterHorizontally,
                    ) {
                        Text(stringResource(Res.string.search_none), style = Look.type.title)
                        Text(
                            stringResource(Res.string.search_none_text),
                            color = c.soft,
                            style = Look.type.body,
                            textAlign = TextAlign.Center,
                        )
                    }
                else if (f.asked)
                    Box(Modifier.weight(1f, fill = false)) {
                        LazyColumn(
                            Modifier.fillMaxWidth().testTag("results"),
                            f.list,
                            PaddingValues(bottom = 10.dp),
                        ) {
                            items(f.hits, key = { it.key }) { h ->
                                Column(
                                    Modifier.fillMaxWidth()
                                        .clickable(role = Role.Button) {
                                            focus.clearFocus()
                                            f.open(h)
                                        }
                                        .padding(horizontal = 18.dp, vertical = 10.dp),
                                    Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        f.s.chapterName(h.chapter),
                                        color = c.soft,
                                        style = Look.type.tiny,
                                    )
                                    Text(
                                        buildAnnotatedString {
                                            append(h.text.substring(0, h.bold.first))
                                            withStyle(
                                                SpanStyle(c.accent, fontWeight = FontWeight.Bold)
                                            ) {
                                                append(
                                                    h.text.substring(h.bold.first, h.bold.last + 1)
                                                )
                                            }
                                            append(h.text.substring(h.bold.last + 1))
                                        },
                                        style = Look.type.body,
                                    )
                                }
                                Rule()
                            }
                        }
                        if (f.hits.size > 40)
                            Box(Modifier.matchParentSize()) {
                                Thumb(f.list, Modifier.align(Alignment.TopEnd))
                            }
                    }
            }
        }
    }

/**
 * Scroll thumb for long lists, dragged along the right edge. A finger on it keeps it even if it
 * strays sideways, so a surrounding pager does not swipe; [held] is told while it does.
 */
@Composable
internal fun Thumb(list: LazyListState, modifier: Modifier, held: (Boolean) -> Unit = {}) =
    BoxWithConstraints(modifier.fillMaxHeight().width(24.dp)) {
        val room = constraints.maxHeight - with(LocalDensity.current) { 52.dp.roundToPx() }
        val at by
            remember(list, room) {
                derivedStateOf {
                    val i = list.layoutInfo
                    val last = (i.totalItemsCount - i.visibleItemsInfo.size).coerceAtLeast(1)
                    (list.firstVisibleItemIndex / last.toFloat()).coerceIn(0f, 1f) * room
                }
            }
        Box(
            Modifier.offset { androidx.compose.ui.unit.IntOffset(0, at.toInt()) }
                .size(24.dp, 52.dp)
                .pointerInput(list, room) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        held(true)
                        var y = at
                        drag(down.id) { e ->
                            y = (y + e.positionChange().y).coerceIn(0f, room.toFloat())
                            e.consume()
                            val i = list.layoutInfo
                            list.requestScrollToItem(
                                ((i.totalItemsCount - i.visibleItemsInfo.size).coerceAtLeast(0) *
                                        y / room.coerceAtLeast(1))
                                    .toInt()
                            )
                        }
                        held(false)
                    }
                },
            Alignment.Center,
        ) {
            Box(Modifier.size(5.dp, 48.dp).clip(Shapes.bar).background(Look.colors.faint))
        }
    }

/** Previous searches, newest first. */
@Composable
fun ColumnScope.EarlierRows(onSearch: (String) -> Unit) {
    val l = now(S.searches).let { remember(it) { S.strings(S.searches) } }
    DropHead(stringResource(Res.string.search_earlier))
    if (l.isEmpty())
        Text(
            stringResource(Res.string.search_earlier_none),
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            Look.colors.soft,
            style = Look.type.body,
        )
    for (w in l) DropItem(w, { onSearch(w) }) {
        IconTap(
            Icons.x,
            stringResource(Res.string.search_forget_one, w),
            { S.save(S.searches, S.strings(S.searches) - w) },
            Modifier.size(30.dp),
            Look.colors.soft,
        )
    }
    if (l.isNotEmpty()) {
        DropLine()
        DropItem(
            stringResource(Res.string.search_forget),
            { S.searches.set("") },
            icon = Icons.trash,
        )
    }
}

/** Search options. The menu stays open to change several; [changed] is called after each. */
@Composable
fun ColumnScope.SearchOptionRows(changed: () -> Unit) {
    DropHead(stringResource(Res.string.search_options))
    for ((n, p) in
        listOf(
            Res.string.search_back to S.searchBack,
            Res.string.search_on to S.searchForward,
            Res.string.search_case to S.searchCase,
            Res.string.search_word to S.searchWord,
        )) DropItem(
        stringResource(n),
        {
            p.set(!p())
            changed()
        },
        chosen = now(p),
    )
    Text(
        stringResource(Res.string.search_regex),
        Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
        Look.colors.soft,
        style = Look.type.small,
    )
}
