package com.openspotify.app.player

internal object QueueReorderPolicy {
    fun <T> move(items: List<T>, from: Int, to: Int): List<T> {
        if (items.isEmpty() || from !in items.indices) return items
        val target = to.coerceIn(0, items.lastIndex)
        if (from == target) return items
        val copy = items.toMutableList()
        val moved = copy.removeAt(from)
        copy.add(target, moved)
        return copy
    }

    fun moveIndex(currentIndex: Int, from: Int, to: Int): Int {
        if (currentIndex < 0 || from < 0) return currentIndex
        val target = to.coerceAtLeast(0)
        if (from == target) return currentIndex
        return when {
            from == currentIndex -> target
            from < currentIndex && target >= currentIndex -> currentIndex - 1
            from > currentIndex && target <= currentIndex -> currentIndex + 1
            else -> currentIndex
        }
    }

    fun retainUriOnRemove(remainingQueueIds: List<String>, removedId: String): Boolean =
        remainingQueueIds.any { it == removedId }

    fun retainUserQueuedOnRemove(
        remainingQueueIds: List<String>,
        currentIndex: Int,
        removedId: String
    ): Boolean {
        val upcomingStart = (currentIndex + 1).coerceAtLeast(0)
        if (upcomingStart >= remainingQueueIds.size) return false
        for (i in upcomingStart until remainingQueueIds.size) {
            if (remainingQueueIds[i] == removedId) return true
        }
        return false
    }

    fun pruneUserQueued(
        userQueuedIds: Set<String>,
        queueIds: List<String>,
        currentIndex: Int
    ): Set<String> {
        if (userQueuedIds.isEmpty() || currentIndex < 0) return userQueuedIds
        return userQueuedIds.filterTo(mutableSetOf()) { id ->
            retainUserQueuedOnRemove(queueIds, currentIndex, id)
        }
    }
}
