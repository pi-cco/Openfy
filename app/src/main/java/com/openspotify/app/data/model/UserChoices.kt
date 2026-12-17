package com.openspotify.app.data.model

/** What to do when a downloaded song has the same title as one already in the library. */
enum class DuplicateChoice(val label: String) {
    ASK("Ask"),
    REPLACE("Replace existing"),
    KEEP("Keep both"),
    SKIP("Skip duplicate")
}

/** Where the random "next song" recommendation is picked from. */
enum class RecommendationScope(val label: String) {
    SAME_COLLECTION("Same playlist/album"),
    ACROSS_COLLECTIONS("Across playlists")
}

enum class StreamingQuality(val label: String, val maxBitrateKbps: Int?) {
    HIGH("High", null),
    BALANCED("Balanced", 160),
    LOW("Low", 96)
}

enum class DataSaverMode(val label: String) {
    OFF("Off"),
    MOBILE_DATA("Mobile data only"),
    WIFI_ONLY("Wi-Fi only"),
    BOTH("Mobile data and Wi-Fi")
}

enum class DownloadNetworkMode(val label: String) {
    WIFI_ONLY("Wi-Fi only"),
    WIFI_OR_MOBILE("Wi-Fi or mobile data")
}