package com.victordaud.shared.timeline

import com.victordaud.shared.protocol.TimelineEvent

/**
 * Holds reactions and chat until the local player reaches the moment they belong to.
 *
 * Each event carries the stream position it was posted at. A friend who is 300 ms behind gets the
 * event from the server at once, but it stays here until their own player reaches that position,
 * so the "GOAL!" reaction never spoils the goal.
 */
class ReactionTimeline(private val maxPending: Int = DEFAULT_MAX_PENDING) {
    // Kept sorted by mediaTimeMs, so the due events are always at the front.
    private val pending = ArrayList<TimelineEvent>()
    private val seenIds = HashSet<String>()

    fun add(event: TimelineEvent) {
        if (!seenIds.add(event.id)) return // Ignore duplicates (e.g. after a reconnect).
        // binarySearch returns (-(insertion point) - 1) when the key isn't present.
        val index = pending.binarySearch { it.mediaTimeMs.compareTo(event.mediaTimeMs) }
        val insertAt = if (index >= 0) index + 1 else -(index + 1)
        pending.add(insertAt, event)
        while (pending.size > maxPending) pending.removeAt(0)
    }

    /** Removes and returns, oldest first, every event at or before [currentMediaTimeMs]. */
    fun release(currentMediaTimeMs: Long): List<TimelineEvent> {
        val dueCount = pending.indexOfFirst { it.mediaTimeMs > currentMediaTimeMs }.let {
            if (it ==
                -1
            ) {
                pending.size
            } else {
                it
            }
        }
        if (dueCount == 0) return emptyList()
        val due = pending.subList(0, dueCount).toList()
        pending.subList(0, dueCount).clear()
        return due
    }

    val pendingCount: Int get() = pending.size

    private companion object {
        const val DEFAULT_MAX_PENDING = 500
    }
}
