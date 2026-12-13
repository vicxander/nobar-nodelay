package com.victordaud.nobarnodelay.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLivePlaybackSpeedControl
import androidx.media3.exoplayer.LivePlaybackSpeedControl
import com.victordaud.shared.sync.DriftController
import com.victordaud.shared.sync.DriftSample
import com.victordaud.shared.sync.SyncHub

/**
 * ExoPlayer's hook for live-stream speed adjustment, replaced so every phone in a room aims at the
 * same position instead of each one at "its own" offset from live.
 *
 * ExoPlayer calls [getAdjustedPlaybackSpeed] on its playback thread while a live stream plays,
 * passing how far behind live the current frame is and how much is buffered. That is exactly the
 * input [DriftController] needs.
 *
 * ExoPlayer measures the live offset with the *device* clock:
 *   `liveOffset = deviceNow - frameWallClockTime` (the frame's time comes from the HLS
 *   EXT-X-PROGRAM-DATE-TIME tag, or DASH availabilityStartTime).
 * Device clocks disagree by up to seconds, so we convert to the *server* clock, which all members
 * share: `serverNow = deviceNow + clockOffset`, so `serverLiveOffset = liveOffset + clockOffset`.
 * Then every phone compares itself to the same target and they converge on the same frame.
 *
 * One catch: for DASH streams with a UTCTiming element ExoPlayer already corrects its clock against
 * the stream server, so its "now" is not the device clock. [playerClockCorrectionMs] (player clock -
 * device clock, measured on the main thread by LiveSyncCoordinator) is subtracted to undo that.
 *
 * Without a room (no sync reference) we behave exactly like ExoPlayer's default.
 */
@OptIn(UnstableApi::class)
class SyncLivePlaybackSpeedControl(
    private val syncHub: SyncHub,
    private val driftController: DriftController = DriftController(),
    private val elapsedRealtimeMs: () -> Long,
    private val fallback: LivePlaybackSpeedControl = DefaultLivePlaybackSpeedControl.Builder().build(),
    private val updateIntervalMs: Long = DEFAULT_UPDATE_INTERVAL_MS
) : LivePlaybackSpeedControl {
    // Only touched on ExoPlayer's playback thread, so no synchronization is needed.
    private var lastUpdateMs = C.TIME_UNSET
    private var currentSpeed = 1f

    /**
     * Player clock - device clock. Written on the main thread, read on the playback thread:
     * `@Volatile` makes every write immediately visible to the other thread (like Java's volatile).
     */
    @Volatile
    var playerClockCorrectionMs: Long = 0

    override fun setLiveConfiguration(liveConfiguration: MediaItem.LiveConfiguration) =
        fallback.setLiveConfiguration(liveConfiguration)

    override fun setTargetLiveOffsetOverrideUs(liveOffsetUs: Long) =
        fallback.setTargetLiveOffsetOverrideUs(liveOffsetUs)

    override fun notifyRebuffer() = fallback.notifyRebuffer()

    override fun getAdjustedPlaybackSpeed(liveOffsetUs: Long, bufferedDurationUs: Long): Float {
        // `?:` (elvis): no room reference -> behave like stock ExoPlayer.
        val reference =
            syncHub.reference.value ?: return fallback.getAdjustedPlaybackSpeed(liveOffsetUs, bufferedDurationUs)

        val now = elapsedRealtimeMs()
        if (lastUpdateMs != C.TIME_UNSET && now - lastUpdateMs < updateIntervalMs) return currentSpeed
        lastUpdateMs = now

        val serverLiveOffsetMs = liveOffsetUs / US_PER_MS - playerClockCorrectionMs + reference.clockOffsetMs
        val errorMs = serverLiveOffsetMs - reference.targetLiveOffsetMs
        currentSpeed =
            when (val correction = driftController.correctionFor(errorMs, bufferedDurationUs / US_PER_MS)) {
                is DriftController.Correction.Speed -> correction.speed
                // Big jumps are done by LiveSyncCoordinator on the main thread; keep normal speed meanwhile.
                is DriftController.Correction.Seek -> 1f
            }
        syncHub.publishDrift(DriftSample(serverLiveOffsetMs, errorMs, currentSpeed))
        return currentSpeed
    }

    /**
     * Where ExoPlayer aims when it (re)joins the live edge. In a room, the room target converted to
     * the device clock, so a seek to the default position lands close to everyone else.
     */
    override fun getTargetLiveOffsetUs(): Long {
        val reference = syncHub.reference.value ?: return fallback.getTargetLiveOffsetUs()
        return (reference.targetLiveOffsetMs - reference.clockOffsetMs + playerClockCorrectionMs) * US_PER_MS
    }

    private companion object {
        const val US_PER_MS = 1_000L
        const val DEFAULT_UPDATE_INTERVAL_MS = 250L
    }
}
