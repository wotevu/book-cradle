package io.github.wotevu.bookcradle.book

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.core.fileSize
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.look.atFoot
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.WIDEST
import io.github.wotevu.bookcradle.time.clock
import io.github.wotevu.bookcradle.time.dayName
import io.github.wotevu.bookcradle.time.minusDays
import io.github.wotevu.bookcradle.time.today
import io.github.wotevu.bookcradle.time.two
import io.github.wotevu.bookcradle.time.words
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.stringResource

// ---- Text

/** Date of a server timestamp; null if it is not a full date. */
fun dayOf(text: String): LocalDate? =
    try {
        LocalDate.parse(text.take(10))
    } catch (_: IllegalArgumentException) {
        null
    }

/** "3 Dec", with the year unless it is the current one. */
fun shortDay(d: LocalDate, now: LocalDate = today()): String = d.words(year = d.year != now.year)

fun longDay(d: LocalDate): String = d.words(year = true, short = false)

/** "9 h 20" or "42 min"; under a minute it says so instead of "0 min". */
@Composable
fun duration(seconds: Long): String {
    val m = seconds / 60
    return if (m < 1) stringResource(Res.string.book_under_minute)
    else if (m < 60) stringResource(Res.string.book_minutes, m)
    else stringResource(Res.string.book_hours, m / 60, two((m % 60).toInt()))
}

/**
 * Titles in a series share their beginning, so only the distinguishing part is shown: "Part 1 Vol.
 * 2". A bare number is dropped because the cover already shows it.
 */
fun apart(title: String, series: String): String {
    if (series.isBlank() || !title.startsWith(series, ignoreCase = true)) return title
    val rest = title.drop(series.length).trim(' ', ':', ',', '-', '\u2013', '\u2014', '.', '(', ')')
    return if (rest.any { it.isLetter() }) rest else title
}

@Composable fun size(bytes: Long): String = fileSize(bytes)

/** Time of a reading session: "Yesterday, 22:10". A night lasts until the morning. */
@Composable
fun whenRead(l: ReadLine, now: LocalDateTime): String {
    val night = io.github.wotevu.bookcradle.core.Nights.date(now)
    val of = l.start?.let(io.github.wotevu.bookcradle.core.Nights::date) ?: l.date
    val day =
        when {
            l.start != null && of == night ->
                stringResource(
                    if (
                        l.start.hour >= io.github.wotevu.bookcradle.core.Nights.EVENING ||
                            l.start.hour < io.github.wotevu.bookcradle.core.Nights.MORNING
                    )
                        Res.string.book_tonight
                    else Res.string.book_today
                )
            l.date == now.date -> stringResource(Res.string.book_today)
            l.date == now.date.minusDays(1) -> stringResource(Res.string.book_yesterday)
            else ->
                if (l.date.year == now.year) "${dayName(l.date.dayOfWeek, true)} ${l.date.words()}"
                else l.date.words(year = true)
        }
    return l.start?.let { "$day, " + it.clock() } ?: day
}

/** Display name of a metadata site; the server writes each as one word. */
fun siteName(s: String) =
    when (s.lowercase()) {
        "goodreads" -> "Goodreads"
        "openlibrary" -> "Open Library"
        "ranobedb" -> "RanobeDB"
        "comicvine" -> "Comic Vine"
        "applebooks" -> "Apple Books"
        "lubimyczytac" -> "Lubimyczytac"
        else -> s.lowercase().replaceFirstChar { it.uppercase() }
    }

// ---- Components

/** Secondary screens stay a readable column width, also on tablets. */
@Composable
fun PageFrame(content: @Composable BoxScope.() -> Unit) =
    Box(Modifier.fillMaxSize().background(Look.colors.bg), Alignment.TopCenter) {
        Box(Modifier.widthIn(max = WIDEST).fillMaxSize(), content = content)
    }

/**
 * Placeholder for a part that is loading or failed, shown directly on the screen. The rest of the
 * screen does not depend on it.
 */
@Composable
fun <T> PartOf(part: Part<T>, onAgain: () -> Unit, content: @Composable ColumnScope.(T) -> Unit) =
    Column(Modifier.fillMaxWidth()) {
        when (part) {
            Part.Waiting ->
                Row(
                    Modifier.fillMaxWidth(),
                    Arrangement.spacedBy(12.dp),
                    Alignment.CenterVertically,
                ) {
                    AppMark(36.dp, rocking = true)
                    Text(
                        stringResource(Res.string.book_waiting),
                        color = Look.colors.soft,
                        style = Look.type.small,
                    )
                }
            is Part.Failed -> Again(part.said ?: stringResource(Res.string.away_title), onAgain)
            Part.NoServer ->
                Text(
                    stringResource(Res.string.book_needs_server),
                    color = Look.colors.soft,
                    style = Look.type.small,
                )
            is Part.Here -> {
                content(part.value)
                if (part.old) {
                    Hairline()
                    Again(stringResource(Res.string.book_old), onAgain)
                }
            }
        }
    }

@Composable
private fun Again(text: String, onAgain: () -> Unit) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), Look.colors.soft, style = Look.type.small)
        CradleButton(
            stringResource(Res.string.try_again),
            onAgain,
            kind = ButtonKind.TONAL,
            small = true,
        )
    }

