package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.core.ClipSource
import java.io.IOException
import kotlin.concurrent.thread

private const val GONE = 410

/**
 * Gets videos from YouTube in two steps, with the user's choice between them. Both answer at once with an HTTP status.
 * [unknown] is what to call a video before its name is known, and [receive] adds it to the library.
 */
internal class YouTubeDesk(
    private val youTube: YouTube,
    private val running: RunningTransfer,
    private val unknown: String,
    private val receive: (ClipSource) -> String?,
) {
    fun lookFor(address: String): Int {
        val need = youTube.need ?: return running.start { lookFor(youTube.video(address)) }
        if (need == YouTubeNeed.PART) youTube.offerPart()
        return need.status
    }

    /** [id] is that of a version that the TV just found. */
    fun get(id: String): Int {
        val found = running.latest as? Transfer.Found
        val version = found?.versions?.find { it.id == id } ?: return GONE
        return running.start { get(found, version) }
    }

    private fun lookFor(video: YouTubeVideo) {
        running.begin(Transfer.Looking(unknown), video)
        thread(name = "youtube", isDaemon = true) { running.end { found(video) } }
    }

    private fun found(video: YouTubeVideo): Transfer = try {
        video.lookUp().run { Transfer.Found(name, versions, video) }
    } catch (e: IOException) {
        video.close()
        throw e
    }

    private fun get(found: Transfer.Found, version: VideoVersion) {
        running.begin(Transfer.Receiving(found.name, 0), found.video)
        thread(name = "youtube", isDaemon = true) {
            found.video.use {
                running.finish { receive(ClipSource(found.name, version.sizeBytes, it.open(version))) }
            }
        }
    }
}
