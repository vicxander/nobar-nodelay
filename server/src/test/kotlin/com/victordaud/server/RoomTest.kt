package com.victordaud.server

import com.victordaud.shared.protocol.EventBody
import com.victordaud.shared.protocol.Member
import com.victordaud.shared.protocol.ServerMessage
import com.victordaud.shared.protocol.TimelineEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class RoomTest {
    private class RecordingOutbox : Outbox {
        val received = mutableListOf<ServerMessage>()

        override fun offer(message: ServerMessage) {
            received += message
        }
    }

    @Test
    fun joinReturnsTheMemberListAndTellsOthers() = runTest {
        val room = Room("r", targetLiveOffsetMs = 4_000)
        val ana = RecordingOutbox()
        room.join(Member("a", "Ana"), ana)
        val joined = room.join(Member("b", "Budi"), RecordingOutbox())

        assertEquals(listOf("Ana", "Budi"), joined.members.map { it.name })
        assertEquals(4_000, joined.targetLiveOffsetMs)
        val update = ana.received.last() as ServerMessage.Members
        assertEquals(2, update.members.size)
    }

    @Test
    fun driftIsSharedWithEveryone() = runTest {
        val room = Room("r", 4_000)
        val ana = RecordingOutbox()
        room.join(Member("a", "Ana"), ana)
        room.join(Member("b", "Budi"), RecordingOutbox())
        room.updateDrift("b", driftMs = 85, liveOffsetMs = 4_085)

        val budi = (ana.received.last() as ServerMessage.Members).members.first { it.id == "b" }
        assertEquals(85, budi.driftMs)
    }

    @Test
    fun broadcastReachesTheAuthorToo() = runTest {
        val room = Room("r", 4_000)
        val ana = RecordingOutbox()
        room.join(Member("a", "Ana"), ana)
        val event = ServerMessage.Event(TimelineEvent("e", "a", "Ana", 1, EventBody.Reaction("🔥")))
        room.broadcast(event)
        assertEquals(event, ana.received.last())
    }

    @Test
    fun lastLeaveEmptiesTheRoom() = runTest {
        val registry = RoomRegistry()
        val room = registry.getOrCreate("r", 4_000)
        room.join(Member("a", "Ana"), RecordingOutbox())
        registry.removeIfEmpty(room, room.leave("a"))
        assertEquals(0, registry.count())
    }

    @Test
    fun firstMemberSetsTheTargetOffset() {
        val registry = RoomRegistry()
        registry.getOrCreate("r", 3_000)
        assertEquals(3_000, registry.getOrCreate("r", 9_000).targetLiveOffsetMs)
    }

    @Test
    fun longChatIsTruncated() {
        val body = EventBody.Chat("x".repeat(1_000)).sanitized() as EventBody.Chat
        assertTrue(body.text.length == 280)
    }
}
