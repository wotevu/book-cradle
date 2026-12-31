package io.github.wotevu.bookcradle

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.SheetFrame
import io.github.wotevu.bookcradle.shell.*
import io.github.wotevu.bookcradle.time.minusDays
import io.github.wotevu.bookcradle.time.now
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import org.robolectric.RuntimeEnvironment

/** Made-up books, and the frame to look at them in. */
object Shown {
    /** A Tuesday evening. */
    val EVENING: LocalDateTime = LocalDateTime(2026, 12, 29, 23, 41)
    /** Which of [Made]'s books are the series, in order; the third one is open. */
    private val harbor = listOf(0, 1, 4, 12, 11, 7)
    const val OPEN = 104L
    private val percent = mapOf(4 to 46, 2 to 71, 3 to 25, 13 to 8, 9 to 93)

    fun book(i: Int): JSONObject =
        Made.book(i).apply {
            val n = harbor.indexOf(i)
            getJSONObject("metadata")
                .put("seriesName", if (n >= 0) "Tales of the Harbor" else JSONObject.NULL)
                .put("seriesNumber", if (n >= 0) n + 1 else JSONObject.NULL)
                .put("seriesTotal", if (n >= 0) 7 else JSONObject.NULL)
                .apply { if (n >= 0) put("authors", JSONArray(listOf("Mira Holt"))) }
            put("readStatus", if (n in 0..1) "READ" else "UNSET")
            put(
                "shelves",
                JSONArray(
                    listOf(listOf("Favorites", "Later", "Comfort reads")[i % 3]).map {
                        JSONObject().put("id", 1L + i % 3).put("name", it)
                    }
                ),
            )
            put(
                "epubProgress",
                percent[i]?.let {
                    JSONObject().put("percentage", it).put("cfi", "").put("href", "")
                } ?: JSONObject.NULL,
            )
            val at = listOf(4, 2, 3, 13, 9, 1, 0).indexOf(i)
            put(
                "lastReadTime",
                if (at >= 0) "2026-12-%02dT20:00:00Z".format(28 - at) else JSONObject.NULL,
            )
        }

    private val app
        get() = RuntimeEnvironment.getApplication()

    fun library(books: List<JSONObject> = List(14) { book(it) }, last: Long = OPEN) {
        Keep.plain = true
        Work.start = { runBlocking { it() } }
        Work.toScreen = { it() }
        Covers.source = { Made.picture((it.id - 100).toInt()) }
        Stores.library(books, listOf("Favorites", "Later", "Comfort reads").map { it to 1 })
        Stats.clear()
        S.lastBook.set(last)
        val today = EVENING.date
        Stats.add(OPEN, 38 * 60, 30000, 46f, today)
        for (back in 1L..11L) Stats.add(OPEN, 45 * 60, 30000, 40f, today.minusDays(back))
        app.getSharedPreferences("stops", 0)
            .edit()
            .putString(
                "$OPEN",
                JSONObject()
                    .put("chapter", "Chapter 12 · Brass and Rain")
                    .put("letters", (358.5 * Stats.perMinute()).toLong())
                    .put("percent", 46)
                    .put("time", 1)
                    .toString(),
            )
            .commit()
        Keep.server = "http://127.0.0.1:9"
        Keep.user = "reader"
        Keep.access = "a"
        Keep.refresh = "b"
    }

    fun state(
        signedIn: Boolean = true,
        asking: Boolean = false,
        away: Boolean = false,
    ) = HomeState.now(signedIn, asking, away)

    /** Writes down what was asked instead of doing it. */
    class Asked : Doors {
        val list = ArrayList<String>()

        override fun read(book: Long, aloud: Boolean) {
            list += if (aloud) "aloud $book" else "read $book"
        }

        override fun findOnline(b: BookItem) {
            list += "online ${b.id}"
        }

        override fun covers(b: BookItem) {
            list += "covers ${b.id}"
        }

        override fun sendFile(b: BookItem) {
            list += "send ${b.id}"
        }

        override fun shortcut(b: BookItem) {
            list += "shortcut ${b.id}"
        }

        override fun showInFiles(b: BookItem) {
            list += "in files ${b.id}"
        }

        override fun sendToServer(b: BookItem) {
            list += "to server ${b.id}"
        }

        override fun share(b: BookItem) {
            list += "share ${b.id}"
        }

        override fun deleteFile(b: BookItem) {
            list += "delete ${b.id}"
        }

        override fun files() {
            list += "files"
        }

        override fun signIn() {
            list += "sign in"
        }

        override fun options() {
            list += "options"
        }

        override fun settings(page: io.github.wotevu.bookcradle.config.Page, line: String?) {
            list += "settings ${page.name}" + (line?.let { " $it" } ?: "")
        }

        override fun about() {
            list += "about"
        }

        override fun search() {
            list += "search"
        }

        override fun shelf(group: String, sort: Int?, library: String) {
            list += "shelf $group" + (sort?.let { " by $it" } ?: "")
        }

        override fun exit() {
            list += "exit"
        }
    }

    /**
     * Home as it stands in the frame. Its sky lies behind the clock of the phone, so it begins at
     * the upper edge.
     */
    @Composable
    fun Home(state: HomeState, doors: Doors = Asked(), sheet: Sheet? = null) =
        Box(Modifier.fillMaxSize().background(Look.colors.bg)) {
            HomeScreen(state, doors, {}, {}, {}, {})
            if (sheet != null) {
                Box(Modifier.fillMaxSize().background(Look.colors.scrim))
                SheetFrame(Modifier.align(Alignment.BottomCenter)) {
                    SheetContent(
                        sheet,
                        state,
                        SheetActions(
                            androidx.lifecycle.viewmodel.compose.viewModel<ShellViewModel>(),
                            doors,
                        ),
                        doors,
                    )
                }
            }
        }

    /** Two pictures side by side, for the eye. */
    fun beside(a: Bitmap, b: Bitmap): Bitmap =
        Bitmap.createBitmap(
                a.width + b.width + 24,
                maxOf(a.height, b.height),
                Bitmap.Config.ARGB_8888,
            )
            .also {
                val c = Canvas(it)
                c.drawBitmap(a, 0f, 0f, null)
                c.drawBitmap(b, a.width + 24f, 0f, null)
            }
}
