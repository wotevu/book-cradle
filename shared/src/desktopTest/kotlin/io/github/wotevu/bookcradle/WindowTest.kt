package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.desktop.DesktopFolders
import io.github.wotevu.bookcradle.desktop.openDesktop
import io.github.wotevu.bookcradle.stage.Backs
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** The whole app in a window that is drawn into a picture, with invented books. */
class WindowTest {
    private val home = Files.createTempDirectory("cradle").toFile()

    @BeforeTest
    fun open() {
        DesktopFolders.open(File(home, "files"), File(home, "cache"))
        openDesktop()
        S.noServer.set(true)
        S.welcomed.set(true)
        runBlocking { MadeLibrary.put() }
    }

    @AfterTest
    fun close() {
        runBlocking { Db.close() }
        home.deleteRecursively()
    }

    @Test
    fun homeAndSettings() {
        assertEquals(14, Library.books.size)
        val w = AppWindow(1100, 800, 1f)
        try {
            val home = w.picture("window-home")
            w.click(841f, 37f)
            val settings = w.picture("window-settings")
            assertFalse(home.contentEquals(settings))
            // Back leaves the settings, and there is nothing more to go back to.
            assertTrue(onScreenThread { Backs.back() })
            assertContentEquals(home, w.picture("window-home-again"))
            assertFalse(onScreenThread { Backs.back() })
        } finally {
            w.close()
        }
    }

    @Test
    fun narrow() {
        val w = AppWindow(824, 1830, 2f)
        w.picture("phone-home")
        w.close()
    }

    @Test
    fun introduction() {
        S.welcomed.set(false)
        S.noServer.set(false)
        val w = AppWindow(1100, 800, 1f)
        w.picture("window-welcome")
        w.click(550f, 764f)
        w.picture("window-welcome-books")
        assertTrue(onScreenThread { Backs.back() })
        w.close()
    }
}
