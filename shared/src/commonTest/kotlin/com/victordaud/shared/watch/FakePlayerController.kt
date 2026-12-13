package com.victordaud.shared.watch

import com.victordaud.shared.player.PlaybackStatus
import com.victordaud.shared.player.PlayerController
import com.victordaud.shared.player.PlayerSnapshot
import com.victordaud.shared.player.StreamSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class FakePlayerController : PlayerController {
    override val snapshot = MutableStateFlow(PlayerSnapshot())
    var connectResult = CompletableDeferred(Unit)
    var connectCalls = 0
    var loaded: StreamSource? = null
    var mediaTime: Long? = 0
    var qualityFloor = false
    var released = false

    override suspend fun connect() {
        connectCalls++
        connectResult.await()
    }

    override fun load(source: StreamSource) {
        loaded = source
        snapshot.value = PlayerSnapshot(PlaybackStatus.Ready, playWhenReady = true, isLive = true)
    }

    override fun play() = snapshot.update { it.copy(playWhenReady = true) }

    override fun pause() = snapshot.update { it.copy(playWhenReady = false) }

    override fun retry() = snapshot.update { it.copy(errorMessage = null) }

    override fun mediaTimeMs(): Long? = mediaTime

    override fun setSyncQualityFloor(enabled: Boolean) {
        qualityFloor = enabled
    }

    override fun release() {
        released = true
    }
}
