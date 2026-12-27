package io.github.valeng.loopivy.core

import java.net.URI
import java.net.URISyntaxException

private val VIDEO = Regex("[A-Za-z0-9_-]{11}")
private val SITES = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com")
private const val SHORT_SITE = "youtu.be"

/** What stands before the video in a link without `?v=`. */
private val FOLDERS = setOf("shorts", "live", "embed")

/** The page of the YouTube video in [text], always written the same way, or null when it is not a link to one. */
public fun youTubeAddressOf(text: String): String? =
    videoIn(text)?.takeIf(VIDEO::matches)?.let { "https://www.youtube.com/watch?v=$it" }

private fun videoIn(text: String): String? = try {
    val uri = URI(text.trim())
    val path = uri.path.orEmpty().trim('/').split('/')
    when (uri.host?.lowercase().takeIf { uri.scheme?.lowercase() in setOf("https", "http") }) {
        SHORT_SITE -> path.singleOrNull()
        in SITES -> if (path == listOf("watch")) uri.watched() else path.last().takeIf { path.first() in FOLDERS }
        else -> null
    }
} catch (_: URISyntaxException) {
    null
}

private fun URI.watched(): String? =
    rawQuery.orEmpty().split('&').firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
