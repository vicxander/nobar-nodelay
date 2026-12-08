package com.victordaud.nobarnodelay.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.victordaud.nobarnodelay.playback.PlayerConnector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Connects to [com.victordaud.nobarnodelay.playback.PlaybackService] and turns player events into
 * [PlayerUiState].
 *
 * It holds a MediaController (a client of the player), never the ExoPlayer itself. Releasing it in
 * [onCleared] only disconnects; the service keeps playing in the background.
 */
class PlayerViewModel(private val connector: PlayerConnector, private val streamUrl: String) : ViewModel() {
    // The usual Kotlin pattern: a private mutable flow, exposed publicly as read-only.
    private val _uiState = MutableStateFlow<PlayerUiState>(PlayerUiState.Connecting)
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    // Kept out of PlayerUiState because a Player isn't a value: ContentFrame needs the live object
    // to draw video, and data class equality would be meaningless for it.
    private val _player = MutableStateFlow<Player?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()

    // An anonymous object implementing the interface (Java's `new Player.Listener() { ... }`).
    // onEvents fires once per batch of changes, so the UI state is updated once per batch.
    private val listener =
        object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                publishState(player)
            }
        }

    init {
        if (streamUrl.isBlank()) {
            _uiState.value = PlayerUiState.Error(NO_STREAM_MESSAGE)
        } else {
            connect()
        }
    }

    fun onEvent(event: PlayerEvent) {
        // `when` on a sealed type is exhaustive: adding a PlayerEvent breaks the build until it's handled here.
        when (event) {
            PlayerEvent.TogglePlayPause -> _player.value?.togglePlayPause()
            PlayerEvent.Retry -> retry()
        }
    }

    private fun connect() {
        _uiState.value = PlayerUiState.Connecting
        viewModelScope.launch {
            val player =
                try {
                    connector.connect()
                } catch (e: CancellationException) {
                    throw e // Never swallow cancellation: it's how the ViewModel stops this coroutine.
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: Exception
                ) {
                    _uiState.value = PlayerUiState.Error("Couldn't connect to the player: ${e.message}")
                    return@launch
                }
            player.addListener(listener)
            // After the Activity is recreated the service may already be playing: don't restart it.
            if (player.currentMediaItem == null) {
                player.setMediaItem(MediaItem.fromUri(streamUrl))
                player.prepare()
                player.play()
            }
            _player.value = player
            publishState(player)
        }
    }

    private fun retry() {
        val player = _player.value
        if (player == null) {
            connect()
            return
        }
        // For a live stream, retrying from the old position usually fails again
        // (BehindLiveWindowException), so jump to the live edge first.
        player.seekToDefaultPosition()
        player.prepare()
        player.play()
    }

    private fun publishState(player: Player) {
        _uiState.value =
            playerUiState(
                playbackState = player.playbackState,
                playWhenReady = player.playWhenReady,
                errorMessage = player.playerError?.let { "${it.errorCodeName}: ${it.message}" }
            )
    }

    // An extension function: called as `player.togglePlayPause()`, but it's private to this file
    // and doesn't modify Player. Java would need a static helper: togglePlayPause(player).
    private fun Player.togglePlayPause() {
        if (playWhenReady) pause() else play()
    }

    override fun onCleared() {
        _player.value?.run {
            removeListener(listener)
            release() // Disconnects this MediaController only; PlaybackService keeps playing.
        }
        _player.value = null
    }

    // Kotlin has no `static`; constants live in a companion object (or at file level).
    companion object {
        const val NO_STREAM_MESSAGE =
            "No stream configured. Set nobar.devStreamHost in local.properties and use a debug build."
    }
}
