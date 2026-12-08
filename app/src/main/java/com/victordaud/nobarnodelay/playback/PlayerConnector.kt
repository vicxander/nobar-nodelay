package com.victordaud.nobarnodelay.playback

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.guava.await

/**
 * Connects to the player that [PlaybackService] owns.
 *
 * A `fun interface` has a single abstract method, so callers (and tests) can pass a lambda:
 * `PlayerConnector { FakePlayer() }`. The ViewModel only sees [Player], not MediaController,
 * which keeps it independent of how the connection is made.
 */
fun interface PlayerConnector {
    /** Suspends until connected. Call [Player.release] on the result to disconnect. */
    suspend fun connect(): Player
}

class MediaControllerConnector(private val context: Context) : PlayerConnector {
    override suspend fun connect(): Player {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        // buildAsync() returns a Guava ListenableFuture; await() suspends until it completes
        // instead of blocking a thread, and cancels the future if the coroutine is cancelled.
        return MediaController.Builder(context, token).buildAsync().await()
    }
}
