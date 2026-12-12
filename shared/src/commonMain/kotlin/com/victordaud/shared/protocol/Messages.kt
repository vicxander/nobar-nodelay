package com.victordaud.shared.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * The WebSocket protocol between the app and the room server. Both sides compile this same file
 * (the app through androidMain, the server through jvmMain), so they can never disagree on it.
 *
 * Each message is JSON with a "type" field naming the subclass, for example:
 *   {"type":"ping","clientSendMs":1733990000123}
 */

/** Messages the app sends to the server. */
@Serializable
sealed interface ClientMessage {
    /** Must be the first message. The first member to join a room sets its target live offset. */
    @Serializable
    @SerialName("join")
    data class Join(
        val roomId: String,
        val name: String,
        val targetLiveOffsetMs: Long = DEFAULT_TARGET_LIVE_OFFSET_MS
    ) : ClientMessage

    /** Clock sync request; the server answers with [ServerMessage.Pong]. */
    @Serializable
    @SerialName("ping")
    data class Ping(val clientSendMs: Long) : ClientMessage

    /** How far this member is from the room's target, shown to everyone in the stats overlay. */
    @Serializable
    @SerialName("drift")
    data class DriftReport(val driftMs: Long, val liveOffsetMs: Long) : ClientMessage

    /** A reaction or chat message, stamped with the stream position it belongs to. */
    @Serializable
    @SerialName("post")
    data class Post(val mediaTimeMs: Long, val body: EventBody) : ClientMessage
}

/** Messages the server sends to the app. */
@Serializable
sealed interface ServerMessage {
    @Serializable
    @SerialName("joined")
    data class Joined(
        val roomId: String,
        val memberId: String,
        val targetLiveOffsetMs: Long,
        val members: List<Member>
    ) : ServerMessage

    /** Echoes the client's send time and adds the server's clock reading. */
    @Serializable
    @SerialName("pong")
    data class Pong(val clientSendMs: Long, val serverMs: Long) : ServerMessage

    @Serializable
    @SerialName("members")
    data class Members(val members: List<Member>) : ServerMessage

    @Serializable
    @SerialName("event")
    data class Event(val event: TimelineEvent) : ServerMessage

    @Serializable
    @SerialName("error")
    data class Error(val message: String) : ServerMessage
}

@Serializable
data class Member(
    val id: String,
    val name: String,
    /** Distance from the room's target position: positive = behind, negative = ahead. */
    val driftMs: Long? = null,
    val liveOffsetMs: Long? = null
)

/** A reaction or chat message pinned to a point on the stream timeline. */
@Serializable
data class TimelineEvent(
    val id: String,
    val authorId: String,
    val authorName: String,
    /** The stream position (wall-clock time of the frame, for live streams) it belongs to. */
    val mediaTimeMs: Long,
    val body: EventBody
)

@Serializable
sealed interface EventBody {
    @Serializable
    @SerialName("reaction")
    data class Reaction(val emoji: String) : EventBody

    @Serializable
    @SerialName("chat")
    data class Chat(val text: String) : EventBody
}

/** 4 s behind live: enough for LL-HLS to play smoothly, low enough for live sports. */
const val DEFAULT_TARGET_LIVE_OFFSET_MS: Long = 4_000

/** The one Json configuration both sides use. */
val ProtocolJson: Json =
    Json {
        classDiscriminator = "type"
        ignoreUnknownKeys = true // An older app can still talk to a newer server.
        encodeDefaults = true
    }
