package com.victordaud.shared.qoe

/**
 * Turns raw player events into Quality-of-Experience numbers.
 *
 * These are the metrics a streaming platform watches per session:
 * - startup time: from "play" to the first rendered frame;
 * - rebuffers: stalls after playback had started, and the rebuffer ratio
 *   (stalled time / (playing time + stalled time));
 * - bitrate switches and the current rendition;
 * - dropped video frames.
 *
 * Callers pass a timestamp with every event, so this class never reads a clock and is fully
 * deterministic in tests. It is not thread-safe: feed it from one thread (the main thread on Android).
 */
class QoeAccumulator {
    private var requestedAtMs: Long? = null
    private var startupMs: Long? = null
    private var playingSinceMs: Long? = null
    private var playingTotalMs = 0L
    private var stallSinceMs: Long? = null
    private var stallTotalMs = 0L
    private var rebufferCount = 0
    private var bitrateSwitches = 0
    private var currentBitrate: Int? = null
    private var currentHeight: Int? = null
    private var droppedFrames = 0

    /** A new stream started loading: resets everything. */
    fun onPlaybackRequested(atMs: Long) {
        reset()
        requestedAtMs = atMs
    }

    fun onFirstFrameRendered(atMs: Long) {
        val requested = requestedAtMs ?: return
        if (startupMs == null) startupMs = atMs - requested
    }

    fun onPlayingChanged(isPlaying: Boolean, atMs: Long) {
        if (isPlaying) {
            if (playingSinceMs == null) playingSinceMs = atMs
        } else {
            playingSinceMs?.let { playingTotalMs += atMs - it }
            playingSinceMs = null
        }
    }

    /** Buffering before the first frame is startup, not a rebuffer, so it's ignored here. */
    fun onBufferingChanged(isBuffering: Boolean, atMs: Long) {
        if (startupMs == null) return
        if (isBuffering) {
            if (stallSinceMs == null) {
                stallSinceMs = atMs
                rebufferCount++
            }
        } else {
            stallSinceMs?.let { stallTotalMs += atMs - it }
            stallSinceMs = null
        }
    }

    fun onVideoFormatChanged(bitrate: Int?, height: Int?) {
        if (currentBitrate != null && bitrate != currentBitrate) bitrateSwitches++
        currentBitrate = bitrate
        currentHeight = height
    }

    /** No video track any more (audio-only stream, or the player was reset): not an ABR switch. */
    fun onVideoTrackGone() {
        currentBitrate = null
        currentHeight = null
    }

    fun onDroppedFrames(count: Int) {
        droppedFrames += count
    }

    /** The metrics as of [nowMs], counting playing/stall intervals that are still running. */
    fun snapshot(nowMs: Long): QoeSnapshot {
        val playing = playingTotalMs + (playingSinceMs?.let { nowMs - it } ?: 0)
        val stalled = stallTotalMs + (stallSinceMs?.let { nowMs - it } ?: 0)
        val watched = playing + stalled
        return QoeSnapshot(
            startupMs = startupMs,
            rebufferCount = rebufferCount,
            rebufferMs = stalled,
            rebufferRatio = if (watched > 0) stalled.toDouble() / watched else 0.0,
            bitrateSwitches = bitrateSwitches,
            videoBitrate = currentBitrate,
            videoHeight = currentHeight,
            droppedFrames = droppedFrames
        )
    }

    private fun reset() {
        requestedAtMs = null
        startupMs = null
        playingSinceMs = null
        playingTotalMs = 0
        stallSinceMs = null
        stallTotalMs = 0
        rebufferCount = 0
        bitrateSwitches = 0
        currentBitrate = null
        currentHeight = null
        droppedFrames = 0
    }
}

data class QoeSnapshot(
    val startupMs: Long? = null,
    val rebufferCount: Int = 0,
    val rebufferMs: Long = 0,
    val rebufferRatio: Double = 0.0,
    val bitrateSwitches: Int = 0,
    val videoBitrate: Int? = null,
    val videoHeight: Int? = null,
    val droppedFrames: Int = 0
)

/** Where the shared UI reads QoE from; implemented on Android by the player's analytics listener. */
fun interface QoeSource {
    fun current(): QoeSnapshot
}
