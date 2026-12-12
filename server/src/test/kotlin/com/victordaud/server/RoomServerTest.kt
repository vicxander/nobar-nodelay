package com.victordaud.server

import com.victordaud.shared.protocol.ClientMessage
import com.victordaud.shared.protocol.EventBody
import com.victordaud.shared.protocol.ProtocolJson
import com.victordaud.shared.protocol.ServerMessage
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** End-to-end: real Ktor server and real WebSocket clients, in memory (no network port). */
class RoomServerTest {
    private suspend fun DefaultClientWebSocketSession.sendMessage(message: ClientMessage) =
        send(Frame.Text(ProtocolJson.encodeToString(ClientMessage.serializer(), message)))

    /** Reads until a message of type [T] arrives, skipping others (e.g. member updates). */
    private suspend inline fun <reified T : ServerMessage> DefaultClientWebSocketSession.receiveOf(): T {
        while (true) {
            val frame = incoming.receive() as Frame.Text
            val message = ProtocolJson.decodeFromString(ServerMessage.serializer(), frame.readText())
            if (message is T) return message
        }
    }

    private fun ApplicationTestBuilder.wsClient() = createClient { install(WebSockets) }

    @Test
    fun healthCheck() = testApplication {
        application { roomServer() }
        assertEquals("ok", client.get("/health").bodyAsText())
    }

    @Test
    fun pingIsAnsweredWithServerTime() = testApplication {
        application { roomServer() }
        val ws = wsClient().webSocketSession("/ws")
        ws.sendMessage(ClientMessage.Join("room", "Ana"))
        ws.receiveOf<ServerMessage.Joined>()
        ws.sendMessage(ClientMessage.Ping(clientSendMs = 123))
        val pong = ws.receiveOf<ServerMessage.Pong>()
        assertEquals(123, pong.clientSendMs)
    }

    @Test
    fun postsAreRelayedToEveryMemberWithTheAuthorsName() = testApplication {
        application { roomServer() }
        val ana = wsClient().webSocketSession("/ws")
        ana.sendMessage(ClientMessage.Join("party", "Ana"))
        ana.receiveOf<ServerMessage.Joined>()
        val budi = wsClient().webSocketSession("/ws")
        budi.sendMessage(ClientMessage.Join("party", "Budi"))
        assertEquals(2, budi.receiveOf<ServerMessage.Joined>().members.size)

        ana.sendMessage(ClientMessage.Post(mediaTimeMs = 5_000, body = EventBody.Reaction("⚽")))
        val event = budi.receiveOf<ServerMessage.Event>().event
        assertEquals("Ana", event.authorName)
        assertEquals(5_000, event.mediaTimeMs)
    }

    @Test
    fun firstMessageMustBeJoin() = testApplication {
        application { roomServer() }
        val ws = wsClient().webSocketSession("/ws")
        ws.sendMessage(ClientMessage.Ping(1))
        assertIs<ServerMessage.Error>(ws.receiveOf<ServerMessage.Error>())
    }
}
