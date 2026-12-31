package io.github.wotevu.bookcradle

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import io.github.wotevu.bookcradle.core.Db
import io.github.wotevu.bookcradle.core.ReadingMode
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Session
import io.github.wotevu.bookcradle.desktop.DesktopFolders
import io.github.wotevu.bookcradle.desktop.DesktopStage
import io.github.wotevu.bookcradle.desktop.openDesktop
import io.github.wotevu.bookcradle.stage.Backs
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Reading an invented book in the window of the app. */
class ReaderTest {
    private val home = Files.createTempDirectory("cradle").toFile()
    private val stage = DesktopStage({}) { null }
    private lateinit var w: AppWindow
    private lateinit var s: Session

    @BeforeTest
    fun before() {
        DesktopFolders.open(File(home, "files"), File(home, "cache"))
        openDesktop()
        S.noServer.set(true)
        S.welcomed.set(true)
        S.tipReader.set(false)
        S.chaptersAtNew.set(false)
        ReadingMode.now = ReadingMode.LEFT_TO_RIGHT
        ReadingMode.flip = 0
        runBlocking { MadeLibrary.put() }
        w = AppWindow(1100, 800, 1f) { CradleWindow(stage) }
        w.settle()
        s = MadeBook.session()
        Session.open = s
        onScreenThread { stage.read(s.book.id) }
        w.until { s.place != null }
        w.settle()
    }

    @AfterTest
    fun after() {
        w.close()
        Session.open = null
        runBlocking { Db.close() }
        home.deleteRecursively()
    }

    @Test
    fun menuAndPanels() {
        w.picture("reader-page")
        assertEquals(0, s.place!!.spine)
        // The right side turns the page, the middle opens the menu.
        w.click(1000f, 400f)
        w.until { s.place!!.letter > 0 }
        w.key(Key.PageUp)
        w.until { s.place!!.letter == 0 }
        w.settle()
        w.click(550f, 400f)
        w.picture("reader-menu")
        w.click(550f, 400f)
        w.settle()
        w.key(Key.DirectionRight)
        w.until { s.place!!.spine == 1 }
        // Back to Home; the book is closed.
        assertTrue(onScreenThread { Backs.back() })
        w.settle()
        w.picture("reader-left")
        assertNull(Session.open)
    }

    @Test
    fun theMouseSelects() {
        w.drag(Offset(300f, 100f), Offset(600f, 160f))
        w.picture("reader-selected")
        w.click(1000f, 700f)
        assertEquals(0, s.place!!.letter)
        w.wheel(Offset(500f, 400f), 1f)
        w.until { s.place!!.letter > 0 }
    }
}
