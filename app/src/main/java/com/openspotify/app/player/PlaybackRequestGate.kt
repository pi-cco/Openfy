package com.openspotify.app.player

internal class PlaybackRequestGate {
    private var latestRequest = 0L

    @Synchronized
    fun begin(): Long {
        latestRequest += 1
        return latestRequest
    }

    @Synchronized
    fun current(): Long = latestRequest

    @Synchronized
    fun runIfLatest(request: Long, action: () -> Unit): Boolean {
        if (request != latestRequest) return false
        action()
        return true
    }
}
