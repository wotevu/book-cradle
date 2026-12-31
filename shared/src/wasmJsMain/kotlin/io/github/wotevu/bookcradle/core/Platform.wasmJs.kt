package io.github.wotevu.bookcradle.core

import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.js.Js
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import okio.FileSystem
import okio.fakefilesystem.FakeFileSystem
import org.khronos.webgl.Int8Array
import org.khronos.webgl.toInt8Array

internal actual fun engine(): HttpClientEngineFactory<*> = Js

internal actual val beside: CoroutineDispatcher = Dispatchers.Default

/** A browser does not say why a request failed. */
internal actual fun distrusted(e: Throwable) = false

internal actual fun log(what: String, e: Throwable) = println("$what: ${e.stackTraceToString()}")

actual val disk: FileSystem = FakeFileSystem()

private external class TextDecoder(encoding: String) : JsAny {
    fun decode(data: Int8Array): String
}

internal actual fun decode(b: ByteArray, encoding: String): String? =
    try {
        TextDecoder(encoding).decode(b.toInt8Array())
    } catch (_: Throwable) {
        null
    }

internal actual fun inflate(data: ByteArray, size: Int): ByteArray = Inflate(data, size).all()

internal actual fun deflate(data: ByteArray): ByteArray? = null

internal actual fun languageOf(code: String): String? = null
