package io.github.wotevu.bookcradle.shelves

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import io.github.wotevu.bookcradle.config.Page
import io.github.wotevu.bookcradle.core.Copies
import io.github.wotevu.bookcradle.core.Files
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.toBook
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.library.Entry
import io.github.wotevu.bookcradle.library.LocalFiles
import io.github.wotevu.bookcradle.look.Bar
import io.github.wotevu.bookcradle.look.Chip
import io.github.wotevu.bookcradle.look.Cover
import io.github.wotevu.bookcradle.look.CradleButton
import io.github.wotevu.bookcradle.look.Disc
import io.github.wotevu.bookcradle.look.DropLine
import io.github.wotevu.bookcradle.look.EDGE
import io.github.wotevu.bookcradle.look.IconTap
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.ListRow
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Moon
import io.github.wotevu.bookcradle.look.QuietPage
import io.github.wotevu.bookcradle.look.Rule
import io.github.wotevu.bookcradle.look.SectionHead
import io.github.wotevu.bookcradle.look.Shapes
import io.github.wotevu.bookcradle.look.fromSettings
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.BookTile
import io.github.wotevu.bookcradle.shell.Doors
import io.github.wotevu.bookcradle.shell.RowAcross
import io.github.wotevu.bookcradle.shell.Sheet
import io.github.wotevu.bookcradle.shell.WIDEST
import io.github.wotevu.bookcradle.shell.joined
import io.github.wotevu.bookcradle.stage.BackHandler
import io.github.wotevu.bookcradle.stage.freeSpace
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Every word of the query must match. */
internal fun fits(find: String, vararg of: String): Boolean {
    val t = of.joinToString(" ").lowercase()
    return find.lowercase().split(' ').all { it in t }
}

/** List row with a divider below unless last. */
@Composable
private fun Line(last: Boolean, content: @Composable () -> Unit) =
    Column(Modifier.fillMaxWidth().padding(horizontal = EDGE)) {
        content()
        if (!last) Rule(inset = 0.dp)
    }

/** Content after a list, separated by a divider. */
@Composable
private fun After(content: @Composable () -> Unit) =
    Column(Modifier.fillMaxWidth().padding(horizontal = EDGE)) {
        Rule(inset = 0.dp)
        content()
    }

// ---- On this phone

