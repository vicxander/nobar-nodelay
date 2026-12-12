package com.victordaud.shared.sync

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the player needs from the room to stay in sync, and what it reports back.
 *
 * The room connection and the player run in different places (a coroutine and ExoPlayer's
 * playback thread), so instead of knowing about each other they share this hub:
 * - the RoomClient publishes [reference] (clock offset + target) whenever its estimate changes;
 * - the player's speed control reads it, corrects playback, and publishes [drift];
 * - the RoomClient reports [drift] to the server so everyone can see it.
 *
 * MutableStateFlow is thread-safe, so both sides can read and write without locks.
 */
class SyncHub {
    private val _reference = MutableStateFlow<SyncReference?>(null)
    val reference: StateFlow<SyncReference?> = _reference.asStateFlow()

    private val _drift = MutableStateFlow<DriftSample?>(null)
    val drift: StateFlow<DriftSample?> = _drift.asStateFlow()

    fun publishReference(reference: SyncReference?) {
        _reference.value = reference
        if (reference == null) _drift.value = null
    }

    fun publishDrift(sample: DriftSample) {
        _drift.value = sample
    }
}

data class SyncReference(
    /** server clock - device clock. */
    val clockOffsetMs: Long,
    /** How far behind live (on the server's clock) every member should play. */
    val targetLiveOffsetMs: Long
)

data class DriftSample(
    /** How far behind live we are, measured on the server's clock. */
    val liveOffsetMs: Long,
    /** liveOffsetMs - target: positive = behind the room, negative = ahead. */
    val errorMs: Long,
    val playbackSpeed: Float
)
