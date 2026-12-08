package com.victordaud.nobarnodelay.di

import com.victordaud.nobarnodelay.BuildConfig
import com.victordaud.nobarnodelay.playback.MediaControllerConnector
import com.victordaud.nobarnodelay.playback.PlayerConnector
import com.victordaud.nobarnodelay.player.PlayerViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Koin definitions for the Android app. Shared (KMP) modules will be added next to this one. */
val appModule =
    module {
        single<PlayerConnector> { MediaControllerConnector(androidContext()) }
        viewModel { PlayerViewModel(connector = get(), streamUrl = BuildConfig.STREAM_URL) }
    }
