package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.wotevu.bookcradle.core.Bookmark
import io.github.wotevu.bookcradle.core.Mark
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Session
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Stage
import org.jetbrains.compose.resources.stringResource

/** A bookmark or highlight as its row shows it, so that only changed rows are written again. */
private data class Entry(
    val of: Any,
    val key: String,
    val title: String,
    val note: String,
    val where: String,
    val color: Int,
)

/** The chapter of a bookmark or highlight. */
private fun Session.at(cfi: String) = contents.chapter(cfi) ?: 0

private fun entries(s: Session, find: String, byTime: Boolean, reversed: Boolean): List<Entry> {
    fun at(time: String) = time.take(16).replace('T', ' ')
    val bookmarks =
        s.marks.bookmarks.map {
            Triple(
                s.at(it.cfi),
                it.time,
                Entry(
                    it,
                    "b${it.id}",
                    it.title,
                    "",
                    s.chapterName(s.at(it.cfi)) + "  " + at(it.time),
                    0,
                ),
            )
        }
    val marks =
        s.marks.marks.map {
            Triple(
                s.at(it.cfi),
                it.time,
                Entry(
                    it,
                    "m${it.id}",
                    it.text,
                    it.note,
                    it.chapter.ifEmpty { s.chapterName(s.at(it.cfi)) } + "  " + at(it.time),
                    it.color,
                ),
            )
        }
    return (bookmarks + marks)
        .filter { (_, _, e) ->
            val words = if (e.of is Mark) e.title + " " + e.note else e.title
            find.isEmpty() || words.contains(find, true)
        }
        .sortedWith(
            if (byTime) compareByDescending { it.second }
            else compareBy({ it.first }, { it.second })
        )
        .map { it.third }
        .let { if (reversed) it.reversed() else it }
}

/** The bookmarks and highlights as text, to send or keep. */
private fun asText(s: Session) = buildString {
    append(s.book.title).append("\n\n")
    for (x in s.marks.bookmarks.sortedBy { s.at(it.cfi) }) {
        if (S.bookmarkChapter()) append(s.chapterName(s.at(x.cfi))).append('\n')
        append("▪ ").append(x.title).append("\n\n")
    }
    for (x in s.marks.marks.sortedBy { s.at(it.cfi) }) {
        if (S.bookmarkChapter()) append(x.chapter).append('\n')
        append("“").append(x.text).append("”\n")
        if (x.note.isNotEmpty()) append(say(Res.string.side_note_line, x.note)).append('\n')
        append('\n')
    }
}

@Composable
internal fun BookmarksTab(side: Side, state: SideState, reversed: Boolean) {
    val s = side.s
    val c = Look.colors
    val find = state.bookmarkFind
    val byTime = now(S.bookmarkByTime)
    // Counts the changes made here; the marks themselves are plain lists.
    var changes by remember { mutableIntStateOf(0) }
    val again: () -> Unit = { changes++ }
    val shown = remember(find, byTime, changes) { entries(s, find, byTime, reversed) }
    SideTab(
        state,
        state.bookmarkSearch,
        find,
        {
            state.bookmarks.stayTop()
            state.bookmarkFind = it
        },
        body = {
            SideList(state.bookmarks, shown.size, state) {
                items(shown, key = { it.key }) { e ->
                    EntryRow(side, e) { again() }
                    SideDivider()
                }
            }
            if (shown.isEmpty()) NoBookmarks()
        },
    ) {
        var sharing by remember { mutableStateOf(false) }
        val share = stringResource(Res.string.words_share)
        Box {
            FootIcon(Icons.share, share, c.text) { sharing = true }
            DropMenu(sharing, { sharing = false }) {
                DropItem(
                    stringResource(Res.string.notes_share_all),
                    {
                        sharing = false
                        side.stage.share(asText(s))
                    },
                )
                DropItem(
                    stringResource(Res.string.side_export),
                    {
                        sharing = false
                        side.stage.save("${s.book.title.take(60)}.txt", "text/plain") {
                            asText(s).encodeToByteArray()
                        }
                    },
                )
            }
        }
        Box(
            Modifier.weight(1f).height(48.dp).clip(Shapes.button).clickable(role = Role.Button) {
                side.leave { side.page.addBookmark() }
            },
            Alignment.Center,
        ) {
            Text(
                stringResource(Res.string.side_add_bookmark),
                color = c.accent,
                style = sideText(16f).copy(fontWeight = FontWeight.Medium, letterSpacing = .06.em),
                maxLines = 1,
            )
        }
        SearchButton(state.bookmarkSearch) {
            state.bookmarkSearch = it
            state.typing = it
            if (!it) {
                state.bookmarks.stayTop()
                state.bookmarkFind = ""
            }
        }
        val ask = stringResource(Res.string.side_ask_name)
        val chapter = stringResource(Res.string.side_share_chapter)
        val time = stringResource(Res.string.side_by_time)
        FootIcon(Icons.tune, stringResource(Res.string.notes_menu), c.text) {
            side.stage.options {
                Switch(ask, S.bookmarkAsk)
                Switch(chapter, S.bookmarkChapter)
                Switch(time, S.bookmarkByTime)
            }
        }
    }
}

