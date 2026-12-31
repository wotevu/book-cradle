package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.core.Rule
import io.github.wotevu.bookcradle.core.Rules
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Session
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.AsTyped
import io.github.wotevu.bookcradle.stage.Stage
import org.jetbrains.compose.resources.stringResource

/**
 * A replacement row being edited. Uses Compose state, not a flow, so the text field never lags
 * behind typing.
 */
class NameRow(val key: Long, from: String, to: String) {
    var from by mutableStateOf(from)
    var to by mutableStateOf(to)
}

/**
 * The replacement lists being edited: one for this book (if any) and one for all books. Nothing is
 * saved before [save].
 */
class NameLists(val kind: Rules.Kind, val book: Long?, first: Rule?) {
    private var made = 0L

    private fun row(r: Rule) = NameRow(made++, r.from, r.to)

    private fun rows(b: Long?) =
        mutableStateListOf<NameRow>().apply { addAll(Rules.list(kind, b).map(::row)) }

    private val lists: Map<Long?, MutableList<NameRow>> =
        linkedMapOf<Long?, MutableList<NameRow>>().apply {
            if (book != null) put(book, rows(book))
            put(null, rows(null))
        }
    private val pattern = if (kind == Rules.Kind.PAGE) S.nameRegex else S.speechRegex
    var ofBook by mutableStateOf(book != null)
    var regex by mutableStateOf(pattern())
    var inMenu by mutableStateOf(S.nameMenu())
    var find by mutableStateOf("")
    /** The newly added row, whose first field gets focus. */
    var fresh by mutableStateOf<Long?>(null)
    val here
        get() = lists[if (ofBook) book else null]!!

    val shown
        get() = here.filter {
            find.isEmpty() || it.from.contains(find, true) || it.to.contains(find, true)
        }

    init {
        first?.let { r ->
            row(r).let {
                here += it
                fresh = it.key
            }
        }
    }

    fun add() {
        find = ""
        row(Rule("", "")).let {
            here += it
            fresh = it.key
        }
    }

    fun drop(r: NameRow) {
        here.remove(r)
    }

    fun rules(l: List<NameRow> = here) =
        l.filter { it.from.isNotEmpty() }.map { Rule(it.from, it.to) }

    /**
     * Adds rules, skipping duplicates, so importing a file twice changes nothing. Returns the
     * number added.
     */
    fun take(read: List<Rule>): Int {
        val have = rules().toHashSet()
        val new = read.filter { it !in have }
        here.addAll(new.map(::row))
        return new.size
    }

    fun save() {
        pattern.set(regex)
        if (kind == Rules.Kind.PAGE) S.nameMenu.set(inMenu)
        Rules.forget()
        Rules.save(kind, lists.mapValues { rules(it.value) })
    }
}

/**
 * The word replacement editor. With [kind] SPEECH only the spoken text changes, not the page. A
 * full page, so a tap outside the keyboard cannot discard the input.
 */
fun Stage.namesPanel(all: Boolean, kind: Rules.Kind, first: Rule?) {
    val l = NameLists(kind, Session.open?.book?.id?.takeIf { !all }, first)
    whole { it.NamesPage(l) }
}

