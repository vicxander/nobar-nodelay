package com.victordaud.shared.home

import androidx.lifecycle.ViewModel
import com.victordaud.shared.player.StreamSource
import com.victordaud.shared.watch.WatchParams
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A stream the user can pick on the home screen. A null [source] means "enter a URL". */
data class StreamPreset(val label: String, val description: String, val source: StreamSource?)

data class HomeUiState(
    val name: String = "",
    val roomCode: String = "",
    val serverUrl: String = "",
    val presets: List<StreamPreset> = emptyList(),
    val selectedPreset: Int = 0,
    val customUrl: String = ""
) {
    /** Where "Join" goes, or null while the form is incomplete (the button is disabled). */
    val joinTarget: WatchParams?
        get() {
            val preset = presets.getOrNull(selectedPreset) ?: return null
            val source = preset.source ?: customUrl.trim().takeIf { it.startsWith("http") }?.let { StreamSource(it) }
            return when {
                source == null || name.isBlank() || roomCode.isBlank() -> null
                !serverUrl.startsWith("ws://") && !serverUrl.startsWith("wss://") -> null
                else -> WatchParams(serverUrl.trim(), roomCode.trim().uppercase(), name.trim(), source)
            }
        }
}

sealed interface HomeEvent {
    data class NameChanged(val value: String) : HomeEvent

    data class RoomCodeChanged(val value: String) : HomeEvent

    data class ServerUrlChanged(val value: String) : HomeEvent

    data class PresetSelected(val index: Int) : HomeEvent

    data class CustomUrlChanged(val value: String) : HomeEvent

    data object NewRoomCode : HomeEvent
}

class HomeViewModel(
    presets: List<StreamPreset>,
    defaultServerUrl: String,
    private val random: Random = Random.Default
) : ViewModel() {
    private val _uiState =
        MutableStateFlow(HomeUiState(serverUrl = defaultServerUrl, presets = presets, roomCode = newCode()))
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    fun onEvent(event: HomeEvent) {
        _uiState.update { state ->
            when (event) {
                is HomeEvent.NameChanged -> state.copy(name = event.value.take(MAX_NAME))
                is HomeEvent.RoomCodeChanged -> state.copy(
                    roomCode = event.value.filter {
                        it.isLetterOrDigit()
                    }.take(CODE_LENGTH).uppercase()
                )
                is HomeEvent.ServerUrlChanged -> state.copy(serverUrl = event.value)
                is HomeEvent.PresetSelected -> state.copy(selectedPreset = event.index)
                is HomeEvent.CustomUrlChanged -> state.copy(customUrl = event.value)
                HomeEvent.NewRoomCode -> state.copy(roomCode = newCode())
            }
        }
    }

    // No 0/O or 1/I: codes get read aloud to friends.
    private fun newCode(): String = (1..CODE_LENGTH).map {
        CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)]
    }.joinToString("")

    private companion object {
        const val CODE_LENGTH = 6
        const val MAX_NAME = 24
        const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    }
}
