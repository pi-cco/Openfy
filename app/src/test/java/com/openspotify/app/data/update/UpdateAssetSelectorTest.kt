package com.openspotify.app.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateAssetSelectorTest {

    @Test
    fun selectsHighestPriorityExactAbiMatchOverLowerAbiAndUniversal() {
        val assets = listOf(
            apkAsset(1L, "Openfy-x86_64.apk"),
            apkAsset(2L, "Openfy-universal.apk"),
            apkAsset(3L, "Openfy-armeabi-v7a.apk"),
            apkAsset(4L, "Openfy-arm64-v8a.apk"),
            apkAsset(5L, "Openfy-release.apk")
        )

        val chosen = UpdateAssetSelector.selectBestApk(assets, listOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("Openfy-arm64-v8a.apk", chosen?.name)
    }

    @Test
    fun fallsBackToSecondarySupportedAbiBeforeUniversal() {
        val assets = listOf(
            apkAsset(1L, "Openfy-x86_64.apk"),
            apkAsset(2L, "Openfy-universal.apk"),
            apkAsset(3L, "Openfy-armeabi-v7a.apk")
        )

        val chosen = UpdateAssetSelector.selectBestApk(assets, listOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("Openfy-armeabi-v7a.apk", chosen?.name)
    }

    @Test
    fun prefersUniversalOverGenericNonAbiApk() {
        val assets = listOf(
            apkAsset(1L, "Openfy-release.apk"),
            apkAsset(2L, "Openfy-universal-release.apk")
        )

        val chosen = UpdateAssetSelector.selectBestApk(assets, listOf("arm64-v8a"))
        assertEquals("Openfy-universal-release.apk", chosen?.name)
    }

    @Test
    fun usesGenericApkAndExcludesIncompatibleAbiApks() {
        val assetsWithGeneric = listOf(
            apkAsset(1L, "Openfy-x86_64.apk"),
            apkAsset(2L, "Openfy-v1.0.2-release.apk")
        )
        assertEquals(
            "Openfy-v1.0.2-release.apk",
            UpdateAssetSelector.selectBestApk(assetsWithGeneric, listOf("arm64-v8a"))?.name
        )

        val onlyIncompatible = listOf(
            apkAsset(1L, "Openfy-x86_64.apk"),
            apkAsset(2L, "Openfy-x86.apk")
        )
        assertNull(UpdateAssetSelector.selectBestApk(onlyIncompatible, listOf("arm64-v8a", "armeabi-v7a")))
    }

    @Test
    fun distinguishesX86FromX86_64Accurately() {
        assertEquals("x86_64", UpdateAssetSelector.detectAbiTag("Openfy-1.0.3-x86_64-release.apk"))
        assertEquals("x86", UpdateAssetSelector.detectAbiTag("Openfy-1.0.3-x86-release.apk"))

        val assets = listOf(apkAsset(1L, "Openfy-1.0.3-x86_64.apk"))
        assertNull(UpdateAssetSelector.selectBestApk(assets, listOf("x86")))
        assertEquals(
            "Openfy-1.0.3-x86_64.apk",
            UpdateAssetSelector.selectBestApk(assets, listOf("x86_64", "x86"))?.name
        )
    }

    @Test
    fun ignoresNonApkZeroByteStarterAndUntrustedAssets() {
        val assets = listOf(
            ReleaseAsset(
                id = 1L,
                name = "Openfy-v1.0.3.apk.sha256",
                downloadUrl = "https://github.com/pi-cco/Openfy/releases/download/v1.0.3/Openfy-v1.0.3.apk.sha256",
                sizeBytes = 96L
            ),
            ReleaseAsset(
                id = 2L,
                name = "Openfy-empty.apk",
                downloadUrl = "https://github.com/pi-cco/Openfy/releases/download/v1.0.3/Openfy-empty.apk",
                sizeBytes = 0L
            ),
            ReleaseAsset(
                id = 3L,
                name = "Openfy-uploading.apk",
                downloadUrl = "https://github.com/pi-cco/Openfy/releases/download/v1.0.3/Openfy-uploading.apk",
                sizeBytes = 10_000_000L,
                state = "starter"
            ),
            ReleaseAsset(
                id = 4L,
                name = "Openfy-http.apk",
                downloadUrl = "http://github.com/pi-cco/Openfy/releases/download/v1.0.3/Openfy-http.apk",
                sizeBytes = 10_000_000L
            ),
            ReleaseAsset(
                id = 5L,
                name = "Openfy-evil.apk",
                downloadUrl = "https://evil.example.com/Openfy-evil.apk",
                sizeBytes = 10_000_000L
            ),
            apkAsset(6L, "Openfy-valid.apk")
        )

        assertEquals(
            "Openfy-valid.apk",
            UpdateAssetSelector.selectBestApk(assets, listOf("arm64-v8a"))?.name
        )
    }

    @Test
    fun prefersReleaseOverDebugApkAtSameTier() {
        val assets = listOf(
            apkAsset(1L, "Openfy-arm64-v8a-debug.apk"),
            apkAsset(2L, "Openfy-arm64-v8a-release.apk")
        )

        assertEquals(
            "Openfy-arm64-v8a-release.apk",
            UpdateAssetSelector.selectBestApk(assets, listOf("arm64-v8a"))?.name
        )
    }

    @Test
    fun validatesTrustedGitHubHttpsHostsStrictly() {
        assertTrue(UpdateAssetSelector.isTrustedGitHubHttpsUrl("https://github.com/pi-cco/Openfy/releases/download/v1.0.2/app.apk"))
        assertTrue(UpdateAssetSelector.isTrustedGitHubHttpsUrl("https://api.github.com/repos/pi-cco/Openfy/releases"))
        assertTrue(UpdateAssetSelector.isTrustedGitHubHttpsUrl("https://objects.githubusercontent.com/github-production-release-asset/123"))
        assertTrue(UpdateAssetSelector.isTrustedGitHubHttpsUrl("https://release-assets.githubusercontent.com/123"))

        assertFalse(UpdateAssetSelector.isTrustedGitHubHttpsUrl("http://github.com/pi-cco/Openfy"))
        assertFalse(UpdateAssetSelector.isTrustedGitHubHttpsUrl("https://evilgithub.com/app.apk"))
        assertFalse(UpdateAssetSelector.isTrustedGitHubHttpsUrl("https://github.com.evil.com/app.apk"))
        assertFalse(UpdateAssetSelector.isTrustedGitHubHttpsUrl("https://github.com@evil.com/app.apk"))
        assertFalse(UpdateAssetSelector.isTrustedGitHubHttpsUrl("https://notgithubusercontent.com/app.apk"))
        assertFalse(UpdateAssetSelector.isTrustedGitHubHttpsUrl(""))
        assertFalse(UpdateAssetSelector.isTrustedGitHubHttpsUrl(null))
    }

    private fun apkAsset(id: Long, name: String) = ReleaseAsset(
        id = id,
        name = name,
        downloadUrl = "https://github.com/pi-cco/Openfy/releases/download/v1.0.3/$name",
        sizeBytes = 100_000_000L,
        state = "uploaded"
    )
}