@Composable fun Empty(text: String) = Text(text, color = Look.colors.soft, style = Look.type.small)

/** A value in quiet text with its label below. */
@Composable
fun Fact(name: String, value: String, modifier: Modifier = Modifier) =
    Column(modifier, Arrangement.spacedBy(1.dp)) {
        Text(name, color = Look.colors.faint, style = Look.type.tiny)
        SelectionContainer { Text(value, style = Look.type.body) }
    }

/** Clickable text in gold. */
@Composable
fun Link(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) =
    Row(
        modifier
            .clip(Shapes.tag)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), Look.colors.accent)
        Text(text, color = Look.colors.accent, style = Look.type.smallStrong)
    }

/** Two buttons pinned to the bottom of a screen, over the scrolled content. */
@Composable
fun BoxScope.Foot(no: String, onNo: () -> Unit, yes: String, onYes: () -> Unit, enabled: Boolean) =
    Row(
        Modifier.align(Alignment.BottomCenter)
            .atFoot()
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Look.colors.bg.copy(alpha = 0f),
                    .26f to Look.colors.bg,
                )
            )
            .navigationBarsPadding()
            .imePadding()
            .padding(start = EDGE, end = EDGE, top = 12.dp, bottom = 22.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        CradleButton(no, onNo, Modifier.width(112.dp), ButtonKind.TONAL)
        CradleButton(yes, onYes, Modifier.weight(1f), icon = Icons.check, enabled = enabled)
    }

/** Bottom padding the content needs because of [Foot]. */
val FOOT = 96.dp

/**
 * Field name, lock toggle and input. [locked] null: the field cannot be locked. [end]: something
 * else at the end of the name's line.
 */
@Composable
fun Labelled(
    name: String,
    modifier: Modifier = Modifier,
    locked: Boolean? = null,
    onLock: () -> Unit = {},
    end: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) =
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 34.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                name,
                Modifier.weight(1f),
                Look.colors.soft,
                style = Look.type.chipSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (locked != null) Lock(name, locked, onLock)
            end()
        }
        content()
    }

@Composable
fun Lock(name: String, locked: Boolean, onLock: (() -> Unit)?) {
    val says =
        stringResource(
            if (locked) Res.string.book_locked_says else Res.string.book_unlocked_says,
            name,
        )
    Box(
        Modifier.offset(x = 6.dp)
            .size(34.dp)
            .clip(Shapes.pill)
            .then(
                if (onLock != null) Modifier.clickable(role = Role.Button, onClick = onLock)
                else Modifier
            ),
        Alignment.Center,
    ) {
        Icon(
            if (locked) Icons.lock else Icons.unlock,
            says,
            Modifier.size(17.dp),
            if (locked) Look.colors.accent else Look.colors.faint,
        )
    }
}

@Composable
fun SheetTitle(text: String) =
    Text(text, Modifier.padding(bottom = 6.dp).semantics { heading() }, style = Look.type.title)

@Composable
fun SheetButtons(
    yes: String,
    onYes: () -> Unit,
    onNo: () -> Unit,
    enabled: Boolean = true,
    no: String = stringResource(Res.string.cancel),
) =
    Row(
        Modifier.fillMaxWidth().padding(top = 18.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        CradleButton(no, onNo, Modifier.weight(1f), ButtonKind.TONAL)
        CradleButton(yes, onYes, Modifier.weight(1f), enabled = enabled)
    }

/** Checkbox drawn as a nearly square box. The caller makes it clickable. */
@Composable
fun Tick(on: Boolean, size: Dp = 22.dp) =
    Box(
        Modifier.size(size)
            .clip(Shapes.chosen)
            .then(
                if (on) Modifier.background(Look.colors.accent)
                else Modifier.border(1.5.dp, Look.colors.faint, Shapes.chosen)
            ),
        Alignment.Center,
    ) {
        if (on) Icon(Icons.check, null, Modifier.size(size * .62f), Look.colors.onAccent)
    }

/** File type label in a thin frame. */
@Composable
fun FileTile(kind: String, main: Boolean) =
    Box(
        Modifier.size(40.dp)
            .border(
                1.dp,
                if (main) Look.colors.accent.copy(alpha = .55f) else Look.colors.frame,
                Shapes.tile,
            ),
        Alignment.Center,
    ) {
        Text(
            kind.uppercase().take(4),
            color = if (main) Look.colors.accent else Look.colors.soft,
            style = Look.type.tag,
            maxLines = 1,
        )
    }

/** Bar chart of fourteen days; [says] describes it for screen readers. */
@Composable
fun DayBars(days: List<Long>, says: String, modifier: Modifier = Modifier) {
    val most = days.max().coerceAtLeast(1)
    val on = Look.colors.accent
    val off = Look.colors.line
    Row(
        modifier.fillMaxWidth().height(44.dp).semantics { contentDescription = says },
        Arrangement.spacedBy(4.dp),
        Alignment.Bottom,
    ) {
        for (d in days) {
            val part = d.toFloat() / most
            Box(
                Modifier.weight(1f)
                    .height((44 * part).dp.coerceAtLeast(2.dp))
                    .clip(Shapes.bar)
                    .background(if (d > 0) on.copy(alpha = .45f + .55f * part) else off)
            )
        }
    }
}
