package io.github.wotevu.bookcradle

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.look.BookCradleTheme
import io.github.wotevu.bookcradle.look.DayNight
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.reader.ReaderActivity
import io.github.wotevu.bookcradle.shell.Colours
import io.github.wotevu.bookcradle.shell.ColoursState
import io.github.wotevu.bookcradle.shell.ColoursViewModel
import io.github.wotevu.bookcradle.shell.Sheet
import io.github.wotevu.bookcradle.time.minusDays
import io.github.wotevu.bookcradle.time.now
import io.github.wotevu.bookcradle.ui.Screen
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Home without a server, the page with the colours, and other screens in different themes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h780dp-xxhdpi")
class ColoursPicturesTest {
    @get:Rule val screen = createAndroidComposeRule<ComponentActivity>()
    private val app
        get() = RuntimeEnvironment.getApplication()

    @Before
    fun before() {
        Shown.library()
        S.chaptersAtNew.set(false)
    }

    @After
    fun after() {
        Covers.source = null
        Session.open = null
        Keep.forget()
    }

    private fun settle() {
        repeat(25) {
            screen.waitForIdle()
            Thread.sleep(30)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    /**
     * Taken the way HomePicturesTest does it, and a second time after a slow finger has moved the
     * page [up].
     */
    private fun picture(name: String, up: Int = 0, content: @Composable () -> Unit) {
        screen.setContent {
            BookCradleTheme { Box(Modifier.fillMaxSize().background(Look.colors.bg)) { content() } }
        }
        take(name)
        if (up > 0) {
            val d = screen.density.density
            screen.onRoot().performTouchInput {
                val slop = viewConfiguration.touchSlop
                swipe(
                    Offset(width * .01f, height * .85f),
                    Offset(width * .01f, height * .85f - up * d - slop),
                    4000,
                )
            }
            take("$name-lower")
        }
    }

    private fun take(name: String) {
        settle()
        screen.onRoot().captureToImage()
        Thread.sleep(300)
        settle()
        Made.save(screen.onRoot().captureToImage().asAndroidBitmap(), "app-$name")
    }

    private fun colours(name: String) {
        val vm = ColoursViewModel()
        picture("colors-$name", up = 800) {
            Box(Modifier.padding(top = 30.dp)) { Colours(ColoursState.now(), vm, {}, {}) }
        }
    }

    @Test fun coloursNight() = colours("night")

    @Test
    fun coloursPaper() {
        DayNight.choose(AppThemes.paper)
        colours("paper")
    }

    @Test
    fun coloursOnElectronicPaper() {
        S.eink.set(true)
        colours("eink")
    }

    /** Files of the phone and one stored book of a server that nobody is signed in to. */
    private suspend fun alone() {
        @Suppress("DEPRECATION")
        val root = File(android.os.Environment.getExternalStorageDirectory(), "Download")
        val ids =
            listOf(
                    "Moonlit Ledger" to 7,
                    "Paper Dragons" to 9,
                    "Thirteen Bells" to 12,
                    "Salt and Starlight" to 4,
                )
                .mapIndexed { i, (n, k) ->
                    Files.book(
                            MadeEpub.write(
                                File(root, "$n.epub"),
                                MadeEpub.novel(n) + ("img/cover.png" to Made.picture(k)),
                            )
                        )
                        .id
                        .also {
                            Files.moved(it, listOf(93f, 12f, 25f, 46f)[i])
                            Thread.sleep(3)
                        }
                }
        runBlocking { Copies.open() }
        Db.write {}
        val b = Library.find(102)!!
        val api = Api(Keep.server)
        val epub = MadeEpub.zip(MadeEpub.novel(b.title) + ("img/cover.png" to Made.picture(2)))
        val s =
            mockwebserver3.MockWebServer().apply {
                enqueue(
                    mockwebserver3.MockResponse.Builder().body(okio.Buffer().write(epub)).build()
                )
                start()
            }
        Copies.fetch(Api(s.url("/").toString()), b, kept = true)
        s.close()
        api.hashCode()
        Keep.forget()
        Library.clear()
        S.noServer.set(true)
        S.lastBook.set(ids.last())
        val today = Shown.EVENING.date
        Stats.clear()
        Stats.add(ids.last(), 38 * 60, 30000, 46f, today)
        Stats.add(ids.last(), 45 * 60, 30000, 40f, today.minusDays(1))
    }

    private fun home() = Shown.state(signedIn = false)

    @Test
    fun homeAlone() =
        runBlocking<Unit> {
            alone()
            val s = home()
            picture("home-no-server", up = 480) { Shown.Home(s) }
        }

    @Test
    fun homeAlonePaper() =
        runBlocking<Unit> {
            alone()
            DayNight.choose(AppThemes.paper)
            val s = home()
            picture("home-no-server-paper", up = 480) { Shown.Home(s) }
        }

    @Test
    fun homeAlonePaperScreen() =
        runBlocking<Unit> {
            alone()
            S.eink.set(true)
            val s = home()
            picture("home-no-server-eink") { Shown.Home(s) }
        }

    @Test
    fun homeAloneEmpty() {
        Keep.forget()
        Library.clear()
        S.lastBook.set(0)
        S.noServer.set(true)
        val s = home()
        picture("home-no-server-empty") { Shown.Home(s) }
    }

    @Test
    fun homeNotChosen() {
        Keep.forget()
        Library.clear()
        S.lastBook.set(0)
        val s = home()
        picture("home-not-chosen") { Shown.Home(s) }
    }

    @Test
    fun holdFile() =
        runBlocking<Unit> {
            alone()
            val s = home()
            picture("hold-file") { Shown.Home(s, sheet = Sheet.Hold(s.last!!)) }
        }

    // ---- Old screens

    private fun shot(a: Screen, name: String) {
        repeat(3) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400)) }
        val v = a.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        Made.save(b, "app-$name")
    }

    @Test
    fun theReaderInTheColoursOfTheApp() {
        for (t in listOf(AppThemes.night, AppThemes.plum, AppThemes.paper)) {
            DayNight.choose(t)
            Session.open = Session(Library.find(Shown.OPEN)!!, Made.contents, Made.source)
            val r =
                Robolectric.buildActivity(
                    ReaderActivity::class.java,
                    Intent(app, ReaderActivity::class.java).putExtra("book", Shown.OPEN),
                )
            val a = r.setup().get()
            a.act(Act.CHAPTERS)
            shot(a, "chapters-${t.id}")
            a.popAll()
            a.act(Act.MENU)
            shot(a, "reader-menu-${t.id}")
            r.pause().stop().destroy()
        }
    }
}
