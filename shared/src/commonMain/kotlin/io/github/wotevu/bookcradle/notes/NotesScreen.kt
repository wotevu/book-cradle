package io.github.wotevu.bookcradle.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.navArgument
import io.github.wotevu.bookcradle.book.*
import io.github.wotevu.bookcradle.core.Nights
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.PAGE_END
import io.github.wotevu.bookcradle.shell.ShellViewModel
import io.github.wotevu.bookcradle.shell.long
import io.github.wotevu.bookcradle.shell.page
import io.github.wotevu.bookcradle.time.minusDays
import io.github.wotevu.bookcradle.time.now
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Route of one book's notes. */
const val NOTEBOOK = "notebook/{id}"

fun NavGraphBuilder.notesPages(shell: ShellViewModel, ways: Ways) {
    page(NOTEBOOK, listOf(navArgument("id") { type = NavType.LongType })) { e ->
        NotesScreen(viewModel { NotesViewModel(e.long("id")!!, shell) }, ways)
    }
}

private val Kind.icon: ImageVector
    get() =
        when (this) {
            Kind.HIGHLIGHT -> Icons.marker
            Kind.NOTE -> Icons.note
            Kind.BOOKMARK -> Icons.bookmark
            Kind.ABOUT -> Icons.edit
        }
private val Kind.label
    get() =
        when (this) {
            Kind.HIGHLIGHT -> Res.string.notes_highlights
            Kind.NOTE -> Res.string.notes_with_note
            Kind.BOOKMARK -> Res.string.notes_bookmarks
            Kind.ABOUT -> Res.string.notes_about_books
        }

/** Highlights, notes and bookmarks of one book. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(vm: NotesViewModel, ways: Ways, now: LocalDateTime = now()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val sheet by vm.sheet.collectAsStateWithLifecycle()
    val out = rememberOut()
    // Bottom sheets are separate windows and would show above the app lock.
    LifecycleStartEffect(vm) {
        vm.shown()
        onStopOrDispose { if (S.askAtStart()) vm.close() }
    }
    PageFrame {
        if (!s.signedIn) Content(s, vm, ways, now)
        else {
            val pull = rememberPullToRefreshState()
            PullToRefreshBox(
                s.asking,
                { vm.refresh() },
                Modifier.fillMaxSize(),
                pull,
                Alignment.TopCenter,
                indicator = {
                    PullToRefreshDefaults.IndicatorBox(
                        pull,
                        s.asking,
                        Modifier.align(Alignment.TopCenter),
                        containerColor = Look.colors.card3,
                    ) {
                        AppMark(22.dp, rocking = s.asking, ground = false)
                    }
                },
            ) {
                Content(s, vm, ways, now)
            }
        }
        sheet?.let { BottomSheet(vm::close) { NoteSheetContent(it, s, vm, ways, out) } }
    }
}

@Composable
private fun Content(s: NotesState, vm: NotesViewModel, ways: Ways, now: LocalDateTime) =
    Column(Modifier.fillMaxSize()) {
        TopBar(
            s.title,
            onBack = ways::back,
            about = pluralStringResource(Res.plurals.notes_entries, s.total, s.total),
        ) {
            IconTap(Icons.more, stringResource(Res.string.more), { vm.show(NoteSheet.More) })
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding =
                PaddingValues(
                    bottom =
                        PAGE_END +
                            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                ),
        ) {
            if (s.total > 0) item("tools") { Tools(s, vm) }
            item("notice") { Notices(s, vm, ways) }
            if (s.shown.isEmpty()) item("empty") { Nothing(s, vm) }
            else entries(s.shown, vm, ways, now)
            if (s.signedIn && vm.book > 0)
                item("new") {
                    CradleButton(
                        stringResource(Res.string.book_write_note),
                        { vm.show(NoteSheet.New(vm.book)) },
                        Modifier.padding(start = EDGE, end = EDGE, top = 18.dp).fillMaxWidth(),
                        ButtonKind.TONAL,
                        Icons.edit,
                    )
                }
        }
    }

@Composable
private fun Tools(s: NotesState, vm: NotesViewModel) =
    Column(Modifier.padding(top = 8.dp, bottom = 10.dp)) {
        // The text field keeps its own state because the view model's may lag behind.
        var word by remember { mutableStateOf(s.find) }
        LaunchedEffect(s.find) { word = s.find }
        SearchField(
            word,
            {
                word = it
                vm.find(it)
            },
            stringResource(Res.string.notes_search),
            Modifier.padding(horizontal = EDGE),
        )
        val kinds =
            listOf<Kind?>(null) + Kind.entries.filter { (s.counts[it] ?: 0) > 0 || s.kind == it }
        Words(
            kinds,
            s.kind,
            vm::kind,
            Modifier.padding(top = 8.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = EDGE),
            count = { if (it == null) s.counts.values.sum() else s.counts[it] ?: 0 },
        ) {
            stringResource(it?.label ?: Res.string.all)
        }
        // A single colour is no choice.
        if (s.colors.size > 1)
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 38.dp)
                    .padding(end = EDGE)
                    .horizontalScroll(rememberScrollState())
                    .padding(start = EDGE),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(Res.string.notes_colour),
                    Modifier.padding(end = 6.dp),
                    Look.colors.soft,
                    style = Look.type.small,
                )
                s.colors.forEachIndexed { i, c ->
                    Dot(
                        Color(c),
                        stringResource(Res.string.notes_colour_says, i + 1),
                        c == s.color,
                    ) {
                        vm.color(c)
                    }
                }
            }
    }

/** Colour filter dot, outlined while selected. */
@Composable
private fun Dot(color: Color, says: String, on: Boolean, onClick: () -> Unit) =
    Box(
        Modifier.size(34.dp, 38.dp).clickable(role = Role.Button, onClick = onClick).semantics {
            contentDescription = says
            selected = on
        },
        Alignment.Center,
    ) {
        if (on) Box(Modifier.size(28.dp).border(2.dp, Look.colors.accent, Shapes.pill))
        Box(Modifier.size(18.dp).background(color, Shapes.pill))
    }

