package io.github.wotevu.bookcradle.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.savedstate.read
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.clockRoom
import io.github.wotevu.bookcradle.look.fromSettings
import io.github.wotevu.bookcradle.shelves.ShelvesViewModel
import io.github.wotevu.bookcradle.shelves.Spot
import io.github.wotevu.bookcradle.welcome.WELCOME
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Route of the tabs: one destination with their pages side by side; secondary screens are pushed on
 * top. Home is followed by the pages of the Library ([Spot]). None of them lies above another for
 * Back, but a page can have something of its own to go back in.
 */
const val TABS = "tabs"

/**
 * Suspends until the enclosing tab has settled. Anything that takes the keyboard waits for this,
 * since a tab is partly visible during a swipe.
 */
val LocalArrived = staticCompositionLocalOf<suspend () -> Unit> { {} }

/**
 * Current tab and tab switching. [start]: the start destination, either the tabs or a screen opened
 * on its own.
 */
class Tabs(
    internal val pager: PagerState,
    private val nav: NavHostController,
    val start: String,
    private val library: ShelvesViewModel,
    private val scope: CoroutineScope,
    private val focus: FocusManager,
    private val still: () -> Boolean,
) {
    private val spots
        get() = library.state.value.spots

    /** The Library page at this position; null for Home. */
    internal fun spot(page: Int): Spot? = spots.getOrNull(page - 1)

    /** Whether this page takes up most of the screen. */
    internal fun inFront(page: Int) = pager.currentPage == page

    /** The target tab, as soon as it is known. */
    val chosen
        get() = if (spot(pager.targetPage) == null) Tab.HOME else Tab.LIBRARY

    /** The page a tab is shown with: of the Library, the one it was left at. */
    private fun page(tab: Tab) =
        when (tab) {
            Tab.HOME -> 0
            Tab.LIBRARY -> page(library.state.value.spot)
        }

    private fun page(spot: Spot) = 1 + spots.indexOf(spot).coerceAtLeast(0)

    /** Shows another page of the Library at once, if the Library is in front. */
    internal fun turn(to: Spot) {
        if (chosen == Tab.LIBRARY && page(to) != pager.targetPage)
            pager.requestScrollToPage(page(to))
    }

    /**
     * How far a page of the Library is from where it stands still, in pixels. Its heading is moved
     * back by this much, so that it stays while the books below it slide. Beside Home everything
     * slides.
     */
    internal fun shift(page: Int): Float {
        val at = pager.currentPage + pager.currentPageOffsetFraction
        return (at.coerceIn(1f, spots.size.coerceAtLeast(1).toFloat()) - page) *
            pager.layoutInfo.pageSize
    }

    /** Tab content alpha: 1 except while fading after a tap on a tab. */
    internal var seen by mutableFloatStateOf(1f)
        private set

    private var move: Job? = null
    private val here
        get() = nav.currentDestination?.route == TABS

    /** Whether nothing lies below the tabs. The introduction makes way for them. */
    internal val lowest = start == TABS || start == WELCOME

    /** Whether [tab] is currently on screen. */
    fun at(tab: Tab) = here && chosen == tab

    /** Switches to a tab, from another tab or a secondary screen. */
    fun go(tab: Tab) {
        move?.cancel()
        seen = 1f
        focus.clearFocus()
        when {
            !here -> {
                pager.requestScrollToPage(page(tab))
                if (!nav.popBackStack(TABS, inclusive = false))
                    nav.navigate(TABS) {
                        popUpTo(nav.graph.findStartDestination().id)
                        launchSingleTop = true
                    }
            }
            still() -> pager.requestScrollToPage(page(tab))
            // A tap switches with a short fade; only swiping slides the pages.
            else -> {
                seen = 0f
                pager.requestScrollToPage(page(tab))
                move = scope.launch {
                    animate(0f, 1f, animationSpec = tween(160)) { v, _ -> seen = v }
                }
            }
        }
    }
}

/** [start]: a tab route, or the route of a screen opened on its own. */
@Composable
fun rememberTabs(nav: NavHostController, start: String, library: ShelvesViewModel): Tabs {
    val first = Tab.entries.firstOrNull { it.route == start }
    val state by library.state.collectAsStateWithLifecycle()
    val begin = remember { if (first == Tab.LIBRARY) 1 + state.spots.indexOf(state.spot) else 0 }
    val pager = rememberPagerState(begin) { state.spots.size + 1 }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val still = rememberUpdatedState(Look.still)
    return remember(nav, pager, start, library, scope, focus) {
        Tabs(pager, nav, if (first != null) TABS else start, library, scope, focus) { still.value }
    }
}

/** Consumes leftover horizontal scroll of a row at its end, so the tab does not change. */
private val keepSideways =
    object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
            Offset(available.x, 0f)

        override suspend fun onPostFling(consumed: Velocity, available: Velocity) =
            Velocity(available.x, 0f)
    }

/** Whether a row can scroll. */
@Composable
private fun ScrollableState.moves(): Boolean =
    remember(this) { derivedStateOf { canScrollForward || canScrollBackward } }.value

