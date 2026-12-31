package io.github.wotevu.bookcradle.shell

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.wotevu.bookcradle.book.bookPages
import io.github.wotevu.bookcradle.book.rememberWays
import io.github.wotevu.bookcradle.config.Ask
import io.github.wotevu.bookcradle.config.Asks
import io.github.wotevu.bookcradle.config.SettingsViewModel
import io.github.wotevu.bookcradle.config.rememberSettingsWays
import io.github.wotevu.bookcradle.config.settingsPages
import io.github.wotevu.bookcradle.core.Crashes
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.Foot
import io.github.wotevu.bookcradle.look.KeysVeil
import io.github.wotevu.bookcradle.look.LocalFoot
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Shapes
import io.github.wotevu.bookcradle.look.clockRoom
import io.github.wotevu.bookcradle.notes.notesPages
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shelves.FilesViewModel
import io.github.wotevu.bookcradle.shelves.GROUP
import io.github.wotevu.bookcradle.shelves.Heading
import io.github.wotevu.bookcradle.shelves.LIBRARY
import io.github.wotevu.bookcradle.shelves.LibraryTab
import io.github.wotevu.bookcradle.shelves.Overs
import io.github.wotevu.bookcradle.shelves.PILE
import io.github.wotevu.bookcradle.shelves.PilePage
import io.github.wotevu.bookcradle.shelves.ShelvesViewModel
import io.github.wotevu.bookcradle.shelves.rememberShelfDoors
import io.github.wotevu.bookcradle.welcome.WELCOME
import io.github.wotevu.bookcradle.welcome.WelcomeScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

/**
 * The two tabs, side by side in [TABS] and swipeable. [route] is the start route that opens the
 * shell on that tab.
 */
enum class Tab(val route: String, val title: StringResource) {
    HOME("home", Res.string.tab_home),
    LIBRARY("library", Res.string.tab_library),
}

/** Bottom padding of a screen's content. */
val PAGE_END = 28.dp

private fun come(still: Boolean) = if (still) EnterTransition.None else fadeIn(tween(160))

private fun go(still: Boolean) = if (still) ExitTransition.None else fadeOut(tween(110))

/** Double taps have to follow a little faster than usual, so that single ones wait less. */
private class Quick(usual: ViewConfiguration) : ViewConfiguration by usual {
    override val doubleTapTimeoutMillis = minOf(usual.doubleTapTimeoutMillis, 240L)
}

/**
 * The app shell: the Home and Library tabs, secondary screens and bottom sheets. [start] is a tab
 * route, or a secondary screen opened on its own. [more] adds screens that not every system has
 * here.
 */