/** Shows what is missing, if anything. Local entries are shown below either way. */
@Composable
private fun Notices(s: NotesState, vm: NotesViewModel, ways: Ways) =
    Column(Modifier.padding(horizontal = EDGE)) {
        // The empty state already says so.
        if (s.total == 0) return@Column
        if (!s.signedIn) {
            if (vm.book >= 0)
                Text(
                    stringResource(Res.string.notes_phone_only),
                    Modifier.padding(vertical = 6.dp),
                    Look.colors.soft,
                    style = Look.type.small,
                )
            return@Column
        }
        val late = s.marks is Part.Failed || (s.marks as? Part.Here)?.old == true
        val part = s.about is Part.Failed || (s.about as? Part.Here)?.old == true
        if (late || part)
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 12.dp),
                Arrangement.spacedBy(12.dp),
                Alignment.CenterVertically,
            ) {
                Text(
                    (s.marks as? Part.Failed)?.said
                        ?: stringResource(
                            if (late) Res.string.notes_away else Res.string.notes_about_away
                        ),
                    Modifier.weight(1f),
                    Look.colors.soft,
                    style = Look.type.small,
                )
                CradleButton(
                    stringResource(Res.string.try_again),
                    { vm.refresh() },
                    kind = ButtonKind.OUTLINED,
                    small = true,
                )
            }
        else if (s.marks is Part.Waiting)
            Text(
                stringResource(Res.string.book_waiting),
                Modifier.padding(vertical = 6.dp),
                Look.colors.soft,
                style = Look.type.small,
            )
    }

@Composable
private fun Middle(content: @Composable () -> Unit) =
    Box(Modifier.fillMaxWidth().heightIn(min = 440.dp), Alignment.Center) { content() }

/** Empty state: loading, failed, filtered out, or no entries. */
@Composable
private fun Nothing(s: NotesState, vm: NotesViewModel) = Middle {
    val failed = s.marks as? Part.Failed
    when {
        s.total > 0 ->
            Column(
                Modifier.padding(EDGE),
                Arrangement.spacedBy(12.dp),
                Alignment.CenterHorizontally,
            ) {
                AppMark(104.dp)
                Text(stringResource(Res.string.notes_no_match), color = Look.colors.soft)
                CradleButton(
                    stringResource(Res.string.notes_show_all),
                    vm::all,
                    kind = ButtonKind.TONAL,
                    small = true,
                )
            }
        failed != null ->
            QuietPage(
                stringResource(Res.string.away_title),
                failed.said ?: stringResource(Res.string.away_text),
                Modifier.height(440.dp),
            ) {
                CradleButton(
                    stringResource(Res.string.try_again),
                    { vm.refresh() },
                    icon = Icons.refresh,
                )
            }
        s.marks is Part.Waiting && s.signedIn ->
            QuietPage(
                stringResource(Res.string.notes_loading),
                stringResource(Res.string.loading_text),
                Modifier.height(440.dp),
                rocking = true,
            )
        else ->
            QuietPage(
                stringResource(Res.string.notes_empty),
                stringResource(Res.string.notes_empty_book),
                Modifier.height(440.dp),
            )
    }
}

/** Entries made after midnight belong to the previous evening. */
private fun nightOf(e: Entry): LocalDate? =
    try {
        if (e.time.length > 10) Nights.date(LocalDateTime.parse(e.time.removeSuffix("Z"))) else null
    } catch (_: IllegalArgumentException) {
        null
    } ?: dayOf(e.time)

