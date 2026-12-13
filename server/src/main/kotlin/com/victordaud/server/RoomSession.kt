package com.victordaud.server

import com.victordaud.shared.protocol.ClientMessage
import com.victordaud.shared.protocol.Member
import com.victordaud.shared.protocol.ProtocolJson
import com.victordaud.shared.protocol.ServerMessage
import com.victordaud.shared.protocol.TimelineEvent
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import java.util.UUID
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException

/**
 * One WebSocket connection. The first message must be [ClientMessage.Join]; after that the
 * connection belongs to exactly one room until it closes.
 *
 * Outgoing messages go through a bounded [Channel]: the room never waits on a slow phone. If a
 * phone falls more than [OUTBOX_CAPACITY] messages behind, old ones are dropped. That's fine
 * because member lists and pongs are superseded by newer ones anyway.
 */
class RoomSession(
    private val socket: DefaultWebSocketSession,
    private val rooms: RoomRegistry,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val outbox = Channel<ServerMessage>(OUTBOX_CAPACITY, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    suspend fun run() = coroutineScope {
        launch {
            for (message in outbox) {
                socket.send(Frame.Text(encode(message)))
            }
        }
        val join = receiveJoin()
        if (join == null) {
            outbox.trySend(ServerMessage.Error("First message must be a join"))
            outbox.close()
            return@coroutineScope
        }
        val memberId = UUID.randomUUID().toString()
        val member = Member(memberId, join.name.take(MAX_NAME).ifBlank { "Guest" })
        val room = rooms.getOrCreate(join.roomId.take(MAX_ROOM_ID), join.targetLiveOffsetMs)
        outbox.trySend(room.join(member, Outbox { outbox.trySend(it) }))
        try {
            for (frame in socket.incoming) {
                val message = (frame as? Frame.Text)?.let { decode(it.readText()) } ?: continue
                handle(message, room, member)
            }
        } finally {
            rooms.removeIfEmpty(room, room.leave(memberId))
            outbox.close()
        }
    }

    private suspend fun handle(message: ClientMessage, room: Room, member: Member) {
        when (message) {
            is ClientMessage.Ping -> outbox.trySend(ServerMessage.Pong(message.clientSendMs, serverMs = now()))
            is ClientMessage.DriftReport -> room.updateDrift(member.id, message.driftMs, message.liveOffsetMs)
            is ClientMessage.Post ->
                room.broadcast(
                    ServerMessage.Event(
                        TimelineEvent(
                            UUID.randomUUID().toString(),
                            member.id,
                            member.name,
                            message.mediaTimeMs,
                            message.body.sanitized()
                        )
                    )
                )
            is ClientMessage.Join -> outbox.trySend(ServerMessage.Error("Already joined"))
        }
    }

    private suspend fun receiveJoin(): ClientMessage.Join? = try {
        val frame = socket.incoming.receive() as? Frame.Text
        frame?.let { decode(it.readText()) } as? ClientMessage.Join
    } catch (_: ClosedReceiveChannelException) {
        null
    }

    private fun decode(text: String): ClientMessage? = try {
        ProtocolJson.decodeFromString(ClientMessage.serializer(), text)
    } catch (_: SerializationException) {
        null // Ignore malformed messages instead of dropping the connection.
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun encode(message: ServerMessage) = ProtocolJson.encodeToString(ServerMessage.serializer(), message)

    private companion object {
        const val OUTBOX_CAPACITY = 64
        const val MAX_NAME = 24
        const val MAX_ROOM_ID = 32
    }
}
