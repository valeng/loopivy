package io.github.valeng.loopivy.core

import java.net.URI
import java.net.URISyntaxException

/**
 * A link that the TV may open. Always https: nobody on the way can swap the video, and a device on the home network
 * that cannot prove its name gets no request.
 */
public class VideoLink internal constructor(private val uri: URI) {
    public val address: String get() = uri.toString()

    /** What to call the clip. Empty when the link ends without a file name. */
    public val name: String get() = clipNameOf(uri.path)

    /** Where a website sends the TV next, or null when that is not a link to follow. */
    public fun redirectedTo(location: String): VideoLink? = linkOrNull { uri.resolve(URI(location)) }
}

/** The link in [text], or null when it is not a whole https link. A password in a link is refused, not stored. */
public fun videoLinkOf(text: String): VideoLink? = linkOrNull { URI(text.trim()) }

private fun linkOrNull(parse: () -> URI): VideoLink? = try {
    parse().takeIf { it.scheme.equals("https", ignoreCase = true) && it.host != null && it.userInfo == null }
        ?.let(::VideoLink)
} catch (_: URISyntaxException) {
    null
}
