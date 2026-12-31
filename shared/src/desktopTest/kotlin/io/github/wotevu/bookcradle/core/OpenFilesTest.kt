package io.github.wotevu.bookcradle.core

import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import okio.Path
import okio.Path.Companion.toOkioPath
import okio.buffer
import okio.use

/** An open file can be replaced and removed, on Windows as well as everywhere else. */
class OpenFilesTest {
    private val folder = Files.createTempDirectory("open-files").toOkioPath()

    @AfterTest fun after() = disk.deleteRecursively(folder)

    private fun file(name: String, text: String): Path =
        (folder / name).also { f -> disk.write<Unit>(f) { writeUtf8(text) } }

    private fun read(f: Path): String = disk.read(f) { readUtf8() }

    @Test
    fun anOpenFileIsReplaced() {
        val old = file("book", "the old edition")
        disk.openReadOnly(old).use { open ->
            disk.atomicMove(file("book.part", "the new one"), old)
            assertEquals("the new one", read(old))
            assertEquals("the old edition", open.text(), "whoever reads the old one goes on")
        }
        assertEquals("the new one", read(old))
        assertEquals(listOf("book"), disk.list(folder).map { it.name })
    }

    @Test
    fun aMoveThatFailsLeavesTheOldFile() {
        val old = file("book", "the old edition")
        disk.openReadOnly(old).use {
            assertFailsWith<okio.IOException> { disk.atomicMove(folder / "not there", old) }
        }
        assertEquals("the old edition", read(old))
        assertEquals(listOf("book"), disk.list(folder).map { it.name })
    }

    @Test
    fun anOpenFileIsRemovedAndItsNameIsFree() {
        val f = file("book", "the old edition")
        disk.openReadOnly(f).use { open ->
            f.delete()
            assertFalse(disk.exists(f))
            assertEquals("the old edition", open.text())
            file("book", "another")
            assertEquals("another", read(f))
        }
        assertTrue(disk.exists(f))
    }

    @Test
    fun aFolderWithAnOpenFileIsRemoved() {
        val inside = folder / "books"
        disk.createDirectories(inside)
        disk.write<Unit>(inside / "book") { writeUtf8("x") }
        disk.openReadOnly(inside / "book").use {
            disk.deleteRecursively(inside)
            assertFalse(disk.exists(inside))
        }
    }

    private fun okio.FileHandle.text(): String = source(0).buffer().use { it.readUtf8() }
}
