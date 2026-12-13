package com.victordaud.shared.timeline

import com.victordaud.shared.protocol.EventBody
import com.victordaud.shared.protocol.TimelineEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReactionTimelineTest {
    private fun event(id: String, at: Long) =
        TimelineEvent(id, authorId = "a", authorName = "Ana", mediaTimeMs = at, body = EventBody.Reaction("🔥"))

    @Test
    fun eventsWaitUntilThePlayerReachesThem() {
        val timeline = ReactionTimeline()
        timeline.add(event("1", at = 10_000))
        assertTrue(timeline.release(9_999).isEmpty())
        assertEquals(listOf("1"), timeline.release(10_000).map { it.id })
        assertTrue(timeline.release(20_000).isEmpty(), "released events are not released twice")
    }

    @Test
    fun releasesInTimelineOrderEvenIfReceivedOutOfOrder() {
        val timeline = ReactionTimeline()
        timeline.add(event("late", at = 3_000))
        timeline.add(event("early", at = 1_000))
        timeline.add(event("middle", at = 2_000))
        assertEquals(listOf("early", "middle"), timeline.release(2_500).map { it.id })
        assertEquals(1, timeline.pendingCount)
    }

    @Test
    fun duplicatesAreIgnored() {
        val timeline = ReactionTimeline()
        timeline.add(event("1", 1_000))
        timeline.add(event("1", 1_000))
        assertEquals(1, timeline.release(5_000).size)
    }

    @Test
    fun dropsTheOldestWhenFull() {
        val timeline = ReactionTimeline(maxPending = 2)
        timeline.add(event("1", 1_000))
        timeline.add(event("2", 2_000))
        timeline.add(event("3", 3_000))
        assertEquals(listOf("2", "3"), timeline.release(5_000).map { it.id })
    }
}
