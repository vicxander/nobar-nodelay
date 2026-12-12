package com.victordaud.shared.room

import com.victordaud.shared.protocol.ClientMessage
import com.victordaud.shared.protocol.ProtocolJson
import com.victordaud.shared.protocol.ServerMessage
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Opens a connection to the room server. An interface so [RoomClient] can be tested with an
 * in-memory fake instead of a real WebSocket.
 */
fun interface RoomTransport {
    suspend fun connect(url: String): RoomConnection
}

interface RoomConnection {
    /** Messages from the server; completes when the connection closes. Collect it only once. */
    val incoming: Flow<ServerMessage>

    suspend fun send(message: ClientMessage)

    suspend fun close()
}

/** The real transport: one Ktor WebSocket session per connection. */
class KtorRoomTransport(private val client: HttpClient) : RoomTransport {
    override suspend fun connect(url: String): RoomConnection {
        val session = client.webSocketSession(url)
        return object : RoomConnection {
            // A cold `flow { }` builder: the body runs when someone collects it.
            override val incoming: Flow<ServerMessage> =
                flow {
                    session.incoming.consumeEach { frame ->
                        if (frame is Frame.Text) {
                            emit(ProtocolJson.decodeFromString(ServerMessage.serializer(), frame.readText()))
                        }
                    }
                }

            override suspend fun send(message: ClientMessage) {
                session.send(Frame.Text(ProtocolJson.encodeToString(ClientMessage.serializer(), message)))
            }

            override suspend fun close() = session.close()
        }
    }
}
