package com.openspotify.app.data.search

import java.io.IOException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SearchProviderErrorPolicyTest {
    @Test
    fun mergeReturnsPartialResultsWhenSomeCategoriesFail() {
        val resolution = SearchResultPolicy.merge(
            listOf(
                SearchResultPolicy.Outcome(items = listOf("song")),
                SearchResultPolicy.Outcome<String>(error = IOException("offline")),
                SearchResultPolicy.Outcome(emptyList<String>())
            )
        )
        assertNull(SearchResultPolicy.failureOrNull(resolution))
        assertEquals(listOf("song"), SearchResultPolicy.resultsOrNull(resolution))
    }

    @Test
    fun mergeReturnsEmptyWhenAllCategoriesSucceedWithNoResults() {
        val resolution = SearchResultPolicy.merge(
            listOf(
                SearchResultPolicy.Outcome(emptyList<String>()),
                SearchResultPolicy.Outcome(emptyList<String>())
            )
        )
        assertNull(SearchResultPolicy.resultsOrNull(resolution))
        assertNull(SearchResultPolicy.failureOrNull(resolution))
        assertSame(SearchResultPolicy.Resolution.Empty, resolution)
    }

    @Test
    fun mergeThrowsMeaningfulNetworkErrorWhenAllCategoriesFail() {
        val failure = UnknownHostException("youtube.com")
        val resolution = SearchResultPolicy.merge(
            listOf(
                SearchResultPolicy.Outcome<String>(error = failure),
                SearchResultPolicy.Outcome<String>(error = IllegalStateException("wrapped", failure))
            )
        )
        val error = SearchResultPolicy.failureOrNull(resolution)
        assertNotNull(error)
        assertTrue(error is IOException)
        assertTrue(error!!.message.orEmpty().contains("No internet connection"))
        assertSame(failure, error.cause)
    }

    @Test
    fun mergeRethrowsFirstNonNetworkFailure() {
        val first = IllegalStateException("Innertube HTTP 500")
        val resolution = SearchResultPolicy.merge(
            listOf(
                SearchResultPolicy.Outcome<String>(error = first),
                SearchResultPolicy.Outcome<String>(error = IllegalStateException("second"))
            )
        )
        assertSame(first, SearchResultPolicy.failureOrNull(resolution))
    }

    @Test
    fun mergePreservesCancellation() {
        val cancellation = CancellationException("cancelled")
        try {
            SearchResultPolicy.merge(
                listOf(
                    SearchResultPolicy.Outcome(items = listOf("song")),
                    SearchResultPolicy.Outcome<String>(error = cancellation)
                )
            )
            fail("Expected cancellation to propagate")
        } catch (e: CancellationException) {
            assertSame(cancellation, e)
        }
    }

    @Test
    fun fallbackIsUsedWhenPrimaryFails() {
        val resolution = SearchResultPolicy.resolveWithFallback(
            primary = SearchResultPolicy.Outcome<String>(error = IOException("offline")),
            fallback = SearchResultPolicy.Outcome(items = listOf("fallback-song"))
        )
        assertNull(SearchResultPolicy.failureOrNull(resolution))
        assertEquals(listOf("fallback-song"), SearchResultPolicy.resultsOrNull(resolution))
    }

    @Test
    fun fallbackFailureSurfacesWhenPrimaryFailsToo() {
        val resolution = SearchResultPolicy.resolveWithFallback(
            primary = SearchResultPolicy.Outcome<String>(error = IOException("primary offline")),
            fallback = SearchResultPolicy.Outcome<String>(error = UnknownHostException("fallback offline"))
        )
        val error = SearchResultPolicy.failureOrNull(resolution)
        assertNotNull(error)
        assertTrue(error is IOException)
        assertTrue(error!!.message.orEmpty().contains("No internet connection"))
    }

    @Test
    fun fallbackErrorSurfacesWhenPrimaryWasLegitimatelyEmpty() {
        val resolution = SearchResultPolicy.resolveWithFallback(
            primary = SearchResultPolicy.Outcome(emptyList<String>()),
            fallback = SearchResultPolicy.Outcome<String>(error = IOException("offline"))
        )
        assertTrue(SearchResultPolicy.failureOrNull(resolution) is IOException)
    }

    @Test
    fun fallbackEmptySuccessWhenPrimaryFailedReturnsEmpty() {
        val resolution = SearchResultPolicy.resolveWithFallback(
            primary = SearchResultPolicy.Outcome<String>(error = IOException("offline")),
            fallback = SearchResultPolicy.Outcome(emptyList<String>())
        )
        assertNull(SearchResultPolicy.failureOrNull(resolution))
        assertNull(SearchResultPolicy.resultsOrNull(resolution))
        assertSame(SearchResultPolicy.Resolution.Empty, resolution)
    }

    @Test
    fun fallbackSuccessIsUsedWhenPrimaryWasLegitimatelyEmpty() {
        val resolution = SearchResultPolicy.resolveWithFallback(
            primary = SearchResultPolicy.Outcome(emptyList<String>()),
            fallback = SearchResultPolicy.Outcome(items = listOf("fallback-song"))
        )
        assertNull(SearchResultPolicy.failureOrNull(resolution))
        assertEquals(listOf("fallback-song"), SearchResultPolicy.resultsOrNull(resolution))
    }

    @Test
    fun primaryResultsWinWithoutRequiringFallback() {
        val resolution = SearchResultPolicy.resolveWithFallback(
            primary = SearchResultPolicy.Outcome(items = listOf("primary-song")),
            fallback = SearchResultPolicy.Outcome<String>(error = IOException("offline"))
        )
        assertNull(SearchResultPolicy.failureOrNull(resolution))
        assertEquals(listOf("primary-song"), SearchResultPolicy.resultsOrNull(resolution))
    }

    @Test
    fun fallbackPreservesCancellation() {
        val cancellation = CancellationException("cancelled")
        try {
            SearchResultPolicy.resolveWithFallback(
                primary = SearchResultPolicy.Outcome(emptyList<String>()),
                fallback = SearchResultPolicy.Outcome<String>(error = cancellation)
            )
            fail("Expected cancellation to propagate")
        } catch (e: CancellationException) {
            assertSame(cancellation, e)
        }
    }
}
