package com.victordaud.shared.qoe

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QoeAccumulatorTest {
    @Test
    fun measuresStartupTime() {
        val qoe = QoeAccumulator()
        qoe.onPlaybackRequested(atMs = 1_000)
        assertNull(qoe.snapshot(1_500).startupMs)
        qoe.onFirstFrameRendered(atMs = 2_250)
        assertEquals(1_250, qoe.snapshot(3_000).startupMs)
    }

    @Test
    fun startupBufferingIsNotARebuffer() {
        val qoe = QoeAccumulator()
        qoe.onPlaybackRequested(0)
        qoe.onBufferingChanged(isBuffering = true, atMs = 0)
        qoe.onBufferingChanged(isBuffering = false, atMs = 800)
        qoe.onFirstFrameRendered(800)
        assertEquals(0, qoe.snapshot(1_000).rebufferCount)
    }

    @Test
    fun computesRebufferRatio() {
        val qoe = QoeAccumulator()
        qoe.onPlaybackRequested(0)
        qoe.onFirstFrameRendered(0)
        qoe.onPlayingChanged(true, 0)
        qoe.onPlayingChanged(false, 9_000) // played 9 s
        qoe.onBufferingChanged(true, 9_000)
        qoe.onBufferingChanged(false, 10_000) // stalled 1 s
        val snapshot = qoe.snapshot(10_000)
        assertEquals(1, snapshot.rebufferCount)
        assertEquals(1_000, snapshot.rebufferMs)
        assertEquals(0.1, snapshot.rebufferRatio, 1e-9)
    }

    @Test
    fun countsOngoingStallInSnapshot() {
        val qoe = QoeAccumulator()
        qoe.onPlaybackRequested(0)
        qoe.onFirstFrameRendered(0)
        qoe.onBufferingChanged(true, 1_000)
        assertEquals(500, qoe.snapshot(1_500).rebufferMs)
    }

    @Test
    fun countsBitrateSwitchesButNotTheFirstFormat() {
        val qoe = QoeAccumulator()
        qoe.onPlaybackRequested(0)
        qoe.onVideoFormatChanged(bitrate = 2_000_000, height = 720)
        qoe.onVideoFormatChanged(bitrate = 2_000_000, height = 720)
        qoe.onVideoFormatChanged(bitrate = 800_000, height = 480)
        val s = qoe.snapshot(0)
        assertEquals(1, s.bitrateSwitches)
        assertEquals(480, s.videoHeight)
    }

    @Test
    fun losingTheVideoTrackClearsTheFormatWithoutCountingASwitch() {
        val qoe = QoeAccumulator()
        qoe.onPlaybackRequested(0)
        qoe.onVideoFormatChanged(bitrate = 1_400_000, height = 480)
        qoe.onVideoTrackGone()
        qoe.onVideoFormatChanged(bitrate = 1_400_000, height = 480)
        val s = qoe.snapshot(0)
        assertEquals(0, s.bitrateSwitches)
        qoe.onVideoTrackGone()
        assertNull(qoe.snapshot(0).videoHeight)
    }

    @Test
    fun newStreamResetsEverything() {
        val qoe = QoeAccumulator()
        qoe.onPlaybackRequested(0)
        qoe.onDroppedFrames(5)
        qoe.onPlaybackRequested(10)
        assertEquals(QoeSnapshot(), qoe.snapshot(10))
    }
}
