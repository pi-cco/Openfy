package com.openspotify.app.data.network

import com.openspotify.app.data.model.DownloadNetworkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectivityPolicyTest {
    @Test
    fun noActiveNetworkIsOfflineEvenWhenWifiOrMobileAllowsMobileData() {
        assertFalse(
            ConnectivityPolicy.canDownload(
                hasActiveNetwork = false,
                hasInternetCapability = false,
                hasValidatedCapability = false,
                hasWifiTransport = false,
                hasEthernetTransport = false,
                mode = DownloadNetworkMode.WIFI_OR_MOBILE
            )
        )
    }

    @Test
    fun internetCapabilityWithoutValidatedIsStillOnline() {
        // VALIDATED can lag right after a connection change (especially on emulators).
        assertTrue(
            ConnectivityPolicy.hasInternetAccess(
                hasActiveNetwork = true,
                hasInternetCapability = true,
                hasValidatedCapability = false
            )
        )
    }

    @Test
    fun validatedCapabilityIsAcceptedAsInternet() {
        assertTrue(
            ConnectivityPolicy.hasInternetAccess(
                hasActiveNetwork = true,
                hasInternetCapability = false,
                hasValidatedCapability = true
            )
        )
    }

    @Test
    fun activeNetworkWithoutInternetOrValidatedCapabilityIsOffline() {
        assertFalse(
            ConnectivityPolicy.hasInternetAccess(
                hasActiveNetwork = true,
                hasInternetCapability = false,
                hasValidatedCapability = false
            )
        )
    }

    @Test
    fun offlineTakesPrecedenceOverWifiOnlyMode() {
        assertEquals(
            DownloadConnectivityResult.OFFLINE,
            ConnectivityPolicy.downloadDecision(
                hasActiveNetwork = false,
                hasInternetCapability = false,
                hasValidatedCapability = false,
                hasWifiTransport = false,
                hasEthernetTransport = false,
                mode = DownloadNetworkMode.WIFI_ONLY
            )
        )
    }

    @Test
    fun wifiOnlyRejectsMobileDataWhenOnline() {
        assertEquals(
            DownloadConnectivityResult.WIFI_ONLY,
            ConnectivityPolicy.downloadDecision(
                hasActiveNetwork = true,
                hasInternetCapability = true,
                hasValidatedCapability = true,
                hasWifiTransport = false,
                hasEthernetTransport = false,
                mode = DownloadNetworkMode.WIFI_ONLY
            )
        )
    }

    @Test
    fun wifiOnlyAllowsWifiAndEthernet() {
        assertTrue(
            ConnectivityPolicy.canDownload(
                hasActiveNetwork = true,
                hasInternetCapability = true,
                hasValidatedCapability = true,
                hasWifiTransport = true,
                hasEthernetTransport = false,
                mode = DownloadNetworkMode.WIFI_ONLY
            )
        )
        assertTrue(
            ConnectivityPolicy.canDownload(
                hasActiveNetwork = true,
                hasInternetCapability = true,
                hasValidatedCapability = false,
                hasWifiTransport = false,
                hasEthernetTransport = true,
                mode = DownloadNetworkMode.WIFI_ONLY
            )
        )
    }

    @Test
    fun wifiOrMobileAllowsMobileWhenOnline() {
        assertTrue(
            ConnectivityPolicy.canDownload(
                hasActiveNetwork = true,
                hasInternetCapability = true,
                hasValidatedCapability = true,
                hasWifiTransport = false,
                hasEthernetTransport = false,
                mode = DownloadNetworkMode.WIFI_OR_MOBILE
            )
        )
    }

    @Test
    fun wifiOrMobileStillRejectsActiveNetworkWithoutInternet() {
        assertEquals(
            DownloadConnectivityResult.OFFLINE,
            ConnectivityPolicy.downloadDecision(
                hasActiveNetwork = true,
                hasInternetCapability = false,
                hasValidatedCapability = false,
                hasWifiTransport = true,
                hasEthernetTransport = false,
                mode = DownloadNetworkMode.WIFI_OR_MOBILE
            )
        )
    }
}