/**
 * A horizontally scrolling row on a tab. While it can scroll, a swipe moves the row and not the
 * tab. A row that fits is not scrollable and leaves the swipe to the tabs.
 */
@Composable
fun RowAcross(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    content: LazyListScope.() -> Unit,
) =
    LazyRow(
        modifier,
        state,
        contentPadding,
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = verticalAlignment,
        userScrollEnabled = state.moves(),
        content = content,
    )

/** The same for a non-lazy row. */
@Composable
fun Modifier.pullAcross(state: ScrollState = rememberScrollState()): Modifier =
    horizontalScroll(state, enabled = state.moves())

/**
 * The tab pager; swipeable while [free]. Pages are composed only when first shown. [library] gets
 * the position of its page.
 */
@Composable
internal fun TabPages(
    tabs: Tabs,
    shelves: ShelvesViewModel,
    free: Boolean,
    home: @Composable () -> Unit,
    library: @Composable (Spot, Int) -> Unit,
) {
    val pager = tabs.pager
    val state by shelves.state.collectAsStateWithLifecycle()
    val spots = state.spots
    val focus = LocalFocusManager.current
    // A focused text field would keep its page and the keyboard while another page is shown.
    LaunchedEffect(pager, focus) {
        pager.interactionSource.interactions.collect {
            if (it is DragInteraction.Start) focus.clearFocus()
        }
    }
    val wanted by shelves.wanted.collectAsStateWithLifecycle()
    val before = remember { arrayOf<Spot?>(null) }
    // Before the pages are drawn, since other ones may have taken their places.
    SideEffect {
        val to = wanted
        if (to != null && to != before[0]) tabs.turn(to)
        before[0] = to
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { n -> tabs.spot(n)?.let(shelves::at) }
    }
    val fling =
        if (Look.still) PagerDefaults.flingBehavior(pager, snapAnimationSpec = snap())
        else PagerDefaults.flingBehavior(pager)
    val hint = fromSettings { S.swipeHint() } && free && tabs.lowest
    // Whoever has found the Library needs no hint.
    LaunchedEffect(pager.settledPage, hint) {
        if (hint && pager.settledPage != 0) S.swipeHint.set(false)
    }
    val now by rememberUpdatedState(hint)
    val ended = Modifier.endsOnTap({ now }) { S.swipeHint.set(false) }
    // How far the hint draws the pages to the side, in pixels. It must not scroll them: the first
    // touch on something that scrolls only stops it, and a button would seem not to work.
    val nudge = remember { Animatable(0f) }
    LaunchedEffect(hint) { if (!hint) nudge.animateTo(0f, tween(200)) }
    Box(Modifier.fillMaxSize().then(ended)) {
        HorizontalPager(
            pager,
            Modifier.fillMaxSize().graphicsLayer { alpha = tabs.seen },
            flingBehavior = fling,
            userScrollEnabled = free,
            // The Library that peeks in has to be there.
            beyondViewportPageCount = if (hint) 1 else 0,
            key = { spots.getOrNull(it - 1)?.key ?: "home" },
        ) { n ->
            val spot = spots.getOrNull(n - 1)
            val arrived: suspend () -> Unit =
                remember(pager, n) {
                    {
                        snapshotFlow { !pager.isScrollInProgress && pager.currentPage == n }
                            .first { it }
                    }
                }
            // There is no tab bar, so the pane title tells screen readers which tab this is.
            val tab = if (spot == null) Tab.HOME else Tab.LIBRARY
            val name = stringResource(tab.title)
            CompositionLocalProvider(LocalArrived provides arrived) {
                Box(
                    Modifier.fillMaxSize()
                        .graphicsLayer { translationX = -nudge.value }
                        .clipToBounds()
                        .nestedScroll(keepSideways)
                        .semantics { paneTitle = name }
                ) {
                    if (spot != null) library(spot, n) else home()
                    // While the Library only peeks in, a tap on it goes there and presses nothing.
                    if (hint && spot != null)
                        Box(
                            Modifier.matchParentSize().pointerInput(tabs) {
                                detectTapGestures { tabs.go(Tab.LIBRARY) }
                            }
                        )
                }
            }
        }
        if (hint) SwipeHint(pager, nudge) { S.swipeHint.set(false) }
    }
}

/**
 * A secondary destination. It pads for the status bar, unless it starts with the night sky ([sky]),
 * which draws behind it and pads itself.
 */
fun NavGraphBuilder.page(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    sky: Boolean = false,
    content: @Composable (NavBackStackEntry) -> Unit,
) =
    composable(route, arguments) { e ->
        if (sky) content(e) else Box(Modifier.fillMaxSize().clockRoom()) { content(e) }
    }

/** An argument in the route of this entry. */
fun NavBackStackEntry.text(name: String): String? = arguments?.read {
    if (contains(name)) getStringOrNull(name) else null
}

fun NavBackStackEntry.long(name: String): Long? = arguments?.read {
    if (contains(name)) getLongOrNull(name) else null
}
