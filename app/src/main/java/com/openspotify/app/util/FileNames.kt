package com.openspotify.app.util

object FileNames {
    fun safe(value: String) = value.replace(Regex("[^A-Za-z0-9 ._-]"), "_").take(120)
}
