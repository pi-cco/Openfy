package com.openspotify.app.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticVersionTest {

    @Test
    fun parsesStandardAndPrefixedVersions() {
        val v1 = SemanticVersion.parse("v1.0.2")
        assertNotNull(v1)
        assertEquals(1, v1!!.major)
        assertEquals(0, v1.minor)
        assertEquals(2, v1.patch)
        assertEquals("1.0.2", v1.normalized)
        assertEquals("v1.0.2", v1.displayTag)

        val v2 = SemanticVersion.parse("V1.0.10")
        assertNotNull(v2)
        assertEquals("1.0.10", v2!!.normalized)
        assertTrue(v2 > v1)

        val twoPart = SemanticVersion.parse("1.2")
        assertNotNull(twoPart)
        assertEquals("1.2.0", twoPart!!.normalized)
        assertEquals(SemanticVersion.parse("1.2.0"), twoPart)
    }

    @Test
    fun stripsBuildMetadataAndComparesPrereleasesPerSemVer2() {
        val rcWithBuild = SemanticVersion.parse("1.0.3-rc.1+build.42")
        val rcOtherBuild = SemanticVersion.parse("1.0.3-rc.1+sha.abcdef")
        val stable = SemanticVersion.parse("1.0.3")

        assertNotNull(rcWithBuild)
        assertNotNull(rcOtherBuild)
        assertNotNull(stable)
        assertEquals("1.0.3-rc.1", rcWithBuild!!.normalized)
        assertEquals(0, rcWithBuild.compareTo(rcOtherBuild!!))
        assertEquals(rcWithBuild, rcOtherBuild)
        assertTrue(stable!! > rcWithBuild)
    }

    @Test
    fun normalizesTrailingZeroCoreSegments() {
        val threeSeg = SemanticVersion.parse("1.0.2")!!
        val fourSegZero = SemanticVersion.parse("1.0.2.0")!!
        val fourSegHotfix = SemanticVersion.parse("1.0.2.1")!!
        val twoSeg = SemanticVersion.parse("1.2")!!
        val threeSegZero = SemanticVersion.parse("1.2.0")!!

        assertEquals(0, threeSeg.compareTo(fourSegZero))
        assertEquals("1.0.2", fourSegZero.normalized)
        assertTrue(fourSegHotfix > threeSeg)
        assertEquals("1.0.2.1", fourSegHotfix.normalized)
        assertEquals(0, twoSeg.compareTo(threeSegZero))
    }

    @Test
    fun ordersPrereleaseIdentifiersAccurately() {
        val ordered = listOf(
            "1.0.0-1",
            "1.0.0-alpha",
            "1.0.0-alpha.1",
            "1.0.0-alpha.2",
            "1.0.0-alpha.10",
            "1.0.0-alpha.beta",
            "1.0.0-beta",
            "1.0.0-beta.2",
            "1.0.0-beta.11",
            "1.0.0-rc.1",
            "1.0.0"
        ).map { SemanticVersion.parse(it)!! }

        for (i in 0 until ordered.lastIndex) {
            assertTrue(
                "Expected ${ordered[i]} < ${ordered[i + 1]}",
                ordered[i] < ordered[i + 1]
            )
        }
    }

    @Test
    fun comparesLargeNumericPrereleaseIdentifiersWithoutOverflow() {
        val earlier = SemanticVersion.parse("1.0.3-nightly.20261221120000")!!
        val later = SemanticVersion.parse("1.0.3-nightly.20261222180000")!!

        assertTrue(later > earlier)
    }

    @Test
    fun rejectsMalformedVersionStrings() {
        val invalid = listOf(
            "",
            "   ",
            "v",
            "vv1.0.0",
            "1",
            "release-latest",
            "1..2",
            "1.2.",
            "1.0.a",
            "-1.0.0",
            "1.0.0-",
            "1.0.0-alpha..1",
            "1.0.0+",
            "1.0.0+build..1",
            "v1.0.2 extra"
        )

        for (raw in invalid) {
            assertNull("Expected null for '$raw'", SemanticVersion.parse(raw))
        }
    }
}
