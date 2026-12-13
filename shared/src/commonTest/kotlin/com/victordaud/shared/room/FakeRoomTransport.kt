package com.victordaud.shared.room

import com.victordaud.shared.protocol.ClientMessage
import com.victordaud.shared.protocol.ServerMessage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/** An in-memory server connection: tests push [ServerMessage]s and inspect what the client [sent]. */
class FakeRoomTransport : RoomTransport {
    val sent = mutableListOf<ClientMessage>()
    private val toClient = Channel<ServerMessage>(Channel.UNLIMITED)
    var failWith: Exception? = null
    var closed = false

    override suspend fun connect(url: String): RoomConnection {
        failWith?.let { throw it }
        return object : RoomConnection {
            override val incoming: Flow<ServerMessage> = toClient.receiveAsFlow()

            override suspend fun send(message: ClientMessage) {
                sent += message
            }

            override suspend fun close() {
                closed = true
                toClient.close()
            }
        }
    }

    fun serverSends(message: ServerMessage) {
        toClient.trySend(message)
    }

    fun serverCloses() {
        toClient.close()
    }
}
