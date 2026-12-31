package io.github.wotevu.bookcradle.config

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.wotevu.bookcradle.core.Copies
import io.github.wotevu.bookcradle.core.Dictionaries
import io.github.wotevu.bookcradle.core.Keep
import io.github.wotevu.bookcradle.core.appVersion
import io.github.wotevu.bookcradle.core.fileSize
import io.github.wotevu.bookcradle.look.ButtonKind
import io.github.wotevu.bookcradle.look.CradleButton
import io.github.wotevu.bookcradle.look.EDGE
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.ListRow
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.QuietPage
import io.github.wotevu.bookcradle.look.Rule
import io.github.wotevu.bookcradle.look.SearchField
import io.github.wotevu.bookcradle.look.Segments
import io.github.wotevu.bookcradle.look.TopBar
import io.github.wotevu.bookcradle.look.fromSettings
import io.github.wotevu.bookcradle.look.neverShorter
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.WIDEST
import io.github.wotevu.bookcradle.stage.BackHandler
import io.github.wotevu.bookcradle.stage.rememberBack
import io.ktor.http.parseUrl
import org.jetbrains.compose.resources.stringResource

/**
 * Side padding of a list. Rows add 4 dp at each end for the ripple, so their text starts at [EDGE].
 */
internal val BESIDE = EDGE - 4.dp

/** Section name in small capitals above its rows. */
@Composable
internal fun Over(name: String, modifier: Modifier = Modifier) =
    Text(
        name.uppercase(),
        modifier.padding(start = 4.dp, end = 4.dp, top = 24.dp, bottom = 4.dp).semantics {
            heading()
        },
        Look.colors.soft,
        style = Look.type.over,
    )

/** Divider between two rows of a section. */
@Composable internal fun Between() = Rule(inset = 4.dp)

@Composable internal fun Further() = Icon(Icons.next, null, Modifier.size(18.dp), Look.colors.faint)

/** Main settings screen: all pages, and search over all rows. */
@Composable
fun SettingsScreen(ways: SettingsWays) =
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        val home by ways.home.collectAsStateWithLifecycle()
        val vm = ways.vm
        val find by vm.find.collectAsStateWithLifecycle()
        val found by vm.found.collectAsStateWithLifecycle()
        // The first Back leaves the search.
        BackHandler(find.isNotEmpty()) { vm.search("") }
        Column(Modifier.widthIn(max = WIDEST).fillMaxSize()) {
            TopBar(stringResource(Res.string.settings), onBack = rememberBack())
            SearchField(
                find,
                vm::search,
                stringResource(Res.string.set_search),
                Modifier.padding(start = EDGE, end = EDGE, top = 6.dp),
            )
            if (find.isNotBlank()) Found(found, ways)
            else
                Column(
                    Modifier.verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(start = BESIDE, end = BESIDE, top = 12.dp, bottom = 24.dp)
                ) {
                    Page.entries.forEachIndexed { i, p ->
                        if (i > 0) Between()
                        ListRow(
                            stringResource(p.label),
                            icon = p.icon,
                            about = aboutNow(p, home.signedIn),
                            onClick = { ways.settings(p) },
                        ) {
                            Further()
                        }
                    }
                }
        }
    }

/** Summary under a page name. Four of them show the current state. */
@Composable
private fun aboutNow(p: Page, signedIn: Boolean): String =
    when (p) {
        Page.STORED -> {
            val l by Copies.flow.collectAsStateWithLifecycle()
            val room = l.filter { it.complete }.sumOf { it.bytes }
            if (room == 0L) stringResource(p.about)
            else
                stringResource(
                    Res.string.set_stored_room,
                    fileSize(room),
                )
        }
        Page.WORDS -> {
            val s by Dictionaries.state.collectAsStateWithLifecycle()
            s.kept.joinToString { it.name }.ifEmpty { stringResource(p.about) }
        }
        Page.SERVER ->
            stringResource(
                if (signedIn) Res.string.set_server_in else p.about,
                parseUrl(Keep.server)?.host ?: Keep.server,
            )
        Page.ABOUT -> stringResource(p.about, appVersion)
        else -> stringResource(p.about)
    }

@Composable
private fun Found(found: List<Placed>, ways: SettingsWays) {
    if (found.isEmpty())
        return QuietPage(
            stringResource(Res.string.lib_none_found_title),
            stringResource(Res.string.set_none_found),
        )
    LazyColumn(
        Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = BESIDE, end = BESIDE, top = 12.dp, bottom = 24.dp),
    ) {
        items(found, { "${it.page} ${it.setting.key}" }) { p ->
            Column {
                val where =
                    listOfNotNull(
                            p.page.label,
                            p.section.side?.label
                                ?: p.section.name?.takeIf {
                                    it != p.setting.name && it != p.page.label
                                },
                        )
                        .map { stringResource(it) }
                        .joinToString(" › ")
                ListRow(
                    stringResource(p.setting.name),
                    icon = p.page.icon,
                    about = where,
                    onClick = { ways.settings(p.page, p.setting.key) },
                ) {
                    Further()
                }
                Between()
            }
        }
    }
}

