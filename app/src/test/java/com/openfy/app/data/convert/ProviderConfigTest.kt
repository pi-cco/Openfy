package com.openfy.app.data.convert

import com.openfy.app.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderConfigTest {
    @Test
    fun keyedConverterIsEnabledOnlyWhenKeyIsConfigured() {
        assertEquals(
            BuildConfig.CONVERTER_API_KEY.isNotBlank(),
            ProviderConfig.providers.any { it is JsonPostProvider }
        )
    }

    @Test
    fun defaultFallbackProvidersUseNeutralDisplayNames() {
        assertTrue(ProviderConfig.providers.isNotEmpty())
        assertTrue(ProviderConfig.providers.all { it.name.isNotBlank() })
        assertTrue(
            ProviderConfig.providers.none { provider ->
                listOf("spotify", "youtube", "deezer", "invidious", "cobalt", "vevioz")
                    .any { provider.name.contains(it, ignoreCase = true) }
            }
        )
    }
}
