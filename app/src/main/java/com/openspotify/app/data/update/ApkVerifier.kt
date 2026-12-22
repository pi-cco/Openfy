package com.openspotify.app.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.security.MessageDigest

/**
 * Verifies a downloaded APK archive before handing it to the Android Package Installer.
 * Compatible across Android 8.0 (API 26) through Android 16 (API 36), handling `PackageInfoFlags`
 * on API 33+, `GET_SIGNING_CERTIFICATES` (with `GET_SIGNATURES` fallback) on API 28–32, and
 * `GET_SIGNATURES` on API 26–27.
 */
object ApkVerifier {

    fun verify(context: Context, apkFile: File): ApkVerificationResult {
        if (!apkFile.isFile || apkFile.length() <= 0L) {
            return ApkVerificationResult.Invalid("Downloaded update APK is missing or empty.")
        }

        val pm = context.packageManager
        val installedInfo = loadInstalledPackageInfo(pm, context.packageName)
            ?: return ApkVerificationResult.Invalid("Unable to inspect installed app signature.")
        val archiveInfo = loadArchivePackageInfo(pm, apkFile.absolutePath)
            ?: return ApkVerificationResult.Invalid("Downloaded APK is corrupted or cannot be parsed.")

        if (archiveInfo.packageName != context.packageName) {
            return ApkVerificationResult.Invalid(
                "APK package ID (${archiveInfo.packageName}) does not match Openfy."
            )
        }

        val minSdk = archiveInfo.applicationInfo?.minSdkVersion ?: 0
        if (minSdk > Build.VERSION.SDK_INT) {
            return ApkVerificationResult.Invalid(
                "This update requires Android API $minSdk or newer."
            )
        }

        val installedVersionCode = PackageInfoCompat.getLongVersionCode(installedInfo)
        val archiveVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        if (archiveVersionCode < installedVersionCode) {
            return ApkVerificationResult.Invalid(
                "Downloaded update (code $archiveVersionCode) is older than the installed version (code $installedVersionCode)."
            )
        }

        val installedCerts = extractSignerFingerprints(installedInfo)
        val archiveCerts = extractSignerFingerprints(archiveInfo)
        if (installedCerts.current.isEmpty() || archiveCerts.current.isEmpty()) {
            return ApkVerificationResult.Invalid("Unable to verify APK signing certificate.")
        }

        val compatible = UpdateCheckPolicy.areSigningCertificatesCompatible(
            installedSigners = installedCerts.current,
            archiveSigners = archiveCerts.current,
            archiveHistory = archiveCerts.history
        )
        if (!compatible) {
            return ApkVerificationResult.SignatureMismatch(
                installedFingerprint = installedCerts.current.sorted().joinToString(", "),
                downloadedFingerprint = archiveCerts.current.sorted().joinToString(", ")
            )
        }

        return ApkVerificationResult.Valid(
            versionName = archiveInfo.versionName.orEmpty(),
            versionCode = archiveVersionCode,
            signerFingerprint = archiveCerts.current.sorted().first()
        )
    }

    private fun loadInstalledPackageInfo(pm: PackageManager, packageName: String): PackageInfo? {
        return runCatching {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                    val flags = PackageManager.PackageInfoFlags.of(
                        PackageManager.GET_SIGNING_CERTIFICATES.toLong()
                    )
                    pm.getPackageInfo(packageName, flags)
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> {
                    @Suppress("DEPRECATION")
                    val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                    if (info.signingInfo != null) {
                        info
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                    }
                }
                else -> {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                }
            }
        }.getOrNull()
    }

    private fun loadArchivePackageInfo(pm: PackageManager, apkPath: String): PackageInfo? {
        return runCatching {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                    val flags = PackageManager.PackageInfoFlags.of(
                        PackageManager.GET_SIGNING_CERTIFICATES.toLong()
                    )
                    pm.getPackageArchiveInfo(apkPath, flags)
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> {
                    @Suppress("DEPRECATION")
                    val info = pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
                    if (info != null && info.signingInfo != null) {
                        info
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES) ?: info
                    }
                }
                else -> {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
                }
            }
        }.getOrNull()
    }

    private fun extractSignerFingerprints(packageInfo: PackageInfo): SignerFingerprints {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = packageInfo.signingInfo
            if (signingInfo != null) {
                val currentSigs: List<Signature>
                val historySigs: List<Signature>
                if (signingInfo.hasMultipleSigners()) {
                    currentSigs = signingInfo.apkContentsSigners?.toList().orEmpty()
                    historySigs = emptyList()
                } else {
                    val contents = signingInfo.apkContentsSigners?.toList().orEmpty()
                    val history = signingInfo.signingCertificateHistory?.toList().orEmpty()
                    currentSigs = when {
                        contents.isNotEmpty() -> contents
                        history.isNotEmpty() -> listOf(history.last())
                        else -> emptyList()
                    }
                    historySigs = history
                }
                val current = currentSigs.mapNotNull(::sha256Fingerprint).toSet()
                val history = historySigs.mapNotNull(::sha256Fingerprint).toSet()
                if (current.isNotEmpty()) {
                    return SignerFingerprints(current = current, history = history)
                }
            }
        }

        @Suppress("DEPRECATION")
        val legacySignatures = packageInfo.signatures?.toList().orEmpty()
        return SignerFingerprints(
            current = legacySignatures.mapNotNull(::sha256Fingerprint).toSet(),
            history = emptySet()
        )
    }

    private fun sha256Fingerprint(signature: Signature): String? = runCatching {
        val bytes = MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
        bytes.joinToString(":") { b -> "%02X".format(b) }
    }.getOrNull()

    private data class SignerFingerprints(
        val current: Set<String>,
        val history: Set<String>
    )
}
