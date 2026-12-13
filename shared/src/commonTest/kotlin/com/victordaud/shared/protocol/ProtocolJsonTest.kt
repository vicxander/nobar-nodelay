package com.victordaud.shared.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProtocolJsonTest {
    @Test
    fun clientMessagesUseTheTypeDiscriminator() {
        val json = ProtocolJson.encodeToString(ClientMessage.serializer(), ClientMessage.Ping(42))
        assertEquals("""{"type":"ping","clientSendMs":42}""", json)
    }

    @Test
    fun nestedBodiesRoundTrip() {
        val message: ServerMessage =
            ServerMessage.Event(TimelineEvent("e1", "m1", "Ana", 123, EventBody.Chat("gg")))
        val json = ProtocolJson.encodeToString(ServerMessage.serializer(), message)
        assertTrue(""""type":"chat"""" in json)
        assertEquals(message, ProtocolJson.decodeFromString(ServerMessage.serializer(), json))
    }

    @Test
    fun unknownFieldsAreIgnored() {
        val json = """{"type":"pong","clientSendMs":1,"serverMs":2,"addedLater":true}"""
        assertEquals(ServerMessage.Pong(1, 2), ProtocolJson.decodeFromString(ServerMessage.serializer(), json))
    }
}
