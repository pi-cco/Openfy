package com.openfy.app.data.convert

import com.openfy.app.BuildConfig

/**
 * Ordered fallback providers, configured at build time via environment variables or the
 * untracked local.properties file (see README -> Build & Install). No private API keys are
 * bundled in the repository; keyed providers are only enabled when a key is supplied.
 *
 * Public/community endpoints can change, rate-limit, or disappear without notice.
 */
object ProviderConfig {
    val providers: List<ConvertProvider> = buildList {
        BuildConfig.FALLBACK_AUDIO_ENDPOINT.trim().trimEnd('/').takeIf { it.isNotEmpty() }?.let { endpoint ->
            add(InvidiousAudioProvider(name = "Audio mirror", baseUrl = endpoint))
        }
        val converterKey = BuildConfig.CONVERTER_API_KEY.trim()
        val converterEndpoint = BuildConfig.CONVERTER_ENDPOINT.trim()
        if (converterKey.isNotEmpty() && converterEndpoint.isNotEmpty()) {
            add(
                JsonPostProvider(
                    name = "Audio converter",
                    endpoint = converterEndpoint,
                    apiKey = converterKey,
                    authScheme = "Api-Key"
                )
            )
        }
        BuildConfig.SECONDARY_CONVERTER_ENDPOINT.trim().trimEnd('/').takeIf { it.isNotEmpty() }?.let { endpoint ->
            add(VeviozJobProvider(name = "Fallback converter", baseUrl = endpoint))
        }
    }
}
