package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.core.Mark
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Session
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Edge
import io.github.wotevu.bookcradle.stage.Stage
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** What the side panel needs from the page. */
interface SidePage {
    /** The entry of the table of contents the page is in. */
    fun tocNow(): Int

    fun goHref(href: String)

    fun goCfi(cfi: String)

    fun addBookmark()

    /** Edits the note of a highlight; [done] runs after it is saved. */
    fun note(mark: Mark, done: () -> Unit)

    /** Shows a picture of the book full screen. */
    fun picture(href: String)

    fun problem(e: Exception)
}

/** Everything the tabs work with. */
internal class Side(val stage: Stage, val s: Session, val page: SidePage) {
    /** Closes the panel and whatever lies over it, then runs [what]. */
    fun leave(what: () -> Unit) {
        while (stage.pop()) {}
        what()
    }
}

/**
 * What the tabs keep while another one is shown. Turning the order around starts them afresh, with
 * the chapter list at the current chapter again.
 */
internal class SideState(firstChapter: Int) {
    val chapters = LazyListState(firstChapter)
    val bookmarks = LazyListState()
    val pictures = LazyListState()
    var chapterSearch by mutableStateOf(false)
    var chapterFind by mutableStateOf("")
    var bookmarkSearch by mutableStateOf(false)
    var bookmarkFind by mutableStateOf("")

    /** A search field was just asked for, so the keyboard comes up with it. */
    var typing = false

    /** A finger is on a scroll thumb, so a sideways move is not a swipe. */
    var thumb = false
}

/**
 * The panel at the left: table of contents, bookmarks with highlights and notes, and the book's
 * pictures. [tab] is the one shown first.
 */
fun Stage.sidePanel(s: Session, page: SidePage, tab: Int) =
    push(Edge.START) { SidePanel(Side(this, s, page), tab) }

@Composable
private fun SidePanel(side: Side, tab: Int) {
    val c = Look.colors
    val still = c.paper
    val wide = LocalWindowInfo.current.containerDpSize.width
    val pager = rememberPagerState(tab) { 3 }
    val reversed = now(S.chaptersReversed)
    val now = remember { side.page.tocNow() }
    val state =
        remember(reversed) {
            val l = side.s.contents.toc.indices.toList()
            SideState((if (reversed) l.asReversed() else l).indexOf(now).coerceAtLeast(0))
        }
    // Chapter names keep loading as long as the panel is open.
    var named by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        var open = true
        side.s.findNames {
            if (open) named++
            open
        }
        onDispose { open = false }
    }
    val focus = LocalFocusManager.current
    LaunchedEffect(pager.currentPage) { focus.clearFocus() }

    /** How far the panel is dragged out past the last tab, in pixels. */
    var pulled by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier.width(minOf(wide * .85f, 480.dp)).fillMaxHeight().testTag("side").swipes(
            pager,
            still,
            { state.thumb },
            { pulled = it },
        ) {
            pulled
        }
    ) {
        Column(
            Modifier.offset { IntOffset(pulled.roundToInt(), 0) }
                .testTag("panel")
                .fillMaxSize()
                .background(c.bg)
        ) {
            SideHead(side, pager)
            HorizontalPager(
                pager,
                Modifier.weight(1f).testTag("tabs"),
                userScrollEnabled = !still,
                // Past the last tab the whole panel is dragged instead.
                overscrollEffect = null,
            ) { i ->
                key(state) {
                    when (i) {
                        0 -> ChaptersTab(side, state, now, reversed) { named }
                        1 -> BookmarksTab(side, state, reversed)
                        else -> PicturesTab(side, state)
                    }
                }
            }
        }
    }
}

/**
 * The swipes the pager cannot handle: past the last tab, which drags the whole panel, and on
 * e-paper all of them, since nothing moves there before the finger lifts.
 */
