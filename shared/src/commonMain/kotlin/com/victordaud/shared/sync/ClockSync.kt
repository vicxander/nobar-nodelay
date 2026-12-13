package com.victordaud.shared.sync

/**
 * Estimates the difference between this device's clock and the server's clock, the way NTP does.
 *
 * One exchange:
 * ```
 *   device                          server
 *     t0 ──── Ping(t0) ────────────▶
 *                                   reads its clock: s
 *     t1 ◀─── Pong(t0, s) ──────────
 * ```
 * The round trip took `rtt = t1 - t0`. If the network delay is the same in both directions, the
 * server read `s` halfway through, at device time `t0 + rtt / 2`, so
 * `offset = s - (t0 + rtt / 2)` and `serverNow = deviceNow + offset`.
 *
 * The "same delay both ways" guess is wrong by at most rtt / 2, so the sample with the smallest
 * round trip is the most trustworthy. We keep the last few samples and use the one with the lowest
 * rtt. A single slow Wi-Fi round trip then can't move the estimate.
 */
class ClockSync(private val maxSamples: Int = DEFAULT_MAX_SAMPLES) {
    data class Sample(val offsetMs: Long, val rttMs: Long)

    // ArrayDeque: a resizable ring buffer, cheap to add at the end and remove from the front.
    private val samples = ArrayDeque<Sample>()

    /** Records one ping/pong exchange and returns the sample it produced. */
    fun onPong(clientSendMs: Long, serverMs: Long, clientReceiveMs: Long): Sample {
        val rtt = (clientReceiveMs - clientSendMs).coerceAtLeast(0)
        val sample = Sample(offsetMs = serverMs - (clientSendMs + rtt / 2), rttMs = rtt)
        samples.addLast(sample)
        while (samples.size > maxSamples) samples.removeFirst()
        return sample
    }

    /** Best current estimate of `server clock - device clock`, or null before the first pong. */
    val offsetMs: Long?
        get() = best()?.offsetMs

    /** Round-trip time of the sample [offsetMs] comes from. */
    val rttMs: Long?
        get() = best()?.rttMs

    fun reset() = samples.clear()

    private fun best(): Sample? = samples.minByOrNull { it.rttMs }

    private companion object {
        const val DEFAULT_MAX_SAMPLES = 8
    }
}
