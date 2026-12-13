package com.victordaud.shared.sync

import kotlin.math.abs

/**
 * Decides how to correct playback when it drifts from the room's target position.
 *
 * `errorMs` is how far we are from the target: positive means we're further behind live than the
 * target (catch up by playing slightly faster), negative means ahead (play slightly slower).
 *
 * - Within [deadbandMs] of the target: play at 1.0x. Tiny errors are measurement noise, and
 *   constantly changing speed would be audible.
 * - Up to [seekThresholdMs]: a proportional speed change, `1 + error * gain`, clamped to
 *   1 ± [maxAdjustment] (0.97–1.03x, small enough that nobody notices the pitch or motion).
 * - Beyond that, nudging would take too long (3% speed fixes 30 ms per second), so jump with a seek.
 *
 * Pure logic, no player and no clock, so the whole policy is covered by plain unit tests.
 */
class DriftController(
    private val deadbandMs: Long = 20,
    /** Speed change per second of error: 0.1 means 200 ms behind -> 1.02x. */
    private val gainPerSecond: Double = 0.1,
    private val maxAdjustment: Double = 0.03,
    private val seekThresholdMs: Long = 2_000,
    /** Don't speed up with less buffered than this: it would cause a rebuffer, which is worse. */
    private val minBufferForSpeedUpMs: Long = 500
) {
    sealed interface Correction {
        data class Speed(val speed: Float) : Correction

        /** Move the playback position by [deltaMs] (positive = forward). */
        data class Seek(val deltaMs: Long) : Correction
    }

    fun correctionFor(errorMs: Long, bufferedMs: Long): Correction {
        if (abs(errorMs) >= seekThresholdMs) return Correction.Seek(deltaMs = errorMs)
        if (abs(errorMs) <= deadbandMs) return Correction.Speed(NORMAL_SPEED)

        val adjustment = (errorMs / MS_PER_SECOND * gainPerSecond).coerceIn(-maxAdjustment, maxAdjustment)
        if (adjustment > 0 && bufferedMs < minBufferForSpeedUpMs) return Correction.Speed(NORMAL_SPEED)
        return Correction.Speed((NORMAL_SPEED + adjustment).toFloat())
    }

    private companion object {
        const val NORMAL_SPEED = 1f
        const val MS_PER_SECOND = 1_000.0
    }
}
