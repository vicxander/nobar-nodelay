package com.victordaud.shared.time

/**
 * Wall-clock time in milliseconds since the Unix epoch.
 *
 * Code that needs "now" takes an [EpochClock] instead of calling the system clock directly, so
 * tests can pass a fake clock and control time exactly.
 */
fun interface EpochClock {
    fun nowMs(): Long

    companion object {
        /** The device's own clock. It can be off by hundreds of milliseconds; see ClockSync. */
        val System: EpochClock = EpochClock { currentTimeMillis() }
    }
}

/**
 * `expect` declares an API in common code; each platform provides an `actual` implementation
 * (androidMain, jvmMain, iosMain). It is Kotlin Multiplatform's way of calling platform APIs.
 */
internal expect fun currentTimeMillis(): Long
