package com.victordaud.nobarnodelay.playback

import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import com.victordaud.shared.qoe.QoeAccumulator
import com.victordaud.shared.qoe.QoeSnapshot
import com.victordaud.shared.qoe.QoeSource

/**
 * Collects Quality-of-Experience metrics from ExoPlayer's [AnalyticsListener] and turns them into a
 * [QoeSnapshot] for the stats overlay. The counting logic is in the shared [QoeAccumulator];
 * this class only translates ExoPlayer callbacks.
 *
 * AnalyticsListener callbacks arrive on the main thread, where the ViewModel also reads
 * [current], so the accumulator is only ever used from one thread.
 */
@OptIn(UnstableApi::class)
class QoeTracker :
    AnalyticsListener,
    QoeSource {
    private val accumulator = QoeAccumulator()

    override fun current(): QoeSnapshot = accumulator.snapshot(SystemClock.elapsedRealtime())

    override fun onMediaItemTransition(eventTime: AnalyticsListener.EventTime, mediaItem: MediaItem?, reason: Int) {
        accumulator.onPlaybackRequested(eventTime.realtimeMs)
    }

    override fun onRenderedFirstFrame(eventTime: AnalyticsListener.EventTime, output: Any, renderTimeMs: Long) {
        accumulator.onFirstFrameRendered(eventTime.realtimeMs)
    }

    override fun onIsPlayingChanged(eventTime: AnalyticsListener.EventTime, isPlaying: Boolean) {
        accumulator.onPlayingChanged(isPlaying, eventTime.realtimeMs)
    }

    override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
        accumulator.onBufferingChanged(state == Player.STATE_BUFFERING, eventTime.realtimeMs)
    }

    /** The rendition actually being decoded changed: an ABR up- or down-switch. */
    override fun onVideoInputFormatChanged(
        eventTime: AnalyticsListener.EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?
    ) {
        val bitrate = format.bitrate.takeIf { it != Format.NO_VALUE }
        val height = format.height.takeIf { it != Format.NO_VALUE }
        Log.i(TAG, "Video quality: ${height ?: "?"}p @ ${bitrate?.let { it / BITS_PER_KBIT } ?: "?"} kbps")
        accumulator.onVideoFormatChanged(bitrate, height)
    }

    /** The video renderer was turned off (audio-only stream, or reset after an error). */
    override fun onVideoDisabled(eventTime: AnalyticsListener.EventTime, decoderCounters: DecoderCounters) {
        accumulator.onVideoTrackGone()
    }

    override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
        accumulator.onDroppedFrames(droppedFrames)
    }

    private companion object {
        const val TAG = "QoE"
        const val BITS_PER_KBIT = 1_000
    }
}
