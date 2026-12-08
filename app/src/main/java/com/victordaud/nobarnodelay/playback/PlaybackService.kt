package com.victordaud.nobarnodelay.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.util.EventLogger
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.victordaud.nobarnodelay.BuildConfig
import com.victordaud.nobarnodelay.MainActivity

/**
 * Owns the one [ExoPlayer] instance for the whole app.
 *
 * The player lives here rather than in an Activity or ViewModel so playback survives rotation,
 * leaving the app, and the lock screen. UI code never touches the ExoPlayer directly: it connects
 * through a MediaController (see [MediaControllerConnector]) like any other client, which is also
 * how the system notification, lock screen and Bluetooth buttons control playback.
 */
class PlaybackService : MediaSessionService() {
    // Nullable because it is only created in onCreate(); `?.` calls are skipped while it is null.
    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class) // EventLogger
    override fun onCreate() {
        super.onCreate()
        val player =
            ExoPlayer
                .Builder(this)
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    // handleAudioFocus: pause for phone calls, duck for notifications.
                    true
                ).setHandleAudioBecomingNoisy(true) // Pause when headphones are unplugged.
                .build()

        // Debug builds log every player event (loads, track/bitrate changes, errors) under the
        // "EventLogger" logcat tag.
        if (BuildConfig.DEBUG) player.addAnalyticsListener(EventLogger())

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
