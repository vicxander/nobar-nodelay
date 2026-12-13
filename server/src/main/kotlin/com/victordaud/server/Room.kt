package com.victordaud.server

import com.victordaud.shared.protocol.Member
import com.victordaud.shared.protocol.ServerMessage
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Something that can receive server messages: a connected member. An interface so the room logic
 * can be tested without WebSockets.
 */
fun interface Outbox {
    /** Must not suspend for long: a slow member must not block the room. */
    fun offer(message: ServerMessage)
}

/**
 * One watch-party room. All state changes go through [mutex], so members joining, leaving and
 * reporting at the same time (on different coroutines) can't corrupt the member map.
 *
 * The server deliberately knows nothing about video: it relays clocks, drift and events. Each
 * phone does its own drift correction, so the server stays tiny and cheap to run.
 */
class Room(
    val id: String,
    /** Set by the first member, then fixed: everyone aims at the same offset behind live. */
    val targetLiveOffsetMs: Long
) {
    private class Entry(var member: Member, val outbox: Outbox)

    private val mutex = Mutex()
    private val entries = LinkedHashMap<String, Entry>()

    suspend fun join(member: Member, outbox: Outbox): ServerMessage.Joined = mutex.withLock {
        entries[member.id] = Entry(member, outbox)
        broadcastMembersLocked(except = member.id)
        ServerMessage.Joined(id, member.id, targetLiveOffsetMs, membersLocked())
    }

    /** Returns true if the room is now empty. */
    suspend fun leave(memberId: String): Boolean = mutex.withLock {
        entries.remove(memberId)
        broadcastMembersLocked()
        entries.isEmpty()
    }

    suspend fun updateDrift(memberId: String, driftMs: Long, liveOffsetMs: Long) = mutex.withLock {
        val entry = entries[memberId] ?: return@withLock
        entry.member = entry.member.copy(driftMs = driftMs, liveOffsetMs = liveOffsetMs)
        broadcastMembersLocked()
    }

    /** Sends to everyone, including the author: they see their own post when they reach it too. */
    suspend fun broadcast(message: ServerMessage) = mutex.withLock {
        entries.values.forEach { it.outbox.offer(message) }
    }

    suspend fun size(): Int = mutex.withLock { entries.size }

    // "Locked" suffix: only call these while holding the mutex (Kotlin's Mutex is not reentrant).
    private fun membersLocked() = entries.values.map { it.member }

    private fun broadcastMembersLocked(except: String? = null) {
        val message = ServerMessage.Members(membersLocked())
        entries.forEach { (id, entry) -> if (id != except) entry.outbox.offer(message) }
    }
}

/** All rooms, created on first join and removed when the last member leaves. */
class RoomRegistry {
    private val rooms = ConcurrentHashMap<String, Room>()

    fun getOrCreate(roomId: String, targetLiveOffsetMs: Long): Room =
        rooms.computeIfAbsent(roomId) { Room(it, targetLiveOffsetMs) }

    fun removeIfEmpty(room: Room, isEmpty: Boolean) {
        if (isEmpty) rooms.remove(room.id, room)
    }

    fun count(): Int = rooms.size
}
