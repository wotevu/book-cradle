package io.github.wotevu.bookcradle.core

import java.io.File
import java.nio.file.AccessDeniedException
import java.nio.file.FileSystems
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import okio.Buffer
import okio.Deflater
import okio.DeflaterSink
import okio.FileSystem
import okio.FileSystem.Companion.asOkioFileSystem
import okio.ForwardingFileSystem
import okio.IOException
import okio.Inflater
import okio.InflaterSource
import okio.Path
import okio.buffer
import okio.use

// What Android and the computers have in common: they run Java.

internal actual val beside: CoroutineDispatcher = Dispatchers.IO

internal actual fun distrusted(e: Throwable) =
    generateSequence(e) { it.cause }.any { it is javax.net.ssl.SSLException }

actual val disk: FileSystem =
    if (File.separatorChar == '\\') OpenFiles(FileSystems.getDefault().asOkioFileSystem())
    else FileSystem.SYSTEM

/**
 * For Windows: files opened this way can be replaced and removed meanwhile, as on every other
 * system. A new copy of a book may arrive while the old one is being read.
 */
private class OpenFiles(files: FileSystem) : ForwardingFileSystem(files) {
    override fun atomicMove(source: Path, target: Path) =
        try {
            super.atomicMove(source, target)
        } catch (e: AccessDeniedException) {
            // Windows does not write over an open file, but lets it be moved out of the way.
            if (!exists(target)) throw e
            val aside = target.parent!! / "${target.name}.old"
            super.atomicMove(target, aside)
            try {
                super.atomicMove(source, target)
            } catch (e: IOException) {
                super.atomicMove(aside, target)
                throw e
            }
            delete(aside)
        }
}

internal actual fun decode(b: ByteArray, encoding: String): String? =
    try {
        String(b, charset(encoding))
    } catch (_: IllegalArgumentException) {
        null
    }

internal actual fun inflate(data: ByteArray, size: Int): ByteArray =
    try {
        InflaterSource(Buffer().apply { write(data) }, Inflater(true)).buffer().use {
            it.readByteArray()
        }
    } catch (e: IOException) {
        throw BadZip("The packed data is damaged", e)
    }

internal actual fun deflate(data: ByteArray): ByteArray? {
    val out = Buffer()
    DeflaterSink(out, Deflater(9, true)).buffer().use { it.write(data) }
    return out.readByteArray()
}

internal actual fun languageOf(code: String): String? =
    Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).takeIf {
        it.isNotEmpty() && !it.equals(code, true)
    }
