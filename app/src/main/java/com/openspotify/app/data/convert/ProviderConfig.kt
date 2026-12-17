package com.openspotify.app.data.convert

/**
 * Providers tried in order with automatic fallback.
 *
 * Invidious is a public, undocumented JSON API that returns YouTube's signed
 * direct audio URLs; it is the reliable path. Cobalt and Vevioz are kept as
 * MP3 converter fallbacks and can break or require verification without notice.
 */
object ProviderConfig {
    private const val COBALT_API_KEY = "b05007aa-bb63-4267-a66e-78f8e10bf9bf"

    val providers: List<ConvertProvider> = listOf(
        InvidiousAudioProvider(
            name = "Invidious",
            baseUrl = "https://yt.chocolatemoo53.com"
        ),
        JsonPostProvider(
            name = "Cobalt",
            endpoint = "https://dwnld.nichind.dev/",
            apiKey = COBALT_API_KEY,
            authScheme = "Api-Key"
        ),
        VeviozJobProvider(
            name = "Vevioz",
            baseUrl = "https://api.vevioz.com"
        )
    )
}
