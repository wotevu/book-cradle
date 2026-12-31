package io.github.wotevu.bookcradle.core

import io.ktor.client.engine.HttpClientEngineFactory
import kotlinx.coroutines.CoroutineDispatcher
import okio.FileSystem

/** How this system talks to the network. */
internal expect fun engine(): HttpClientEngineFactory<*>

/** Where slow work runs, which may block there. */
internal expect val beside: CoroutineDispatcher

/** Whether a connection failed because the server's certificate is not trusted. */
internal expect fun distrusted(e: Throwable): Boolean

/** Writes to the log of the system, for finding faults. */
internal expect fun log(what: String, e: Throwable)

/** The files of the device. In a browser there are none; there they last as long as the page. */
expect val disk: FileSystem

/** Text in an old encoding, by its name; null if this system does not know it. */
internal expect fun decode(b: ByteArray, encoding: String): String?

/** Unpacks "deflate" data. [size] is what the zip says it will be. */
internal expect fun inflate(data: ByteArray, size: Int): ByteArray

/** Packs data for [inflate]; null if this system cannot. */
internal expect fun deflate(data: ByteArray): ByteArray?

/** The English name of a language by its code, if the system knows it. */
internal expect fun languageOf(code: String): String?
