package com.victordaud.nobarnodelay.di

import com.victordaud.nobarnodelay.BuildConfig
import com.victordaud.nobarnodelay.playback.MediaControllerPlayer
import com.victordaud.nobarnodelay.playback.QoeTracker
import com.victordaud.shared.home.HomeViewModel
import com.victordaud.shared.home.StreamPreset
import com.victordaud.shared.player.DrmConfig
import com.victordaud.shared.player.PlayerController
import com.victordaud.shared.player.StreamSource
import com.victordaud.shared.qoe.QoeSource
import com.victordaud.shared.watch.WatchParams
import com.victordaud.shared.watch.WatchViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.bind
import org.koin.dsl.module

/** Android-only Koin definitions. `sharedModule` (from :shared) provides the room and sync parts. */
val appModule =
    module {
        // One tracker for the app's one player. `bind` also registers it as a QoeSource.
        single { QoeTracker() } bind QoeSource::class

        // A new controller per watch screen; the ViewModel releases it when cleared.
        factory { MediaControllerPlayer(androidContext()) } bind PlayerController::class

        viewModel { HomeViewModel(streamPresets(), BuildConfig.ROOM_SERVER_URL) }

        // `(params: WatchParams) ->` destructures the parameters passed with parametersOf(...).
        viewModel { (params: WatchParams) ->
            val player = get<MediaControllerPlayer>()
            WatchViewModel(params, player, room = get(), qoe = get(), syncHub = get(), clock = get())
        }
    }

/** The streams offered on the home screen. Never Twitch/YouTube: only streams we may play. */
fun streamPresets(): List<StreamPreset> = buildList {
    if (BuildConfig.STREAM_URL.isNotBlank()) {
        add(StreamPreset("Our live channel", "MediaMTX / LL-HLS", StreamSource(BuildConfig.STREAM_URL)))
    }
    add(
        StreamPreset(
            "DASH-IF live simulator",
            "Public 24/7 test stream, clock-synced via UTCTiming",
            StreamSource("https://livesim2.dashif.org/livesim2/testpic_2s/Manifest.mpd")
        )
    )
    add(
        StreamPreset(
            "Widevine DRM sample",
            "Tears of Steel (on demand, Media3 demo stream)",
            StreamSource(
                url = "https://storage.googleapis.com/wvmedia/cenc/h264/tears/tears.mpd",
                drm = DrmConfig("https://proxy.uat.widevine.com/proxy?video_id=2015_tears&provider=widevine_test")
            )
        )
    )
    add(StreamPreset("Custom URL", "Any HLS or DASH stream you have rights to", null))
}
