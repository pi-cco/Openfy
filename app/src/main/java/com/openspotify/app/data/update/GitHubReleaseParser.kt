package com.openspotify.app.data.update

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale

/**
 * Pure-JVM parser for GitHub Releases JSON payloads (`GET /repos/{owner}/{repo}/releases`).
 * Defensively handles missing/null fields (including AOSP `JSONObject.optString` null semantics),
 * filters out drafts and prereleases, validates trusted GitHub HTTPS URLs, and extracts SHA-256
 * checksums from native asset digests, companion checksum assets, or release body notes.
 */
object GitHubReleaseParser {

    private val HEX_64_EXACT_REGEX = Regex("^[0-9a-fA-F]{64}$")
    private val HEX_64_TOKEN_REGEX = Regex("(?<![0-9a-fA-F])([0-9a-fA-F]{64})(?![0-9a-fA-F])")
    private val BSD_CHECKSUM_REGEX = Regex(
        "^\\s*SHA-?256\\s*\\((.+?)\\)\\s*=\\s*([0-9a-fA-F]{64})\\s*$",
        RegexOption.IGNORE_CASE
    )
    private val GNU_CHECKSUM_REGEX = Regex(
        "^\\s*([0-9a-fA-F]{64})\\s+\\*?(.+?)\\s*$"
    )
    private val NAME_FIRST_CHECKSUM_REGEX = Regex(
        "^\\s*(.+?\\.apk)\\s*[:=\\s]+(?:sha-?256\\s*[:=]\\s*)?([0-9a-fA-F]{64})\\s*$",
        RegexOption.IGNORE_CASE
    )
    private val SHA_LABEL_REGEX = Regex("sha-?256|checksum", RegexOption.IGNORE_CASE)

    fun isTrustedGitHubHttpsUrl(url: String?): Boolean =
        UpdateAssetSelector.isTrustedGitHubHttpsUrl(url)

