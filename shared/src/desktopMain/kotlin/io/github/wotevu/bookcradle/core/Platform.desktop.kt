package io.github.wotevu.bookcradle.core

import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.okhttp.OkHttp

internal actual fun engine(): HttpClientEngineFactory<*> = OkHttp

internal actual fun log(what: String, e: Throwable) {
    System.err.println(what)
    e.printStackTrace()
}
