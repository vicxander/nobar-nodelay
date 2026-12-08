package com.victordaud.nobarnodelay.player

import androidx.media3.common.Player
import kotlin.test.Test
import kotlin.test.assertEquals

class PlayerUiStateTest {
    @Test
    fun `an error wins over every other player state`() {
        val state = playerUiState(Player.STATE_READY, playWhenReady = true, errorMessage = "boom")

        assertEquals(PlayerUiState.Error("boom"), state)
    }

    @Test
    fun `buffering while the user wants playback shows the spinner and a pause button`() {
        val state = playerUiState(Player.STATE_BUFFERING, playWhenReady = true, errorMessage = null)

        assertEquals(PlayerUiState.Connected(playWhenReady = true, isBuffering = true), state)
    }

    @Test
    fun `ready and paused is not buffering`() {
        val state = playerUiState(Player.STATE_READY, playWhenReady = false, errorMessage = null)

        assertEquals(PlayerUiState.Connected(playWhenReady = false, isBuffering = false), state)
    }
}
