package com.openfy.app.data.legal

import android.content.SharedPreferences

/**
 * Versioned first-launch legal notice policy. Increment [NOTICE_VERSION] when the notice text
 * changes materially so existing users are asked to acknowledge the updated terms.
 */
object LegalNoticePolicy {
    const val PREFS_NAME = "legal_notice"
    const val KEY_ACCEPTED_VERSION = "accepted_version"
    const val NOTICE_VERSION = 2

    val TITLE: String = "Legal & responsible use"

    val BULLETS: List<String> = listOf(
        "Openfy is an independent personal project. It is not affiliated with, endorsed by, or sponsored by Spotify, YouTube, Google, Deezer, or any other service. All names and trademarks belong to their respective owners and are used only to describe compatible import sources.",
        "Use Openfy only to play or download music you own, that is in the public domain, or that you are otherwise legally permitted to access, copy, and store (for example via a valid license or the rights holder's permission).",
        "Openfy provides no license, permission, or authorization to access, stream, extract, or download copyrighted, paid, or restricted content. You are solely responsible for checking what rights you have in each track and for complying with copyright law, applicable local regulations, and the terms of service of any third-party platform.",
        "ANY use of Openfy is solely your responsibility. The developer declines all responsibility and liability for any use of the app, whether lawful or inappropriate, unauthorized, or infringing, and for all consequences, claims, fines, account actions, or penalties arising from it. If you are not certain you have the right to access or store a track, do not use Openfy for it.",
        "Imports use only links or export files you explicitly provide. Openfy never accesses private data of other apps.",
        "Search, metadata, and stream resolution rely on third-party or undocumented endpoints that may change, rate-limit, or stop working without notice. Features are provided as-is with no guarantee of availability."
    )

    val FOOTER: String = "By tapping \"I understand & accept\" you confirm that you have read this notice, that ANY use of Openfy is your sole responsibility, and that the developer declines all responsibility. If you do not agree, exit the app and do not use it."

    fun isVersionAccepted(storedVersion: Int): Boolean = storedVersion >= NOTICE_VERSION

    fun isAccepted(preferences: SharedPreferences): Boolean =
        isVersionAccepted(preferences.getInt(KEY_ACCEPTED_VERSION, 0))

    fun accept(preferences: SharedPreferences) {
        preferences.edit().putInt(KEY_ACCEPTED_VERSION, NOTICE_VERSION).apply()
    }
}
