package com.victordaud.shared.watch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.victordaud.shared.player.PlaybackStatus
import com.victordaud.shared.player.PlayerController
import com.victordaud.shared.player.PlayerSnapshot
import com.victordaud.shared.protocol.DEFAULT_TARGET_LIVE_OFFSET_MS
import com.victordaud.shared.protocol.EventBody
import com.victordaud.shared.protocol.TimelineEvent
import com.victordaud.shared.qoe.QoeSource
import com.victordaud.shared.room.RoomClient
import com.victordaud.shared.room.RoomState
import com.victordaud.shared.sync.DriftSample
import com.victordaud.shared.sync.SyncHub
import com.victordaud.shared.time.EpochClock
import com.victordaud.shared.timeline.ReactionTimeline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The watch-party screen's ViewModel, shared by every platform (it lives in commonMain).
 *
 * It wires four independent parts together without any of them knowing about the others:
 * - [player] plays the stream (ExoPlayer on Android, behind the PlayerController interface);
 * - [room] is the room membership: clock sync, member list, reactions and chat;
 * - [syncHub] carries our drift from the player's speed control;
 * - a [ReactionTimeline] holds incoming reactions/chat until our player reaches their position.
 *
 * A ticker runs every [tickIntervalMs] to release due timeline events and refresh QoE numbers,
 * because the player's position changes continuously rather than as discrete events.
 *
 * Generic over the player type `P`: shared code only uses the PlayerController interface, but the
 * Android UI gets back its concrete MediaControllerPlayer (to draw video into it) without a cast.
 */
