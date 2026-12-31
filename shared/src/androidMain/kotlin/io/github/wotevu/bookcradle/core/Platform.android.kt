package io.github.wotevu.bookcradle.core

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.engine.okhttp.OkHttpConfig
import okhttp3.Dispatcher

/**
 * More requests at once than the usual five, so that nothing waits behind a page full of covers.
 */
internal actual fun engine(): HttpClientEngineFactory<*> =
    object : HttpClientEngineFactory<OkHttpConfig> {
        override fun create(block: OkHttpConfig.() -> Unit): HttpClientEngine = OkHttp.create {
            config { dispatcher(Dispatcher().apply { maxRequestsPerHost = 20 }) }
            block()
        }
    }

internal actual fun log(what: String, e: Throwable) {
    android.util.Log.e("BookCradle", what, e)
}
