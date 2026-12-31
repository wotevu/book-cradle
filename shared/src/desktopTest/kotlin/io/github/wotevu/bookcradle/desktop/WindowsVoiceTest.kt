package io.github.wotevu.bookcradle.desktop

import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.reader.SystemVoice
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue

/** The voices of Windows without their sound; there is nothing to test on other systems. */
class WindowsVoiceTest {
    private val told = LinkedBlockingQueue<String>()
    private val heard =
        object : SystemVoice.Heard {
            override fun started(id: String) {
                told += "started $id"
            }

            override fun finished(id: String) {
                told += "finished $id"
            }

            override fun failed(id: String) {
                told += "failed $id"
            }
        }
    private val voice = WindowsVoice(heard, silent = true)
    private val toScreen = Work.toScreen

    init {
        Work.toScreen = { it() }
    }

    @AfterTest
    fun after() {
        voice.rest()
        Work.toScreen = toScreen
    }

    private fun next(seconds: Long = 20) = told.poll(seconds, TimeUnit.SECONDS)

    @Test
    fun tellsWhatIsSpoken() {
        assumeTrue(System.getProperty("os.name").startsWith("Windows"))
        voice.tune(2f, 1.2f, "", 50)
        voice.say("“Did you see that?” Mira asked & laughed.", "1:0", true)
        voice.say("Yes.", "1:1", false)
        assertEquals("started 1:0", next())
        assertEquals("finished 1:0", next())
        assertEquals("started 1:1", next())
        assertEquals("finished 1:1", next())
        // What was cancelled is neither finished nor failed.
        voice.say("The lamps along the harbor went out one by one. ".repeat(40), "2:0", true)
        assertEquals("started 2:0", next())
        voice.say("Next.", "3:0", true)
        assertEquals("started 3:0", next())
        assertEquals("finished 3:0", next())
        assertNull(next(1))
        assertTrue(runBlocking { voice.voices() }.isNotEmpty())
        // It starts again after it was put to rest.
        voice.rest()
        voice.say("Again.", "4:0", true)
        assertEquals("started 4:0", next())
    }
}
