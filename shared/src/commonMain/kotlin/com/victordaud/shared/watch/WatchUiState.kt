package com.victordaud.shared.watch

import com.victordaud.shared.player.StreamSource
import com.victordaud.shared.qoe.QoeSnapshot

/** Everything the watch screen draws, as one immutable value (MVVM + unidirectional data flow). */
data class WatchUiState(
    val player: PlayerUi = PlayerUi.Connecting,
    val room: RoomUi = RoomUi(),
    /** Our own drift from the room target; null when not syncing (e.g. VOD or not joined). */
    val sync: SyncUi? = null,
    val reactions: List<VisibleReaction> = emptyList(),
    val chat: List<ChatLine> = emptyList(),
    val showStats: Boolean = false,
    /** Only filled while the stats overlay is open. */
    val qoe: QoeSnapshot? = null
)

sealed interface PlayerUi {
    data object Connecting : PlayerUi

    data class Active(val playWhenReady: Boolean, val isBuffering: Boolean, val isLive: Boolean) : PlayerUi

    data class Error(val message: String) : PlayerUi
}

data class RoomUi(
    val status: RoomStatus = RoomStatus.Connecting,
    val roomId: String = "",
    val members: List<MemberUi> = emptyList(),
    val message: String? = null,
    val clockOffsetMs: Long? = null,
    val rttMs: Long? = null,
    val targetLiveOffsetMs: Long? = null
)

enum class RoomStatus { Connecting, Joined, Failed }

data class MemberUi(val name: String, val driftMs: Long?, val isMe: Boolean)

data class SyncUi(val errorMs: Long, val liveOffsetMs: Long, val playbackSpeed: Float)

data class VisibleReaction(val id: String, val emoji: String, val author: String, val shownAtMs: Long)

data class ChatLine(val id: String, val author: String, val text: String, val isMine: Boolean)

sealed interface WatchEvent {
    data object TogglePlayPause : WatchEvent

    data object Retry : WatchEvent

    data object ToggleStats : WatchEvent

    data class React(val emoji: String) : WatchEvent

    data class SendChat(val text: String) : WatchEvent
}

/** What to watch, and with whom. */
data class WatchParams(val serverUrl: String, val roomId: String, val name: String, val stream: StreamSource)