@Composable
fun Shell(
    vm: ShellViewModel,
    out: Doors,
    start: String = Tab.HOME.route,
    line: String? = null,
    more: NavGraphBuilder.(NavHostController, Doors) -> Unit = { _, _ -> },
) {
    val nav = rememberNavController()
    WayBack(nav)
    val entry by nav.currentBackStackEntryAsState()
    val shelves = viewModel { ShelvesViewModel(vm) }
    val tabs = rememberTabs(nav, start, shelves)
    val homeList = rememberLazyListState()
    val groups = rememberScrollState()
    val files = viewModel {
        FilesViewModel(vm, shelves)
    }
    val config = viewModel { SettingsViewModel() }
    remember(config) { config.begin(start, line) }
    // Each [Doors] implementation wraps the previous one: shell, then settings, then Library, then
    // book navigation.
    val settings = rememberSettingsWays(config, vm, shelves, out, nav, tabs)
    val library = rememberShelfDoors(vm, settings, nav, tabs, shelves, files)
    val doors = rememberWays(vm, library, nav)
    remember(library, doors) {
        library.onPage = doors::page
        library.onSeries = doors::series
        library.onEdit = doors::editMany
    }
    val home by vm.home.collectAsStateWithLifecycle()
    val sheet by vm.sheet.collectAsStateWithLifecycle()
    val passing = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(vm) {
        vm.messages.collect { m ->
            val text = m.said ?: getString(m.text, *m.with)
            if (m.action == null) passing.showSnackbar(text)
            else if (
                passing.showSnackbar(
                    text,
                    getString(m.action),
                    duration = SnackbarDuration.Long,
                ) == SnackbarResult.ActionPerformed
            )
                m.go()
        }
    }
    LaunchedEffect(Unit) {
        if (!Crashes.ended || !tabs.lowest) return@LaunchedEffect
        Crashes.ended = false
        vm.tell(
            Message(Res.string.crash_said, action = Res.string.crash_look) {
                settings.ask(Ask.Crash)
            }
        )
    }
    if (home.away)
        LifecycleResumeEffect(vm) {
            val knocks = scope.launch {
                while (true) {
                    delay(8_000)
                    vm.knock()
                }
            }
            onPauseOrDispose { knocks.cancel() }
        }
    // Swiping between tabs is disabled during multi-select.
    val books by shelves.chosen.collectAsStateWithLifecycle()
    val folder by files.state.collectAsStateWithLifecycle()
    val free = books == null && folder.chosen == null
    TwiceToLeave(tabs.lowest && entry != null && nav.previousBackStackEntry == null, passing)
    val still = Look.still
    val foot = remember { Foot() }
    // A tap on a book waits for a second one; not longer than needed.
    val usual = LocalViewConfiguration.current
    val quick = remember(usual) { Quick(usual) }
    // Each screen pads for the status bar itself; the sky at the top of Home draws behind it.
    CompositionLocalProvider(LocalFoot provides foot, LocalViewConfiguration provides quick) {
        Box(
            Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            NavHost(
                nav,
                tabs.start,
                Modifier.fillMaxSize(),
                // A short fade for all screen transitions, both directions; no sliding or scaling.
                enterTransition = { come(still) },
                exitTransition = { go(still) },
                popEnterTransition = { come(still) },
                popExitTransition = { go(still) },
                predictivePopEnterTransition = { come(still) },
                predictivePopExitTransition = { go(still) },
            ) {
                composable(TABS) {
                    TabPages(
                        tabs,
                        shelves,
                        free,
                        home = {
                            HomeScreen(
                                home,
                                doors,
                                onRefresh = vm::refresh,
                                onSheet = vm::show,
                                onLibrary = { tabs.go(Tab.LIBRARY) },
                                onLater = shelves::favorites,
                                list = homeList,
                            )
                        },
                    ) { spot, n ->
                        Box(Modifier.fillMaxSize().clockRoom()) {
                            LibraryTab(
                                spot,
                                shelves,
                                files,
                                doors,
                                remember(tabs, n) { Heading(tabs, n, groups) },
                                vm::show,
                            )
                        }
                    }
                }
                notesPages(vm, doors)
                page(PILE, listOf(navArgument(LIBRARY) { defaultValue = "" })) { e ->
                    PilePage(
                        e.text(GROUP) ?: "all",
                        e.text(LIBRARY) ?: "",
                        shelves,
                        doors,
                        vm::show,
                    ) {
                        nav.popBackStack()
                    }
                }
                page(COLORS) { ColorsScreen() }
                page(WELCOME, sky = true) {
                    WelcomeScreen(home.signedIn, doors::signIn) {
                        S.welcomed.set(true)
                        S.swipeHint.set(true)
                        // It ends on Home, also when it was opened from the settings.
                        if (nav.previousBackStackEntry != null) tabs.go(Tab.HOME)
                        else nav.navigate(TABS) { popUpTo(WELCOME) { inclusive = true } }
                    }
                }
                settingsPages(settings)
                bookPages(vm, doors)
                more(nav, doors)
            }
            // A bottom bar has its own background there, and the sky of the introduction goes on.
            if (foot.room == 0 && entry?.destination?.route != WELCOME) KeysVeil()
            // Snackbars appear above a screen's bottom bar, not over its buttons.
            SnackbarHost(
                passing,
                Modifier.align(Alignment.BottomCenter)
                    .then(
                        if (foot.room > 0)
                            Modifier.padding(
                                bottom = with(LocalDensity.current) { foot.room.toDp() }
                            )
                        else Modifier.navigationBarsPadding()
                    )
                    .padding(bottom = 12.dp),
            ) {
                Snackbar(
                    it,
                    shape = Shapes.choice,
                    containerColor = Look.colors.card3,
                    contentColor = Look.colors.text,
                    actionColor = Look.colors.accent,
                )
            }
        }
    }
    Overs(shelves, files, library, vm::show)
    Asks(settings)
    sheet?.let { OpenSheet(it, home, vm, doors) }
}
