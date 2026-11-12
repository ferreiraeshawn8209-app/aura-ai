package com.aura.ai.ui.settings

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

internal object AndroidAppOAuthDetails {
    fun signingCertificateSha1(context: Context): String? = runCatching {
        val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
        val certificate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            @Suppress("DEPRECATION")
            packageInfo.signatures?.firstOrNull()
        } ?: error("The app signing certificate is unavailable.")

        val digest = MessageDigest.getInstance("SHA-1").digest(certificate.toByteArray())
        formatSha1Fingerprint(digest)
    }.getOrNull()

    internal fun formatSha1Fingerprint(digest: ByteArray): String =
        digest.joinToString(":") { byte ->
            byte.toInt().and(0xFF).toString(16).uppercase().padStart(2, '0')
        }
}
