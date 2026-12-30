package io.github.valeng.loopivy

import android.app.Application
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.os.Build
import io.github.valeng.loopivy.companion.FakeWebsite
import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.robolectric.Shadows.shadowOf

internal const val LATEST_PATH = "/repos/valeng/loopivy/releases/latest"
internal const val APK_PATH = "/valeng/loopivy/releases/download/v0.2.0/loopivy.apk"

/** The part for YouTube links that fits the processor of the tests. */
internal val partName = "loopivy-youtube-${Build.SUPPORTED_ABIS.first()}.apk"

/** As `scripts/release.sh` writes them, with these [points] from the changelog. */
internal fun notesAbout(vararg points: String): String {
    val new = listOf("## What is new", "", "### Added") + points.map { "- $it" }
    return (new + listOf("", "## Install", "- Not this.")).joinToString("\n")
}

/** What GitHub has after a release: its answer about it, also as the newest one, and the files with their checksums. */
internal fun FakeWebsite.publish(version: String, apk: ByteArray, part: ByteArray? = null, notes: String = "") {
    val files = listOfNotNull("loopivy.apk" to apk, part?.let { partName to it })
    for ((name, file) in files) {
        val hash = MessageDigest.getInstance("SHA-256").digest(file).joinToString("") { "%02x".format(it) }
        val path = "/valeng/loopivy/releases/download/v$version/$name"
        put(path, file)
        put("$path.sha256", "$hash  $name\n".toByteArray())
    }
    val assets = files.joinToString { (name, file) -> """{"name":"$name","size":${file.size}}""" }
    val body = JSONObject.quote(notes)
    val answer = """{"tag_name":"v$version","body":$body,"assets":[$assets]}""".toByteArray()
    put(LATEST_PATH, answer)
    put("/repos/valeng/loopivy/releases/tags/v$version", answer)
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
