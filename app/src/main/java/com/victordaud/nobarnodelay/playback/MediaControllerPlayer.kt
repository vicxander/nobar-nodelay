package com.victordaud.nobarnodelay.playback

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.victordaud.shared.player.PlaybackStatus
import com.victordaud.shared.player.PlayerController
import com.victordaud.shared.player.PlayerSnapshot
import com.victordaud.shared.player.StreamSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await

/**
 * The Android implementation of the shared [PlayerController]: a MediaController connected to
 * [PlaybackService]. The shared WatchViewModel talks to this and never sees a Media3 type.
 *
 * All calls happen on the main thread, which is where a MediaController must be used.
 */
class MediaControllerPlayer(private val context: Context) : PlayerController {
    private val _snapshot = MutableStateFlow(PlayerSnapshot())
    override val snapshot: StateFlow<PlayerSnapshot> = _snapshot.asStateFlow()

    /** Exposed so the Compose UI can render video into it (ContentFrame needs a Player). */
    private val _player = MutableStateFlow<Player?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()

    private var controller: MediaController? = null
    private val window = Timeline.Window()

    private val listener =
        object : Player.Listener {
            // One callback per batch of changes, instead of one per individual change.
            override fun onEvents(player: Player, events: Player.Events) = publish(player)
        }

    override suspend fun connect() {
        if (controller != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        // buildAsync returns a Guava ListenableFuture; await() (kotlinx-coroutines-guava) suspends
        // until it completes, without blocking the main thread.
        val connected = MediaController.Builder(context, token).buildAsync().await()
        connected.addListener(listener)
        controller = connected
        _player.value = connected
        publish(connected)
    }

    override fun load(source: StreamSource) {
        val c = controller ?: return
        // After rotation, the service is still playing this stream: don't restart it.
        if (c.currentMediaItem?.mediaId == source.url && c.playerError == null) return
        c.setMediaItem(source.toMediaItem())
        c.prepare()
        c.play()
    }

    override fun play() {
        controller?.play()
    }

    override fun pause() {
        controller?.pause()
    }

    override fun retry() {
        val c = controller ?: return
        // For live, the default position is the live edge minus the target offset.
        c.seekToDefaultPosition()
        c.prepare()
        c.play()
    }

    /**
     * The wall-clock time of the frame on screen, for live streams with a program date-time
     * (window start + position). That value is the same on every phone for the same frame, so
     * reactions line up. For on-demand content, the plain position.
     */
    override fun mediaTimeMs(): Long? {
        val c = controller ?: return null
        if (c.currentMediaItem == null || c.currentTimeline.isEmpty) return null
        c.currentTimeline.getWindow(c.currentMediaItemIndex, window)
        val start = window.windowStartTimeMs
        return if (start != C.TIME_UNSET) start + c.currentPosition else c.currentPosition
    }

    /**
     * Track-selection rule: while syncing, don't let ABR go below 480p. Below that, a whole room
     * watching a match can't read the score; a short rebuffer costs us less (we re-sync anyway).
     * If the stream has nothing at 480p or above, ExoPlayer still picks the best it has.
     */
    override fun setSyncQualityFloor(enabled: Boolean) {
        val c = controller ?: return
        c.trackSelectionParameters =
            c.trackSelectionParameters
                .buildUpon()
                .setMinVideoSize(0, if (enabled) SYNC_MIN_HEIGHT else 0)
                .build()
    }

    override fun release() {
        controller?.removeListener(listener)
        controller?.release() // Disconnects; the service and its player keep running.
        controller = null
        _player.value = null
    }

    private fun publish(player: Player) {
        _snapshot.value =
            PlayerSnapshot(
                status =
                when (player.playbackState) {
                    Player.STATE_BUFFERING -> PlaybackStatus.Buffering
                    Player.STATE_READY -> PlaybackStatus.Ready
                    Player.STATE_ENDED -> PlaybackStatus.Ended
                    else -> PlaybackStatus.Idle
                },
                playWhenReady = player.playWhenReady,
                isLive = player.isCurrentMediaItemLive,
                errorMessage = player.playerError?.let { "${it.errorCodeName}: ${it.message}" }
            )
    }

    private companion object {
        const val SYNC_MIN_HEIGHT = 480
    }
}

/** Shared StreamSource -> Media3 MediaItem (an extension function: adds a method to a type we don't own). */
internal fun StreamSource.toMediaItem(): MediaItem = MediaItem
    .Builder()
    .setUri(url)
    .setMediaId(url)
    .apply {
        targetLiveOffsetMs?.let {
            setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(it).build())
        }
        drm?.let {
            setDrmConfiguration(
                MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID).setLicenseUri(it.licenseUrl).build()
            )
        }
    }.build()