@Composable
internal fun CopiesSide(
    state: LibraryState,
    vm: ShelvesViewModel,
    files: FilesViewModel,
    doors: Doors,
    heading: Heading,
) {
    val copies by vm.copies.collectAsStateWithLifecycle()
    Box(heading.stays) {
        Head(
            usual = {
                SourceHead(
                    state,
                    vm,
                    doors,
                    {
                        Soft(
                            pluralStringResource(
                                Res.plurals.lib_books_here,
                                copies.count,
                                copies.count,
                            )
                        )
                    },
                ) {
                    HeadButtons(vm, files, doors, Res.string.search_books)
                }
            },
            instead =
                if (!state.finding) null
                else
                    ({
                        SearchHead(
                            state.find,
                            stringResource(Res.string.lib_search_books),
                            vm::find,
                            vm::endSearch,
                        ) {
                            FilterButton(vm)
                        }
                    }),
        )
    }
    Rule(inset = 0.dp)
    ServerAway(state, vm, heading)
    val f by vm.filter.state.collectAsStateWithLifecycle()
    val coming = vm.found(copies.coming, f)
    val downloaded = vm.found(copies.downloaded, f)
    val kept = vm.found(copies.kept, f)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = below(false))) {
        if (!state.finding) item("groupings") { Groupings(state, vm, heading) }
        if (f.any) item("filters") { ChosenFilters(f, vm.filter, Modifier.padding(top = 12.dp)) }
        if (copies.count > 0)
            item("line") {
                ViewButton(
                    stringResource(Res.string.lib_sort),
                    Modifier.padding(horizontal = EDGE),
                ) {
                    CopySortRows(it)
                }
            }
        if (copies.count + copies.coming.size == 0)
            item("none") {
                Box(Modifier.fillMaxWidth().height(380.dp)) {
                    QuietPage(
                        stringResource(Res.string.lib_none_here),
                        stringResource(Res.string.none_on_phone),
                    )
                }
            }
        else {
            item("room") { Room(copies, Modifier.padding(start = EDGE, end = EDGE, top = 6.dp)) }
            if (coming.size + downloaded.size + kept.size == 0)
                item("not found") {
                    Box(Modifier.fillMaxWidth().height(320.dp)) {
                        QuietPage(
                            stringResource(Res.string.lib_none_found_title),
                            stringResource(Res.string.lib_none_found_text),
                        )
                    }
                }
            part(
                coming,
                "coming",
                {
                    SectionHead(
                        stringResource(Res.string.lib_coming),
                        Modifier.padding(horizontal = EDGE),
                    )
                },
                vm,
                doors,
            )
            part(
                downloaded,
                "downloaded",
                {
                    SectionHead(
                        stringResource(Res.string.lib_downloaded),
                        Modifier.padding(horizontal = EDGE),
                        note = stringResource(Res.string.lib_downloaded_about),
                    )
                },
                vm,
                doors,
            )
            part(
                kept,
                "kept",
                {
                    val most = fromSettings { S.cacheCount() }
                    SectionHead(
                        stringResource(Res.string.lib_kept),
                        Modifier.padding(horizontal = EDGE),
                        note = pluralStringResource(Res.plurals.lib_kept_about, most, most),
                    )
                },
                vm,
                doors,
            )
        }
        item("rest") {
            Column(
                Modifier.fillMaxWidth()
                    .padding(start = EDGE, end = EDGE, top = 14.dp, bottom = 16.dp)
            ) {
                if (state.signedIn)
                    Row(Modifier, Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.info, null, Modifier.size(16.dp), Look.colors.soft)
                        Text(
                            stringResource(Res.string.lib_kept_text),
                            color = Look.colors.soft,
                            style = Look.type.small,
                        )
                    }
            }
        }
        if (state.signedIn)
            item("cache") {
                After {
                    ListRow(
                        stringResource(Res.string.lib_cache_settings),
                        icon = Icons.tune,
                        about = stringResource(Res.string.lib_cache_settings_about),
                        onClick = { doors.settings(Page.STORED, S.cacheBooks.key) },
                    )
                }
            }
        if (copies.kept.isNotEmpty() && state.signedIn)
            item("clear kept") {
                After {
                    ListRow(
                        stringResource(Res.string.lib_clear_kept),
                        icon = Icons.clock,
                        onClick = { vm.show(Over.Clear(all = false)) },
                    )
                }
            }
        if (copies.count + copies.coming.size > 0)
            item("clear all") {
                After {
                    ListRow(
                        stringResource(Res.string.lib_clear_all),
                        icon = Icons.trash,
                        onClick = { vm.show(Over.Clear(all = true)) },
                    )
                }
            }
        if (state.alone) item("sign in") { After { SignInRow(doors) } }
    }
}

@Composable
private fun SignInRow(doors: Doors) =
    ListRow(
        stringResource(Res.string.sign_in_to_server),
        icon = Icons.server,
        about = stringResource(Res.string.sign_in_to_server_about),
        onClick = doors::signIn,
    ) {
        Icon(Icons.next, null, Modifier.size(18.dp), Look.colors.faint)
    }

private fun LazyListScope.part(
    l: List<CopyItem>,
    name: String,
    head: @Composable () -> Unit,
    vm: ShelvesViewModel,
    doors: Doors,
) {
    if (l.isEmpty()) return
    item(name) { head() }
    itemsIndexed(l, { _, c -> c.id }) { i, c -> Line(i == l.lastIndex) { CopyRow(c, vm, doors) } }
}

