package com.openspotify.app.data.network

import com.openspotify.app.data.model.DownloadNetworkMode

/** Outcome of checking whether a download may run on the current network. */
enum class DownloadConnectivityResult {
    ALLOWED,
    OFFLINE,
    WIFI_ONLY
}

/**
 * Pure connectivity rules shared by search, artist refresh, and downloads.
 * Android callers translate ConnectivityManager/NetworkCapabilities into booleans
 * so these decisions stay testable on the JVM.
 */
object ConnectivityPolicy {
    const val OFFLINE_MESSAGE = "No internet connection. Check your network and try again."
    const val DOWNLOAD_OFFLINE_MESSAGE = "No internet connection. Downloads need a connection."
    const val DOWNLOAD_WIFI_ONLY_MESSAGE =
        "Downloads are set to Wi-Fi only. Connect to Wi-Fi or change download network setting."

    /**
     * A usable internet connection needs an active network plus either INTERNET
     * or VALIDATED. VALIDATED is stronger proof, but it can lag after connectivity
     * changes (notably on emulators), so INTERNET is accepted as well.
     */
    fun hasInternetAccess(
        hasActiveNetwork: Boolean,
        hasInternetCapability: Boolean,
        hasValidatedCapability: Boolean = false
    ): Boolean {
        if (!hasActiveNetwork) return false
        return hasInternetCapability || hasValidatedCapability
    }

    fun isWifiOrEthernet(
        hasWifiTransport: Boolean,
        hasEthernetTransport: Boolean
    ): Boolean = hasWifiTransport || hasEthernetTransport

    fun downloadDecision(
        hasActiveNetwork: Boolean,
        hasInternetCapability: Boolean,
        hasValidatedCapability: Boolean = false,
        hasWifiTransport: Boolean = false,
        hasEthernetTransport: Boolean = false,
        mode: DownloadNetworkMode
    ): DownloadConnectivityResult {
        if (!hasInternetAccess(hasActiveNetwork, hasInternetCapability, hasValidatedCapability)) {
            return DownloadConnectivityResult.OFFLINE
        }
        if (mode == DownloadNetworkMode.WIFI_ONLY &&
            !isWifiOrEthernet(hasWifiTransport, hasEthernetTransport)
        ) {
            return DownloadConnectivityResult.WIFI_ONLY
        }
        return DownloadConnectivityResult.ALLOWED
    }

    fun canDownload(
        hasActiveNetwork: Boolean,
        hasInternetCapability: Boolean,
        hasValidatedCapability: Boolean = false,
        hasWifiTransport: Boolean = false,
        hasEthernetTransport: Boolean = false,
        mode: DownloadNetworkMode
    ): Boolean = downloadDecision(
        hasActiveNetwork = hasActiveNetwork,
        hasInternetCapability = hasInternetCapability,
        hasValidatedCapability = hasValidatedCapability,
        hasWifiTransport = hasWifiTransport,
        hasEthernetTransport = hasEthernetTransport,
        mode = mode
    ) == DownloadConnectivityResult.ALLOWED
}
