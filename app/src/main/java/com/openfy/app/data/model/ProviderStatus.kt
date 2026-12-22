package com.openfy.app.data.model

data class ProviderStatus(
    val name: String,
    val ok: Boolean,
    val message: String = ""
)
