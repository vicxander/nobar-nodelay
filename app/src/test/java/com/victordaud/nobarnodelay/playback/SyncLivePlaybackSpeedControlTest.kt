package com.victordaud.nobarnodelay.playback

import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.LivePlaybackSpeedControl
import com.victordaud.shared.sync.SyncHub
import com.victordaud.shared.sync.SyncReference
import kotlin.test.assertEquals
import org.junit.Test

class SyncLivePlaybackSpeedControlTest {
    /** Stands in for ExoPlayer's default control, so we can see when it's used. */
    private class FakeFallback : LivePlaybackSpeedControl {
        override fun setLiveConfiguration(liveConfiguration: MediaItem.LiveConfiguration) = Unit

        override fun setTargetLiveOffsetOverrideUs(liveOffsetUs: Long) = Unit

        override fun notifyRebuffer() = Unit

        override fun getAdjustedPlaybackSpeed(liveOffsetUs: Long, bufferedDurationUs: Long) = 0.5f

        override fun getTargetLiveOffsetUs() = 1_234L
    }

    private val hub = SyncHub()
    private var nowMs = 0L
    private val control = SyncLivePlaybackSpeedControl(hub, elapsedRealtimeMs = { nowMs }, fallback = FakeFallback())
    private val buffered = 3_000_000L // 3 s, in microseconds like ExoPlayer passes it

    @Test
    fun withoutARoomItBehavesLikeExoPlayersDefault() {
        assertEquals(0.5f, control.getAdjustedPlaybackSpeed(4_000_000, buffered))
        assertEquals(1_234L, control.targetLiveOffsetUs)
    }

    @Test
    fun measuresDriftOnTheServerClock() {
        // Our device clock is 300 ms behind the server, so ExoPlayer's 3 900 ms offset is
        // really 4 200 ms on the server clock: 200 ms behind a 4 000 ms target.
        hub.publishReference(SyncReference(clockOffsetMs = 300, targetLiveOffsetMs = 4_000))
        val speed = control.getAdjustedPlaybackSpeed(3_900_000, buffered)

        val drift = hub.drift.value!!
        assertEquals(4_200, drift.liveOffsetMs)
        assertEquals(200, drift.errorMs)
        assertEquals(1.02f, speed, 0.0001f)
    }

    @Test
    fun undoesThePlayersOwnClockCorrection() {
        // DASH UTCTiming: ExoPlayer's clock is already 300 ms ahead of the device clock.
        control.playerClockCorrectionMs = 300
        hub.publishReference(SyncReference(clockOffsetMs = 300, targetLiveOffsetMs = 4_000))
        control.getAdjustedPlaybackSpeed(4_000_000, buffered)
        assertEquals(0, hub.drift.value!!.errorMs)
    }

    @Test
    fun recomputesAtMostEveryUpdateInterval() {
        hub.publishReference(SyncReference(0, 4_000))
        val first = control.getAdjustedPlaybackSpeed(4_200_000, buffered)
        nowMs += 100
        assertEquals(first, control.getAdjustedPlaybackSpeed(4_000_000, buffered))
        nowMs += 200
        assertEquals(1f, control.getAdjustedPlaybackSpeed(4_000_000, buffered))
    }

    @Test
    fun targetIsConvertedToTheDeviceClock() {
        hub.publishReference(SyncReference(clockOffsetMs = 300, targetLiveOffsetMs = 4_000))
        assertEquals(3_700_000L, control.targetLiveOffsetUs)
    }
}
