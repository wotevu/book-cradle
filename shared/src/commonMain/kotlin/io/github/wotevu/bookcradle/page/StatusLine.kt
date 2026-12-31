package io.github.wotevu.bookcradle.page

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Stats
import io.github.wotevu.bookcradle.core.fixed
import io.github.wotevu.bookcradle.time.now
import io.github.wotevu.bookcradle.time.two
import kotlin.math.max
import kotlin.math.roundToLong

/** Time left in the chapter and in the book. */
internal fun PageState.timeLeft(p: Laid): Pair<String, String> {
    val s = session!!
    val here = (p.chapter.text.length - first).coerceAtLeast(0) / Stats.perMinute()
    val rest = s.lettersAfter(p.chapter.index) / Stats.perMinute() + here
    return "${Stats.duration(here.roundToLong())} left in chapter" to
        "${Stats.duration(rest.roundToLong())} left in book"
}

/** The lines at the edge of the page: time left, battery, clock, chapter, pages and percent. */
internal fun DrawScope.statusLine(s: PageState, p: Laid, y: Int) {
    if (s.statusHeight == 0) return
    val color = p.style.color
    val width = s.width
    val pad = s.dp(4f)

    fun words(t: String, weight: FontWeight = FontWeight.Normal, most: Float = Float.MAX_VALUE) =
        s.small.measure(
            t,
            TextStyle(color, s.dp(12.6f).sp, weight),
            TextOverflow.Ellipsis,
            softWrap = false,
            maxLines = 1,
            constraints =
                if (most < Constraints.Infinity) Constraints(maxWidth = max(0, most.toInt()))
                else Constraints(),
        )

    /** The letters stand on a line 13 dp below [top]. */
    fun put(t: TextLayoutResult, x: Float, top: Float) =
        drawText(t, topLeft = Offset(x, top + s.dp(13f) - t.firstBaseline))

    var top = (if (S.barOnTop()) s.top0 else s.height - s.bottom0 - s.statusHeight).toFloat()
    if (s.timeRow) {
        val (chapter, book) = s.timeLeft(p)
        put(words(chapter), pad, top)
        words(book).let { put(it, width - pad - it.size.width, top) }
        top += s.statusRow
    }
    if (!s.bar) return
    if (S.barBack() != 0)
        drawRect(
            Color(S.barBack()),
            Offset(0f, top),
            Size(width.toFloat(), s.statusRow.toFloat()),
        )
    var x = s.dp(17f)
    if (S.barBattery()) {
        s.host.battery()?.let { level ->
            val t = words("$level", FontWeight.Medium)
            val w = t.size.width + s.dp(6f)
            val faint = color.copy(alpha = .59f)
            drawRoundRect(
                faint,
                Offset(x + s.dp(2f), top + s.dp(2f)),
                Size(w, s.dp(13f)),
                CornerRadius(s.dp(2.5f)),
                Stroke(s.dp(1f)),
            )
            drawRect(faint, Offset(x, top + s.dp(6f)), Size(s.dp(1.6f), s.dp(5f)))
            put(t, x + s.dp(5f), top)
            x += w + s.dp(6f)
        }
        val time =
            now().let {
                "${if (S.clock12()) (it.hour + 11) % 12 + 1 else it.hour}:${two(it.minute)}"
            }
        val t = words(time, FontWeight.Bold)
        put(t, x, top)
        x += t.size.width
    }
    var end = width - pad
    if (S.barProgress()) {
        val t = words(s.percent(p, y).fixed(1) + "%")
        end -= s.dp(10f) + t.size.width
        put(t, end, top)
    }
    var counts = ""
    if (S.barProgress() && S.barChapterPages()) counts += " (${p.pageAt(y) + 1}/${p.pages.size})"
    if (S.barProgress() && S.barTotalPages()) {
        val (now, all) = s.totalPages(p, y)
        counts += " $now/$all"
    }
    val name = if (S.barChapter()) s.session!!.chapterName(p.chapter.index) else ""
    val apart = S.barChapterTop() != S.barOnTop()
    if (S.barChapter() && apart) {
        val t = words(name, most = width * .9f)
        val margin = s.dp(S.barChapterMargin().toFloat())
        put(
            t,
            when (S.barChapterAlign()) {
                0 -> pad * 2
                1 -> (width - t.size.width) / 2f
                else -> width - pad * 2 - t.size.width
            },
            if (S.barChapterTop()) s.top0 + margin else s.height - s.bottom0 - s.statusRow - margin,
        )
    }
    val free = end - x - s.dp(16f)
    val shown = if (apart) "" else name
    if (free <= 0 || shown.isEmpty() && counts.isEmpty()) return
    val pages = words(counts)
    val title = words(shown, most = free - pages.size.width)
    val w = title.size.width + pages.size.width
    val from = x + s.dp(8f)
    val at =
        when (S.barChapterAlign()) {
            0 -> from
            1 -> ((width - w) / 2f).coerceIn(from, max(from, end - w - s.dp(8f)))
            else -> end - w - s.dp(8f)
        }
    val low = top - if (S.barChapter()) s.dp(S.barChapterMargin().toFloat()) else 0f
    if (shown.isNotEmpty()) put(title, at, low)
    if (counts.isNotEmpty()) put(pages, at + title.size.width, low)
}
