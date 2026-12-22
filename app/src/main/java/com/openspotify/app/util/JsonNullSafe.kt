package com.openspotify.app.util

import org.json.JSONObject

fun JSONObject.optNullableString(key: String): String? =
    if (!has(key) || isNull(key)) null
    else optString(key, "").trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
