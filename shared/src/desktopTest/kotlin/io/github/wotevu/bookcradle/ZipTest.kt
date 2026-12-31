package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.BadZip
import io.github.wotevu.bookcradle.core.Inflate
import io.github.wotevu.bookcradle.core.Zip
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

class ZipTest {
    private val files: FileSystem = FakeFileSystem()
    private val path = "/a.zip".toPath()
    private val words = List(4000) { "word${it % 97} " }.joinToString("").encodeToByteArray()
    private val noise = Random(7).nextBytes(70_000)

    private fun packed(data: ByteArray, level: Int, strategy: Int) =
        ByteArrayOutputStream()
            .also { out ->
                val d = Deflater(level, true).apply { setStrategy(strategy) }
                DeflaterOutputStream(out, d).use { it.write(data) }
            }
            .toByteArray()

    /** Stored, with fixed codes and with codes of its own, short, long and hard to pack. */
    @Test
    fun unpacksWhatOthersPacked() {
        for (data in
            listOf(ByteArray(0), byteArrayOf(5), words, noise, ByteArray(100_000))) for (level in
            listOf(0, 1, 6, 9)) for (strategy in
            listOf(Deflater.DEFAULT_STRATEGY, Deflater.HUFFMAN_ONLY, Deflater.FILTERED)) {
            val p = packed(data, level, strategy)
            assertContentEquals(data, Inflate(p, data.size).all())
            // The size a zip names can be wrong.
            assertContentEquals(data, Inflate(p, 3).all())
        }
    }

    @Test
    fun damagedDataIsAnErrorAndNotACrash() {
        val p = packed(words, 9, Deflater.DEFAULT_STRATEGY)
        assertFailsWith<BadZip> { Inflate(p.copyOf(p.size / 2), words.size).all() }
        val r = Random(3)
        repeat(400) {
            val broken =
                p.copyOf().also { b -> repeat(4) { b[r.nextInt(b.size)] = r.nextInt().toByte() } }
            try {
                Inflate(broken, words.size).all()
            } catch (_: BadZip) {}
        }
    }

    private fun zip(vararg entries: Pair<String, ByteArray>, comment: String = "") =
        ByteArrayOutputStream()
            .also { out ->
                ZipOutputStream(out).use { z ->
                    if (comment.isNotEmpty()) z.setComment(comment)
                    for ((n, b) in entries) {
                        z.putNextEntry(ZipEntry(n))
                        z.write(b)
                        z.closeEntry()
                    }
                }
            }
            .toByteArray()

    private fun open(b: ByteArray): Zip {
        files.write(path) { write(b) }
        return Zip(files, path)
    }

    @Test
    fun readsFilesByName() {
        val z = open(zip("mimetype" to byteArrayOf(1), "t/" to ByteArray(0), "t/é.txt" to words))
        assertEquals(mapOf("mimetype" to 1L, "t/é.txt" to words.size.toLong()), z.sizes)
        assertContentEquals(words, z.read("t/é.txt"))
        assertNull(z.read("t/none"))
        z.close()
    }

    @Test
    fun aCommentOrSomethingInFrontDoesNotMatter() {
        val b = zip("a" to words, comment = "PK ".repeat(5000))
        open(b).let {
            assertContentEquals(words, it.read("a"))
            it.close()
        }
        open(ByteArray(500) { 'x'.code.toByte() } + b).let {
            assertContentEquals(words, it.read("a"))
            it.close()
        }
    }

    @Test
    fun whatIsNoZipIsSaidToBeNone() {
        for (b in
            listOf(
                ByteArray(0),
                "<html>".encodeToByteArray(),
                noise,
                zip("a" to words).copyOf(300),
            )) assertFailsWith<BadZip> { open(b) }
    }
}