    fun parseReleases(
        rawJson: String,
        supportedAbis: List<String>
    ): List<AppRelease> {
        val array = try {
            JSONArray(rawJson)
        } catch (_: JSONException) {
            return emptyList()
        }

        val parsed = mutableListOf<AppRelease>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            parseSingleRelease(obj, supportedAbis)?.let { parsed.add(it) }
        }
        return parsed
    }

    fun selectLatestRelease(
        rawJson: String,
        supportedAbis: List<String>
    ): AppRelease? {
        return parseReleases(rawJson, supportedAbis)
            .maxWithOrNull(
                compareBy<AppRelease>(
                    { it.version },
                    { it.publishedAt },
                    { it.id }
                )
            )
    }

    fun selectUpdate(
        rawJson: String,
        installedVersion: SemanticVersion,
        supportedAbis: List<String>
    ): AppRelease? {
        val latest = selectLatestRelease(rawJson, supportedAbis) ?: return null
        return if (latest.version > installedVersion) latest else null
    }

    fun parseDigest(digest: String?): String? {
        val trimmed = digest?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val prefix = "sha256:"
        if (!trimmed.startsWith(prefix, ignoreCase = true)) return null
        val hex = trimmed.substring(prefix.length).trim()
        return if (HEX_64_EXACT_REGEX.matches(hex)) hex.lowercase(Locale.ROOT) else null
    }

    /**
     * Parses a companion `.sha256`, `.sha256sum`, `SHA256SUMS`, or `checksums.txt` file for the
     * SHA-256 hex digest matching [apkFileName]. Supports GNU `sha256sum`, BSD `SHA256 (file) = hash`,
     * filename-first lines, and single bare-hash files.
     */
    fun parseChecksumText(text: String, apkFileName: String): String? {
        val targetBase = extractBasename(apkFileName)
        val nonEmptyLines = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()
        if (nonEmptyLines.isEmpty()) return null

        // Single bare hash (optionally prefixed with "sha256:")
        if (nonEmptyLines.size == 1) {
            val only = nonEmptyLines[0].removePrefix("sha256:").removePrefix("SHA256:").trim()
            if (HEX_64_EXACT_REGEX.matches(only)) {
                return only.lowercase(Locale.ROOT)
            }
        }

        // Match lines explicitly referencing the target APK file name.
        for (line in nonEmptyLines) {
            BSD_CHECKSUM_REGEX.matchEntire(line)?.let { match ->
                val file = extractBasename(match.groupValues[1])
                if (file.equals(targetBase, ignoreCase = true)) {
                    return match.groupValues[2].lowercase(Locale.ROOT)
                }
            }
            GNU_CHECKSUM_REGEX.matchEntire(line)?.let { match ->
                val hash = match.groupValues[1]
                val file = extractBasename(match.groupValues[2])
                if (file.equals(targetBase, ignoreCase = true)) {
                    return hash.lowercase(Locale.ROOT)
                }
            }
            NAME_FIRST_CHECKSUM_REGEX.matchEntire(line)?.let { match ->
                val file = extractBasename(match.groupValues[1])
                if (file.equals(targetBase, ignoreCase = true)) {
                    return match.groupValues[2].lowercase(Locale.ROOT)
                }
            }
        }

        // Single-entry fallback only if the single line has no conflicting APK name.
        if (nonEmptyLines.size == 1) {
            val line = nonEmptyLines[0]
            val containsDifferentApk = Regex("[^\\s/\\\\]+\\.apk", RegexOption.IGNORE_CASE)
                .findAll(line)
                .any { !extractBasename(it.value).equals(targetBase, ignoreCase = true) }
            if (!containsDifferentApk) {
                val tokens = HEX_64_TOKEN_REGEX.findAll(line).map { it.groupValues[1] }.toList()
                if (tokens.size == 1) {
                    return tokens[0].lowercase(Locale.ROOT)
                }
            }
        }

        return null
    }

    /**
     * Fallback extractor for SHA-256 hashes published in GitHub release markdown notes.
     * Prefers lines naming [apkFileName]; otherwise accepts a unique SHA-256-labeled hash.
     */
    fun extractSha256FromBody(body: String, apkFileName: String): String? {
        if (body.isBlank()) return null
        val targetBase = extractBasename(apkFileName)
        val lines = body.lines()

        // 1. Direct line mentioning the target APK filename alongside a 64-hex token.
        for (line in lines) {
            if (line.contains(targetBase, ignoreCase = true)) {
                val match = HEX_64_TOKEN_REGEX.find(line)
                if (match != null) {
                    return match.groupValues[1].lowercase(Locale.ROOT)
                }
            }
        }

        // 2. If there are multiple distinct 64-hex hashes in the body without matching the APK name,
        // do not guess — another ABI's checksum could cause a false mismatch.
        val allDistinctHashes = HEX_64_TOKEN_REGEX.findAll(body)
            .map { it.groupValues[1].lowercase(Locale.ROOT) }
            .distinct()
            .toList()
        if (allDistinctHashes.size != 1) return null

        // 3. Single 64-hex hash present: accept only when accompanied by a SHA-256 / checksum label.
        val candidate = allDistinctHashes[0]
        for (i in lines.indices) {
            val line = lines[i]
            if (line.contains(candidate, ignoreCase = true)) {
                val prevLine = if (i > 0) lines[i - 1] else ""
                val prevPrevLine = if (i > 1) lines[i - 2] else ""
                if (SHA_LABEL_REGEX.containsMatchIn(line) ||
                    SHA_LABEL_REGEX.containsMatchIn(prevLine) ||
                    SHA_LABEL_REGEX.containsMatchIn(prevPrevLine)
                ) {
                    return candidate
                }
            }
        }
        return null
    }

    private fun parseSingleRelease(
        obj: JSONObject,
        supportedAbis: List<String>
    ): AppRelease? {
        if (obj.optBoolean("draft", false)) return null
        if (obj.optBoolean("prerelease", false)) return null

        val tagName = obj.optNonNullString("tag_name").trim()
        val version = SemanticVersion.parse(tagName) ?: return null
        if (version.isPrerelease) return null

        val assets = parseAssets(obj.optJSONArray("assets"))
        val apkAsset = UpdateAssetSelector.selectBestApk(assets, supportedAbis) ?: return null

        val body = obj.optNonNullString("body").trim()
        val rawHtmlUrl = obj.optNonNullString("html_url").trim()
        val htmlUrl = if (isTrustedGitHubHttpsUrl(rawHtmlUrl)) rawHtmlUrl else ""
        val title = obj.optNonNullString("name").trim().ifEmpty { tagName }
        val publishedAt = obj.optNonNullString("published_at").trim()
        val id = obj.optLong("id", 0L)

        val checksumAssetUrl = findCompanionChecksumAssetUrl(assets, apkAsset.name)
        val expectedSha256 = apkAsset.sha256 ?: extractSha256FromBody(body, apkAsset.name)

        return AppRelease(
            id = id,
            tagName = tagName,
            version = version,
            title = title,
            changelog = body,
            publishedAt = publishedAt,
            htmlUrl = htmlUrl,
            apkAsset = apkAsset,
            expectedSha256 = expectedSha256,
            checksumAssetUrl = checksumAssetUrl
        )
    }

    private fun parseAssets(array: JSONArray?): List<ReleaseAsset> {
        if (array == null) return emptyList()
        val result = ArrayList<ReleaseAsset>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val name = obj.optNonNullString("name").trim()
            val url = obj.optNonNullString("browser_download_url").trim()
            if (name.isEmpty() || url.isEmpty()) continue
            val rawDigest = if (obj.isNull("digest")) null else obj.optString("digest", "")
            result.add(
                ReleaseAsset(
                    id = obj.optLong("id", 0L),
                    name = name,
                    downloadUrl = url,
                    sizeBytes = obj.optLong("size", 0L),
                    contentType = obj.optNonNullString("content_type").trim(),
                    state = obj.optNonNullString("state").trim().ifEmpty { "uploaded" },
                    sha256 = parseDigest(rawDigest)
                )
            )
        }
        return result
    }

    private fun findCompanionChecksumAssetUrl(
        assets: List<ReleaseAsset>,
        apkFileName: String
    ): String? {
        val eligible = assets.filter { asset ->
            asset.sizeBytes in 1L..MAX_CHECKSUM_ASSET_BYTES &&
                (asset.state.isBlank() || asset.state.equals("uploaded", ignoreCase = true)) &&
                isTrustedGitHubHttpsUrl(asset.downloadUrl) &&
                !asset.name.endsWith(".apk", ignoreCase = true)
        }
        if (eligible.isEmpty()) return null

        val apkLower = apkFileName.lowercase(Locale.ROOT)
        val apkStem = apkLower.removeSuffix(".apk")

        // Priority 1: Exact sidecar for this APK (e.g. Openfy.apk.sha256, Openfy.sha256)
        eligible.firstOrNull { asset ->
            val n = asset.name.lowercase(Locale.ROOT)
            n == "$apkLower.sha256" ||
                n == "$apkLower.sha256sum" ||
                n == "$apkLower.sha256.txt" ||
                n == "$apkStem.sha256" ||
                n == "$apkStem.sha256sum"
        }?.let { return it.downloadUrl }

        // Priority 2: Standard multi-file checksum manifests
        eligible.firstOrNull { asset ->
            val n = asset.name.lowercase(Locale.ROOT)
            n == "sha256sums" ||
                n == "sha256sums.txt" ||
                n == "checksums.txt" ||
                n == "checksums.sha256" ||
                n == "sha256.txt" ||
                n.endsWith(".sha256") ||
                n.endsWith(".sha256sum")
        }?.let { return it.downloadUrl }

        return null
    }

    private fun extractBasename(rawPath: String): String {
        val trimmed = rawPath.trim().trim('"', '\'', '`')
        val normalized = trimmed.removePrefix("*")
        val slash = maxOf(normalized.lastIndexOf('/'), normalized.lastIndexOf('\\'))
        return if (slash >= 0) normalized.substring(slash + 1) else normalized
    }

    private fun JSONObject.optNonNullString(key: String): String =
        if (isNull(key)) "" else optString(key, "").orEmpty()

    private const val MAX_CHECKSUM_ASSET_BYTES = 64L * 1024L
}
