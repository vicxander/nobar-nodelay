package com.victordaud.nobarnodelay.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector

/**
 * Builds the app's ExoPlayer with tuning for synced live playback. Each choice is explained here
 * because the defaults are made for on-demand video, where latency doesn't matter.
 */
@OptIn(UnstableApi::class)
object PlayerFactory {
    fun create(context: Context, speedControl: SyncLivePlaybackSpeedControl): ExoPlayer = ExoPlayer
        .Builder(context)
        .setLoadControl(liveLoadControl())
        .setTrackSelector(trackSelector(context))
        .setLivePlaybackSpeedControl(speedControl)
        .setAudioAttributes(
            AudioAttributes
                .Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            // handleAudioFocus: pause for phone calls, duck for notifications.
            true
        ).setHandleAudioBecomingNoisy(true) // Pause when headphones are unplugged.
        .build()

    /**
     * How much to buffer. The defaults (50 s max, 2.5 s to start) suit VOD. For live we can never
     * buffer more than the distance to the live edge (about the 4 s target), so:
     * - start after 1 s instead of 2.5 s: faster startup and a quicker return after a stall;
     * - after a rebuffer, wait for 2 s so we don't stall again right away;
     * - keep the max small: buffering far ahead is impossible on live and wastes memory.
     */
    private fun liveLoadControl(): LoadControl = DefaultLoadControl
        .Builder()
        .setBufferDurationsMs(
            // minBufferMs =
            MIN_BUFFER_MS,
            // maxBufferMs =
            MAX_BUFFER_MS,
            // bufferForPlaybackMs =
            START_BUFFER_MS,
            // bufferForPlaybackAfterRebufferMs =
            REBUFFER_BUFFER_MS
        ).setPrioritizeTimeOverSizeThresholds(true)
        .build()

    /**
     * Adaptive bitrate (ABR) rules, on top of AdaptiveTrackSelection's bandwidth estimate:
     * - Switch **up** only with at least 5 s buffered (default 10 s). On live, ExoPlayer caps this
     *   at 75% of the distance to the live edge, so with a 4 s target it can still go up at all.
     * - Switch **down** immediately whenever less than 25 s is buffered (the default). On live
     *   that is always true, which is what we want: a short quality dip is barely noticed, but a
     *   stall breaks sync with the whole room.
     * - Use 70% of the measured bandwidth (default), leaving headroom on mobile networks.
     * While in a room there is also a 480p floor; see MediaControllerPlayer.setSyncQualityFloor.
     */
    private fun trackSelector(context: Context): DefaultTrackSelector = DefaultTrackSelector(
        context,
        AdaptiveTrackSelection.Factory(
            // minDurationForQualityIncreaseMs =
            QUALITY_INCREASE_MS,
            // maxDurationForQualityDecreaseMs =
            AdaptiveTrackSelection.DEFAULT_MAX_DURATION_FOR_QUALITY_DECREASE_MS,
            // minDurationToRetainAfterDiscardMs =
            AdaptiveTrackSelection.DEFAULT_MIN_DURATION_TO_RETAIN_AFTER_DISCARD_MS,
            // bandwidthFraction =
            AdaptiveTrackSelection.DEFAULT_BANDWIDTH_FRACTION
        )
    )

    private const val MIN_BUFFER_MS = 2_000
    private const val MAX_BUFFER_MS = 8_000
    private const val START_BUFFER_MS = 1_000
    private const val REBUFFER_BUFFER_MS = 2_000
    private const val QUALITY_INCREASE_MS = 5_000
}
