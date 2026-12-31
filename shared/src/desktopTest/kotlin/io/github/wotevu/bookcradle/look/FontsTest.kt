package io.github.wotevu.bookcradle.look

import io.github.wotevu.bookcradle.core.Folders
import io.github.wotevu.bookcradle.readyToDraw
import io.github.wotevu.bookcradle.res.Res
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toPath

class FontsTest {
    init {
        readyToDraw()
    }

    @Test
    fun filesOfOnesOwnAreAddedListedAndRemoved() = runBlocking {
        Folders.files = Files.createTempDirectory("fonts").toString().toPath()
        val bytes = Res.readBytes("font/lora.ttf")
        assertEquals("Harbor", Fonts.add("Harbor.ttf", bytes))
        // Neither a damaged file nor another kind of file is taken, or replaces a good one.
        assertNull(Fonts.add("Harbor.ttf", "not a font".encodeToByteArray()))
        assertNull(Fonts.add("Harbor.txt", bytes))
        assertEquals(listOf("Harbor.ttf"), Fonts.own())
        assertEquals("Harbor", Fonts.names().last())
        assertNotNull(Fonts.removable("Harbor"))
        assertNull(Fonts.removable("Lora"))
        Fonts.remove("Harbor")
        assertEquals(emptyList(), Fonts.own())
    }
}
