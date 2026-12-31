package io.github.wotevu.bookcradle.book

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.look.SkyUnderClock
import io.github.wotevu.bookcradle.look.atFoot
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.*
import io.github.wotevu.bookcradle.stage.BackHandler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** [picked] is null unless multi-select is active. */
@androidx.compose.runtime.Immutable
data class SeriesScreenState(
    val series: SeriesPageState?,
    val signedIn: Boolean,
    val picked: Set<Long>?,
)

/** A series, built from the book list the app already has; no extra request. */
class SeriesViewModel(private val name: String, private val shell: ShellViewModel) : ViewModel() {
    private var picked: Set<Long>? = null

    private fun make() = SeriesScreenState(SeriesPageState.of(name), Keep.known, picked)

    private val page = MutableStateFlow(make())
    val state: StateFlow<SeriesScreenState> = page.asStateFlow()
    private val changed: () -> Unit = { again() }

    init {
        Library.listeners += changed
        viewModelScope.launch { Copies.flow.drop(1).collect { again() } }
    }

    override fun onCleared() {
        Library.listeners -= changed
    }

    fun again() {
        page.value = make()
    }

    fun pick(on: Boolean) {
        picked = if (on) emptySet() else null
        again()
    }

    fun pick(id: Long) {
        picked = picked?.let { if (id in it) it - id else it + id }
        again()
    }

    /**
     * Updates all selected books at once, then reloads the list because only the server knows what
     * else changed.
     */
    fun mark(status: String) {
        val a = shell.api ?: return
        val ids = picked.orEmpty().filter { it > 0 }
        if (ids.isEmpty()) return
        Work.run({ a.setStatus(ids, status) }, shell::problem) {
            pick(false)
            shell.refresh()
        }
    }
}

private val BAR = 52.dp

