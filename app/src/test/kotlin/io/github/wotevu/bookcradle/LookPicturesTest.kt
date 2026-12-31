package io.github.wotevu.bookcradle

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.look.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Draws every part of the design system, in a dark and in a light theme, to
 * build/pictures/s2-part-*.png.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w760dp-h1000dp-420dpi")
class LookPicturesTest {
    @get:Rule val screen = createAndroidComposeRule<ComponentActivity>()

    @Before fun before() = Shown.library()

    @After
    fun after() {
        Covers.source = null
    }

    private val both = listOf(AppThemes.night, AppThemes.paper)

    private fun picture(name: String, content: @Composable ColumnScope.() -> Unit) {
        screen.setContent {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                for (t in both) BookCradleTheme(t.palette) {
                    Column(
                        Modifier.width(360.dp)
                            .testTag(t.id)
                            .background(Look.colors.bg)
                            .padding(16.dp),
                        Arrangement.spacedBy(12.dp),
                        content = content,
                    )
                }
            }
        }
        settle()
        // Covers fade in from the moment they are first drawn, see HomePicturesTest.
        for (t in both) screen.onNodeWithTag(t.id, useUnmergedTree = true).captureToImage()
        Thread.sleep(300)
        settle()
        val (a, b) =
            both.map {
                screen
                    .onNodeWithTag(it.id, useUnmergedTree = true)
                    .captureToImage()
                    .asAndroidBitmap()
            }
        assertFalse("both themes look the same", a.sameAs(b))
        Made.save(Shown.beside(a, b), "app-part-$name")
    }

    private fun settle() {
        repeat(25) {
            screen.waitForIdle()
            Thread.sleep(30)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun moons() =
        picture("moons") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (p in listOf(0f, .04f, .25f, .46f, .71f, .93f, 1f)) Moon(p, 38.dp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AppMark(148.dp)
                AppMark(42.dp)
            }
        }

    @Test
    fun covers() =
        picture("covers") {
            val b = Made.books()
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Cover(b[0], 100.dp, moon = .46f, onPhone = true, pinned = true)
                Cover(b[1], 100.dp, moon = 1f, dimmed = true, number = "2")
                Cover(b[2], 100.dp, here = true, number = "3.5", moon = .08f)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MissingCover(84.dp, "Book 7\nnot in your\nlibrary")
                Cover(b[3], 62.dp)
                Cover(b[4], 46.dp)
            }
        }

    @Test
    fun cloth() {
        // A book without a picture: the title on coloured cloth.
        Covers.source = { ByteArray(3) }
        picture("covers-cloth") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (b in Made.books().take(3)) Cover(b, 100.dp, moon = .46f)
            }
        }
    }

    @Test
    fun surfaces() =
        picture("surfaces") {
            NightBand(Modifier.padding(bottom = 10.dp)) {
                PageHead("Book Cradle") {
                    IconTap(Icons.search, "Search", {})
                    IconTap(Icons.tune, "Settings", {})
                }
                Column(Modifier.padding(start = EDGE, end = EDGE, bottom = 22.dp)) {
                    Text("A night sky", style = Look.type.open)
                    Text(
                        "The same in every theme",
                        color = Look.colors.soft,
                        style = Look.type.small,
                    )
                    Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(8.dp)) {
                        CradleButton("Continue", {}, Modifier.weight(1f), icon = Icons.play)
                        CradleButton(
                            "Read aloud",
                            {},
                            Modifier.weight(1f),
                            kind = ButtonKind.TONAL,
                            icon = Icons.voice,
                        )
                    }
                }
            }
            Tile {
                Text("A tile", style = Look.type.card)
                Text("with a quiet line", color = Look.colors.soft, style = Look.type.small)
                Hairline()
                Bar(.46f)
            }
            SectionHead("Next in your series", link = "Series")
            SectionHead("In reading order", note = "7 books")
            TopBar("Salt and Starlight", about = "Mira Holt", onBack = {}) {
                IconTap(Icons.share, "Share", {})
                IconTap(Icons.more, "More", {})
            }
        }

    @Test
    fun controls() =
        picture("controls") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CradleButton("Gold", {}, icon = Icons.play)
                CradleButton("Tonal", {}, kind = ButtonKind.TONAL)
                CradleButton("Outlined", {}, kind = ButtonKind.OUTLINED)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CradleButton("Small", {}, small = true)
                CradleButton(
                    "Edit details",
                    {},
                    kind = ButtonKind.TONAL,
                    small = true,
                    icon = Icons.edit,
                )
                CradleButton("Off", {}, small = true, enabled = false)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Chip("Favorites", icon = Icons.heart, count = 3)
                Chip("All", chosen = true)
                Chip("New shelf", icon = Icons.plus, outlined = true)
                Chip("Fantasy", small = true)
                Chip("Slow burn", small = true, outlined = true)
                Tag("NEW")
            }
            Words(
                listOf("All", "Series", "Authors", "Shelves"),
                "All",
                {},
                count = { if (it == "All") 209 else null },
            ) {
                it
            }
            Segments(
                listOf("Server", "On this phone", "Phone files"),
                "Server",
                {},
                icon = {
                    mapOf("Server" to Icons.server, "On this phone" to Icons.phone)[it]
                        ?: Icons.folder
                },
            ) {
                it
            }
            SearchField("", {}, "Search your books")
            SearchField("Harbor", {}, "Search your books")
            Field("Salt and Starlight", {}, "Title")
            Tile {
                SlideBar(.42f, {}, "Size")
                ListRow("Line spacing") { Stepper(10, {}, "Line spacing") }
                ListRow("Justify text") { Toggle(false, {}) }
                ListRow(
                    "Breaks long words at the end of a line",
                    about = "Breaks long words at the end of a line",
                ) {
                    Toggle(true, {})
                }
            }
            Row(Modifier.fillMaxWidth()) {
                IconAction(Icons.play, "Read", {}, Modifier.weight(1f), chosen = true)
                IconAction(Icons.voice, "Read aloud", {}, Modifier.weight(1f))
                Box(Modifier.weight(1f)) { Stars(4) }
                Stars(3, onRate = {})
            }
        }

    @Test
    fun listsAndSheet() =
        picture("sheet") {
            SheetFrame {
                ListRow(
                    "Book page",
                    icon = Icons.info,
                    about = "Details, the whole series, your reading, reviews",
                    warm = true,
                    onClick = {},
                ) {
                    Tag("NEW")
                }
                ListRow("Mark as finished", icon = Icons.check, onClick = {})
            }
        }

    @Test
    fun icons() {
        val all =
            Icons::class
                .java
                .declaredFields
                .filter { it.name.endsWith("\$delegate") }
                .associate {
                    it.isAccessible = true
                    it.name.removeSuffix("\$delegate") to
                        (it.get(null) as Lazy<*>).value as ImageVector
                }
        assertEquals(72, all.size)
        picture("icons") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for ((n, i) in all) Column(
                    Modifier.width(50.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(i, n, Modifier.size(26.dp))
                    Text(n, style = Look.type.tag, maxLines = 1)
                }
            }
        }
    }
}