@Composable
private fun Modifier.swipes(
    pager: PagerState,
    still: Boolean,
    held: () -> Boolean,
    pull: (Float) -> Unit,
    pulled: () -> Float,
): Modifier {
    val scope = rememberCoroutineScope()
    val stage = io.github.wotevu.bookcradle.stage.LocalStage.current
    val slop = LocalViewConfiguration.current.touchSlop
    return pointerInput(pager, still) {
        val flick = 400.dp.toPx()
        val last = pager.pageCount - 1
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // The tab that was settled at touch down, or -1 if the pager was moving. Only a drag
            // that starts on the last tab can close: one long swipe must not do both.
            val from = if (pager.isScrollInProgress) -1 else pager.currentPage
            val speed = VelocityTracker()
            var finger = down.id
            var start = down.position
            var gone = 0f
            var taking = false
            var refused = false
            var cancelled = false
            speed.addPosition(down.uptimeMillis, down.position)
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                val p = e.changes.firstOrNull { it.id == finger } ?: break
                speed.addPosition(p.uptimeMillis, p.position)
                if (!p.pressed) {
                    val other = e.changes.firstOrNull { it.pressed }
                    if (other == null) {
                        cancelled = p.isConsumed
                        if (taking) p.consume()
                        break
                    }
                    start += other.position - p.position
                    finger = other.id
                    continue
                }
                val d = p.position - start
                if (!taking && !refused) {
                    if (held()) refused = true
                    else if (abs(d.x) > slop && abs(d.x) > abs(d.y)) {
                        if (still || (from == last && d.x < 0)) taking = true
                    } else if (abs(d.y) > slop) refused = true
                }
                if (taking) {
                    gone = d.x - if (d.x > 0) slop else -slop
                    if (!still) pull(if (from == last) minOf(0f, gone) else 0f)
                    e.changes.forEach { it.consume() }
                }
            }
            if (!taking) return@awaitEachGesture
            val v = if (cancelled) 0f else speed.calculateVelocity().x
            val beyond = if (from == last) maxOf(0f, -gone) else 0f
            if (still && !cancelled) {
                val wanted = (pager.currentPage - gone / size.width).coerceIn(0f, last.toFloat())
                val page =
                    when {
                        v < -flick -> floor(wanted).toInt() + 1
                        v > flick -> ceil(wanted).toInt() - 1
                        else -> wanted.roundToInt()
                    }.coerceIn(0, last)
                scope.launch { pager.scrollToPage(page) }
            }
            if (beyond <= 0) {
                pull(0f)
                return@awaitEachGesture
            }
            val leave = !cancelled && (v < -flick || (v <= flick && beyond > size.width / 2))
            val width = size.width.toFloat()
            if (still) {
                if (leave) stage?.pop()
            } else
                scope.launch {
                    animate(
                        pulled(),
                        if (leave) -width else 0f,
                        animationSpec = tween(if (leave) 180 else 250),
                    ) { x, _ ->
                        pull(x)
                    }
                    if (leave) stage?.pop()
                }
        }
    }
}

/** Back, the three tabs and the button that turns the order around, with the underline. */
@Composable
private fun SideHead(side: Side, pager: PagerState) {
    val c = Look.colors
    val scope = rememberCoroutineScope()
    // The middle of each tab, and half the width of what is written in it.
    val middles = remember { mutableStateListOf(0f, 0f, 0f) }
    val halves = remember { mutableStateListOf(0f, 0f, 0f) }
    Column(Modifier.fillMaxWidth().background(c.card)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTap(
                Icons.back,
                stringResource(Res.string.back),
                { side.stage.pop() },
                Modifier.size(48.dp),
            )
            val names = listOf(Res.string.act_chapters_short, Res.string.act_bookmarks, null)
            names.forEachIndexed { i, n ->
                val on = pager.currentPage == i
                val ink = if (on) c.text else c.soft
                Box(
                    Modifier.weight(if (n == null) .6f else 1.1f)
                        .height(48.dp)
                        .onPlaced { middles[i] = it.positionInParent().x + it.size.width / 2f }
                        .selectable(on, role = Role.Tab) {
                            scope.launch {
                                if (c.paper) pager.scrollToPage(i) else pager.animateScrollToPage(i)
                            }
                        },
                    Alignment.Center,
                ) {
                    if (n == null)
                        Icon(
                            Icons.image,
                            stringResource(Res.string.set_pictures),
                            Modifier.size(24.dp).onPlaced { halves[i] = it.size.width / 2f },
                            ink,
                        )
                    else
                        Text(
                            stringResource(n),
                            color = ink,
                            style =
                                sideText(17f).copy(fontWeight = FontWeight(if (on) 800 else 500)),
                            maxLines = 1,
                            onTextLayout = { halves[i] = it.size.width / 2f },
                        )
                }
            }
            IconTap(
                Icons.sort,
                stringResource(Res.string.side_turn_order),
                { S.chaptersReversed.set(!S.chaptersReversed()) },
                Modifier.size(48.dp),
            )
        }
        Box(
            Modifier.fillMaxWidth().height(3.dp).drawBehind {
                // Follows the pager: 1.5 is half way between the second and third tab.
                val at = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 2f)
                val i = at.toInt()
                val n = (i + 1).coerceAtMost(2)
                val f = at - i
                fun between(a: Float, b: Float) = a + (b - a) * f
                val left = between(middles[i] - halves[i], middles[n] - halves[n])
                val right = between(middles[i] + halves[i], middles[n] + halves[n])
                drawRoundRect(
                    c.accent,
                    Offset(left, 0f),
                    Size(right - left, size.height),
                    CornerRadius(size.height / 2),
                )
            }
        )
    }
}
