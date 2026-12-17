package com.openspotify.app.data.model

data class ProviderStatus(
    val name: String,
    val ok: Boolean,
    val message: String = ""
)