@Composable
fun SeriesPage(vm: SeriesViewModel, ways: Ways, onSheet: (Sheet) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    LifecycleStartEffect(vm) {
        vm.again()
        onStopOrDispose { if (S.askAtStart()) menu = false }
    }
    PageFrame {
        val x = s.series
        if (x == null) {
            Box(Modifier.fillMaxSize().clockRoom()) {
                QuietPage(
                    stringResource(Res.string.series_gone),
                    stringResource(Res.string.series_gone_text),
                )
                TopBar("", onBack = ways::back)
            }
            return@PageFrame
        }
        val list = rememberLazyListState()
        val little = with(LocalDensity.current) { 8.dp.roundToPx() }
        val scrolled by
            remember(list, little) {
                derivedStateOf {
                    list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > little
                }
            }
        LazyColumn(
            Modifier.fillMaxSize(),
            list,
            PaddingValues(
                bottom =
                    (if (s.picked == null) PAGE_END else FOOT) +
                        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            ),
        ) {
            item("sky") { Sky(x, s, ways) }
            item("order") {
                Column {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = EDGE),
                        Arrangement.SpaceBetween,
                        Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(Res.string.series_order),
                            color = Look.colors.soft,
                            style = Look.type.small,
                        )
                        if (s.signedIn && s.picked == null)
                            Row(
                                Modifier.clip(Shapes.tag)
                                    .clickable(role = Role.Button) { vm.pick(true) }
                                    .padding(vertical = 6.dp),
                                Arrangement.spacedBy(6.dp),
                                Alignment.CenterVertically,
                            ) {
                                Icon(Icons.check, null, Modifier.size(15.dp), Look.colors.soft)
                                Text(
                                    stringResource(Res.string.series_several),
                                    color = Look.colors.soft,
                                    style = Look.type.small,
                                )
                            }
                    }
                    Rule()
                }
            }
            itemsIndexed(x.places, { i, p -> p.item?.id ?: "missing $i" }) { _, p ->
                Column {
                    Line(p, x, s, vm, ways, onSheet)
                    Rule()
                }
            }
        }
        // The top bar uses the sky's colours over the header, and gets its own background once
        // scrolled.
        SkyUnderClock(!scrolled)
        Box(if (scrolled) Modifier.background(Look.colors.bg) else Modifier) {
            val bar =
                @Composable {
                    TopBar(
                        if (s.picked == null) ""
                        else
                            pluralStringResource(
                                Res.plurals.series_picked,
                                s.picked!!.size,
                                s.picked!!.size,
                            ),
                        Modifier.clockRoom().height(BAR),
                        onBack = { if (s.picked == null) ways.back() else vm.pick(false) },
                    ) {
                        if (s.signedIn && s.picked == null)
                            IconTap(Icons.more, stringResource(Res.string.more), { menu = true })
                    }
                }
            if (scrolled) bar() else OnSky(bar)
        }
        if (s.picked != null) {
            val some = s.picked!!.isNotEmpty()
            Column(
                Modifier.align(Alignment.BottomCenter)
                    .atFoot()
                    .fillMaxWidth()
                    .background(Look.colors.bg)
            ) {
                Rule(inset = 0.dp)
                Row(
                    Modifier.navigationBarsPadding()
                        .padding(start = EDGE, end = EDGE, top = 12.dp, bottom = 22.dp),
                    Arrangement.spacedBy(8.dp),
                ) {
                    CradleButton(
                        stringResource(Res.string.finished),
                        { vm.mark("READ") },
                        Modifier.weight(1f),
                        icon = Icons.check,
                        small = true,
                        enabled = some,
                    )
                    CradleButton(
                        stringResource(Res.string.status_unread),
                        { vm.mark("UNREAD") },
                        Modifier.weight(1f),
                        ButtonKind.TONAL,
                        small = true,
                        enabled = some,
                    )
                    CradleButton(
                        stringResource(Res.string.download),
                        {
                            ways.download(x.items.filter { it.id in s.picked!! }.map { it.book })
                            vm.pick(false)
                        },
                        Modifier.weight(1f),
                        ButtonKind.TONAL,
                        small = true,
                        enabled = some,
                    )
                }
            }
            BackHandler { vm.pick(false) }
        }
        if (menu)
            BottomSheet({ menu = false }) {
                SheetTitle(x.name)
                ListRow(
                    stringResource(Res.string.series_on_shelf),
                    icon = Icons.shelf,
                    about = stringResource(Res.string.series_on_shelf_about),
                    onClick = {
                        menu = false
                        ways.pile("series:${x.name}")
                    },
                )
                if (x.author.isNotEmpty())
                    ListRow(
                        stringResource(Res.string.series_by_author, x.author),
                        icon = Icons.names,
                        onClick = {
                            menu = false
                            ways.shelf("author:${x.author}")
                        },
                    )
            }
    }
}

@Composable
private fun Sky(x: SeriesPageState, s: SeriesScreenState, ways: Ways) =
    NightBand(clock = true) {
        Column(Modifier.padding(start = EDGE, end = EDGE, top = BAR + 4.dp, bottom = 22.dp)) {
            Over(stringResource(Res.string.series))
            Text(
                x.name,
                Modifier.semantics { heading() },
                style = Look.type.page.copy(fontSize = 25.sp, lineHeight = 30.sp),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            val have = x.items.size
            val of = if (s.signedIn) x.books else have
            val books = pluralStringResource(Res.plurals.books, of, of)
            val line =
                if (of > have) joined(books, stringResource(Res.string.series_have, have))
                else books
            Text(
                if (x.author.isEmpty()) line else joined(x.author, line),
                Modifier.padding(top = 3.dp),
                Look.colors.soft,
                style = Look.type.small,
            )
            if (x.places.size <= 40)
                FlowRow(
                    Modifier.padding(top = 14.dp),
                    Arrangement.spacedBy(8.dp),
                    Arrangement.spacedBy(6.dp),
                ) {
                    for (p in x.places) Moon(p.item?.part ?: 0f, 26.dp)
                }
            val done = pluralStringResource(Res.plurals.series_done, x.finished, x.finished)
            Text(
                if (x.seconds >= 60)
                    joined(done, stringResource(Res.string.series_time, duration(x.seconds)))
                else done,
                Modifier.padding(top = 8.dp),
                Look.colors.soft,
                style = Look.type.small,
            )
            val on =
                x.items.firstOrNull { it.id == x.current }
                    ?: x.items.firstOrNull { it.id == x.next }
            val missing = x.items.filter { !it.onPhone && it.id > 0 }
            if (on != null || missing.isNotEmpty() && s.signedIn)
                Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
                    if (on != null)
                        CradleButton(
                            if (on.id == x.current)
                                on.number?.let { stringResource(Res.string.series_continue, it) }
                                    ?: stringResource(Res.string.keep_reading)
                            else
                                on.number?.let { stringResource(Res.string.series_start, it) }
                                    ?: stringResource(Res.string.read),
                            { ways.read(on.id) },
                            Modifier.weight(1f),
                            if (s.picked == null) ButtonKind.GOLD else ButtonKind.TONAL,
                            icon = Icons.play,
                        )
                    if (missing.isNotEmpty() && s.signedIn)
                        CradleButton(
                            stringResource(Res.string.all),
                            { ways.download(missing.map { it.book }) },
                            kind = ButtonKind.TONAL,
                            icon = Icons.download,
                        )
                }
        }
    }

