package com.openspotify.app.data.convert

import com.openspotify.app.data.model.ProviderStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class FallbackConvertProvider(private val providers: List<ConvertProvider>) {
    private val mutex = Mutex()
    private var preferredIndex = 0
    private var lastStatuses: List<ProviderStatus> = emptyList()

    suspend fun resolveMp3(sourceUrl: String): Pair<Mp3Result, List<ProviderStatus>> {
        val statuses = mutableListOf<ProviderStatus>()
        val start = mutex.withLock { preferredIndex }
        for (offset in providers.indices) {
            val index = (start + offset) % providers.size
            val provider = providers[index]
            try {
                val result = provider.resolveMp3(sourceUrl)
                statuses.add(ProviderStatus(provider.name, true, "ok"))
                mutex.withLock {
                    preferredIndex = index
                    lastStatuses = statuses.toList()
                }
                return result to statuses
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                statuses.add(ProviderStatus(provider.name, false, e.message ?: "failed"))
            }
        }
        mutex.withLock { lastStatuses = statuses.toList() }
        throw ConvertException("All providers failed: " + statuses.joinToString { "${it.name}=${it.message}" })
    }

    suspend fun statuses(): List<ProviderStatus> = mutex.withLock {
        if (lastStatuses.isNotEmpty()) {
            lastStatuses
        } else {
            providers.mapIndexed { index, p ->
                ProviderStatus(p.name, index == preferredIndex, if (index == preferredIndex) "preferred" else "available")
            }
        }
    }
}
