package io.github.valeng.loopivy.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

private const val RELEASES = "https://api.github.com/repos/valeng/loopivy/releases"

/** GitHub's answer about the newest finished release. */
public const val LATEST_RELEASE: String = "$RELEASES/latest"

/** Permanent, like the names of the files in a release. */
private const val DOWNLOADS = "https://github.com/valeng/loopivy/releases/download"
private const val APK_NAME = "loopivy.apk"

private val VERSION = Regex("""(\d{1,6})\.(\d{1,6})\.(\d{1,6})""")
private const val CHECKSUM = "([0-9a-fA-F]{64})[ *]+"

/** Major, minor and patch, as in 0.2.0. */
public class AppVersion internal constructor(private val numbers: List<Int>) : Comparable<AppVersion> {
    override fun compareTo(other: AppVersion): Int =
        numbers.zip(other.numbers, Int::compareTo).firstOrNull { it != 0 } ?: 0

    override fun toString(): String = numbers.joinToString(".")
}

/** The version in [text], or null when it is not three numbers. */
public fun versionOf(text: String): AppVersion? =
    VERSION.matchEntire(text)?.let { match -> AppVersion(match.groupValues.drop(1).map(String::toInt)) }

/** GitHub's answer about the release of [version]. */
public fun releaseAddress(version: AppVersion): String = "$RELEASES/tags/v$version"

/** An APK in a release. Its links are made here, so an answer cannot lead the TV elsewhere. */
public class ReleaseFile internal constructor(folder: String, private val name: String, public val sizeBytes: Long) {
    public val link: WebLink = checkNotNull(webLinkOf("$folder/$name"))

    /** What [checksumIn] reads. */
    public val checksum: WebLink = checkNotNull(webLinkOf("${link.address}.sha256"))

    /** The SHA-256 of this file in lower case, from what `sha256sum` wrote, or null when it is not there. */
    public fun checksumIn(text: String): String? {
        val line = Regex(CHECKSUM + Regex.escape(name))
        return text.lineSequence().firstNotNullOfOrNull(line::matchEntire)?.run { groupValues[1].lowercase() }
    }
}

/** A release of Loopivy on GitHub, with the size of each of its files, and what is [news] in it, in short. */
public class Release internal constructor(
    public val version: AppVersion,
    public val news: List<String>,
    private val sizes: Map<String, Long>,
) {
    public val app: ReleaseFile = checkNotNull(file(APK_NAME))

    /** The part for YouTube links for one kind of processor, by Android's name for it. Older releases have none. */
    public fun youTubePart(processor: String): ReleaseFile? = file("loopivy-youtube-$processor.apk")

    private fun file(name: String) = sizes[name]?.let { ReleaseFile("$DOWNLOADS/v$version", name, it) }
}

/** The release in GitHub's [answer], or null when there is none to install. */
public fun releaseIn(answer: String): Release? = try {
    val root = Json.parseToJsonElement(answer).jsonObject
    val tag = root.getValue("tag_name").jsonPrimitive.content
    val sizes = root.getValue("assets").jsonArray.map { it.jsonObject }
        .associate { it.getValue("name").jsonPrimitive.content to it.getValue("size").jsonPrimitive.long }
    versionOf(tag.removePrefix("v")).takeIf { tag.startsWith("v") && sizes.getValue(APK_NAME) > 0 }
        ?.let { Release(it, newsIn(root.textOf("body")), sizes) }
} catch (_: IllegalArgumentException) {
    // Wrong JSON too: SerializationException is an IllegalArgumentException.
    null
} catch (_: NoSuchElementException) {
    null
}

/** Empty when [name] is not there, or is not a text. */
private fun JsonObject.textOf(name: String): String =
    (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
