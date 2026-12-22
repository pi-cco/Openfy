package com.openspotify.app.data.search

import java.net.URI

object YouTubeAudioSelectionPolicy {
    private const val DEFAULT_HLS_BITRATE_KBPS = 128
    private const val MEDIA_TAG_PREFIX = "#EXT-X-MEDIA:"
    private val ITAG_URL_REGEX = Regex("""(?:[/?&]itag[=/])(\d+)(?:[/?&#]|$)""", RegexOption.IGNORE_CASE)
    private val GROUP_ITAG_REGEX = Regex("""(?:^|[^0-9])(139|140|141|233|234|249|250|251)(?:$|[^0-9])""")
    private val GROUP_KBPS_REGEX = Regex("""(?:^|[^0-9])(\d{2,3})\s*k(?:bps)?(?:$|[^a-z0-9])""", RegexOption.IGNORE_CASE)

    data class AudioCandidate(
        val url: String,
        val averageBitrateKbps: Int,
        val bitrateBps: Int,
        val isOriginalTrack: Boolean,
        val mimeType: String?
    )

    data class HlsAudioTrack(
        val uri: String,
        val groupId: String,
        val name: String,
        val language: String?,
        val isDefault: Boolean,
        val autoSelect: Boolean,
        val estimatedBitrateKbps: Int
    )

    fun effectiveBitrateKbps(averageBitrateKbps: Int, bitrateBps: Int): Int = when {
        averageBitrateKbps > 0 -> averageBitrateKbps
        bitrateBps > 0 -> bitrateBps / 1000
        else -> 0
    }

    fun selectDirectCandidate(
        candidates: List<AudioCandidate>,
        maxBitrateKbps: Int?
    ): AudioCandidate? {
        val valid = candidates.filter { it.url.isNotBlank() }
        if (valid.isEmpty()) return null

        val pool = valid.filter { it.isOriginalTrack }.ifEmpty { valid }
        val bitrateComparator = compareBy<AudioCandidate>(
            { effectiveBitrateKbps(it.averageBitrateKbps, it.bitrateBps) },
            { it.bitrateBps }
        )

        if (maxBitrateKbps == null) {
            return pool.maxWithOrNull(bitrateComparator)
        }

        val eligible = pool.filter { candidate ->
            effectiveBitrateKbps(candidate.averageBitrateKbps, candidate.bitrateBps) in 1..maxBitrateKbps
        }
        if (eligible.isNotEmpty()) {
            return eligible.maxWithOrNull(bitrateComparator)
        }

        val withKnownBitrate = pool.filter {
            effectiveBitrateKbps(it.averageBitrateKbps, it.bitrateBps) > 0
        }
        return withKnownBitrate.minWithOrNull(bitrateComparator) ?: pool.firstOrNull()
    }

    fun parseHlsAudioTracks(masterManifest: String, baseUrl: String): List<HlsAudioTrack> {
        if (masterManifest.isBlank()) return emptyList()

        val tracks = mutableListOf<HlsAudioTrack>()
        masterManifest.lineSequence().forEach { rawLine ->
            val line = rawLine.trim().removePrefix("\uFEFF")
            if (!line.startsWith(MEDIA_TAG_PREFIX, ignoreCase = true)) return@forEach

            val attrs = parseAttributes(line.substring(MEDIA_TAG_PREFIX.length))
            if (!attrs["TYPE"].equals("AUDIO", ignoreCase = true)) return@forEach

            val rawUri = attrs["URI"]?.trim().orEmpty()
            if (rawUri.isBlank()) return@forEach

            val resolvedUri = resolveUri(rawUri, baseUrl)
            val groupId = attrs["GROUP-ID"].orEmpty()
            val name = attrs["NAME"].orEmpty()
            val language = attrs["LANGUAGE"]?.takeIf { it.isNotBlank() }
            val isDefault = attrs["DEFAULT"].equals("YES", ignoreCase = true)
            val autoSelect = attrs["AUTOSELECT"].equals("YES", ignoreCase = true)

            tracks += HlsAudioTrack(
                uri = resolvedUri,
                groupId = groupId,
                name = name,
                language = language,
                isDefault = isDefault,
                autoSelect = autoSelect,
                estimatedBitrateKbps = estimateHlsBitrateKbps(resolvedUri, groupId)
            )
        }
        return tracks
    }

