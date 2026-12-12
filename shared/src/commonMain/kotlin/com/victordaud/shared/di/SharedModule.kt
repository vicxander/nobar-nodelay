package com.victordaud.shared.di

import com.victordaud.shared.net.createHttpClient
import com.victordaud.shared.room.KtorRoomTransport
import com.victordaud.shared.room.RoomClient
import com.victordaud.shared.room.RoomTransport
import com.victordaud.shared.sync.SyncHub
import com.victordaud.shared.time.EpochClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.dsl.module

/** Koin definitions shared by every platform. */
val sharedModule =
    module {
        single { createHttpClient() }
        single { EpochClock.System }
        single { SyncHub() }
        single<RoomTransport> { KtorRoomTransport(get()) }
        // SupervisorJob: one failed child coroutine doesn't cancel the others.
        single { RoomClient(get(), get(), get(), CoroutineScope(SupervisorJob() + Dispatchers.Default)) }
    }