class WatchViewModel<P : PlayerController>(
    private val params: WatchParams,
    val player: P,
    private val room: RoomClient,
    private val qoe: QoeSource,
    private val syncHub: SyncHub,
    private val clock: EpochClock,
    private val tickIntervalMs: Long = DEFAULT_TICK_MS,
    private val reactionLifetimeMs: Long = DEFAULT_REACTION_LIFETIME_MS,
    /**
     * Becomes `viewModelScope` and is cancelled when the ViewModel is cleared. Tests pass a test
     * scope so the endless ticker below stops when the test ends.
     */
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) : ViewModel(scope) {
    /** State owned by this ViewModel (the rest comes from the player, room and sync flows). */
    private data class LocalState(
        val connection: Connection = Connection.Connecting,
        val reactions: List<VisibleReaction> = emptyList(),
        val chat: List<ChatLine> = emptyList(),
        val showStats: Boolean = false,
        val qoe: com.victordaud.shared.qoe.QoeSnapshot? = null
    )

    private sealed interface Connection {
        data object Connecting : Connection

        data object Connected : Connection

        data class Failed(val message: String) : Connection
    }

    private val local = MutableStateFlow(LocalState())
    private val timeline = ReactionTimeline()

    /**
     * `combine` re-runs the lambda whenever any input flow emits, producing one UiState from four
     * sources. `stateIn` turns the result into a StateFlow that always has a current value.
     */
    val uiState: StateFlow<WatchUiState> =
        combine(local, player.snapshot, room.state, syncHub.drift) { local, snapshot, roomState, drift ->
            WatchUiState(
                player = playerUi(local.connection, snapshot),
                room = roomUi(roomState),
                sync = drift?.toUi(),
                reactions = local.reactions,
                chat = local.chat,
                showStats = local.showStats,
                qoe = local.qoe
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, WatchUiState())

    init {
        connectPlayer()
        room.join(
            serverUrl = params.serverUrl,
            roomId = params.roomId,
            name = params.name,
            targetLiveOffsetMs = params.stream.targetLiveOffsetMs ?: DEFAULT_TARGET_LIVE_OFFSET_MS
        )
        viewModelScope.launch { room.events.collect { timeline.add(it) } }
        // Keep at least 480p only while we are actually syncing with a room.
        viewModelScope.launch {
            syncHub.reference
                .map { it != null }
                .distinctUntilChanged()
                .collect { syncing -> player.setSyncQualityFloor(syncing) }
        }
        viewModelScope.launch {
            while (isActive) {
                tick()
                delay(tickIntervalMs)
            }
        }
    }

    fun onEvent(event: WatchEvent) {
        when (event) {
            WatchEvent.TogglePlayPause -> if (player.snapshot.value.playWhenReady) player.pause() else player.play()
            WatchEvent.Retry -> if (local.value.connection is Connection.Failed) connectPlayer() else player.retry()
            WatchEvent.ToggleStats -> local.update { it.copy(showStats = !it.showStats) }
            is WatchEvent.React -> post(EventBody.Reaction(event.emoji))
            is WatchEvent.SendChat -> event.text.trim().takeIf { it.isNotEmpty() }?.let { post(EventBody.Chat(it)) }
        }
    }

    private fun connectPlayer() {
        local.update { it.copy(connection = Connection.Connecting) }
        viewModelScope.launch {
            try {
                player.connect()
                player.load(params.stream)
                local.update { it.copy(connection = Connection.Connected) }
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception
            ) {
                local.update { it.copy(connection = Connection.Failed("Couldn't connect to the player: ${e.message}")) }
            }
        }
    }

    private fun post(body: EventBody) {
        val mediaTime = player.mediaTimeMs() ?: return
        room.post(body, mediaTime)
    }

    private fun tick() {
        val now = clock.nowMs()
        val mediaTime = player.mediaTimeMs()
        val released = if (mediaTime != null) timeline.release(mediaTime) else emptyList()
        val myId = (room.state.value as? RoomState.Joined)?.memberId
        local.update { state ->
            state.copy(
                reactions = updatedReactions(state.reactions, released, mediaTime, now),
                chat = (state.chat + released.mapNotNull { it.toChatLine(myId) }).takeLast(MAX_CHAT_LINES),
                qoe = if (state.showStats) qoe.current() else null
            )
        }
    }

    private fun updatedReactions(
        current: List<VisibleReaction>,
        released: List<TimelineEvent>,
        mediaTime: Long?,
        now: Long
    ): List<VisibleReaction> {
        val stillVisible = current.filter { now - it.shownAtMs < reactionLifetimeMs }
        val new =
            released.mapNotNull { event ->
                val reaction = event.body as? EventBody.Reaction ?: return@mapNotNull null
                // A late joiner gets old reactions released all at once; don't show stale ones.
                if (mediaTime != null && mediaTime - event.mediaTimeMs > reactionLifetimeMs) return@mapNotNull null
                VisibleReaction(event.id, reaction.emoji, event.authorName, shownAtMs = now)
            }
        return (stillVisible + new).takeLast(MAX_VISIBLE_REACTIONS)
    }

    override fun onCleared() {
        room.leave()
        player.release()
    }

    private companion object {
        const val DEFAULT_TICK_MS = 100L
        const val DEFAULT_REACTION_LIFETIME_MS = 3_000L
        const val MAX_CHAT_LINES = 50
        const val MAX_VISIBLE_REACTIONS = 30

        fun playerUi(connection: Connection, snapshot: PlayerSnapshot): PlayerUi = when (connection) {
            Connection.Connecting -> PlayerUi.Connecting
            is Connection.Failed -> PlayerUi.Error(connection.message)
            Connection.Connected ->
                snapshot.errorMessage?.let { PlayerUi.Error(it) }
                    ?: PlayerUi.Active(
                        playWhenReady = snapshot.playWhenReady,
                        isBuffering = snapshot.status == PlaybackStatus.Buffering,
                        isLive = snapshot.isLive
                    )
        }

        fun roomUi(state: RoomState): RoomUi = when (state) {
            RoomState.Idle, RoomState.Connecting -> RoomUi(status = RoomStatus.Connecting)
            is RoomState.Failed -> RoomUi(status = RoomStatus.Failed, message = state.message)
            is RoomState.Joined ->
                RoomUi(
                    status = RoomStatus.Joined,
                    roomId = state.roomId,
                    members = state.members.map { MemberUi(it.name, it.driftMs, isMe = it.id == state.memberId) },
                    clockOffsetMs = state.clockOffsetMs,
                    rttMs = state.rttMs,
                    targetLiveOffsetMs = state.targetLiveOffsetMs
                )
        }

        fun DriftSample.toUi() = SyncUi(errorMs = errorMs, liveOffsetMs = liveOffsetMs, playbackSpeed = playbackSpeed)

        fun TimelineEvent.toChatLine(myId: String?): ChatLine? {
            val chat = body as? EventBody.Chat ?: return null
            return ChatLine(id, authorName, chat.text, isMine = authorId == myId)
        }
    }
}
