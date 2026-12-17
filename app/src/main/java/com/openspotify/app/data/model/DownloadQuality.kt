package com.openspotify.app.data.model

enum class DownloadQuality(
    val label: String,
    val bitrateKbps: Int?,
    val description: String
) {
    HIGH("High", null, "Original quality · uses more space"),
    BALANCED("Balanced", 160, "160 kbps · good compromise"),
    LOW("Low", 96, "96 kbps · uses less space");

    val menuLabel: String get() = if (bitrateKbps == null) label else "$label · $bitrateKbps kbps"
}
