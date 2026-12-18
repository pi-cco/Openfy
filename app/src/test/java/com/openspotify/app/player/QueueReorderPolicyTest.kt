package com.openspotify.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueReorderPolicyTest {
    @Test
    fun moveDownByOneMovesItemToTargetFinalIndex() {
        val items = listOf("a", "b", "c", "d")
        assertEquals(listOf("a", "c", "b", "d"), QueueReorderPolicy.move(items, from = 1, to = 2))
    }

    @Test
    fun moveUpByOneMovesItemToTargetFinalIndex() {
        val items = listOf("a", "b", "c", "d")
        assertEquals(listOf("a", "c", "b", "d"), QueueReorderPolicy.move(items, from = 2, to = 1))
    }

    @Test
    fun moveClampsTargetBoundariesAndIgnoresInvalidSource() {
        val items = listOf("a", "b", "c", "d")
        assertEquals(listOf("a", "c", "d", "b"), QueueReorderPolicy.move(items, from = 1, to = 99))
        assertEquals(listOf("c", "a", "b", "d"), QueueReorderPolicy.move(items, from = 2, to = -5))
        assertEquals(items, QueueReorderPolicy.move(items, from = -1, to = 2))
        assertEquals(items, QueueReorderPolicy.move(items, from = 1, to = 1))
        assertEquals(emptyList<String>(), QueueReorderPolicy.move(emptyList<String>(), from = 0, to = 1))
    }

    @Test
    fun moveIndexTracksCurrentItemAcrossAllRelativePositions() {
        // Moving the current item itself
        assertEquals(2, QueueReorderPolicy.moveIndex(currentIndex = 1, from = 1, to = 2))
        assertEquals(0, QueueReorderPolicy.moveIndex(currentIndex = 2, from = 2, to = 0))

        // Moving an earlier item onto or past currentIndex shifts currentIndex left
        assertEquals(1, QueueReorderPolicy.moveIndex(currentIndex = 2, from = 0, to = 2))
        assertEquals(1, QueueReorderPolicy.moveIndex(currentIndex = 2, from = 0, to = 3))

        // Moving a later item onto or before currentIndex shifts currentIndex right
        assertEquals(2, QueueReorderPolicy.moveIndex(currentIndex = 1, from = 3, to = 1))
        assertEquals(2, QueueReorderPolicy.moveIndex(currentIndex = 1, from = 3, to = 0))

        // Moves that do not cross currentIndex leave it unchanged
        assertEquals(1, QueueReorderPolicy.moveIndex(currentIndex = 1, from = 2, to = 3))
        assertEquals(2, QueueReorderPolicy.moveIndex(currentIndex = 2, from = 0, to = 1))
        assertEquals(-1, QueueReorderPolicy.moveIndex(currentIndex = -1, from = 0, to = 1))
    }

    @Test
    fun retainUriOnRemoveKeepsUriWhenDuplicateRemainsInQueue() {
        assertTrue(QueueReorderPolicy.retainUriOnRemove(listOf("a", "b", "a"), removedId = "a"))
        assertFalse(QueueReorderPolicy.retainUriOnRemove(listOf("a", "b"), removedId = "c"))
    }

    @Test
    fun retainUserQueuedOnRemoveOnlyConsidersUpcomingCopies() {
        assertTrue(
            QueueReorderPolicy.retainUserQueuedOnRemove(
                remainingQueueIds = listOf("a", "b", "b"),
                currentIndex = 0,
                removedId = "b"
            )
        )
        assertFalse(
            QueueReorderPolicy.retainUserQueuedOnRemove(
                remainingQueueIds = listOf("b", "a", "c"),
                currentIndex = 1,
                removedId = "b"
            )
        )
        assertFalse(
            QueueReorderPolicy.retainUserQueuedOnRemove(
                remainingQueueIds = listOf("a", "b"),
                currentIndex = 1,
                removedId = "b"
            )
        )
    }

    @Test
    fun retainUserQueuedAndPruneUserQueuedKeepIdWhenDuplicateExistsAfterCurrentIndex() {
        val queueIds = listOf("a", "b", "c", "b")
        assertTrue(
            QueueReorderPolicy.retainUserQueuedOnRemove(
                remainingQueueIds = queueIds,
                currentIndex = 1,
                removedId = "b"
            )
        )
        assertEquals(
            setOf("b", "c"),
            QueueReorderPolicy.pruneUserQueued(
                userQueuedIds = setOf("a", "b", "c"),
                queueIds = queueIds,
                currentIndex = 1
            )
        )
        assertEquals(
            emptySet<String>(),
            QueueReorderPolicy.pruneUserQueued(
                userQueuedIds = setOf("a", "b", "c"),
                queueIds = queueIds,
                currentIndex = 3
            )
        )
    }
}