/** A bookmark or highlight. A long press opens what can be done with it. */
@Composable
private fun EntryRow(side: Side, e: Entry, changed: () -> Unit) {
    val c = Look.colors
    val m = side.s.marks
    val x = e.of
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth()
                .combinedClickable(
                    role = Role.Button,
                    onLongClick = { menu = true },
                ) {
                    side.leave { side.page.goCfi(if (x is Bookmark) x.cfi else (x as Mark).cfi) }
                }
                .padding(start = 14.dp, top = 10.dp, end = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (x is Bookmark) Icon(Icons.bookmark, null, Modifier.size(18.dp, 22.dp), c.accent)
            else
                Box(
                    Modifier.size(18.dp)
                        .clip(RoundedCornerShape(if (c.paper) 4.dp else 2.5.dp))
                        .background(Color(e.color))
                )
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Lines(e.title, 16f)
                Lines(e.note, 14.5f, c.accent)
                Lines(e.where, 12.5f, c.soft)
            }
        }
        val edit = stringResource(if (x is Bookmark) Res.string.edit else Res.string.words_note)
        DropMenu(menu, { menu = false }) {
            fun then(what: () -> Unit) {
                menu = false
                what()
            }
            DropItem(
                edit,
                {
                    then {
                        if (x is Bookmark)
                            side.stage.rename(x.title) {
                                m.rename(x, it, side.page::problem)
                                changed()
                            }
                        else side.page.note(x as Mark, changed)
                    }
                },
            )
            DropItem(
                stringResource(Res.string.words_share),
                {
                    then {
                        side.stage.share(
                            if (x is Bookmark) x.title
                            else (x as Mark).text + if (x.note.isEmpty()) "" else "\n${x.note}"
                        )
                    }
                },
            )
            DropItem(
                stringResource(Res.string.delete),
                {
                    then {
                        if (x is Bookmark) m.drop(x, side.page::problem)
                        else m.drop(x as Mark, side.page::problem)
                        changed()
                    }
                },
            )
        }
    }
}

/** Up to three lines of a row; nothing if there is nothing to say. */
@Composable
private fun Lines(text: String, size: Float, color: Color = Color.Unspecified) {
    // Wrapped lines stand closer together than two texts do.
    if (text.isNotEmpty())
        Text(
            text,
            Modifier.padding(vertical = (size * .08f).dp),
            color,
            style = sideText(size).copy(lineHeight = (size * 1.17f).sp),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
}

@Composable
private fun NoBookmarks() =
    Column(
        Modifier.fillMaxSize().padding(start = 30.dp, end = 30.dp, bottom = 60.dp),
        Arrangement.Center,
        Alignment.CenterHorizontally,
    ) {
        AppMark(96.dp, Modifier.padding(bottom = 10.dp))
        Text(
            stringResource(Res.string.side_no_bookmarks),
            Modifier.padding(vertical = 8.dp),
            style = sideText(18f),
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(
                if (now(S.tapBookmark)) Res.string.side_add_tap else Res.string.side_add_below
            ),
            color = Look.colors.soft,
            style = sideText(14.5f),
            textAlign = TextAlign.Center,
        )
    }

/** Asks for the new name of a bookmark. */
private fun Stage.rename(was: String, done: (String) -> Unit) = sheet {
    var t by remember { mutableStateOf(was) }
    val title = stringResource(Res.string.edit)
    SheetBody(
        head = { SheetTitle(title) },
        foot = {
            NoYes(
                stringResource(Res.string.cancel),
                ::close,
                stringResource(Res.string.reader_fine),
                { then { done(t) } },
            )
        },
    ) {
        Field(t, { t = it }, title, Modifier.typeHere())
    }
}
