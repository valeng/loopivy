package io.github.valeng.loopivy.companion

import android.content.res.Resources
import android.net.Uri
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.VIDEO_START_BYTES
import io.github.valeng.loopivy.core.WebLink
import io.github.valeng.loopivy.core.clipNameOf
import io.github.valeng.loopivy.core.startsLikeVideo
import io.github.valeng.loopivy.core.trimmedNameOf
import io.github.valeng.loopivy.core.webLinkOf
import io.github.valeng.loopivy.core.youTubeAddressOf
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.net.HttpURLConnection
import java.net.Socket
import kotlin.concurrent.thread
import org.json.JSONException
import org.json.JSONObject

private const val ACCEPTED = 202
private const val CONFLICT = 409
private const val LENGTH_REQUIRED = 411
private const val TOO_LARGE = 413
private const val BAD_REQUEST = 400
private const val MAX_TEXT_BYTES = 4_096
private const val PERCENT = 100

/** A clip as the phone shows it. */
data class TvClip(val id: String, val name: String, val sizeBytes: Long, val isWallpaper: Boolean)

/** Where the clips go. */
interface ClipTarget {
    /** What is on the TV now. */
    val clips: List<TvClip>

    /** The kinds of video that suit this TV, the best first, for the user. Empty when the TV does not say. */
    val bestVideo: String

    /**
     * Copies, checks and adds the clip. [onProgress] gets the bytes received so far.
     *
     * @return what the TV changed about the clip, for the user, or null.
     * @throws IOException when it does not work out. Nothing may be left behind then.
     */
    fun add(source: ClipSource, onProgress: (Long) -> Unit): String?

    /** The video itself, or null when the clip is not on the TV any more. */
    fun fileOf(clipId: String): File?

    /** A small JPEG to recognise the clip by, or null when there is none. Slow. */
    fun pictureOf(clipId: String): ByteArray?

    /** @throws IOException when the clip cannot be cut. */
    fun trimPointsOf(clipId: String): TrimPoints

    /**
     * Adds a part of a clip as a new one, and leaves the clip itself alone. [onProgress] gets a percentage.
     *
     * @throws IOException when it does not work out. Nothing may be left behind then.
     */
    fun trim(trim: Trim, onProgress: (Int) -> Unit)

    /** What happened and what to do next, for the user. */
    fun explain(problem: IOException): String
}

/** Takes one clip at a time, from the phone, from a link or out of another clip, and hands it to the library. */
internal class ClipReceiver(
    private val resources: Resources,
    private val target: ClipTarget,
    private val youTube: YouTube,
    private val openLink: (String) -> HttpURLConnection,
    onChange: () -> Unit,
) {
    private val running = RunningTransfer(target::explain, onChange)

    val transfer: Transfer? get() = running.latest

    /**
     * Answers with an HTTP status. A browser often misses the answer when the TV stops in the middle of an upload, so
     * the page asks for [transfer] afterwards.
     */
    fun receive(request: HttpRequest, socket: Socket): Int {
        val size = request.length
        return when {
            size == null -> LENGTH_REQUIRED
            !running.reserve() -> CONFLICT
            else -> OK.also { take(request, size, socket) }
        }
    }

    /** Answers at once. The TV goes on by itself, also while the phone sleeps. */
    fun fetch(request: HttpRequest): Int = withText(request) { text ->
        val address = youTubeAddressOf(text)
        val need = if (address == null) null else youTube.need
        if (need == YouTubeNeed.PART) youTube.offerPart()
        when {
            need != null -> need.status
            address != null -> start { lookFor(youTube.video(address)) }
            else -> start { download(webLinkOf(text)) }
        }
    }

    /** Answers at once, like [fetch]. */
    fun trim(request: HttpRequest): Int = withText(request) { text ->
        val wanted = trimIn(text)
        val clip = target.clips.find { it.id == wanted?.clipId }
        when {
            wanted == null -> BAD_REQUEST
            clip == null -> NOT_FOUND
            else -> start { cut(wanted.copy(name = trimmedNameOf(clip.name, wanted.startMicros, wanted.endMicros))) }
        }
    }

    private fun start(action: () -> Unit): Int =
        if (running.reserve()) ACCEPTED.also { action() } else CONFLICT

    private fun take(request: HttpRequest, size: Long, socket: Socket) {
        val name = begin(clipNameOf(Uri.decode(request.headers["x-loopivy-name"].orEmpty())), socket)
        running.finish { receive(ClipSource(name, size, checkedVideo(request.body, ::NotAVideoException))) }
    }

    private fun download(link: WebLink?) {
        val download = LinkDownload(openLink)
        // Hanging up can wait for the network, and Cancel comes from the main thread.
        val name = begin(link?.name.orEmpty()) { thread(name = "link-cancel", isDaemon = true) { download.close() } }
        thread(name = "link-download", isDaemon = true) {
            download.use {
                running.finish {
                    val (size, video) = it.start(link ?: throw LinkException(LinkProblem.NOT_A_LINK))
                    receive(ClipSource(name, size, checkedVideo(video) { LinkException(LinkProblem.NOT_A_VIDEO) }))
                }
            }
        }
    }

    private fun lookFor(video: YouTubeVideo) {
        val unknown = resources.getString(R.string.transfer_youtube)
        running.begin(Transfer.Looking(unknown), video)
        thread(name = "youtube", isDaemon = true) {
            video.use {
                running.finish {
                    val source = it.open()
                    running.show(Transfer.Receiving(source.name, 0))
                    receive(source)
                }
            }
        }
    }

    private fun cut(trim: Trim) {
        running.begin(Transfer.Trimming(trim.name, 0)) {}
        thread(name = "trim", isDaemon = true) {
            running.finish {
                target.trim(trim) { running.show(Transfer.Trimming(trim.name, it)) }
                null
            }
        }
    }

    private fun receive(source: ClipSource) = target.add(source) {
        running.show(Transfer.Receiving(source.name, (it * PERCENT / source.sizeBytes).toInt()))
    }

    /** Returns what to call the clip. */
    private fun begin(givenName: String, source: Closeable): String {
        val name = givenName.ifEmpty { resources.getString(R.string.transfer_unnamed) }
        running.begin(Transfer.Receiving(name, 0), source)
        return name
    }

    fun cancel() = running.cancel()
}

private fun withText(request: HttpRequest, answer: (String) -> Int): Int {
    val size = request.length
    return when {
        size == null -> LENGTH_REQUIRED
        size > MAX_TEXT_BYTES -> TOO_LARGE
        else -> answer(String(request.body.readBytes()))
    }
}

/** Null when the text is not from our page. The name comes from the clip, not from the phone. */
private fun trimIn(text: String): Trim? = try {
    JSONObject(text).run { Trim(getString("clip"), "", getLong("start"), getLong("end"), optBoolean("exact")) }
        .takeIf { it.startMicros in 0 until it.endMicros }
} catch (_: JSONException) {
    null
}

private fun checkedVideo(body: InputStream, notAVideo: () -> IOException): InputStream {
    val start = ByteArray(VIDEO_START_BYTES)
    var length = 0
    while (length < start.size) {
        val count = body.read(start, length, start.size - length)
        if (count == -1) break
        length += count
    }
    if (!startsLikeVideo(start.copyOf(length))) throw notAVideo()
    return SequenceInputStream(ByteArrayInputStream(start, 0, length), body)
}
