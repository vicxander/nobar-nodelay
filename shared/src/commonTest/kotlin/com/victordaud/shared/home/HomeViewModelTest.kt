package com.victordaud.shared.home

import com.victordaud.shared.player.StreamSource
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeViewModelTest {
    private val presets =
        listOf(
            StreamPreset("Dev", "local", StreamSource("http://127.0.0.1:8888/live/index.m3u8")),
            StreamPreset("Custom", "any URL", null)
        )

    private fun vm() = HomeViewModel(presets, "ws://127.0.0.1:8080/ws", Random(1))

    @Test
    fun startsWithARoomCodeButCannotJoinWithoutAName() {
        val vm = vm()
        assertEquals(6, vm.uiState.value.roomCode.length)
        assertNull(vm.uiState.value.joinTarget)
    }

    @Test
    fun joinTargetIsBuiltFromTheForm() {
        val vm = vm()
        vm.onEvent(HomeEvent.NameChanged("  Vic "))
        vm.onEvent(HomeEvent.RoomCodeChanged("ab-c 12"))
        val target = assertNotNull(vm.uiState.value.joinTarget)
        assertEquals("Vic", target.name)
        assertEquals("ABC12", target.roomId)
        assertEquals(presets[0].source, target.stream)
    }

    @Test
    fun customPresetNeedsAValidUrl() {
        val vm = vm()
        vm.onEvent(HomeEvent.NameChanged("Vic"))
        vm.onEvent(HomeEvent.PresetSelected(1))
        assertNull(vm.uiState.value.joinTarget)
        vm.onEvent(HomeEvent.CustomUrlChanged("https://example.com/live.m3u8"))
        assertEquals("https://example.com/live.m3u8", vm.uiState.value.joinTarget?.stream?.url)
    }

    @Test
    fun serverMustBeAWebSocketUrl() {
        val vm = vm()
        vm.onEvent(HomeEvent.NameChanged("Vic"))
        vm.onEvent(HomeEvent.ServerUrlChanged("http://nope"))
        assertNull(vm.uiState.value.joinTarget)
    }

    @Test
    fun newRoomCodeAvoidsAmbiguousCharacters() {
        val vm = vm()
        repeat(20) {
            vm.onEvent(HomeEvent.NewRoomCode)
            assertTrue(vm.uiState.value.roomCode.none { it in "01OI" })
        }
    }
}
