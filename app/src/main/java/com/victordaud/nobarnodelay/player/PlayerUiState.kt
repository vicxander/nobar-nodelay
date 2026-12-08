package com.victordaud.nobarnodelay.player

import androidx.media3.common.Player

/**
 * Everything the player screen needs to draw itself, as one immutable value.
 *
 * A `sealed interface` lists every possible state in this file, so a `when` over it must handle all
 * of them, and the compiler flags any screen code that forgets one when a new state is added.
 * Java 17+ sealed interfaces are similar, but Kotlin's `when` makes the exhaustiveness check the
 * normal way of using them.
 */
sealed interface PlayerUiState {
    /** Waiting for the MediaController to connect to PlaybackService. */
    data object Connecting : PlayerUiState

    data class Connected(
        /** True when the user wants playback (the button shows "Pause"), even while buffering. */
        val playWhenReady: Boolean,
        val isBuffering: Boolean
    ) : PlayerUiState

    data class Error(val message: String) : PlayerUiState
}

/** Things the screen can ask the ViewModel to do (unidirectional data flow: events up, state down). */
sealed interface PlayerEvent {
    data object TogglePlayPause : PlayerEvent

    data object Retry : PlayerEvent
}

/**
 * Maps the player's state to [PlayerUiState]. It takes plain values rather than a [Player], so it
 * is a pure function that unit tests can call without a real player.
 */
internal fun playerUiState(
    playbackState: @Player.State Int,
    playWhenReady: Boolean,
    errorMessage: String?
): PlayerUiState = if (errorMessage != null) {
    PlayerUiState.Error(errorMessage)
} else {
    PlayerUiState.Connected(
        playWhenReady = playWhenReady,
        isBuffering = playbackState == Player.STATE_BUFFERING
    )
}