@Composable
private fun Line(
    p: SeriesPlace,
    x: SeriesPageState,
    s: SeriesScreenState,
    vm: SeriesViewModel,
    ways: Ways,
    onSheet: (Sheet) -> Unit,
) {
    val b = p.item
    val c = Look.colors
    val here = b != null && b.id == x.current
    val click =
        when {
            b == null -> Modifier
            s.picked != null -> Modifier.clickable(role = Role.Checkbox) { vm.pick(b.id) }
            else -> Modifier.bookClicks(b, ways, onSheet)
        }
    Row(
        Modifier.fillMaxWidth().then(click).padding(horizontal = EDGE, vertical = 12.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Text(
            p.number ?: "",
            Modifier.widthIn(min = 22.dp),
            if (here) c.accent else c.faint,
            style = Look.type.title,
            textAlign = TextAlign.Center,
        )
        if (b == null) {
            MissingCover(46.dp, "?")
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(Res.string.book_number, p.number ?: "?"),
                    color = c.soft,
                    style = Look.type.strong,
                )
                Text(
                    stringResource(Res.string.book_missing_long),
                    color = c.faint,
                    style = Look.type.tiny,
                )
            }
            return@Row
        }
        Cover(b.book, 46.dp, dimmed = b.finished && !here)
        Column(Modifier.weight(1f)) {
            Text(
                b.title,
                style = Look.type.strong.copy(fontSize = 14.5.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val time = if (p.seconds >= 60) duration(p.seconds) else null
            val pages =
                if (p.pages > 0) pluralStringResource(Res.plurals.book_pages, p.pages, p.pages)
                else null
            val phone = if (b.onPhone) stringResource(Res.string.book_file_kept) else null
            val parts =
                when {
                    b.finished ->
                        listOf(
                            p.finished?.let {
                                stringResource(Res.string.book_finished_on, shortDay(it))
                            } ?: stringResource(Res.string.finished),
                            time,
                        )
                    b.percent > 0f ->
                        listOf(
                            stringResource(Res.string.status_reading),
                            percentRead(b),
                            b.minutesLeft?.let { timeLeft(it) } ?: time,
                        )
                    else -> listOf(pages, phone).ifEmpty { listOf(null) }
                }.filterNotNull()
            Text(
                parts.joinToString(" · ").ifEmpty { stringResource(Res.string.not_started) },
                color = c.soft,
                style = Look.type.tiny,
                maxLines = 2,
            )
        }
        when {
            s.picked != null -> Tick(b.id in s.picked)
            b.finished -> if (p.rating > 0) Stars(p.rating, size = 12.dp) else Moon(1f, 22.dp)
            b.percent > 0f -> Moon(b.part ?: 0f, 22.dp)
            b.id == x.next ->
                Text(
                    stringResource(Res.string.book_next),
                    color = c.accent,
                    style = Look.type.smallStrong,
                )
            !b.onPhone && b.id > 0 && s.signedIn ->
                IconTap(
                    Icons.download,
                    stringResource(Res.string.download),
                    { ways.download(listOf(b.book)) },
                    tint = c.soft,
                )
        }
    }
}