@Composable
private fun dayName(d: LocalDate, now: LocalDateTime): String {
    val night = Nights.date(now)
    return if (d == night) stringResource(Res.string.book_today)
    else if (d == night.minusDays(1)) stringResource(Res.string.book_yesterday)
    else shortDay(d, night)
}

private fun LazyListScope.entries(
    l: List<Entry>,
    vm: NotesViewModel,
    ways: Ways,
    now: LocalDateTime,
) =
    itemsIndexed(l, { _, e -> e.key }) { i, e ->
        EntryLine(
            e,
            i == 0,
            now,
            {
                if (e.kind == Kind.ABOUT) vm.show(NoteSheet.Write(e)) else vm.place(e, ways::readAt)
            },
        ) {
            vm.show(NoteSheet.Menu(e))
        }
    }

/** One entry between dividers; only the [first] one draws the top divider. */
@Composable
private fun EntryLine(
    e: Entry,
    first: Boolean,
    now: LocalDateTime,
    onOpen: () -> Unit,
    onMenu: () -> Unit,
) = Column {
    val menu = stringResource(Res.string.notes_menu)
    if (first) Rule()
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(
                onClickLabel =
                    stringResource(
                        if (e.kind == Kind.ABOUT) Res.string.edit else Res.string.book_open_there
                    ),
                onLongClickLabel = menu,
                onLongClick = onMenu,
                role = Role.Button,
                onClick = onOpen,
            )
            .padding(start = EDGE, end = EDGE - 10.dp, top = 13.dp, bottom = 13.dp)
            .height(IntrinsicSize.Min),
        Arrangement.spacedBy(12.dp),
    ) {
        // Highlight colour, or an icon for the entry type.
        Box(Modifier.width(18.dp).fillMaxHeight()) {
            val color = e.color
            if (color != null) Box(Modifier.width(3.dp).fillMaxHeight().background(Color(color)))
            else
                Icon(
                    e.kind.icon,
                    null,
                    Modifier.padding(top = 1.dp).size(18.dp),
                    Look.colors.accent,
                )
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            e.head?.let { Text(it, style = Look.type.strong) }
            val text =
                (if (e.kind == Kind.ABOUT) plain(e.text) else e.text.ifEmpty { e.chapter }).trim()
            if (e.color != null)
                Text(
                    stringResource(Res.string.book_quote, text),
                    style = Look.type.quote,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                )
            else Text(text, style = Look.type.body, maxLines = 8, overflow = TextOverflow.Ellipsis)
            if (e.note.isNotEmpty())
                Text(
                    stringResource(Res.string.book_your_note, e.note),
                    style = Look.type.small,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                )
            val day = nightOf(e)?.let { dayName(it, now) } ?: ""
            listOf(e.chapter.takeIf { e.color != null } ?: "", day)
                .filter { it.isNotEmpty() }
                .joinToString(" · ")
                .let {
                    if (it.isNotEmpty())
                        Text(
                            it,
                            color = Look.colors.soft,
                            style = Look.type.tiny,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                }
        }
        IconTap(Icons.more, menu, onMenu, Modifier.size(38.dp), Look.colors.faint)
    }
    Rule()
}

// ---- Bottom sheets

@Composable
fun ColumnScope.NoteSheetContent(
    sheet: NoteSheet,
    s: NotesState,
    vm: NotesViewModel,
    ways: Ways,
    out: Out,
) =
    when (sheet) {
        is NoteSheet.Menu -> Menu(sheet.entry, vm, ways, out)
        is NoteSheet.Write ->
            WriteSheet(
                stringResource(
                    when (sheet.entry.kind) {
                        Kind.BOOKMARK -> Res.string.notes_rename
                        Kind.HIGHLIGHT -> Res.string.notes_add_note
                        else -> Res.string.book_change_note
                    }
                ),
                sheet.entry,
                s,
                vm,
                // A highlight's note may be emptied, as the highlight remains. A bookmark name or
                // book note must not be blank.
                may = { sheet.entry.kind == Kind.NOTE || it.isNotBlank() },
            ) {
                vm.write(sheet.entry, it)
            }
        is NoteSheet.New ->
            WriteSheet(
                stringResource(Res.string.book_write_note),
                null,
                s,
                vm,
                { it.isNotBlank() },
            ) {
                vm.new(sheet.book, it)
            }
        is NoteSheet.Drop -> {
            SheetTitle(
                stringResource(
                    when (sheet.entry.kind) {
                        Kind.BOOKMARK -> Res.string.notes_drop_bookmark
                        Kind.ABOUT -> Res.string.book_drop_note
                        else -> Res.string.notes_drop_highlight
                    }
                )
            )
            Quote(sheet.entry)
            Text(
                stringResource(
                    if (sheet.entry.own) Res.string.notes_drop_own
                    else Res.string.book_drop_note_question
                ),
                color = Look.colors.soft,
            )
            SheetButtons(
                stringResource(Res.string.book_delete),
                { vm.drop(sheet.entry) },
                vm::close,
            )
        }
        NoteSheet.More -> More(s, vm, ways, out)
    }

