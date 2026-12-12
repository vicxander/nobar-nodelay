package com.victordaud.nobarnodelay.ui.navigation

import com.victordaud.shared.player.DrmConfig
import com.victordaud.shared.player.StreamSource
import com.victordaud.shared.watch.WatchParams
import kotlin.test.assertEquals
import org.junit.Test

class WatchDestinationTest {
    @Test
    fun roundTripsWatchParamsIncludingDrm() {
        val params =
            WatchParams("wss://x/ws", "ABC123", "Vic", StreamSource("https://x/a.mpd", DrmConfig("https://lic")))
        assertEquals(params, WatchDestination.from(params).toParams())
    }

    @Test
    fun roundTripsClearStreams() {
        val params = WatchParams("ws://x/ws", "R", "Ana", StreamSource("https://x/a.m3u8"))
        assertEquals(params, WatchDestination.from(params).toParams())
    }
}
