package com.openspotify.app.data.search

data class InnertubeContinuationPage<T>(
    val items: List<T>,
    val continuationToken: String?
)

internal object InnertubeContinuationPagination {
    suspend fun <T> collect(
        initialItems: List<T>,
        continuationToken: String?,
        limit: Int,
        fetchNext: suspend (String) -> InnertubeContinuationPage<T>
    ): List<T> {
        require(limit >= 0) { "Page limit must not be negative" }
        val items = initialItems.take(limit).toMutableList()
        val seenTokens = mutableSetOf<String>()
        var token = continuationToken
        while (items.size < limit && !token.isNullOrBlank() && seenTokens.add(token)) {
            val nextPage = fetchNext(token)
            items += nextPage.items.take(limit - items.size)
            token = nextPage.continuationToken
        }
        return items
    }
}
