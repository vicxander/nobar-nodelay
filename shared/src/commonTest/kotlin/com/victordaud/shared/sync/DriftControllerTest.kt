package com.victordaud.shared.sync

import com.victordaud.shared.sync.DriftController.Correction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DriftControllerTest {
    private val controller = DriftController()
    private val plentyOfBuffer = 5_000L

    @Test
    fun smallErrorsInsideDeadbandPlayAtNormalSpeed() {
        assertEquals(Correction.Speed(1f), controller.correctionFor(15, plentyOfBuffer))
        assertEquals(Correction.Speed(1f), controller.correctionFor(-20, plentyOfBuffer))
    }

    @Test
    fun behindPlaysFasterProportionally() {
        val c = controller.correctionFor(200, plentyOfBuffer) as Correction.Speed
        assertEquals(1.02f, c.speed, 0.0001f)
    }

    @Test
    fun aheadPlaysSlower() {
        val c = controller.correctionFor(-100, plentyOfBuffer) as Correction.Speed
        assertEquals(0.99f, c.speed, 0.0001f)
    }

    @Test
    fun speedIsClampedToThreePercent() {
        val fast = controller.correctionFor(1_500, plentyOfBuffer) as Correction.Speed
        val slow = controller.correctionFor(-1_500, plentyOfBuffer) as Correction.Speed
        assertEquals(1.03f, fast.speed, 0.0001f)
        assertEquals(0.97f, slow.speed, 0.0001f)
    }

    @Test
    fun largeErrorsSeekInsteadOfNudging() {
        assertEquals(Correction.Seek(2_500), controller.correctionFor(2_500, plentyOfBuffer))
        assertEquals(Correction.Seek(-3_000), controller.correctionFor(-3_000, plentyOfBuffer))
    }

    @Test
    fun doesNotSpeedUpOnAnAlmostEmptyBuffer() {
        assertEquals(Correction.Speed(1f), controller.correctionFor(500, bufferedMs = 200))
    }

    @Test
    fun canStillSlowDownOnAnAlmostEmptyBuffer() {
        val c = controller.correctionFor(-500, bufferedMs = 200) as Correction.Speed
        assertTrue(c.speed < 1f)
    }
}
