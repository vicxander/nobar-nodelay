package com.victordaud.nobarnodelay.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import com.victordaud.shared.sync.SyncHub
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The main-thread half of live sync (the speed control is the playback-thread half). It:
 *
 * 1. Measures the player's clock correction whenever the timeline changes and passes it to
 *    [speedControl]. That value can only be read from the Timeline, which belongs to the main thread.
 * 2. Seeks when drift is too large for speed nudges. A phone that is seconds off (it just joined,
 *    or it stalled) would need minutes at 3% speed. Seeking isn't allowed from the playback thread,
 *    so the speed control only publishes the drift and this class does the jump.
 */
@OptIn(UnstableApi::class)
class LiveSyncCoordinator(
    private val player: Player,
    private val speedControl: SyncLivePlaybackSpeedControl,
    private val syncHub: SyncHub,
    private val elapsedRealtimeMs: () -> Long,
    private val deviceNowMs: () -> Long = System::currentTimeMillis,
    private val seekThresholdMs: Long = 2_000,
    /** After a seek, wait for the new position to be measured before seeking again. */
    private val cooldownMs: Long = 4_000
) {
    private var lastSeekMs = Long.MIN_VALUE / 2
    private var job: Job? = null
    private val window = Timeline.Window()

    private val listener =
        object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) = updateClockCorrection(timeline)
        }

    fun start(scope: CoroutineScope) {
        player.addListener(listener)
        job =
            scope.launch {
                syncHub.drift.collect { sample ->
                    if (sample == null || abs(sample.errorMs) < seekThresholdMs) return@collect
                    val now = elapsedRealtimeMs()
                    if (now - lastSeekMs < cooldownMs || !player.isCurrentMediaItemLive) return@collect
                    lastSeekMs = now
                    // errorMs > 0: we're behind, so move forward by that much (and vice versa).
                    player.seekTo(player.currentPosition + sample.errorMs)
                }
            }
    }

    fun stop() {
        player.removeListener(listener)
        job?.cancel()
        job = null
    }

    private fun updateClockCorrection(timeline: Timeline) {
        if (timeline.isEmpty) return
        timeline.getWindow(player.currentMediaItemIndex, window)
        speedControl.playerClockCorrectionMs =
            if (window.elapsedRealtimeEpochOffsetMs == C.TIME_UNSET) 0 else window.currentUnixTimeMs - deviceNowMs()
    }
}
