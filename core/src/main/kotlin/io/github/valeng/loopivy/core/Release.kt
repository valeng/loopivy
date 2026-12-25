package io.github.valeng.loopivy.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** GitHub's answer about the newest finished release. */
public const val LATEST_RELEASE: String = "https://api.github.com/repos/valeng/loopivy/releases/latest"

/** Permanent, like the names of the files in a release. */
private const val DOWNLOADS = "https://github.com/valeng/loopivy/releases/download"
private const val APK_NAME = "loopivy.apk"

private val VERSION = Regex("""(\d{1,6})\.(\d{1,6})\.(\d{1,6})""")
private val CHECKSUM = Regex("""^([0-9a-fA-F]{64})[ *]+loopivy\.apk$""", RegexOption.MULTILINE)

/** Major, minor and patch, as in 0.2.0. */
public class AppVersion internal constructor(private val numbers: List<Int>) : Comparable<AppVersion> {
    override fun compareTo(other: AppVersion): Int =
        numbers.zip(other.numbers, Int::compareTo).firstOrNull { it != 0 } ?: 0

    override fun toString(): String = numbers.joinToString(".")
}

/** The version in [text], or null when it is not three numbers. */
public fun versionOf(text: String): AppVersion? =
    VERSION.matchEntire(text)?.let { match -> AppVersion(match.groupValues.drop(1).map(String::toInt)) }

/** A release of Loopivy on GitHub. Its links are made here, so an answer cannot lead the TV elsewhere. */
public class Release internal constructor(public val version: AppVersion, public val sizeBytes: Long) {
    public val apk: WebLink = checkNotNull(webLinkOf("$DOWNLOADS/v$version/$APK_NAME"))

    /** What [checksumIn] reads. */
    public val checksum: WebLink = checkNotNull(webLinkOf("${apk.address}.sha256"))
}

/** The release in GitHub's [answer], or null when there is none to install. */
public fun releaseIn(answer: String): Release? = try {
    val root = Json.parseToJsonElement(answer).jsonObject
    val tag = root.getValue("tag_name").jsonPrimitive.content
    val apk = root.getValue("assets").jsonArray.map { it.jsonObject }
        .first { it.getValue("name").jsonPrimitive.content == APK_NAME }
    val size = apk.getValue("size").jsonPrimitive.long
    versionOf(tag.removePrefix("v")).takeIf { tag.startsWith("v") && size > 0 }?.let { Release(it, size) }
} catch (_: IllegalArgumentException) {
    // Wrong JSON too: SerializationException is an IllegalArgumentException.
    null
} catch (_: NoSuchElementException) {
    null
}

/** The SHA-256 of the APK in lower case, from what `sha256sum` wrote, or null when it is not there. */
public fun checksumIn(text: String): String? = CHECKSUM.find(text)?.run { groupValues[1].lowercase() }