@Composable
private fun CopyRow(c: CopyItem, vm: ShelvesViewModel, doors: Doors) =
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(
                onClickLabel = stringResource(Res.string.read),
                onLongClickLabel = stringResource(Res.string.book_menu),
                onLongClick = { vm.show(Over.Copy(c)) },
                onDoubleClick = if (c.complete) ({ doors.page(c.id) }) else null,
            ) {
                if (c.complete) doors.read(c.id) else vm.show(Over.Copy(c))
            }
            .padding(vertical = 9.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Cover(c.book.book, 38.dp)
        Column(Modifier.weight(1f)) {
            Text(
                c.book.title,
                style = Look.type.strong,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (c.complete)
                Text(
                    joined(room(c.bytes), opened(c.opened)),
                    color = Look.colors.soft,
                    style = Look.type.tiny,
                )
            else Coming(c)
        }
        if (!c.complete)
            Chip(stringResource(Res.string.cancel), outlined = true, small = true) {
                vm.drop(listOf(c.id))
            }
        else if (c.kept)
            Chip(stringResource(Res.string.remove), outlined = true, small = true) {
                vm.drop(listOf(c.id))
            }
        else
            Chip(stringResource(Res.string.lib_keep), icon = Icons.download, small = true) {
                vm.keep(c)
            }
    }

/** Download progress. Only this row recomposes as chunks arrive. */
@Composable
private fun Coming(c: CopyItem) {
    val all by Copies.fetching.collectAsStateWithLifecycle()
    val part = all[c.id]
    Text(
        if (part == null) stringResource(Res.string.lib_waiting)
        else if (part < 0) stringResource(Res.string.lib_on_the_way)
        else stringResource(Res.string.book_file_coming, (part * 100).toInt()),
        color = Look.colors.soft,
        style = Look.type.tiny,
    )
    if (part != null && part >= 0) Bar(part, Modifier.padding(top = 5.dp))
}

/** Storage used by downloaded books. The bar covers them plus the remaining cache allowance. */
@Composable
private fun Room(s: CopiesState, modifier: Modifier) =
    Column(modifier.fillMaxWidth()) {
        val down = s.bytes(s.downloaded)
        val kept = s.bytes(s.kept)
        val c = Look.colors
        val free = remember(down, kept) { freeSpace() }
        val allowed = fromSettings { if (S.cacheBooks()) S.cacheSize() * 1_000_000L else 0L }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.lib_room, room(down + kept)),
                Modifier.weight(1f),
                style = Look.type.strong,
            )
            if (free > 0)
                Text(
                    stringResource(Res.string.lib_free, room(free)),
                    color = c.soft,
                    style = Look.type.tiny,
                )
        }
        val says = stringResource(Res.string.lib_room_says, room(down), room(kept))
        val left = (allowed - kept).coerceAtLeast(0)
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp).semantics {
                contentDescription = says
            },
            Arrangement.spacedBy(2.dp),
        ) {
            val all = (down + kept + left).coerceAtLeast(1).toFloat()
            @Composable
            fun bit(n: Long, color: Color) {
                if (n > 0)
                    Box(
                        Modifier.weight((n / all).coerceAtLeast(.02f))
                            .height(6.dp)
                            .clip(Shapes.bar)
                            .background(color)
                    )
            }
            bit(down, c.accent)
            bit(kept, c.blue)
            bit(left, c.card3)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            @Composable
            fun word(color: Color, text: String) =
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(8.dp).clip(Shapes.pill).background(color))
                    Text(text, color = c.soft, style = Look.type.tiny)
                }
            word(c.accent, stringResource(Res.string.lib_downloaded_n, s.downloaded.size))
            word(c.blue, stringResource(Res.string.lib_kept_n, s.kept.size))
        }
    }

// ---- Phone files

/** Sort orders of [LocalFiles.sorted], by index. */
internal val fileSorts =
    listOf(
        Res.string.lib_files_name,
        Res.string.lib_files_name_up,
        Res.string.lib_files_small,
        Res.string.lib_files_large,
        Res.string.lib_files_old,
        Res.string.lib_files_new,
    )

