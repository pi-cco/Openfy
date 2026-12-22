package com.openspotify.app.data.update

/**
 * SemVer 2.0.0 compatible version representation with flexible parsing for Git release tags
 * (e.g. `v1.0.2`, `V1.0.10`, `1.2`, `1.0.3-rc.1+build.42`).
 */
data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val extraSegments: List<Int> = emptyList(),
    val prerelease: List<String> = emptyList()
) : Comparable<SemanticVersion> {

    val isPrerelease: Boolean
        get() = prerelease.isNotEmpty()

    val normalized: String
        get() = buildString {
            append(major).append('.').append(minor).append('.').append(patch)
            for (segment in extraSegments) {
                append('.').append(segment)
            }
            if (prerelease.isNotEmpty()) {
                append('-').append(prerelease.joinToString("."))
            }
        }

    val displayTag: String
        get() = "v$normalized"

    override fun compareTo(other: SemanticVersion): Int {
        compareValues(major, other.major).let { if (it != 0) return it }
        compareValues(minor, other.minor).let { if (it != 0) return it }
        compareValues(patch, other.patch).let { if (it != 0) return it }

        val maxExtra = maxOf(extraSegments.size, other.extraSegments.size)
        for (i in 0 until maxExtra) {
            val left = extraSegments.getOrElse(i) { 0 }
            val right = other.extraSegments.getOrElse(i) { 0 }
            compareValues(left, right).let { if (it != 0) return it }
        }

        if (prerelease.isEmpty() && other.prerelease.isEmpty()) return 0
        if (prerelease.isEmpty()) return 1
        if (other.prerelease.isEmpty()) return -1

        val minLen = minOf(prerelease.size, other.prerelease.size)
        for (i in 0 until minLen) {
            val cmp = comparePrereleaseIdentifier(prerelease[i], other.prerelease[i])
            if (cmp != 0) return cmp
        }
        return prerelease.size.compareTo(other.prerelease.size)
    }

    override fun toString(): String = normalized

    companion object {
        private val IDENTIFIER_REGEX = Regex("^[0-9A-Za-z-]+$")

        fun parse(raw: String): SemanticVersion? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null

            val withoutPrefix = when {
                trimmed.startsWith('v') || trimmed.startsWith('V') -> trimmed.substring(1)
                else -> trimmed
            }
            if (withoutPrefix.isEmpty()) return null

            // Strip optional +build metadata after validating syntax.
            val plusIndex = withoutPrefix.indexOf('+')
            val beforeBuild = if (plusIndex >= 0) {
                val buildPart = withoutPrefix.substring(plusIndex + 1)
                if (!isValidDotSeparatedIdentifiers(buildPart)) return null
                withoutPrefix.substring(0, plusIndex)
            } else {
                withoutPrefix
            }
            if (beforeBuild.isEmpty()) return null

            // Split optional -prerelease at first hyphen.
            val dashIndex = beforeBuild.indexOf('-')
            val corePart: String
            val prereleaseIds: List<String>
            if (dashIndex >= 0) {
                corePart = beforeBuild.substring(0, dashIndex)
                val prePart = beforeBuild.substring(dashIndex + 1)
                if (!isValidDotSeparatedIdentifiers(prePart)) return null
                prereleaseIds = prePart.split('.')
            } else {
                corePart = beforeBuild
                prereleaseIds = emptyList()
            }

            if (corePart.isEmpty()) return null
            val rawSegments = corePart.split('.')
            if (rawSegments.size < 2) return null

            val numericSegments = ArrayList<Int>(rawSegments.size)
            for (seg in rawSegments) {
                if (seg.isEmpty() || !seg.all { it in '0'..'9' }) return null
                val parsed = seg.toIntOrNull() ?: return null
                if (parsed < 0) return null
                numericSegments.add(parsed)
            }

            val major = numericSegments[0]
            val minor = numericSegments[1]
            val patch = numericSegments.getOrElse(2) { 0 }

            // Normalize trailing zeros beyond major.minor.patch so 1.0.2.0 == 1.0.2.
            val extra = if (numericSegments.size > 3) {
                val tail = numericSegments.subList(3, numericSegments.size).toMutableList()
                while (tail.isNotEmpty() && tail.last() == 0) {
                    tail.removeAt(tail.lastIndex)
                }
                tail.toList()
            } else {
                emptyList()
            }

            return SemanticVersion(
                major = major,
                minor = minor,
                patch = patch,
                extraSegments = extra,
                prerelease = prereleaseIds
            )
        }

        private fun isValidDotSeparatedIdentifiers(value: String): Boolean {
            if (value.isEmpty()) return false
            val parts = value.split('.')
            return parts.all { it.isNotEmpty() && IDENTIFIER_REGEX.matches(it) }
        }

        private fun isNumericIdentifier(id: String): Boolean =
            id.isNotEmpty() && id.all { it in '0'..'9' }

        private fun comparePrereleaseIdentifier(left: String, right: String): Int {
            val leftNum = isNumericIdentifier(left)
            val rightNum = isNumericIdentifier(right)
            return when {
                leftNum && rightNum -> compareUnsignedDecimal(left, right)
                leftNum && !rightNum -> -1
                !leftNum && rightNum -> 1
                else -> left.compareTo(right)
            }
        }

        private fun compareUnsignedDecimal(left: String, right: String): Int {
            val l = left.trimStart('0').ifEmpty { "0" }
            val r = right.trimStart('0').ifEmpty { "0" }
            if (l.length != r.length) return l.length.compareTo(r.length)
            return l.compareTo(r)
        }
    }
}
