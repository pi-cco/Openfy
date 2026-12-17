package com.openspotify.app.data.convert

/**
 * Optional test provider: point this at any stable public MP3 URL to test the full
 * download/playback pipeline without depending on a live converter service.
 */
class MockMp3Provider(private val directUrl: String) : ConvertProvider {
    override val name = "local-test"
    override suspend fun resolveMp3(sourceUrl: String): Mp3Result = Mp3Result(directUrl)
}
