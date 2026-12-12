package com.victordaud.shared.room

import com.victordaud.shared.protocol.ClientMessage
import com.victordaud.shared.protocol.EventBody
import com.victordaud.shared.protocol.Member
import com.victordaud.shared.protocol.ServerMessage
import com.victordaud.shared.protocol.TimelineEvent
import com.victordaud.shared.sync.DriftSample
import com.victordaud.shared.sync.SyncHub
import com.victordaud.shared.sync.SyncReference
import com.victordaud.shared.time.EpochClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class RoomClientTest {
    private val transport = FakeRoomTransport()
    private val hub = SyncHub()

    // The fake clock reads the test scheduler's virtual time, so delay() and "now" agree.
    private fun TestScope.client() =
        RoomClient(transport, hub, EpochClock { testScheduler.currentTime }, backgroundScope)

    private val joined =
        ServerMessage.Joined("room", "me", targetLiveOffsetMs = 4_000, members = listOf(Member("me", "Vic")))

    @Test
    fun sendsJoinFirstAndBecomesJoined() = runTest {
        val client = client()
        client.join("ws://test", "room", "Vic", targetLiveOffsetMs = 3_000)
        runCurrent()
        assertEquals(ClientMessage.Join("room", "Vic", 3_000), transport.sent.first())

        transport.serverSends(joined)
        runCurrent()
        assertIs<RoomState.Joined>(client.state.value)
    }

    @Test
    fun pongPublishesClockReferenceToTheHub() = runTest {
        val client = client()
        client.join("ws://test", "room", "Vic")
        transport.serverSends(joined)
        runCurrent()
        val ping = transport.sent.filterIsInstance<ClientMessage.Ping>().first()

        advanceTimeBy(50) // 50 ms round trip
        transport.serverSends(ServerMessage.Pong(ping.clientSendMs, serverMs = ping.clientSendMs + 10_025))
        runCurrent()

        assertEquals(SyncReference(clockOffsetMs = 10_000, targetLiveOffsetMs = 4_000), hub.reference.value)
        assertEquals(50, (client.state.value as RoomState.Joined).rttMs)
    }

    @Test
    fun reportsDriftPeriodically() = runTest {
        val client = client()
        client.join("ws://test", "room", "Vic")
        transport.serverSends(joined)
        hub.publishDrift(DriftSample(liveOffsetMs = 4_120, errorMs = 120, playbackSpeed = 1.01f))
        advanceTimeBy(1_001)
        assertTrue(ClientMessage.DriftReport(120, 4_120) in transport.sent)
    }

    @Test
    fun relaysTimelineEvents() = runTest {
        val client = client()
        val event = TimelineEvent("e", "x", "Ana", 5_000, EventBody.Reaction("🔥"))
        val received = backgroundScope.launch { assertEquals(event, client.events.first()) }
        client.join("ws://test", "room", "Vic")
        transport.serverSends(joined)
        transport.serverSends(ServerMessage.Event(event))
        runCurrent()
        assertTrue(received.isCompleted)
    }

    @Test
    fun postIsSentOnlyWhenJoined() = runTest {
        val client = client()
        client.join("ws://test", "room", "Vic")
        runCurrent()
        client.post(EventBody.Chat("too early"), 1_000)
        transport.serverSends(joined)
        runCurrent()
        client.post(EventBody.Chat("hi"), 2_000)
        runCurrent()
        assertEquals(
            listOf(ClientMessage.Post(2_000, EventBody.Chat("hi"))),
            transport.sent.filterIsInstance<ClientMessage.Post>()
        )
    }

    @Test
    fun unreachableServerFails() = runTest {
        transport.failWith = IllegalStateException("refused")
        val client = client()
        client.join("ws://test", "room", "Vic")
        runCurrent()
        assertIs<RoomState.Failed>(client.state.value)
    }

    @Test
    fun serverCloseFailsAndClearsSyncReference() = runTest {
        val client = client()
        client.join("ws://test", "room", "Vic")
        transport.serverSends(joined)
        runCurrent()
        val ping = transport.sent.filterIsInstance<ClientMessage.Ping>().first()
        transport.serverSends(ServerMessage.Pong(ping.clientSendMs, 0))
        runCurrent()
        transport.serverCloses()
        runCurrent()
        assertIs<RoomState.Failed>(client.state.value)
        assertNull(hub.reference.value)
    }

    @Test
    fun leaveReturnsToIdle() = runTest {
        val client = client()
        client.join("ws://test", "room", "Vic")
        transport.serverSends(joined)
        runCurrent()
        client.leave()
        runCurrent()
        assertEquals(RoomState.Idle, client.state.value)
        assertTrue(transport.closed)
    }
}
