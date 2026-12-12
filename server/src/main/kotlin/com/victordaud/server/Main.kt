package com.victordaud.server

import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.webSocket
import kotlin.time.Duration.Companion.seconds

/** Starts the room server. `PORT` sets the port (default 8080). */
fun main() {
    val port = System.getenv("PORT")?.toIntOrNull() ?: DEFAULT_PORT
    embeddedServer(CIO, port = port, host = "0.0.0.0") { roomServer() }.start(wait = true)
}

/**
 * The whole server as an `Application` extension function, so tests can start exactly the same
 * setup with `testApplication { application { roomServer() } }`.
 */
fun Application.roomServer(rooms: RoomRegistry = RoomRegistry()) {
    install(CallLogging)
    install(WebSockets) {
        // WebSocket-level pings keep idle connections alive through proxies such as Caddy.
        pingPeriod = 15.seconds
    }
    routing {
        get("/health") { call.respondText("ok") }
        webSocket("/ws") { RoomSession(this, rooms).run() }
    }
}

private const val DEFAULT_PORT = 8080
