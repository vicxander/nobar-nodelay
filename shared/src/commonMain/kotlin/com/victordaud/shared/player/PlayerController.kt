package com.victordaud.shared.player

import kotlinx.coroutines.flow.StateFlow

/**
 * What shared code needs from a video player. ExoPlayer stays in the Android layer behind this
 * interface, so the shared WatchViewModel (and its tests) never see Media3 types.
 */
interface PlayerController {
    val snapshot: StateFlow<PlayerSnapshot>

    /** Connects to the player. Suspends until ready; throws if it can't connect. */
    suspend fun connect()

    /** Starts [source] unless it is already the current stream (e.g. after rotation). */
    fun load(source: StreamSource)

    fun play()

    fun pause()

    /** Recovers from an error; for live streams, from the live edge. */
    fun retry()

    /**
     * The position of the frame on screen, in the same units on every device: for a live stream
     * with program date-time, the wall-clock time the frame was captured; otherwise the content
     * position. Reactions and chat are stamped with this. Null when nothing is loaded.
     */
    fun mediaTimeMs(): Long?

    /** While syncing, keep at least 480p instead of letting ABR drop lower (see the guide). */
    fun setSyncQualityFloor(enabled: Boolean)

    fun release()
}

data class PlayerSnapshot(
    val status: PlaybackStatus = PlaybackStatus.Idle,
    val playWhenReady: Boolean = false,
    val isLive: Boolean = false,
    val errorMessage: String? = null
)

enum class PlaybackStatus { Idle, Buffering, Ready, Ended }

/** A stream to play. [drm] is null for clear content. */
data class StreamSource(
    val url: String,
    val drm: DrmConfig? = null,
    /** Hint for the player's own live-offset logic; the room target overrides it while syncing. */
    val targetLiveOffsetMs: Long? = null
)

data class DrmConfig(
    /** Widevine license server URL. */
    val licenseUrl: String
)
