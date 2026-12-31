package io.github.wotevu.bookcradle

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import coil3.toBitmap
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.look.coverPicture
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Covers as they come from a server, here a made-up one on this machine. */
@RunWith(RobolectricTestRunner::class)
class CoversTest {
    private val app
        get() = RuntimeEnvironment.getApplication()

    private val server = MockWebServer()
    private val colours = ConcurrentHashMap<Long, Int>()
    private val asked = AtomicInteger()
    private val refreshes = AtomicInteger()
    @Volatile private var wanted = ""
    @Volatile private var broken: MockResponse? = null

    @Before
    fun start() {
        Keep.plain = true
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.url.encodedPath
                    if (path.endsWith("refresh")) {
                        refreshes.incrementAndGet()
                        Thread.sleep(100)
                        return MockResponse.Builder()
                            .body("""{"accessToken":"new","refreshToken":"r2"}""")
                            .build()
                    }
                    if (wanted.isNotEmpty() && request.headers["Authorization"] != "Bearer $wanted")
                        return MockResponse.Builder().code(401).build()
                    val id = path.split('/').let { it[it.size - 2] }.toLong()
                    asked.incrementAndGet()
                    return broken
                        ?: MockResponse.Builder()
                            .body(Buffer().write(picture(colours[id]!!)))
                            .build()
                }
            }
        server.start()
        Keep.server = "http://127.0.0.1:${server.port}"
        Keep.access = "old"
        Keep.refresh = "r1"
    }

    @After
    fun stop() {
        server.close()
        Keep.forget()
        Keep.server = ""
        Keep.plain = false
    }

    private fun picture(colour: Int) =
        ByteArrayOutputStream()
            .also { o ->
                Bitmap.createBitmap(30, 44, Bitmap.Config.ARGB_8888)
                    .apply { eraseColor(colour) }
                    .compress(Bitmap.CompressFormat.PNG, 100, o)
            }
            .toByteArray()

    private fun book(i: Int, stamp: String = "2026-01-01T10:00:00Z") =
        Made.book(i).let {
            it.getJSONObject("metadata").put("coverUpdatedOn", stamp)
            Book(it)
        }

    /** The colour of the cover as it is shown; null if there is none. */
    private fun colour(b: Book) = runBlocking {
        Covers.load(app, b)?.toBitmap()?.getPixel(15, 22)
    }

    private fun show(b: Book, colour: Int) = assertEquals(colour, colour(b))

    @Test
    fun aChangedCoverIsFetchedAgain() {
        colours[100] = Color.RED
        show(book(0), Color.RED)
        colours[100] = Color.BLUE
        // The same stamp: kept in memory, and on disk when memory has let go of it.
        show(book(0), Color.RED)
        Covers.loader.memoryCache!!.clear()
        show(book(0), Color.RED)
        assertEquals(1, asked.get())
        show(book(0, "2026-02-02T10:00:00Z"), Color.BLUE)
        assertEquals(2, asked.get())
    }

    @Test
    fun forgottenCoversAreFetchedAgain() {
        colours[100] = Color.RED
        show(book(0), Color.RED)
        colours[100] = Color.BLUE
        Covers.forget(book(0))
        show(book(0), Color.BLUE)
    }

    @Test
    fun coversRenewTheSignInOnce() =
        runBlocking<Unit> {
            wanted = "new"
            val all =
                List(5) { i ->
                    colours[100L + i] = Color.rgb(40 * i, 90, 200)
                    async(Dispatchers.IO) { colour(book(i)) }
                }
            assertEquals(List(5) { colours[100L + it] }, all.awaitAll())
            assertEquals(1, refreshes.get())
            assertEquals("new", Keep.access)
        }

    @Test
    fun whatCannotBeShownIsNotKept() {
        colours[100] = Color.RED
        for (bad in
            listOf(
                MockResponse.Builder().code(404).build(),
                MockResponse.Builder().body("not a picture").build(),
                MockResponse.Builder().build(),
            )) {
            broken = bad
            assertNull(colour(book(0)))
        }
        broken = null
        show(book(0), Color.RED)
    }

    @Test
    fun thePictureForAShortcut() =
        runBlocking<Unit> {
            val words =
                TextMeasurer(createFontFamilyResolver(app), Density(1f), LayoutDirection.Ltr)
            colours[100] = Color.RED
            val b = coverPicture(app, book(0), words).asAndroidBitmap()
            assertEquals(Color.RED, b.getPixel(15, 22))
            broken = MockResponse.Builder().code(404).build()
            // The cloth with the title.
            assertEquals(240, coverPicture(app, book(1), words).width)
        }
}
