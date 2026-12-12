package com.victordaud.shared.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ClockSyncTest {
    @Test
    fun noEstimateBeforeFirstPong() {
        assertNull(ClockSync().offsetMs)
    }

    @Test
    fun symmetricDelayGivesExactOffset() {
        // Server clock is 5 000 ms ahead; 40 ms each way.
        val sync = ClockSync()
        sync.onPong(clientSendMs = 1_000, serverMs = 6_040, clientReceiveMs = 1_080)
        assertEquals(5_000, sync.offsetMs)
        assertEquals(80, sync.rttMs)
    }

    @Test
    fun picksTheSampleWithTheLowestRoundTrip() {
        val sync = ClockSync()
        sync.onPong(clientSendMs = 0, serverMs = 5_300, clientReceiveMs = 400) // slow, skewed
        sync.onPong(clientSendMs = 1_000, serverMs = 6_010, clientReceiveMs = 1_020) // fast
        sync.onPong(clientSendMs = 2_000, serverMs = 7_200, clientReceiveMs = 2_300)
        assertEquals(5_000, sync.offsetMs)
        assertEquals(20, sync.rttMs)
    }

    @Test
    fun oldSamplesAreForgotten() {
        val sync = ClockSync(maxSamples = 2)
        sync.onPong(0, 5_010, 20) // best, but will be pushed out
        sync.onPong(1_000, 7_050, 1_100)
        sync.onPong(2_000, 8_040, 2_080)
        assertEquals(6_000, sync.offsetMs)
    }

    @Test
    fun resetClearsTheEstimate() {
        val sync = ClockSync()
        sync.onPong(0, 10, 20)
        sync.reset()
        assertNull(sync.offsetMs)
    }
}
