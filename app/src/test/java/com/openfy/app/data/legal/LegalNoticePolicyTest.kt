package com.openfy.app.data.legal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegalNoticePolicyTest {

    @Test
    fun firstLaunchHasNotAcceptedNotice() {
        assertFalse(LegalNoticePolicy.isVersionAccepted(0))
        assertFalse(LegalNoticePolicy.isVersionAccepted(LegalNoticePolicy.NOTICE_VERSION - 1))
    }

    @Test
    fun acceptedVersionSatisfiesCurrentNotice() {
        assertTrue(LegalNoticePolicy.isVersionAccepted(LegalNoticePolicy.NOTICE_VERSION))
        assertTrue(LegalNoticePolicy.isVersionAccepted(LegalNoticePolicy.NOTICE_VERSION + 1))
    }

    @Test
    fun noticeExplicitlyAssignsResponsibilityToTheUser() {
        val notice = (LegalNoticePolicy.BULLETS + LegalNoticePolicy.FOOTER).joinToString("\n")
        assertTrue(notice.contains("solely", ignoreCase = true))
        assertTrue(notice.contains("responsib", ignoreCase = true))
        assertTrue(notice.contains("any use of openfy", ignoreCase = true))
        assertTrue(notice.contains("declines all responsibility", ignoreCase = true))
        assertTrue(notice.contains("copyright", ignoreCase = true))
        assertTrue(notice.contains("no license", ignoreCase = true))
        assertTrue(notice.contains("not affiliated", ignoreCase = true))
    }
}