    fun selectHlsAudioTrack(
        tracks: List<HlsAudioTrack>,
        maxBitrateKbps: Int?
    ): HlsAudioTrack? {
        val valid = tracks.filter { it.uri.isNotBlank() }
        if (valid.isEmpty()) return null

        val nonDescriptive = valid.filterNot(::isDescriptive).ifEmpty { valid }
        val pool = nonDescriptive.filter { it.isDefault }
            .ifEmpty { nonDescriptive.filter { it.autoSelect } }
            .ifEmpty { nonDescriptive.filter(::isOriginalHint) }
            .ifEmpty { nonDescriptive }

        val preferenceComparator = compareBy<HlsAudioTrack>(
            { it.estimatedBitrateKbps },
            { if (it.isDefault) 1 else 0 },
            { if (it.autoSelect) 1 else 0 },
            { if (isOriginalHint(it)) 1 else 0 }
        )

        if (maxBitrateKbps == null) {
            return pool.maxWithOrNull(preferenceComparator)
        }

        val eligible = pool.filter { it.estimatedBitrateKbps in 1..maxBitrateKbps }
        if (eligible.isNotEmpty()) {
            return eligible.maxWithOrNull(preferenceComparator)
        }

        val withKnownBitrate = pool.filter { it.estimatedBitrateKbps > 0 }
        return withKnownBitrate.minByOrNull { it.estimatedBitrateKbps } ?: pool.firstOrNull()
    }

    private fun isDescriptive(track: HlsAudioTrack): Boolean {
        val combined = "${track.name} ${track.groupId}".lowercase()
        return combined.contains("descriptive") || combined.contains("description")
    }

    private fun isOriginalHint(track: HlsAudioTrack): Boolean =
        !isDescriptive(track) && track.name.contains("original", ignoreCase = true)

    private fun estimateHlsBitrateKbps(uri: String, groupId: String): Int {
        val urlItag = ITAG_URL_REGEX.find(uri)?.groupValues?.getOrNull(1)?.toIntOrNull()
        itagBitrateKbps(urlItag)?.let { return it }

        val groupItag = GROUP_ITAG_REGEX.find(groupId)?.groupValues?.getOrNull(1)?.toIntOrNull()
        itagBitrateKbps(groupItag)?.let { return it }

        val groupKbps = GROUP_KBPS_REGEX.find(groupId)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (groupKbps != null && groupKbps > 0) return groupKbps

        val lowerGroup = groupId.lowercase()
        return when {
            lowerGroup.contains("low") -> 48
            lowerGroup.contains("med") -> 96
            lowerGroup.contains("high") -> 160
            else -> DEFAULT_HLS_BITRATE_KBPS
        }
    }

    private fun itagBitrateKbps(itag: Int?): Int? = when (itag) {
        139, 233 -> 48
        249 -> 50
        250 -> 70
        140, 234 -> 128
        251 -> 160
        141 -> 256
        else -> null
    }

    private fun resolveUri(rawUri: String, baseUrl: String): String {
        val trimmed = rawUri.trim()
        if (trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
        ) {
            return trimmed
        }
        if (baseUrl.isBlank()) return trimmed
        return runCatching { URI(baseUrl).resolve(trimmed).toString() }.getOrDefault(trimmed)
    }

    private fun parseAttributes(input: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        var i = 0
        val length = input.length
        while (i < length) {
            while (i < length && (input[i] == ',' || input[i].isWhitespace())) i++
            if (i >= length) break

            val keyStart = i
            while (i < length && input[i] != '=' && input[i] != ',') i++
            if (i >= length || input[i] != '=') {
                while (i < length && input[i] != ',') i++
                continue
            }
            val key = input.substring(keyStart, i).trim().uppercase()
            i++ // skip '='

            val value = if (i < length && input[i] == '"') {
                i++ // skip opening quote
                val sb = StringBuilder()
                while (i < length) {
                    val ch = input[i]
                    if (ch == '\\' && i + 1 < length) {
                        sb.append(input[i + 1])
                        i += 2
                    } else if (ch == '"') {
                        i++ // skip closing quote
                        break
                    } else {
                        sb.append(ch)
                        i++
                    }
                }
                while (i < length && input[i] != ',') i++
                sb.toString()
            } else {
                val valStart = i
                while (i < length && input[i] != ',') i++
                input.substring(valStart, i).trim()
            }

            if (key.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }
}
