package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wotevu.bookcradle.config.ButtonList
import io.github.wotevu.bookcradle.config.Lines
import io.github.wotevu.bookcradle.config.words
import io.github.wotevu.bookcradle.core.Act
import io.github.wotevu.bookcradle.core.Book
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.reader.Panels
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Stage
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Menu state: position in the book. [minutes]: time left in the book at the user's pace.
 * [publisher]: whether the publisher's styling can be shown, [preview]: whether it is shown.
 * [buttons]: the chosen button row.
 */
data class MenuState(
    val title: String,
    val author: String,
    val page: Int,
    val pages: Int,
    val percent: Float,
    val minutes: Int,
    val dark: Boolean,
    val places: Boolean,
    val names: Boolean,
    val publisher: Boolean,
    val preview: Boolean,
    val recent: List<Book>,
    val buttons: List<Act>,
)

/** Actions of the menu. */
interface MenuActions {
    fun close()

    fun leave()

    fun bookPage()

    fun bookmark()

    fun names()

    fun readingMode()

    fun settings()

    fun publisher()

    fun share()

    /** Opens the list of buttons over the menu. */
    fun buttons()

    /** Runs one of the tap actions. The menu closes first, but stays for one of the [switches]. */
    fun act(a: Act)

    /** The look of the reading ruler. */
    fun ruler()

    fun chapter(by: Int)

    fun places()

    fun go(percent: Float)

    fun chapterAt(percent: Float): String

    fun open(b: Book)
}

/**
 * The menu over the page: a top bar with the book and a bottom panel with the position and the
 * chosen buttons. No animation. Tapping the page between them closes it.
 */
@Composable
fun ReaderMenu(states: StateFlow<MenuState>, act: MenuActions) {
    val s by states.collectAsStateWithLifecycle()
    val close = stringResource(Res.string.menu_close)
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize()
                .semantics {
                    contentDescription = close
                    onClick(close) {
                        act.close()
                        true
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        act.close()
                    }
                }
        )
        Head(s, act)
        Foot(s, act, Modifier.align(Alignment.BottomCenter))
    }
}

/** Consumes touches so they do not reach the page. */
internal fun Modifier.solid() = pointerInput(Unit) {}