@Composable
internal fun FilesSide(
    state: LibraryState,
    here: FilesState,
    vm: ShelvesViewModel,
    files: FilesViewModel,
    doors: Doors,
    heading: Heading,
    onSheet: (Sheet) -> Unit,
) {
    // Reload on resume: the folder may have changed or access been granted. Also reload when a book
    // is opened or removed from the list.
    LifecycleResumeEffect(files) {
        files.load()
        onPauseOrDispose {}
    }
    val f by vm.filter.state.collectAsStateWithLifecycle()
    // With filters the books in the folders below count too, and nothing else.
    val folder =
        remember(here, f) {
            vm.files(f)
                ?.takeIf { f.found != null }
                ?.let { l ->
                    here.copy(
                        entries = l.map { it.entry },
                        known = l.mapNotNull { b -> b.row?.let { b.entry.file to it } }.toMap(),
                    )
                } ?: here
        }
    val rows by Files.flow.collectAsStateWithLifecycle()
    LaunchedEffect(rows) { files.load() }
    // Up one folder, as far as the storage itself.
    BackHandler(heading.inFront && folder.way.size > 1) {
        files.go(folder.way[folder.way.size - 2].folder)
    }
    val sort = fromSettings { S.filesSort().coerceIn(fileSorts.indices) }
    val look = fromSettings { FilesShowing.now() }
    val shown =
        remember(folder.entries, sort, state.find, look.foldersFirst) {
            LocalFiles.sorted(folder.entries.orEmpty(), sort, state.find, look.foldersFirst)
        }
    val chosen = folder.chosen
    val across =
        LocalWindowInfo.current.containerSize.run {
            if (width > height) look.perRow * 2 else look.perRow
        }
    val single = shown.filter { !it.folder }.map { it.file }
    Box(heading.stays) {
        Head(
            usual = {
                SourceHead(
                    state,
                    vm,
                    doors,
                    {
                        Soft(
                            folder.opening?.let { stringResource(Res.string.lib_opening, it) }
                                ?: things(shown).ifEmpty {
                                    stringResource(Res.string.lib_files_about)
                                }
                        )
                    },
                ) {
                    if (folder.allowed) HeadButtons(vm, files, doors, Res.string.lib_search_files)
                    else MenuButton(vm, files, doors)
                }
            },
            instead =
                if (chosen != null)
                    ({
                        ChooseHead(
                            chosen.size,
                            stringResource(Res.string.lib_choose_files_hint),
                            { files.toggleAll(single) },
                            files::stop,
                        )
                    })
                else if (state.finding)
                    ({
                        SearchHead(
                            state.find,
                            stringResource(Res.string.lib_search_files),
                            vm::find,
                            vm::endSearch,
                        ) {
                            FilterButton(vm)
                        }
                    })
                else null,
        )
    }
    Rule(inset = 0.dp)
    fun tap(e: Entry) {
        if (chosen != null) {
            if (!e.folder) files.toggle(e.file)
            return
        }
        when {
            e.folder -> files.go(e.file)
            e.readable -> files.book(e.file) { doors.read(it.id) }
            else -> vm.show(Over.Other(e))
        }
    }
    /** The page of a book, as everywhere else; other files and folders have none. */
    fun twice(e: Entry): (() -> Unit)? =
        if (chosen != null || !e.readable) null else ({ files.book(e.file) { doors.page(it.id) } })
    fun hold(e: Entry) {
        if (chosen != null) tap(e)
        else if (e.folder) files.go(e.file)
        else vm.show(Over.OneFile(e, folder.known[e.file]?.book))
    }
    // Each folder keeps its scroll position.
    rememberSaveableStateHolder().SaveableStateProvider(folder.folder?.toString() ?: "") {
        LazyColumn(
            Modifier.fillMaxSize(),
            rememberLazyListState(),
            PaddingValues(bottom = below(chosen != null)),
        ) {
            if (!folder.allowed) item("allow") { Allow(doors) }
            else {
                item("way") {
                    Way(folder, chosen == null, files) {
                        vm.show(Over.Storages(folder.storages, folder.folder))
                    }
                }
                if (f.any)
                    item("filters") {
                        ChosenFilters(f, vm.filter, Modifier.padding(top = 12.dp))
                    }
                if (shown.isNotEmpty())
                    item("line") {
                        ViewButton(
                            stringResource(Res.string.lib_sort),
                            Modifier.padding(horizontal = EDGE),
                        ) { close ->
                            FileSortRows(close)
                            DropLine()
                            LayoutRow {
                                close()
                                vm.show(Over.FilesLayout)
                            }
                        }
                    }
                if (shown.isEmpty() && (folder.entries != null || folder.refused))
                    item("quiet") {
                        Box(Modifier.fillMaxWidth().height(330.dp)) {
                            if (folder.refused)
                                QuietPage(
                                    stringResource(Res.string.lib_refused_title),
                                    stringResource(Res.string.lib_refused_text),
                                )
                            else if (state.searched)
                                QuietPage(
                                    stringResource(Res.string.lib_none_found_title),
                                    stringResource(Res.string.lib_no_file_found),
                                )
                            else
                                QuietPage(
                                    stringResource(Res.string.lib_no_files_title),
                                    stringResource(Res.string.lib_no_files_text),
                                )
                        }
                    }
                if (look.layout == Showing.GRID)
                    items(shown.chunked(across), { it[0].file.toString() }) { l ->
                        Row(
                            Modifier.padding(start = EDGE, end = EDGE, bottom = 14.dp),
                            Arrangement.spacedBy(GAP),
                        ) {
                            for (i in 0 until across) Box(Modifier.weight(1f)) {
                                l.getOrNull(i)?.let { e ->
                                    FileCard(e, folder, look, { tap(e) }, twice(e)) { hold(e) }
                                }
                            }
                        }
                    }
                else
                    itemsIndexed(shown, { _, e -> e.file.toString() }) { i, e ->
                        Line(i == shown.lastIndex) {
                            FileRowLine(e, folder, look, { tap(e) }, twice(e)) { hold(e) }
                        }
                    }
                if (chosen == null)
                    item("send") {
                        After {
                            SendRow {
                                if (state.signedIn) files.choose() else doors.sendFiles(emptyList())
                            }
                        }
                    }
            }
            if (chosen == null && folder.before.isNotEmpty() && !state.searched)
                item("before") {
                    Column {
                        SectionHead(
                            stringResource(Res.string.lib_opened_before),
                            Modifier.padding(horizontal = EDGE),
                        )
                        RowAcross(
                            contentPadding = PaddingValues(horizontal = EDGE, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(GAP),
                        ) {
                            items(folder.before, { it.id }) { BookTile(it, 96.dp, doors, onSheet) }
                        }
                    }
                }
            if (state.alone)
                item("sign in") {
                    Box(
                        Modifier.padding(
                            top = if (folder.before.isNotEmpty() && !state.searched) 14.dp else 0.dp
                        )
                    ) {
                        After { SignInRow(doors) }
                    }
                }
        }
    }
}

/** Folder path; tap to go back up. With an SD card, the first item switches storage. */
@Composable
private fun Way(s: FilesState, free: Boolean, files: FilesViewModel, onStorages: () -> Unit) {
    val list = rememberLazyListState()
    LaunchedEffect(s.way) { if (s.way.isNotEmpty()) list.scrollToItem(s.way.size - 1) }
    RowAcross(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        list,
        PaddingValues(horizontal = EDGE),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(s.way, { _, w -> w.folder.toString() }) { i, w ->
            val many = i == 0 && s.storages.size > 1
            val on = i == s.way.lastIndex
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (i > 0) Icon(Icons.next, null, Modifier.size(13.dp), Look.colors.faint)
                WayWord(w.name, on, many) {
                    if (free) {
                        if (many) onStorages() else files.go(w.folder)
                    }
                }
            }
        }
    }
}

