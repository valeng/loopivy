package io.github.valeng.loopivy

import android.annotation.SuppressLint
import android.content.pm.PackageManager
import io.github.valeng.loopivy.core.AppVersion
import java.io.File
import java.security.MessageDigest

/** The released app, also when the debug app is asking. */
const val RELEASE_ID = "io.github.valeng.loopivy"

/** The public certificate of the one release key, as in `scripts/release.sh`. */
internal const val RELEASE_CERTIFICATE = "2586af71abee80cc488eb42f26dabb9de4c3194f6d1252c08bbb776641b65818"

/**
 * Whether [apk] is Loopivy [version] itself, signed with the release key and nothing else. Android checks the signature
 * while it reads the file, and gives no answer when that fails.
 */
// The older flag works on every Android from 6. Android 9 ignores the newer one for a file. The lint rule is about a
// hole that was closed in Android 5.
@SuppressLint("PackageManagerGetSignatures")
@Suppress("DEPRECATION")
fun PackageManager.isRelease(apk: File, version: AppVersion): Boolean {
    val about = getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNATURES) ?: return false
    val signer = about.signatures?.singleOrNull()?.toByteArray()
    val certificate = signer?.let { MessageDigest.getInstance("SHA-256").digest(it).toHex() }
    return about.packageName == RELEASE_ID && about.versionName == version.toString() &&
        certificate == RELEASE_CERTIFICATE
}
