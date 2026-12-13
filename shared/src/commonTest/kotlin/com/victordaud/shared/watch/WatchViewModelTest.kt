package com.victordaud.shared.watch

import com.victordaud.shared.player.StreamSource
import com.victordaud.shared.protocol.ClientMessage
import com.victordaud.shared.protocol.EventBody
import com.victordaud.shared.protocol.Member
import com.victordaud.shared.protocol.ServerMessage
import com.victordaud.shared.protocol.TimelineEvent
import com.victordaud.shared.qoe.QoeSnapshot
import com.victordaud.shared.room.FakeRoomTransport
import com.victordaud.shared.room.RoomClient
import com.victordaud.shared.sync.SyncHub
import com.victordaud.shared.time.EpochClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class WatchViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val player = FakePlayerController()
    private val transport = FakeRoomTransport()
    private val hub = SyncHub()
    private val params = WatchParams("ws://test", "room", "Vic", StreamSource("https://example/live.m3u8"))

    private fun TestScope.viewModel(): WatchViewModel<FakePlayerController> {
        val clock = EpochClock { testScheduler.currentTime }
        val room = RoomClient(transport, hub, clock, backgroundScope)
        // backgroundScope is cancelled when the test body ends, which stops the ViewModel's ticker.
        return WatchViewModel(params, player, room, {
            QoeSnapshot(startupMs = 900)
        }, hub, clock, scope = backgroundScope)
    }

    private fun TestScope.joinRoom() {
        transport.serverSends(ServerMessage.Joined("room", "me", 4_000, listOf(Member("me", "Vic"))))
        runCurrent()
    }

    @Test
    fun connectsLoadsAndShowsActivePlayer() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        assertEquals(params.stream, player.loaded)
        assertIs<PlayerUi.Active>(vm.uiState.value.player)
    }

    @Test
    fun staysConnectingUntilThePlayerIsReady() = runTest(dispatcher) {
        player.connectResult = CompletableDeferred()
        val vm = viewModel()
        runCurrent()
        assertEquals(PlayerUi.Connecting, vm.uiState.value.player)
    }

    @Test
    fun reactionIsShownOnlyWhenOurPlayerReachesItsPosition() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        joinRoom()
        player.mediaTime = 9_000
        transport.serverSends(
            ServerMessage.Event(
                TimelineEvent("r1", "ana", "Ana", mediaTimeMs = 10_000, body = EventBody.Reaction("⚽"))
            )
        )
        advanceTimeBy(200)
        assertTrue(vm.uiState.value.reactions.isEmpty(), "not yet: we are 1 s behind the moment")

        player.mediaTime = 10_050
        advanceTimeBy(200)
        assertEquals(listOf("⚽"), vm.uiState.value.reactions.map { it.emoji })

        advanceTimeBy(5_000)
        assertTrue(vm.uiState.value.reactions.isEmpty(), "reactions fade out")
    }

    @Test
    fun chatIsStampedWithOurPositionAndShownWhenReached() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        joinRoom()
        player.mediaTime = 42_000
        vm.onEvent(WatchEvent.SendChat("  what a save  "))
        runCurrent()
        assertTrue(ClientMessage.Post(42_000, EventBody.Chat("what a save")) in transport.sent)

        transport.serverSends(
            ServerMessage.Event(TimelineEvent("c1", "me", "Vic", 42_000, EventBody.Chat("what a save")))
        )
        advanceTimeBy(200)
        val line = vm.uiState.value.chat.single()
        assertTrue(line.isMine)
    }

    @Test
    fun blankChatIsNotSent() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        joinRoom()
        vm.onEvent(WatchEvent.SendChat("   "))
        runCurrent()
        assertTrue(transport.sent.none { it is ClientMessage.Post })
    }

    @Test
    fun qualityFloorFollowsSyncReference() = runTest(dispatcher) {
        viewModel()
        runCurrent()
        joinRoom()
        val ping = transport.sent.filterIsInstance<ClientMessage.Ping>().first()
        transport.serverSends(ServerMessage.Pong(ping.clientSendMs, 1_000))
        runCurrent()
        assertTrue(player.qualityFloor)
    }

    @Test
    fun statsOverlayShowsQoeOnlyWhenOpen() = runTest(dispatcher) {
        val vm = viewModel()
        advanceTimeBy(200)
        assertEquals(null, vm.uiState.value.qoe)
        vm.onEvent(WatchEvent.ToggleStats)
        advanceTimeBy(200)
        assertEquals(900, vm.uiState.value.qoe?.startupMs)
    }

    @Test
    fun togglePlayPause() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.onEvent(WatchEvent.TogglePlayPause)
        runCurrent()
        assertEquals(false, (vm.uiState.value.player as PlayerUi.Active).playWhenReady)
    }
}
