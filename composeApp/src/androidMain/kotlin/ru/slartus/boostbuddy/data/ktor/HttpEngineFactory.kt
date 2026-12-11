package ru.slartus.boostbuddy.data.ktor

import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.okhttp.OkHttp

internal actual class HttpEngineFactory actual constructor() {
    actual fun createEngine(isDebug: Boolean): HttpClientEngineFactory<HttpClientEngineConfig> = OkHttp
}
