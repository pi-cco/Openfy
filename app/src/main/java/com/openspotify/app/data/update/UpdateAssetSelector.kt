package com.openspotify.app.data.update

import java.net.URI
import java.util.Locale

/**
 * Pure-JVM selector choosing the best compatible APK asset from a GitHub release for the
 * device's supported ABI list.
 */
object UpdateAssetSelector {

    private val X86_64_REGEX = Regex("(?<![a-z0-9])(x86[_-]64|amd64)(?![a-z0-9])")
    private val X86_REGEX = Regex("(?<![a-z0-9])x86(?![a-z0-9]|[_-]64)")
    private val ARM64_REGEX = Regex("(?<![a-z0-9])(arm64([_-]v8a)?|aarch64)(?![a-z0-9])")
    private val ARMEABI_V7A_REGEX = Regex("(?<![a-z0-9])(armeabi([_-]v7a)?|armv7a?)(?![a-z0-9])")
    private val RISCV64_REGEX = Regex("(?<![a-z0-9])riscv64(?![a-z0-9])")
    private val MIPS64_REGEX = Regex("(?<![a-z0-9])mips64(?![a-z0-9])")
    private val MIPS_REGEX = Regex("(?<![a-z0-9])mips(?![a-z0-9]|64)")
    private val UNIVERSAL_REGEX = Regex("(?<![a-z0-9])universal(?![a-z0-9])")
    private val DEBUG_OR_UNSIGNED_REGEX = Regex("(?<![a-z0-9])(debug|unsigned)(?![a-z0-9])")

    private const val TIER_EXACT_ABI = 0
    private const val TIER_UNIVERSAL = 1
    private const val TIER_GENERIC = 2

    fun isTrustedGitHubHttpsUrl(url: String?): Boolean {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty() || raw.any { it.isWhitespace() || it.code < 0x20 }) return false
        val uri = runCatching { URI(raw) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (uri.userInfo != null) return false
        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        if (host.isEmpty()) return false
        return host == "github.com" ||
            host == "api.github.com" ||
            host == "githubusercontent.com" ||
            host.endsWith(".githubusercontent.com")
    }

    fun selectBestApk(
        assets: List<ReleaseAsset>,
        supportedAbis: List<String>
    ): ReleaseAsset? {
        val normalizedAbis = supportedAbis
            .mapNotNull { canonicalAbi(it) }
            .distinct()

        val candidates = assets.mapIndexedNotNull { index, asset ->
            if (!isEligibleApkAsset(asset)) return@mapIndexedNotNull null
            val detectedAbi = detectAbiTag(asset.name)
            val tier: Int
            val abiRank: Int

            if (detectedAbi != null) {
                val matchIndex = normalizedAbis.indexOf(detectedAbi)
                if (matchIndex < 0) {
                    // Explicitly tagged for an incompatible ABI (e.g. x86_64 on ARM device).
                    return@mapIndexedNotNull null
                }
                tier = TIER_EXACT_ABI
                abiRank = matchIndex
            } else if (isUniversalApkName(asset.name)) {
                tier = TIER_UNIVERSAL
                abiRank = Int.MAX_VALUE
            } else {
                tier = TIER_GENERIC
                abiRank = Int.MAX_VALUE
            }

            val stem = asset.name.lowercase(Locale.ROOT).removeSuffix(".apk")
            val debugPenalty = if (DEBUG_OR_UNSIGNED_REGEX.containsMatchIn(stem)) 1 else 0
            ScoredAsset(
                asset = asset,
                tier = tier,
                abiRank = abiRank,
                debugPenalty = debugPenalty,
                originalIndex = index
            )
        }

        return candidates
            .minWithOrNull(
                compareBy<ScoredAsset>(
                    { it.tier },
                    { it.abiRank },
                    { it.debugPenalty },
                    { it.originalIndex }
                )
            )
            ?.asset
    }

    fun detectAbiTag(fileName: String): String? {
        val stem = fileName.lowercase(Locale.ROOT).removeSuffix(".apk")
        return when {
            X86_64_REGEX.containsMatchIn(stem) -> "x86_64"
            X86_REGEX.containsMatchIn(stem) -> "x86"
            ARM64_REGEX.containsMatchIn(stem) -> "arm64-v8a"
            ARMEABI_V7A_REGEX.containsMatchIn(stem) -> "armeabi-v7a"
            RISCV64_REGEX.containsMatchIn(stem) -> "riscv64"
            MIPS64_REGEX.containsMatchIn(stem) -> "mips64"
            MIPS_REGEX.containsMatchIn(stem) -> "mips"
            else -> null
        }
    }

    fun isUniversalApkName(fileName: String): Boolean {
        val stem = fileName.lowercase(Locale.ROOT).removeSuffix(".apk")
        return UNIVERSAL_REGEX.containsMatchIn(stem)
    }

    private fun isEligibleApkAsset(asset: ReleaseAsset): Boolean {
        if (!asset.name.endsWith(".apk", ignoreCase = true)) return false
        if (asset.sizeBytes <= 0L) return false
        if (asset.state.isNotBlank() && !asset.state.equals("uploaded", ignoreCase = true)) return false
        if (!isTrustedGitHubHttpsUrl(asset.downloadUrl)) return false
        return true
    }

    private fun canonicalAbi(abi: String): String? {
        val lower = abi.trim().lowercase(Locale.ROOT)
        return when (lower) {
            "arm64-v8a", "arm64_v8a", "arm64", "aarch64" -> "arm64-v8a"
            "armeabi-v7a", "armeabi_v7a", "armv7a", "armv7" -> "armeabi-v7a"
            "x86_64", "x86-64", "amd64" -> "x86_64"
            "x86" -> "x86"
            "riscv64" -> "riscv64"
            "mips64" -> "mips64"
            "mips" -> "mips"
            else -> lower.ifEmpty { null }
        }
    }

    private data class ScoredAsset(
        val asset: ReleaseAsset,
        val tier: Int,
        val abiRank: Int,
        val debugPenalty: Int,
        val originalIndex: Int
    )
}
