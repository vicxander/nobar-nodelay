package com.victordaud.shared.net

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.plugins.websocket.WebSockets

/** Each platform picks its own HTTP engine: OkHttp on Android/JVM, NSURLSession on iOS. */
internal expect fun httpEngine(): HttpClientEngineFactory<*>

/** The HttpClient the room connection uses: same configuration on every platform. */
fun createHttpClient(): HttpClient = HttpClient(httpEngine()) {
    install(WebSockets) {
        // Protocol-level pings so a dead connection (phone switched networks) is noticed.
        pingIntervalMillis = PING_INTERVAL_MS
    }
}

private const val PING_INTERVAL_MS = 15_000L
