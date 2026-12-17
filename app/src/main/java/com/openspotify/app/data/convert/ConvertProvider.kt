package com.openspotify.app.data.convert

data class Mp3Result(val url: String, val extension: String = "mp3")

interface ConvertProvider {
    val name: String
    suspend fun resolveMp3(sourceUrl: String): Mp3Result
}

class ConvertException(message: String) : Exception(message)