@Composable
private fun Head(s: MenuState, act: MenuActions) =
    Column(Modifier.fillMaxWidth().solid().background(Look.colors.card)) {
        Row(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.clockAtRest
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                )
                .heightIn(min = 52.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTap(Icons.back, stringResource(Res.string.back), act::leave)
            val page = stringResource(Res.string.reader_book_page)
            val soft = Look.colors.soft
            Column(
                Modifier.weight(1f)
                    .clip(Shapes.tag)
                    .clickable(onClickLabel = page, onClick = act::bookPage)
                    .padding(start = 6.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
            ) {
                Text(
                    buildAnnotatedString {
                        append(s.title)
                        if (s.author.isNotEmpty())
                            withStyle(SpanStyle(soft, 13.sp)) { append(" – ${s.author}") }
                    },
                    style = Look.type.title.copy(fontSize = 16.5.sp, lineHeight = 21.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val left =
                    if (s.minutes < 60)
                        stringResource(Res.string.minutes_left, s.minutes.coerceAtLeast(1))
                    else stringResource(Res.string.hours_left, s.minutes / 60, s.minutes % 60)
                Text(
                    stringResource(Res.string.menu_page_left, s.page, s.pages, left),
                    color = soft,
                    style = Look.type.chipSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (s.publisher)
                IconTap(
                    Icons.pages,
                    stringResource(
                        if (s.preview) Res.string.publisher_back else Res.string.publisher
                    ),
                    act::publisher,
                    tint = if (s.preview) Look.colors.accent else Look.colors.text,
                )
            IconTap(Icons.bookmark, stringResource(Res.string.bookmark_add), act::bookmark)
            Box {
                var open by remember { mutableStateOf(false) }
                IconTap(Icons.more, stringResource(Res.string.more), { open = true })
                DropMenu(open, { open = false }, Modifier.width(MENU)) {
                    MenuRows(s, act) { open = false }
                }
            }
        }
        Rule(inset = 0.dp)
    }

@Composable
private fun Foot(s: MenuState, act: MenuActions, modifier: Modifier) {
    val c = Look.colors
    var aim by remember { mutableStateOf<Float?>(null) }
    Column(
        modifier.widthIn(max = WIDE).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        aim?.let { at -> Hint(act.chapterAt(at), "${at.toInt()}%") }
        Column(
            Modifier.fillMaxWidth()
                .solid()
                .clip(Shapes.sheet)
                .background(c.card)
                .border(
                    1.dp,
                    Brush.verticalGradient(0f to c.rim, .2f to Color.Transparent),
                    Shapes.sheet,
                )
                .windowInsetsPadding(WindowInsets.keysAtRest)
        ) {
            if (s.recent.isNotEmpty())
                Row(
                    Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 14.dp),
                    Arrangement.spacedBy(10.dp),
                ) {
                    for (b in s.recent) Cover(
                        b,
                        46.dp,
                        Modifier.clickable(role = Role.Button) { act.open(b) },
                        name = b.title,
                    )
                }
            Buttons(s, act)
            Row(
                Modifier.fillMaxWidth()
                    .padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${(aim ?: s.percent).toInt()}%",
                    Modifier.widthIn(min = 38.dp),
                    style = Look.type.strong,
                    maxLines = 1,
                )
                IconTap(
                    Icons.back,
                    stringResource(Res.string.menu_chapter_back),
                    { act.chapter(-1) },
                )
                val says = stringResource(Res.string.menu_place)
                val where = "${s.percent.toInt()}%"
                SlideBar(
                    aim ?: s.percent,
                    { aim = it },
                    says,
                    Modifier.weight(1f).semantics { stateDescription = where },
                    0f..100f,
                ) {
                    aim?.let { act.go(it) }
                    aim = null
                }
                IconTap(Icons.next, stringResource(Res.string.menu_chapter_on), { act.chapter(1) })
                // Always there, or the arrow would move away from under a finger that taps twice.
                if (s.places)
                    IconTap(
                        Icons.clock,
                        stringResource(Res.string.places),
                        act::places,
                        tint = c.soft,
                    )
                else
                    Box(Modifier.size(42.dp), Alignment.Center) {
                        Icon(Icons.clock, null, Modifier.size(23.dp), c.soft.copy(alpha = .35f))
                    }
            }
        }
    }
}

/** At most this many buttons stand side by side, so that there is room for their names. */
private const val ACROSS = 5

/** The chosen buttons with their names. All rows have the same columns. */
@Composable
private fun Buttons(s: MenuState, act: MenuActions) {
    if (s.buttons.isEmpty()) return
    val rows = (s.buttons.size + ACROSS - 1) / ACROSS
    val across = (s.buttons.size + rows - 1) / rows
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
        for (row in s.buttons.chunked(across)) Row(Modifier.fillMaxWidth()) {
            for (a in row) BarButton(a, s, act, Modifier.weight(1f))
            repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    Rule(inset = 18.dp)
}

/** The slider's target, shown above the panel while the slider is held. */
@Composable
private fun Hint(chapter: String, percent: String) =
    Row(
        Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp)
            .clip(Shapes.choice)
            .background(Look.colors.card2)
            .border(1.dp, Look.colors.line, Shapes.choice)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        Text(
            chapter,
            Modifier.weight(1f, fill = false),
            style = Look.type.strong,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(percent, color = Look.colors.accent, style = Look.type.strong, maxLines = 1)
    }

/**
 * A bar button. Those with a small choice open it as a drop-down from the button. A long press on
 * any of them leads to the list of buttons.
 */
@Composable
private fun BarButton(a: Act, s: MenuState, act: MenuActions, modifier: Modifier) =
    Box(modifier) {
        var open by remember { mutableStateOf(false) }
        val drops = a == Act.BRIGHTNESS || a == Act.ORIENTATION
        IconAction(
            a.sign(s.dark),
            stringResource(a.tag(s.dark)),
            { if (drops) open = true else act.act(a) },
            Modifier.fillMaxWidth(),
            onHold = stringResource(Res.string.menu_buttons) to act::buttons,
            lines = 1,
        )
        if (drops)
            DropMenu(open, { open = false }, Modifier.width(MENU)) {
                if (a == Act.BRIGHTNESS) BrightnessRow() else RotationRows(act)
            }
    }

/** The list of buttons for the menu: which there are, and in what order. */
fun Stage.menuButtons() = sheet {
    SheetBody {
        ButtonList(Lines.menuButtons) { close() }
    }
}

/** The buttons chosen for the panel, in order. */
fun barActs(): List<Act> =
    S.barButtons().split(',').map { Act.of(it) }.filter { it in Panels.barNames }.distinct()

/** Short labels of the menu actions. */
internal fun Act.word(dark: Boolean): StringResource =
    when (this) {
        Act.ORIENTATION -> Res.string.look_rotation
        Act.AUTO_SCROLL -> Res.string.autoscroll
        Act.BRIGHTNESS -> Res.string.brightness
        Act.FONT_SIZE -> Res.string.menu_size
        Act.TILT -> Res.string.menu_tilt
        Act.CHAPTERS -> Res.string.menu_chapters
        Act.SPEAK -> Res.string.read_aloud
        Act.SEARCH -> Res.string.menu_search
        Act.VISUAL -> Res.string.menu_look
        Act.BOOKMARKS -> Res.string.menu_notes
        Act.DAY_NIGHT -> if (dark) Res.string.day else Res.string.night
        Act.THEME -> Res.string.menu_themes
        Act.BOOK_INFO -> Res.string.reader_book_page
        Act.RULER -> Res.string.ruler
        else -> words.name
    }

/** The same, short enough to stand below a button. */
private fun Act.tag(dark: Boolean): StringResource =
    when (this) {
        Act.THEME,
        Act.CONTROL -> words.short
        else -> word(dark)
    }

internal fun Act.sign(dark: Boolean): ImageVector =
    when (this) {
        Act.ORIENTATION -> Icons.rotate
        Act.AUTO_SCROLL -> Icons.rolling
        Act.BRIGHTNESS -> Icons.bright
        Act.FONT_SIZE -> Icons.letters
        Act.TILT -> Icons.phone
        Act.CHAPTERS -> Icons.contents
        Act.SPEAK -> Icons.listen
        Act.SEARCH -> Icons.search
        Act.VISUAL -> Icons.text
        Act.BOOKMARKS -> Icons.marker
        Act.DAY_NIGHT -> if (dark) Icons.sun else Icons.moon
        Act.RULER -> Icons.filter
        else -> words.icon
    }
