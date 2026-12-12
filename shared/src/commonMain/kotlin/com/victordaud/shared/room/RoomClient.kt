package com.victordaud.shared.room

import com.victordaud.shared.protocol.ClientMessage
import com.victordaud.shared.protocol.DEFAULT_TARGET_LIVE_OFFSET_MS
import com.victordaud.shared.protocol.EventBody
import com.victordaud.shared.protocol.Member
import com.victordaud.shared.protocol.ServerMessage
import com.victordaud.shared.protocol.TimelineEvent
import com.victordaud.shared.sync.ClockSync
import com.victordaud.shared.sync.SyncHub
import com.victordaud.shared.sync.SyncReference
import com.victordaud.shared.time.EpochClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * One membership in a watch-party room: connects, joins, keeps the clock in sync, reports our
 * drift, and relays reactions/chat.
 *
 * While joined it runs three loops inside one connection:
 * - receive: handles every [ServerMessage];
 * - ping: a clock-sync ping every [pingIntervalMs];
 * - drift: reports the player's drift every [driftReportIntervalMs].
 * They are children of one coroutine, so [leave] (or a failure in any of them) stops them all.
 */
class RoomClient(
    private val transport: RoomTransport,
    private val syncHub: SyncHub,
    private val clock: EpochClock,
    private val scope: CoroutineScope,
    private val pingIntervalMs: Long = 1_000,
    private val driftReportIntervalMs: Long = 1_000
) {
    private val _state = MutableStateFlow<RoomState>(RoomState.Idle)
    val state: StateFlow<RoomState> = _state.asStateFlow()

    // A SharedFlow, not a StateFlow: each event matters once, and two equal events must both arrive.
    private val _events = MutableSharedFlow<TimelineEvent>(extraBufferCapacity = EVENT_BUFFER)
    val events: SharedFlow<TimelineEvent> = _events.asSharedFlow()

    private val clockSync = ClockSync()
    private var connection: RoomConnection? = null
    private var job: Job? = null

    fun join(
        serverUrl: String,
        roomId: String,
        name: String,
        targetLiveOffsetMs: Long = DEFAULT_TARGET_LIVE_OFFSET_MS
    ) {
        leave()
        _state.value = RoomState.Connecting
        job =
            scope.launch {
                try {
                    val conn = transport.connect(serverUrl)
                    connection = conn
                    conn.send(ClientMessage.Join(roomId, name, targetLiveOffsetMs))
                    runSession(conn)
                    _state.value = RoomState.Failed("Disconnected from the room server")
                } catch (e: CancellationException) {
                    throw e
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: Exception
                ) {
                    _state.value = RoomState.Failed("Room server unreachable: ${e.message}")
                } finally {
                    syncHub.publishReference(null)
                }
            }
    }

    /** Posts a reaction or chat message at [mediaTimeMs]. Does nothing unless joined. */
    fun post(body: EventBody, mediaTimeMs: Long) {
        val conn = connection ?: return
        if (_state.value !is RoomState.Joined) return
        scope.launch { runCatching { conn.send(ClientMessage.Post(mediaTimeMs, body)) } }
    }

    fun leave() {
        job?.cancel()
        job = null
        connection?.let { conn -> scope.launch { runCatching { conn.close() } } }
        connection = null
        clockSync.reset()
        syncHub.publishReference(null)
        _state.value = RoomState.Idle
    }

    // `coroutineScope` waits for every child: it returns when the server closes the connection
    // (the receive loop ends), and that cancels the ping and drift loops.
    private suspend fun runSession(conn: RoomConnection) = coroutineScope {
        val ping = launch { pingLoop(conn) }
        val drift = launch { driftLoop(conn) }
        conn.incoming.collect { message -> handle(message) }
        ping.cancel()
        drift.cancel()
    }

    private suspend fun pingLoop(conn: RoomConnection) {
        while (isActiveSafe()) {
            conn.send(ClientMessage.Ping(clientSendMs = clock.nowMs()))
            delay(pingIntervalMs)
        }
    }

    private suspend fun driftLoop(conn: RoomConnection) {
        while (isActiveSafe()) {
            delay(driftReportIntervalMs)
            val sample = syncHub.drift.value ?: continue
            conn.send(ClientMessage.DriftReport(driftMs = sample.errorMs, liveOffsetMs = sample.liveOffsetMs))
        }
    }

    private fun handle(message: ServerMessage) {
        when (message) {
            is ServerMessage.Joined ->
                _state.value =
                    RoomState.Joined(
                        roomId = message.roomId,
                        memberId = message.memberId,
                        targetLiveOffsetMs = message.targetLiveOffsetMs,
                        members = message.members
                    )

            is ServerMessage.Pong -> onPong(message)

            is ServerMessage.Members ->
                _state.update { current ->
                    if (current is RoomState.Joined) current.copy(members = message.members) else current
                }

            is ServerMessage.Event -> _events.tryEmit(message.event)

            is ServerMessage.Error -> _state.value = RoomState.Failed(message.message)
        }
    }

    private fun onPong(pong: ServerMessage.Pong) {
        clockSync.onPong(pong.clientSendMs, pong.serverMs, clientReceiveMs = clock.nowMs())
        val offset = clockSync.offsetMs ?: return
        // `as?` is a safe cast: null (and an early return) if we aren't Joined yet. Only the receive
        // loop writes Joined state, so this read-then-write can't race with another writer.
        val joined = _state.value as? RoomState.Joined ?: return
        syncHub.publishReference(SyncReference(offset, joined.targetLiveOffsetMs))
        _state.value = joined.copy(clockOffsetMs = offset, rttMs = clockSync.rttMs)
    }

    // coroutineContext.isActive, written as a helper so the loops read naturally.
    private suspend fun isActiveSafe(): Boolean = kotlin.coroutines.coroutineContext.isActive

    private companion object {
        const val EVENT_BUFFER = 64
    }
}

sealed interface RoomState {
    data object Idle : RoomState

    data object Connecting : RoomState

    data class Joined(
        val roomId: String,
        val memberId: String,
        val targetLiveOffsetMs: Long,
        val members: List<Member>,
        /** server - device clock; null until the first pong. */
        val clockOffsetMs: Long? = null,
        val rttMs: Long? = null
    ) : RoomState

    data class Failed(val message: String) : RoomState
}
