package io.github.valeng.loopivy

import android.app.Application
import android.content.pm.PackageInfo
import android.content.pm.Signature
import io.github.valeng.loopivy.companion.FakeWebsite
import java.io.File
import java.security.MessageDigest
import org.robolectric.Shadows.shadowOf

internal const val LATEST_PATH = "/repos/valeng/loopivy/releases/latest"
internal const val APK_PATH = "/valeng/loopivy/releases/download/v0.2.0/loopivy.apk"

/** What GitHub has after a release: its answer about the newest one, and the two files. */
internal fun FakeWebsite.publish(version: String, apk: ByteArray) {
    val hash = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
    val path = APK_PATH.replace("0.2.0", version)
    put(path, apk)
    put("$path.sha256", "$hash  loopivy.apk\n".toByteArray())
    put(LATEST_PATH, """{"tag_name":"v$version","assets":[{"name":"loopivy.apk","size":${apk.size}}]}""".toByteArray())
}

/** The public half, taken from the released 0.1.1. */
internal val releaseCertificate: Signature by lazy {
    Signature(ReleaseSite::class.java.getResource("/release_certificate.der")!!.readBytes())
}

internal fun releaseInfo(version: String): PackageInfo =
    PackageInfo().apply { packageName = RELEASE_ID; versionName = version }.signedBy(releaseCertificate)

@Suppress("DEPRECATION")
internal fun PackageInfo.signedBy(vararg signers: Signature): PackageInfo = apply { signatures = arrayOf(*signers) }

@Suppress("DEPRECATION")
internal fun PackageInfo.signedBy(nobody: Nothing?): PackageInfo = apply { signatures = nobody }

/** What Android reads from the file, because the tests have no real APK. */
internal fun Application.answerAbout(apk: File, info: PackageInfo) =
    shadowOf(packageManager).setPackageArchiveInfo(apk.path, info)