/** One path segment; the current folder is highlighted. */
@Composable
private fun WayWord(name: String, open: Boolean, many: Boolean, onClick: () -> Unit) =
    Row(
        Modifier.widthIn(max = 220.dp)
            .clip(Shapes.tag)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 34.dp),
        Arrangement.spacedBy(5.dp),
        Alignment.CenterVertically,
    ) {
        if (many) Icon(Icons.down, null, Modifier.size(14.dp), Look.colors.accent)
        Text(
            name,
            Modifier.weight(1f, fill = false),
            if (open) Look.colors.text else Look.colors.soft,
            style =
                Look.type.chip.let { if (open) it.copy(fontWeight = FontWeight.SemiBold) else it },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }

/** "2 folders and 7 files"; empty if there is nothing. */
@Composable
private fun things(l: List<Entry>): String {
    val folders = l.count { it.folder }
    val files = l.size - folders
    val count =
        listOfNotNull(
            if (folders > 0) pluralStringResource(Res.plurals.lib_n_folders, folders, folders)
            else null,
            if (files > 0) pluralStringResource(Res.plurals.lib_n_files, files, files) else null,
        )
    return if (count.size == 2) stringResource(Res.string.lib_and, count[0], count[1])
    else count.firstOrNull() ?: ""
}

/** Thumbnail of a file: its cover, or a tile with the file type. */
@Composable
private fun Picture(e: Entry, s: FilesState, modifier: Modifier) {
    val c = Look.colors
    val known = s.known[e.file]
    val context = LocalPlatformContext.current
    val ink =
        when {
            e.readable -> c.accent
            e.type == "PDF" -> c.red
            e.type.startsWith("CB") -> c.green
            else -> c.blue
        }
    Box(
        modifier.clip(Shapes.tag).background(ink.copy(alpha = if (c.light) .16f else .22f)),
        Alignment.Center,
    ) {
        Text(e.type, color = ink, style = Look.type.tag)
        if (e.readable) {
            // A previously opened book already has its cover cached.
            val ask =
                remember(e.file, e.modified, known?.cover) {
                    if (known != null)
                        (if (known.cover.isEmpty()) null else Covers.ask(context, known.toBook()))
                    else Covers.askFile(context, e.file, e.size, e.modified)
                }
            if (ask != null)
                AsyncImage(
                    ask,
                    null,
                    Covers.loader,
                    Modifier.fillMaxSize(),
                    placeholder = ColorPainter(Color.Transparent),
                    contentScale = ContentScale.Crop,
                )
        }
    }
}

@Composable
private fun aboutFile(e: Entry, s: FilesState, look: FilesShowing): String =
    if (e.folder)
        s.inside[e.file].let { n ->
            if (n == null) stringResource(Res.string.lib_folder)
            else pluralStringResource(Res.plurals.lib_n_things, n, n)
        }
    else
        listOfNotNull(
                e.type.takeIf { look.details },
                room(e.size).takeIf { look.details },
                changed(e.modified).takeIf { look.details && look.layout != Showing.GRID },
                read(e, s)
                    ?.takeIf { look.progress && look.layout != Showing.GRID }
                    ?.let { stringResource(Res.string.lib_percent_read, it) },
            )
            .joinToString(" · ")

/** Percent read of a book that was opened here before; null if nothing. */
private fun read(e: Entry, s: FilesState): Int? =
    s.known[e.file]?.percent?.toInt()?.takeIf { it > 0 }

/** A file or folder as a row; in the large layout with a big cover. */
@Composable
private fun FileRowLine(
    e: Entry,
    s: FilesState,
    look: FilesShowing,
    onTap: () -> Unit,
    onTwice: (() -> Unit)?,
    onHold: () -> Unit,
) {
    val on = s.chosen?.contains(e.file)
    val large = look.layout == Showing.LARGE && !e.folder
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(
                onLongClickLabel = stringResource(Res.string.lib_menu),
                onLongClick = onHold,
                onDoubleClick = onTwice,
                onClick = onTap,
            )
            .semantics { if (on != null && !e.folder) selected = on }
            .padding(vertical = if (e.folder) 10.dp else if (large) 14.dp else 9.dp),
        Arrangement.spacedBy(if (large) 14.dp else 10.dp),
        if (large) Alignment.Top else Alignment.CenterVertically,
    ) {
        if (e.folder)
            Box(Modifier.size(38.dp), Alignment.Center) {
                Icon(Icons.folder, null, Modifier.size(24.dp), Look.colors.accent)
            }
        else if (large) Picture(e, s, Modifier.size(118.dp, 177.dp))
        else Picture(e, s, Modifier.size(38.dp, 57.dp))
        Column(Modifier.weight(1f), Arrangement.spacedBy(if (large) 4.dp else 0.dp)) {
            Text(
                e.name,
                style = if (large) Look.type.card else Look.type.strong,
                maxLines = if (large) 5 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            aboutFile(e, s, look).let {
                if (it.isNotEmpty()) Text(it, color = Look.colors.soft, style = Look.type.tiny)
            }
        }
        if (e.folder) {
            if (on == null) Icon(Icons.next, null, Modifier.size(17.dp), Look.colors.faint)
        } else if (on != null) Mark(on, onPage = true)
        else
            IconTap(
                Icons.more,
                stringResource(Res.string.lib_file_menu, e.name),
                onHold,
                Modifier.offset(x = 7.dp).size(36.dp),
                tint = Look.colors.faint,
            )
    }
}

/** A file or folder in the grid, as large as the covers of the server's books. */
@Composable
private fun FileCard(
    e: Entry,
    s: FilesState,
    look: FilesShowing,
    onTap: () -> Unit,
    onTwice: (() -> Unit)?,
    onHold: () -> Unit,
) {
    val on = s.chosen?.contains(e.file)
    Column(
        Modifier.fillMaxWidth()
            .combinedClickable(
                onLongClickLabel = stringResource(Res.string.lib_menu),
                onLongClick = onHold,
                onDoubleClick = onTwice,
                onClick = onTap,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = e.name
                if (on != null && !e.folder) selected = on
            },
        Arrangement.spacedBy(3.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(2 / 3f)) {
            if (e.folder)
                Box(
                    Modifier.fillMaxSize()
                        .clip(Shapes.tag)
                        .background(Look.colors.card)
                        .border(1.dp, Look.colors.line, Shapes.tag),
                    Alignment.Center,
                ) {
                    Icon(Icons.folder, null, Modifier.fillMaxSize(.36f), Look.colors.accent)
                }
            else Picture(e, s, Modifier.fillMaxSize())
            read(e, s)?.let {
                if (look.progress)
                    Disc(24.dp, Modifier.align(Alignment.BottomEnd).padding(5.dp)) {
                        Moon(it / 100f, 18.dp)
                    }
            }
            if (on != null && !e.folder) Mark(on, Modifier.align(Alignment.TopEnd).padding(4.dp))
        }
        // Without a name nothing would tell folders apart.
        if (look.names || e.folder)
            Text(
                e.name,
                Modifier.padding(top = 3.dp),
                style = Look.type.smallStrong,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        aboutFile(e, s, look).let {
            if (it.isNotEmpty())
                Text(
                    it,
                    color = Look.colors.soft,
                    style = Look.type.tiny,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
        }
    }
}

/** Uploading local books to the server. */
@Composable
private fun SendRow(onClick: () -> Unit) =
    ListRow(
        stringResource(Res.string.send_to_server),
        icon = Icons.send,
        about = stringResource(Res.string.lib_send_card),
        warm = true,
        onClick = onClick,
    ) {
        Icon(Icons.next, null, Modifier.size(18.dp), Look.colors.faint)
    }

/** Storage permission is needed first. */
@Composable
private fun Allow(doors: Doors) =
    Column(
        Modifier.fillMaxWidth().padding(horizontal = EDGE),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.height(430.dp)) {
            QuietPage(
                stringResource(Res.string.set_stored),
                stringResource(LocalFiles.asks),
            ) {
                CradleButton(
                    stringResource(Res.string.lib_allow),
                    doors::allowFiles,
                    icon = Icons.folder,
                )
            }
        }
        Text(
            stringResource(Res.string.lib_allow_promise),
            Modifier.widthIn(max = WIDEST).padding(horizontal = 24.dp),
            Look.colors.soft,
            style = Look.type.small,
            textAlign = TextAlign.Center,
        )
    }
