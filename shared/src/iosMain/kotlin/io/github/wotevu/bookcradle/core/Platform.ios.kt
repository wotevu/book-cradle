package io.github.wotevu.bookcradle.core

import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinHttpRequestException
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import okio.Buffer
import okio.Deflater
import okio.DeflaterSink
import okio.FileSystem
import okio.IOException
import okio.Inflater
import okio.InflaterSource
import okio.buffer
import okio.use
import platform.CoreFoundation.CFStringConvertEncodingToNSStringEncoding
import platform.CoreFoundation.CFStringConvertIANACharSetNameToEncoding
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.kCFStringEncodingInvalidId
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.create

internal actual fun engine(): HttpClientEngineFactory<*> = Darwin

internal actual val beside: CoroutineDispatcher = Dispatchers.IO

/** The codes from NSURLErrorClientCertificateRequired to NSURLErrorSecureConnectionFailed. */
internal actual fun distrusted(e: Throwable) =
    generateSequence(e) { it.cause }
        .any { it is DarwinHttpRequestException && it.origin.code in -1206L..-1200L }

internal actual fun log(what: String, e: Throwable) = println("$what: ${e.stackTraceToString()}")

actual val disk: FileSystem = FileSystem.SYSTEM

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
@Suppress("UNCHECKED_CAST")
internal actual fun decode(b: ByteArray, encoding: String): String? {
    if (b.isEmpty()) return ""
    val name = CFBridgingRetain(encoding) as CFStringRef?
    val known = CFStringConvertIANACharSetNameToEncoding(name)
    if (known == kCFStringEncodingInvalidId) return null
    val data = b.usePinned { NSData.create(bytes = it.addressOf(0), length = b.size.toULong()) }
    return NSString.create(data, CFStringConvertEncodingToNSStringEncoding(known)) as String?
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

internal actual fun languageOf(code: String): String? = null