/** One settings page: its rows by section, ending with undo and reset. */
@Composable
fun SettingsPage(page: Page, ways: SettingsWays) =
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        val vm = ways.vm
        val side by vm.side.collectAsStateWithLifecycle()
        val aim by vm.aim.collectAsStateWithLifecycle()
        val sections = remember(page) { Lines.of(page) }
        val lines = remember(page) { sections.flatMap { it.lines } }
        val before = viewModel { Before() }
        remember(before) { before.note(lines.flatMap { it.prefs }) }
        // Visible rows depend on other settings and on the sign-in state, which the shell re-reads
        // whenever it is shown.
        fun there() =
            sections
                .map { s -> s to s.lines.filter { it.there() && it.shown } }
                .filter { it.second.isNotEmpty() }
        val now = fromSettings(::there)
        val home by ways.home.collectAsStateWithLifecycle()
        val seen =
            remember(now, home.signedIn, side) {
                there().filter { (s, _) -> s.side == null || s.side == side }
            }
        Column(Modifier.widthIn(max = WIDEST).fillMaxSize()) {
            TopBar(stringResource(page.label), onBack = rememberBack())
            if (page == Page.TAPS)
                Segments(
                    Side.entries,
                    side,
                    vm::turn,
                    Modifier.padding(start = EDGE, end = EDGE, top = 6.dp, bottom = 4.dp),
                ) {
                    stringResource(it.label)
                }
            // Each tab of the tap map starts scrolled to the top.
            key(side.takeIf { page == Page.TAPS }) {
                Column(
                    Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .navigationBarsPadding()
                        .padding(bottom = 24.dp)
                        .neverShorter()
                ) {
                    seen.forEachIndexed { i, (s, l) -> Group(s, l, i == 0, ways, aim) }
                    if (lines.any { it.prefs.isNotEmpty() }) PageEnd(before, lines, ways)
                }
            }
        }
        // The searched row may no longer be there.
        LaunchedEffect(aim) {
            if (aim != null) {
                kotlinx.coroutines.delay(2500)
                vm.aimed()
            }
        }
    }

@Composable
private fun Group(
    s: Section,
    lines: List<Setting>,
    first: Boolean,
    ways: SettingsWays,
    aim: String?,
) {
    // A section without a name is separated from the previous one by a divider.
    if (s.name != null) Over(stringResource(s.name), Modifier.padding(horizontal = BESIDE))
    else if (first) Box(Modifier.height(if (s.bare) 12.dp else 4.dp))
    else Rule(Modifier.padding(top = 14.dp, bottom = 4.dp))
    if (s.bare) lines.forEach { Sought(it.key == aim, marked = false) { Line(it, ways) } }
    else
        Column(Modifier.padding(horizontal = BESIDE)) {
            lines.forEachIndexed { i, l ->
                if (i > 0 && !lines[i - 1].wide()) Between()
                Sought(l.key == aim) { Line(l, ways) }
            }
        }
    if (s.note != null)
        Text(
            stringResource(s.note),
            Modifier.padding(start = EDGE, end = EDGE, top = 8.dp),
            Look.colors.soft,
            style = Look.type.small,
        )
}

/** Undo of changes made since the page was opened, and reset to defaults. */
@Composable
private fun PageEnd(before: Before, lines: List<Setting>, ways: SettingsWays) {
    val prefs = remember(lines) { lines.flatMap { it.prefs } }
    val changed = fromSettings { before.changed(prefs) }
    val own = fromSettings { prefs.any { it() != it.default } }
    if (!changed && !own) return
    Row(
        Modifier.fillMaxWidth().padding(start = EDGE, end = EDGE, top = 26.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        if (changed)
            CradleButton(
                stringResource(Res.string.set_undo),
                { before.undo(lines) },
                Modifier.weight(1f),
                ButtonKind.OUTLINED,
                small = true,
            )
        if (own)
            CradleButton(
                stringResource(Res.string.set_reset),
                {
                    ways.ask(
                        Ask.Sure(
                            Res.string.set_reset,
                            Res.string.set_reset_question,
                            Res.string.set_reset,
                        ) {
                            Before.asItCame(lines)
                        }
                    )
                },
                Modifier.weight(1f),
                ButtonKind.OUTLINED,
                small = true,
            )
    }
}
