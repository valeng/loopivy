package io.github.valeng.loopivy

import io.github.valeng.loopivy.companion.FakeWebsite
import java.security.MessageDigest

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
