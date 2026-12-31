package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Stage
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Plain lettering of the panel, at a size in sp. */
@Composable
internal fun sideText(size: Float): TextStyle =
    Look.type.body.copy(fontSize = size.sp, lineHeight = (size * 1.33f).sp, letterSpacing = 0.sp)

@Composable
internal fun ChaptersTab(
    side: Side,
    state: SideState,
    now: Int,
    reversed: Boolean,
    named: () -> Int,
) {
    val s = side.s
    val toc = s.contents.toc
    val find = state.chapterFind
    val shown =
        remember(find) {
            toc.indices
                .filter { find.isEmpty() || s.tocName(it).contains(find, true) }
                .let { if (reversed) it.reversed() else it }
        }
    SideTab(
        state,
        state.chapterSearch,
        find,
        {
            state.chapters.stayTop()
            state.chapterFind = it
        },
        body = {
            SideList(state.chapters, shown.size, state) {
                items(shown, key = { it }) { k ->
                    val t = toc[k]
                    // Read here, so a row is written again when names have been loaded.
                    val name = named().let { s.tocName(k) }
                    Text(
                        if (k == now) "$name √" else name,
                        Modifier.fillMaxWidth()
                            .clickable(role = Role.Button) {
                                side.leave { side.page.goHref(t.href) }
                            }
                            .padding(
                                start = (28 + t.level * 16).dp,
                                top = 11.dp,
                                end = 16.dp,
                                bottom = 11.dp,
                            ),
                        style = sideText(16.5f),
                    )
                    SideDivider()
                }
            }
        },
    ) {
        val here = named().let { if (now in toc.indices) s.tocName(now) else "" }
        Text(
            "$here (${now + 1}/${toc.size})",
            Modifier.weight(1f),
            style = sideText(15f),
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
        )
        SearchButton(state.chapterSearch) {
            state.chapterSearch = it
            state.typing = it
            if (!it) {
                state.chapters.stayTop()
                state.chapterFind = ""
            }
        }
        val title = stringResource(Res.string.side_show_chapters)
        FootIcon(Icons.tune, stringResource(Res.string.notes_menu), Look.colors.text) {
            side.stage.options { Switch(title, S.chaptersAtNew) }
        }
    }
}

@Composable
internal fun PicturesTab(side: Side, state: SideState) {
    val c = Look.colors
    val all = side.s.contents.images
    val most = with(LocalDensity.current) { 150.dp.roundToPx() }
    // Only the most recently loaded pictures are kept.
    val kept = remember { mutableStateMapOf<String, ImageBitmap>() }
    val order = remember { ArrayDeque<String>() }
    SideTab(
        state,
        body = {
            if (all.isEmpty())
                Text(
                    stringResource(Res.string.side_no_pictures),
                    Modifier.align(Alignment.Center),
                    c.soft,
                    style = sideText(16f),
                    textAlign = TextAlign.Center,
                )
            else
                SideList(state.pictures, all.size, state, PaddingValues(vertical = 5.dp)) {
                    items(all.size) { i ->
                        val h = all[i]
                        LaunchedEffect(h, h in kept) {
                            if (h !in kept)
                                Work.run({ decodePicture(side.s.picture(h), most) }) {
                                    if (it != null && h !in kept) {
                                        kept[h] = it
                                        order.addLast(h)
                                        if (order.size > 16) kept.remove(order.removeFirst())
                                    }
                                }
                        }
                        Box(
                            Modifier.fillMaxWidth()
                                .clickable(role = Role.Button) { side.page.picture(h) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            val round = RoundedCornerShape(if (c.paper) 16.dp else 10.dp)
                            Box(
                                Modifier.fillMaxWidth()
                                    .height(150.dp)
                                    .clip(round)
                                    .background(c.card)
                                    .border(pixel(), c.line, round)
                                    .padding(6.dp)
                                    .testTag("picture")
                            ) {
                                kept[h]?.let {
                                    Image(
                                        it,
                                        null,
                                        Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Fit,
                                    )
                                }
                            }
                        }
                    }
                }
        },
    ) {
        Text(
            pluralStringResource(Res.plurals.side_pictures, all.size, all.size),
            Modifier.weight(1f).heightIn(min = 44.dp).wrapContentHeight(),
            style = sideText(15f),
        )
    }
}

/** One tab: the search field if it is asked for, the list and the bar at the bottom. */
@Composable
internal fun SideTab(
    state: SideState,
    search: Boolean = false,
    find: String = "",
    onFind: (String) -> Unit = {},
    body: @Composable BoxScope.() -> Unit,
    foot: @Composable RowScope.() -> Unit,
) {
    val c = Look.colors
    Column(Modifier.fillMaxSize()) {
        if (search) {
            val focus = LocalFocusManager.current
            val field = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                if (state.typing) field.requestFocus()
                state.typing = false
            }
            SearchField(
                find,
                onFind,
                stringResource(Res.string.menu_search),
                Modifier.padding(horizontal = 12.dp, vertical = 4.dp).focusRequester(field),
            ) {
                focus.clearFocus()
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), content = body)
        val px = pixel()
        Box(Modifier.fillMaxWidth().height(px).background(c.line))
        val round = RoundedCornerShape(if (c.paper) 20.dp else 12.dp)
        Row(
            Modifier.fillMaxWidth()
                .padding(start = 4.dp, top = 2.dp, end = 4.dp, bottom = 4.dp)
                .clip(round)
                .background(c.card)
                .border(px, c.line, round)
                .padding(start = 12.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = foot,
        )
    }
}

/** A list of the panel, with a thumb to drag when it is long. */
@Composable
internal fun SideList(
    list: LazyListState,
    size: Int,
    state: SideState,
    padding: PaddingValues = PaddingValues(),
    rows: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().testTag("list"), list, padding, content = rows)
        if (size > 40)
            Box(Modifier.matchParentSize()) {
                Thumb(list, Modifier.align(Alignment.TopEnd)) { state.thumb = it }
            }
    }
}

/** A list scrolled to the top stays at the top when its rows change. */
internal fun LazyListState.stayTop() {
    if (!canScrollBackward) requestScrollToItem(0)
}

@Composable
internal fun SideDivider() =
    Box(
        Modifier.fillMaxWidth()
            .padding(start = 8.dp, end = 6.dp)
            .height(pixel())
            .background(Look.colors.line.copy(alpha = .44f))
    )

/** The width of the finest line. */
@Composable internal fun pixel(): Dp = with(LocalDensity.current) { 1.toDp() }

@Composable
internal fun FootIcon(icon: ImageVector, name: String, tint: Color, onClick: () -> Unit) =
    IconTap(icon, name, onClick, Modifier.size(48.dp), tint)

/** Shows and hides the search field. */
@Composable
internal fun SearchButton(on: Boolean, show: (Boolean) -> Unit) =
    FootIcon(Icons.search, stringResource(Res.string.menu_search), Look.colors.soft) { show(!on) }

/** The settings of a tab. */
internal fun Stage.options(rows: @Composable ColumnScope.() -> Unit) = sheet {
    SheetBody(
        foot = {
            CradleButton(
                stringResource(Res.string.reader_fine),
                ::close,
                Modifier.weight(1f),
                ButtonKind.TONAL,
            )
        },
        content = rows,
    )
}
