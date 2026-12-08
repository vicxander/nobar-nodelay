package com.victordaud.nobarnodelay.player

import com.victordaud.nobarnodelay.playback.PlayerConnector
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {
    // viewModelScope runs on Dispatchers.Main, which doesn't exist in a JVM unit test.
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `without a stream URL it shows an error and never connects`() {
        var connectCalls = 0
        val viewModel =
            PlayerViewModel(
                connector = PlayerConnector { error("connect() #${++connectCalls} should not be called") },
                streamUrl = ""
            )

        assertEquals(PlayerUiState.Error(PlayerViewModel.NO_STREAM_MESSAGE), viewModel.uiState.value)
        assertEquals(0, connectCalls)
    }

    @Test
    fun `stays Connecting until the controller connects`() {
        val neverConnects = CompletableDeferred<Nothing>()
        val viewModel =
            PlayerViewModel(connector = { neverConnects.await() }, streamUrl = "http://host/live.m3u8")

        assertEquals(PlayerUiState.Connecting, viewModel.uiState.value)
    }

    @Test
    fun `a failed connection shows an error, and Retry connects again`() {
        var connectCalls = 0
        val viewModel =
            PlayerViewModel(
                connector = {
                    connectCalls++
                    error("service unavailable")
                },
                streamUrl = "http://host/live.m3u8"
            )

        val state = viewModel.uiState.value
        assertIs<PlayerUiState.Error>(state) // Smart cast: after this line `state` is a PlayerUiState.Error.
        assertTrue("service unavailable" in state.message)

        viewModel.onEvent(PlayerEvent.Retry)

        assertEquals(2, connectCalls)
    }
}