@Composable
private fun More(s: NotesState, vm: NotesViewModel, ways: Ways, out: Out) {
    SheetTitle(stringResource(Res.string.more))
    val name =
        stringResource(
            Res.string.notes_file,
            s.title.ifEmpty { stringResource(Res.string.tab_notes) }.take(60),
        )
    fun then(what: () -> Unit): () -> Unit = {
        vm.close()
        what()
    }
    // Exports the filtered entries; the row says how many.
    val n = s.shown.size
    val many = pluralStringResource(Res.plurals.notes_entries, n, n)
    if (n > 0) {
        ListRow(
            stringResource(Res.string.notes_share_all),
            icon = Icons.share,
            about = many,
            onClick = then { out.share(Notebook.text(s.shown)) },
        )
        ListRow(
            stringResource(Res.string.notes_save_all),
            icon = Icons.file,
            about = many,
            onClick = then { out.save(name, Notebook.text(s.shown)) },
        )
    }
    if (s.item != null)
        ListRow(
            stringResource(Res.string.book_page),
            icon = Icons.info,
            onClick = then { ways.page(s.item.id) },
        )
    if (s.signedIn)
        ListRow(
            stringResource(Res.string.book_refresh),
            icon = Icons.refresh,
            about = stringResource(Res.string.notes_refresh_about),
            onClick = then { vm.refresh() },
        )
    else if (n == 0) Empty(stringResource(Res.string.notes_empty_phone))
}

@Composable
private fun Quote(e: Entry) {
    if (e.text.isNotEmpty())
        Text(
            if (e.color != null) stringResource(Res.string.book_quote, e.text.trim())
            else plain(e.text),
            Modifier.padding(bottom = 10.dp),
            style = if (e.color != null) Look.type.quote else Look.type.body,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
}

@Composable
private fun Menu(e: Entry, vm: NotesViewModel, ways: Ways, out: Out) {
    SheetTitle(e.title)
    Quote(e)
    fun then(what: () -> Unit): () -> Unit = {
        vm.close()
        what()
    }
    val words =
        listOf(e.text.let { if (e.kind == Kind.ABOUT) plain(it) else it }, e.note)
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
    if (e.kind != Kind.ABOUT)
        ListRow(
            stringResource(Res.string.book_open_there),
            icon = Icons.play,
            warm = true,
            onClick = { vm.place(e, ways::readAt) },
        )
    ListRow(
        stringResource(
            when (e.kind) {
                Kind.BOOKMARK -> Res.string.notes_rename
                Kind.HIGHLIGHT -> Res.string.notes_add_note
                else -> Res.string.book_change_note
            }
        ),
        icon = Icons.edit,
        onClick = { vm.show(NoteSheet.Write(e)) },
    )
    ListRow(
        stringResource(Res.string.notes_share),
        icon = Icons.share,
        onClick =
            then {
                out.share(
                    "$words\n\n${e.title}" + if (e.chapter.isNotEmpty()) ", ${e.chapter}" else ""
                )
            },
    )
    ListRow(
        stringResource(Res.string.notes_copy),
        icon = Icons.pages,
        onClick = then { out.copy(words) },
    )
    if (e.kind != Kind.ABOUT)
        ListRow(
            stringResource(Res.string.book_page),
            icon = Icons.info,
            onClick = then { ways.page(e.book) },
        )
    ListRow(
        stringResource(Res.string.book_delete),
        icon = Icons.trash,
        onClick = { vm.show(NoteSheet.Drop(e)) },
    )
}

@Composable
private fun WriteSheet(
    title: String,
    e: Entry?,
    s: NotesState,
    vm: NotesViewModel,
    may: (String) -> Boolean,
    onSave: (String) -> Unit,
) {
    var text by remember(e) { mutableStateOf(vm.draft) }
    SheetTitle(title)
    if (e != null && e.kind != Kind.ABOUT && e.kind != Kind.BOOKMARK) Quote(e)
    Field(
        text,
        {
            text = it
            vm.draft = it
        },
        stringResource(
            if (e?.kind == Kind.BOOKMARK) Res.string.notes_name else Res.string.book_note_hint
        ),
        lines = if (e?.kind == Kind.BOOKMARK) 1 else 6,
    )
    SheetButtons(
        stringResource(Res.string.save),
        { onSave(text) },
        vm::giveUp,
        may(text) && !s.saving,
    )
}
