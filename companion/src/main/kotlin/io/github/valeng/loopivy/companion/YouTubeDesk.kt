package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.trimmedNameOf
import java.io.IOException
import kotlin.concurrent.thread
import org.json.JSONException
import org.json.JSONObject

private const val GONE = 410
private const val PERCENT = 100

/** From the wanted start back to where the video can be cut, and what comes along at the end. Rarely more. */
private const val AROUND_MICROS = 5_000_000L

/**
 * Gets videos from YouTube in two steps, with the user's choice between them. Both answer at once with an HTTP status.
 * [unknown] is what to call a video before its name is known, and [receive] adds a whole one to the library.
 */
internal class YouTubeDesk(
    private val youTube: YouTube,
    private val running: RunningTransfer,
    private val target: ClipTarget,
    private val unknown: String,
    private val receive: (ClipSource) -> String?,
) {
    fun lookFor(address: String): Int {
        val need = youTube.need ?: return running.start { lookFor(youTube.video(address)) }
        if (need == YouTubeNeed.PART) youTube.offerPart()
        return need.status
    }

    /** [text] has the id of a version that the TV just found, and the part of it that is wanted, or no part for all. */
    fun get(text: String): Int {
        val choice = choiceIn(text)
        val found = running.latest as? Transfer.Found
        val version = found?.about?.versions?.find { it.id == choice?.id }
        val duration = found?.about?.durationMicros ?: 0
        return when {
            choice == null -> BAD_REQUEST
            version == null -> GONE
            choice.excerpt == null -> running.start { get(found, version) }
            choice.excerpt.endMicros > duration -> BAD_REQUEST
            else -> running.start { get(found, version, choice.excerpt, duration) }
        }
    }

    /** Null when there is none. */
    fun sheet(number: Int?): ByteArray? {
        val found = running.latest as? Transfer.Found ?: return null
        val sheets = found.about.stills?.sheets ?: 0
        return number?.takeIf { it in 0 until sheets }?.let { sheetOf(found.video, it) }
    }

    private fun sheetOf(video: YouTubeVideo, number: Int): ByteArray? = try {
        video.sheet(number)
    } catch (_: IOException) {
        // The user can choose by time too.
        null
    }

    private fun lookFor(video: YouTubeVideo) {
        running.begin(Transfer.Looking(unknown), video)
        thread(name = "youtube", isDaemon = true) { running.end { found(video) } }
    }

    private fun found(video: YouTubeVideo): Transfer = try {
        Transfer.Found(video.lookUp(), video)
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

    /** Fetching is nearly all of the work, so that is what the percentage shows. */
    private fun get(found: Transfer.Found, version: VideoVersion, excerpt: Excerpt, durationMicros: Long) {
        val name = trimmedNameOf(found.name, excerpt.startMicros, excerpt.endMicros)
        val length = excerpt.endMicros - excerpt.startMicros + AROUND_MICROS
        val expectedBytes = version.sizeBytes * (length.toDouble() / durationMicros)
        // Hanging up can wait for the network, and Cancel comes from the main thread.
        running.begin(Transfer.Receiving(name, 0)) { thread(name = "youtube-cancel") { found.video.close() } }
        thread(name = "youtube", isDaemon = true) {
            found.video.use {
                running.finish {
                    target.add(name) { makeRoom ->
                        val draft = it.excerpt(version, excerpt) { bytes ->
                            val percent = (bytes / expectedBytes * PERCENT).toInt().coerceAtMost(PERCENT - 1)
                            running.show(Transfer.Receiving(name, percent))
                            // What was fetched stays until the clip is written, so there has to be room for both.
                            makeRoom(bytes)
                        }
                        running.show(Transfer.Receiving(name, PERCENT))
                        draft
                    }
                    null
                }
            }
        }
    }
}

private class Choice(val id: String, val excerpt: Excerpt?)

/** Null when the text is not from our page. */
private fun choiceIn(text: String): Choice? = try {
    JSONObject(text).run {
        Choice(getString("id"), if (has("start")) Excerpt(getLong("start"), getLong("end")) else null)
    }.takeIf { it.excerpt == null || it.excerpt.startMicros in 0 until it.excerpt.endMicros }
} catch (_: JSONException) {
    null
}
