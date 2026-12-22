package com.openspotify.app.data.update

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleaseParserTest {

    private val arm64Abis = listOf("arm64-v8a", "armeabi-v7a")

    @Test
    fun parsesRealOpenfyReleaseFixtureWithNativeAssetDigest() {
        val digestHex = "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90"
        val json = JSONArray().put(
            JSONObject()
                .put("id", 214567890L)
                .put("tag_name", "v1.0.2")
                .put("name", "Openfy v1.0.2")
                .put("draft", false)
                .put("prerelease", false)
                .put("published_at", "2026-04-12T19:45:00Z")
                .put("html_url", "https://github.com/pi-cco/Openfy/releases/tag/v1.0.2")
                .put("body", "## What's New\n- Faster playback resume\n- Improved offline search")
                .put(
                    "assets",
                    JSONArray().put(
                        JSONObject()
                            .put("id", 987654321L)
                            .put("name", "Openfy-v1.0.2-release.apk")
                            .put("size", 118_489_088L)
                            .put("content_type", "application/vnd.android.package-archive")
                            .put("state", "uploaded")
                            .put("digest", "sha256:$digestHex")
                            .put(
                                "browser_download_url",
                                "https://github.com/pi-cco/Openfy/releases/download/v1.0.2/Openfy-v1.0.2-release.apk"
                            )
                    )
                )
        ).toString()

        val release = GitHubReleaseParser.selectLatestRelease(json, arm64Abis)
        assertNotNull(release)
        assertEquals("v1.0.2", release!!.tagName)
        assertEquals(SemanticVersion(1, 0, 2), release.version)
        assertEquals("Openfy v1.0.2", release.title)
        assertEquals("Openfy-v1.0.2-release.apk", release.apkAsset.name)
        assertEquals(118_489_088L, release.apkAsset.sizeBytes)
        assertEquals(digestHex, release.apkAsset.sha256)
        assertEquals(digestHex, release.expectedSha256)
        assertNull(release.checksumAssetUrl)

        val updateFromOld = GitHubReleaseParser.selectUpdate(json, SemanticVersion(1, 0, 1), arm64Abis)
        assertNotNull(updateFromOld)
        val updateFromSame = GitHubReleaseParser.selectUpdate(json, SemanticVersion(1, 0, 2), arm64Abis)
        assertNull(updateFromSame)
    }

    @Test
    fun ignoresDraftsPrereleasesAndSelectsHighestCompatibleStableVersion() {
        val json = JSONArray()
            .put(
                releaseJson(
                    id = 1L,
                    tag = "v1.0.5",
                    draft = true,
                    prerelease = false,
                    apkName = "Openfy-v1.0.5.apk"
                )
            )
            .put(
                releaseJson(
                    id = 2L,
                    tag = "v1.0.4-rc.1",
                    draft = false,
                    prerelease = true,
                    apkName = "Openfy-v1.0.4-rc.1.apk"
                )
            )
            .put(
                releaseJson(
                    id = 3L,
                    tag = "v1.0.4",
                    draft = false,
                    prerelease = false,
                    apkName = "Openfy-v1.0.4-x86_64.apk" // Incompatible ABI for ARM64
                )
            )
            .put(
                releaseJson(
                    id = 4L,
                    tag = "v1.0.2",
                    draft = false,
                    prerelease = false,
                    apkName = "Openfy-v1.0.2.apk"
                )
            )
            .put(
                releaseJson(
                    id = 5L,
                    tag = "v1.0.3",
                    draft = false,
                    prerelease = false,
                    apkName = "Openfy-v1.0.3-arm64-v8a.apk"
                )
            )
            .toString()

        val selected = GitHubReleaseParser.selectLatestRelease(json, arm64Abis)
        assertNotNull(selected)
        assertEquals("v1.0.3", selected!!.tagName)
        assertEquals("Openfy-v1.0.3-arm64-v8a.apk", selected.apkAsset.name)
    }

    @Test
    fun handlesExplicitJsonNullDigestAndFallsBackToCompanionAndBody() {
        val bodyHash = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val json = JSONArray().put(
            JSONObject()
                .put("id", 10L)
                .put("tag_name", "v1.1.0")
                .put("name", JSONObject.NULL)
                .put("draft", false)
                .put("prerelease", false)
                .put("published_at", "2026-06-01T10:00:00Z")
                .put("html_url", "https://github.com/pi-cco/Openfy/releases/tag/v1.1.0")
                .put("body", "SHA-256: `$bodyHash`")
                .put(
                    "assets",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("id", 101L)
                                .put("name", "Openfy-v1.1.0.apk")
                                .put("size", 50_000_000L)
                                .put("state", "uploaded")
                                .put("digest", JSONObject.NULL)
                                .put(
                                    "browser_download_url",
                                    "https://github.com/pi-cco/Openfy/releases/download/v1.1.0/Openfy-v1.1.0.apk"
                                )
                        )
                        .put(
                            JSONObject()
                                .put("id", 102L)
                                .put("name", "Openfy-v1.1.0.apk.sha256")
                                .put("size", 96L)
                                .put("state", "uploaded")
                                .put("digest", JSONObject.NULL)
                                .put(
                                    "browser_download_url",
                                    "https://github.com/pi-cco/Openfy/releases/download/v1.1.0/Openfy-v1.1.0.apk.sha256"
                                )
                        )
                )
        ).toString()

        val release = GitHubReleaseParser.selectLatestRelease(json, arm64Abis)
        assertNotNull(release)
        assertEquals("v1.1.0", release!!.title)
        assertNull(release.apkAsset.sha256)
        assertEquals(bodyHash, release.expectedSha256)
        assertEquals(
            "https://github.com/pi-cco/Openfy/releases/download/v1.1.0/Openfy-v1.1.0.apk.sha256",
            release.checksumAssetUrl
        )
    }

    @Test
    fun parsesCompanionChecksumFormatsAccurately() {
        val hashArm64 = "1111111111111111111111111111111111111111111111111111111111111111"
        val hashUniversal = "2222222222222222222222222222222222222222222222222222222222222222"

        // Single bare hash
        assertEquals(
            hashArm64,
            GitHubReleaseParser.parseChecksumText("  $hashArm64  \n", "Openfy-arm64.apk")
        )

        // GNU sha256sum multi-line with binary asterisk and relative paths
        val gnuSums = """
            $hashArm64  ./dist/Openfy-arm64-v8a.apk
            $hashUniversal *Openfy-universal.apk
        """.trimIndent()
        assertEquals(
            hashArm64,
            GitHubReleaseParser.parseChecksumText(gnuSums, "Openfy-arm64-v8a.apk")
        )
        assertEquals(
            hashUniversal,
            GitHubReleaseParser.parseChecksumText(gnuSums, "Openfy-universal.apk")
        )
        assertNull(
            GitHubReleaseParser.parseChecksumText(gnuSums, "Openfy-x86_64.apk")
        )

        // BSD format
        val bsdSum = "SHA256 (Openfy-v1.0.3.apk) = ${hashUniversal.uppercase()}"
        assertEquals(
            hashUniversal,
            GitHubReleaseParser.parseChecksumText(bsdSum, "Openfy-v1.0.3.apk")
        )
    }

    @Test
    fun extractsSha256FromReleaseBodyDefensively() {
        val hashA = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        val hashB = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"

        val multiApkBody = """
            ### Checksums
            | File | SHA-256 |
            | --- | --- |
            | `Openfy-arm64-v8a.apk` | `$hashA` |
            | `Openfy-universal.apk` | `$hashB` |
        """.trimIndent()

        assertEquals(
            hashA,
            GitHubReleaseParser.extractSha256FromBody(multiApkBody, "Openfy-arm64-v8a.apk")
        )
        assertEquals(
            hashB,
            GitHubReleaseParser.extractSha256FromBody(multiApkBody, "Openfy-universal.apk")
        )
        // Must not guess when multiple hashes exist and filename does not match.
        assertNull(
            GitHubReleaseParser.extractSha256FromBody(multiApkBody, "Openfy-armeabi-v7a.apk")
        )

        // Must ignore 40-char git commit SHAs.
        val commitBody = "Built from commit 0123456789abcdef0123456789abcdef01234567"
        assertNull(GitHubReleaseParser.extractSha256FromBody(commitBody, "Openfy.apk"))
    }

    @Test
    fun rejectsUntrustedUrlsAndMalformedJson() {
        val untrustedJson = JSONArray().put(
            JSONObject()
                .put("id", 1L)
                .put("tag_name", "v2.0.0")
                .put("draft", false)
                .put("prerelease", false)
                .put("html_url", "https://evil.example/release")
                .put(
                    "assets",
                    JSONArray().put(
                        JSONObject()
                            .put("id", 2L)
                            .put("name", "Openfy-v2.0.0.apk")
                            .put("size", 10_000_000L)
                            .put("state", "uploaded")
                            .put("browser_download_url", "https://evil.example/Openfy-v2.0.0.apk")
                    )
                )
        ).toString()

        assertNull(GitHubReleaseParser.selectLatestRelease(untrustedJson, arm64Abis))
        assertTrue(GitHubReleaseParser.parseReleases("not valid json", arm64Abis).isEmpty())
    }

    private fun releaseJson(
        id: Long,
        tag: String,
        draft: Boolean,
        prerelease: Boolean,
        apkName: String
    ): JSONObject = JSONObject()
        .put("id", id)
        .put("tag_name", tag)
        .put("name", "Openfy $tag")
        .put("draft", draft)
        .put("prerelease", prerelease)
        .put("published_at", "2026-05-01T12:00:00Z")
        .put("html_url", "https://github.com/pi-cco/Openfy/releases/tag/$tag")
        .put(
            "assets",
            JSONArray().put(
                JSONObject()
                    .put("id", id * 10)
                    .put("name", apkName)
                    .put("size", 50_000_000L)
                    .put("state", "uploaded")
                    .put(
                        "browser_download_url",
                        "https://github.com/pi-cco/Openfy/releases/download/$tag/$apkName"
                    )
            )
        )
}