@Composable
private fun Over.NamesPage(l: NameLists) =
    Column(Modifier.fillMaxSize()) {
        val spoken = l.kind == Rules.Kind.SPEECH
        var searching by remember { mutableStateOf(false) }
        TopBar(
            stringResource(if (spoken) Res.string.aloud_names else Res.string.names),
            about =
                stringResource(
                    if (spoken) Res.string.set_spoken_about else Res.string.names_about_short
                ),
            onBack = ::close,
        ) {
            IconTap(
                Icons.search,
                stringResource(Res.string.names_search),
                {
                    searching = !searching
                    if (!searching) l.find = ""
                },
            )
            IconTap(Icons.info, stringResource(Res.string.names_help), { a.namesHelp() })
        }
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            val mine = stringResource(Res.string.names_this)
            val every = stringResource(Res.string.names_all)
            if (l.book != null)
                Segments(
                    listOf(true, false),
                    l.ofBook,
                    {
                        l.ofBook = it
                        l.fresh = null
                    },
                    Modifier.padding(top = 6.dp),
                ) {
                    if (it) mine else every
                }
            if (searching)
                SearchField(
                    l.find,
                    { l.find = it },
                    stringResource(Res.string.names_search),
                    Modifier.padding(top = 8.dp).typeHere(),
                )
            val state = rememberLazyListState()
            val rows = l.shown
            LaunchedEffect(l.fresh) {
                val i = rows.indexOfFirst { it.key == l.fresh }
                if (i > 0) state.scrollToItem(i)
            }
            LazyColumn(Modifier.weight(1f).padding(top = 8.dp), state) {
                if (rows.isEmpty())
                    item {
                        Text(
                            stringResource(
                                if (l.here.isEmpty()) Res.string.names_none
                                else Res.string.names_not_found
                            ),
                            Modifier.padding(vertical = 14.dp),
                            Look.colors.soft,
                            style = Look.type.body,
                        )
                    }
                itemsIndexed(rows, key = { _, r -> r.key }) { i, r -> NameLine(r, i + 1, l) }
                item {
                    CradleButton(
                        stringResource(Res.string.names_add),
                        l::add,
                        Modifier.padding(vertical = 6.dp),
                        ButtonKind.TONAL,
                        Icons.plus,
                        small = true,
                    )
                }
            }
            Switch(
                stringResource(Res.string.names_regex),
                l.regex,
                stringResource(Res.string.set_regex_about),
            ) {
                l.regex = it
            }
            if (!spoken)
                Switch(stringResource(Res.string.names_in_menu), l.inMenu) { l.inMenu = it }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                Arrangement.spacedBy(10.dp),
            ) {
                Words(stringResource(Res.string.names_preview), icon = Icons.eye) {
                    a.namesPreview(l)
                }
                Words(stringResource(Res.string.reader_import), icon = Icons.download) {
                    a.pick("*/*") { f ->
                        a.toast(
                            try {
                                val read = Rules.read(f.bytes.decodeToString())
                                val new = l.take(read)
                                if (new < read.size)
                                    say(Res.string.names_added_some, new, read.size - new)
                                else say(Res.string.names_added, new)
                            } catch (_: Exception) {
                                say(Res.string.names_file_wrong)
                            }
                        )
                    }
                }
                Words(stringResource(Res.string.reader_export), icon = Icons.send) {
                    val text = Rules.file(l.rules())
                    a.save("replacements.txt", "text/plain") { text.encodeToByteArray() }
                }
                Words(stringResource(Res.string.names_clear), icon = Icons.trash) {
                    a.ask(
                        null,
                        say(
                            Res.plurals.names_clear_ask,
                            l.here.size,
                            l.here.size,
                        ),
                        say(Res.string.names_clear),
                    ) {
                        l.here.clear()
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp),
                Arrangement.spacedBy(10.dp),
            ) {
                NoYes(
                    stringResource(Res.string.cancel),
                    ::close,
                    stringResource(Res.string.save),
                    { then { l.save() } },
                )
            }
        }
    }

@Composable
private fun NameLine(r: NameRow, n: Int, l: NameLists) = AsTyped {
    val focus = remember { FocusRequester() }
    if (l.fresh == r.key) LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        Field(
            r.from,
            { r.from = it },
            stringResource(Res.string.names_from),
            Modifier.weight(1f).focusRequester(focus),
            name = stringResource(Res.string.names_from_n, n),
        )
        Icon(Icons.next, null, Modifier.size(15.dp), Look.colors.faint)
        Field(
            r.to,
            { r.to = it },
            stringResource(Res.string.names_to),
            Modifier.weight(1f),
            name = stringResource(Res.string.names_to_n, n),
        )
        IconTap(
            Icons.x,
            stringResource(Res.string.names_remove_n, n),
            { l.drop(r) },
            Modifier.size(36.dp),
            Look.colors.soft,
        )
    }
}

private fun Stage.namesHelp() = tell(say(Res.string.names_help), say(Res.string.names_help_text))

/** Previews the list on the open chapter. */
private fun Stage.namesPreview(l: NameLists) {
    val s = Session.open
    val c = s?.ready(s.place?.spine ?: 0)
    if (c == null) {
        toast(say(Res.string.names_preview_book))
        return
    }
    // Read-aloud speaks the page as shown, with the page replacements already applied.
    val text =
        if (l.kind == Rules.Kind.SPEECH) c.text.toString()
        else c.paragraphs.joinToString("\n") { it.text }
    val lines =
        l.rules().mapNotNull { r ->
            val rule = Rules.compile(listOf(r), l.regex).firstOrNull() ?: return@mapNotNull null
            val n = rule.matches(text).take(9999).count()
            val sample =
                rule.matches(text).firstOrNull()?.range?.let { m ->
                    val x =
                        text
                            .substring(
                                (m.first - 24).coerceAtLeast(0),
                                (m.last + 25).coerceAtMost(text.length),
                            )
                            .replace('\n', ' ')
                    "…" + Rules.apply(listOf(rule), x) + "…"
                }
            if (n == 0) null else "${r.from} → ${r.to}: $n×\n$sample"
        }
    tell(
        say(Res.string.names_preview_title),
        if (lines.isEmpty()) say(Res.string.names_preview_none) else lines.joinToString("\n\n"),
    )
}
