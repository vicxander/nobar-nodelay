package com.victordaud.nobarnodelay.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.util.EventLogger
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.victordaud.nobarnodelay.BuildConfig
import com.victordaud.nobarnodelay.MainActivity
import com.victordaud.shared.sync.SyncHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.koin.android.ext.android.inject

/**
 * Owns the one ExoPlayer instance for the whole app.
 *
 * The player lives here rather than in an Activity or ViewModel so playback survives rotation,
 * leaving the app, picture-in-picture and the lock screen. UI code never touches the ExoPlayer
 * directly: it connects through a MediaController (see [MediaControllerPlayer]) like any other
 * client, which is also how the system notification, lock screen and Bluetooth buttons control it.
 */
class PlaybackService : MediaSessionService() {
    // `by inject()`: Koin looks these up lazily, on first use (Kotlin property delegation).
    private val syncHub: SyncHub by inject()
    private val qoeTracker: QoeTracker by inject()

    // Nullable because they are only created in onCreate(); `?.` calls are skipped while null.
    private var mediaSession: MediaSession? = null
    private var coordinator: LiveSyncCoordinator? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @OptIn(UnstableApi::class) // EventLogger
    override fun onCreate() {
        super.onCreate()
        val speedControl = SyncLivePlaybackSpeedControl(syncHub, elapsedRealtimeMs = SystemClock::elapsedRealtime)
        val player = PlayerFactory.create(this, speedControl)
        player.addAnalyticsListener(qoeTracker)
        // Debug builds log every player event (loads, track/bitrate changes, errors) under the
        // "EventLogger" logcat tag.
        if (BuildConfig.DEBUG) player.addAnalyticsListener(EventLogger())

        coordinator =
            LiveSyncCoordinator(player, speedControl, syncHub, SystemClock::elapsedRealtime).also { it.start(scope) }

        mediaSession =
            MediaSession
                .Builder(this, player)
                .setSessionActivity(openAppIntent())
                .build()
    }

    // Every controller (our UI, System UI, a watch...) gets the same session.
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    // Swiping the app away from Recents stops the stream: watching with friends needs the app open.
    // Media3 marks this helper @UnstableApi (it may change between releases), so lint requires an
    // explicit opt-in. Opting in here, on one function, keeps the unstable surface easy to find.
    @OptIn(UnstableApi::class)
    override fun onTaskRemoved(rootIntent: Intent?) {
        pauseAllPlayersAndStopSelf()
    }

    override fun onDestroy() {
        coordinator?.stop()
        scope.cancel()
        // `run` executes the block with mediaSession as `this`, so `player` means `this.player`.
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    /** Tapping the media notification brings the app back. */
    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
}
