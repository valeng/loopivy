package io.github.valeng.loopivy.companion

import android.content.res.Resources
import android.net.Uri
import io.github.valeng.loopivy.core.ClipDraft
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.Storage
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

private const val LENGTH_REQUIRED = 411
private const val TOO_LARGE = 413
internal const val BAD_REQUEST = 400
private const val MAX_TEXT_BYTES = 4_096

/** Where the video of a clip is, and whether that is away now. */
enum class ClipSpot { TV, DRIVE, DRIVE_AWAY, COMPUTER, COMPUTER_AWAY, PHONE, PHONE_AWAY }

/** A clip as the phone shows it. */
data class TvClip(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    /** Now. */
    val isWallpaper: Boolean = false,
    /** Whether it is the wallpaper when no schedule is on. */
    val isChosen: Boolean = false,
    val spot: ClipSpot = ClipSpot.TV,
)

/** Where the clips go. */
interface ClipTarget {
    /** What is on the TV now. */
    val clips: List<TvClip>

    /** The kinds of video that suit this TV, the best first, for the user. Empty when the TV does not say. */
    val bestVideo: String

    /** For a report of a problem: the versions and the kind of TV. Nothing about the user or the clips. */
    val facts: String

    /** The largest video that fits now. */
    val roomBytes: Long

    /** How full the TV is now. */
    val storage: Storage

    val playlists: TvPlaylists

    val schedules: TvSchedules

    /**
     * Copies, checks and adds the clip. [onProgress] gets the bytes received so far.
     *
     * @return what the TV changed about the clip, for the user, or null.
     * @throws IOException when it does not work out. Nothing may be left behind then.
     */
    fun add(source: ClipSource, onProgress: (Long) -> Unit): String?

    /**
     * Writes, checks and adds the clip that [draft] gets ready. [draft] calls the function that it is given with the
     * size of the clip so far. That makes room, or stops it when the clip does not fit.
     *
     * @throws IOException when it does not work out. Nothing may be left behind then.
     */
    fun add(name: String, draft: (makeRoom: (Long) -> Unit) -> ClipDraft)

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

/**
 * Takes one clip at a time and hands it to the library: from the phone, from a link, out of another clip, or from a
 * computer on the home network.
 */
internal class ClipReceiver(
    private val resources: Resources,
    private val target: ClipTarget,
    youTube: YouTube,
    computers: HomeComputers,
    private val openLink: (String) -> HttpURLConnection,
    onChange: () -> Unit,
) {
    private val running = RunningTransfer(target::explain, onChange)
    private val youTubeDesk =
        YouTubeDesk(youTube, running, target, resources.getString(R.string.transfer_youtube), ::receive)
    private val computerDesk = ComputerDesk(computers, running, target::explain, ::receive)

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
    fun order(request: HttpRequest): Int = when (request.route) {
        "POST /link" -> withText(request, ::fetch)
        "POST /version" -> withText(request, youTubeDesk::get)
        "POST /trim" -> withText(request, ::trim)
        "POST /copy" -> withText(request, computerDesk::copy)
        "POST /play" -> withText(request, computerDesk::play)
        else -> NOT_FOUND
    }

    private fun fetch(text: String): Int {
        val address = youTubeAddressOf(text)
        return if (address == null) running.start { download(webLinkOf(text)) } else youTubeDesk.lookFor(address)
    }

    private fun trim(text: String): Int {
        val wanted = trimIn(text) ?: return BAD_REQUEST
        val clip = target.clips.find { it.id == wanted.clipId }
        val name = trimmedNameOf(clip?.name.orEmpty(), wanted.startMicros, wanted.endMicros)
        return if (clip == null) NOT_FOUND else running.start { cut(wanted.copy(name = name)) }
    }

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

    private fun cut(trim: Trim) {
        running.begin(Transfer.Trimming(trim.name, 0)) {}
        thread(name = "trim", isDaemon = true) {
            running.finish {
                target.trim(trim) { running.show(Transfer.Trimming(trim.name, it)) }
                null
            }
        }
    }

    private fun receive(source: ClipSource) = target.add(source) { running.received(source, it) }

    /** Returns what to call the clip. */
    private fun begin(givenName: String, source: Closeable): String {
        val name = givenName.ifEmpty { resources.getString(R.string.transfer_unnamed) }
        running.begin(Transfer.Receiving(name, 0), source)
        return name
    }

    /** What there is to choose from, before the TV gets a clip by itself. */
    fun show(request: HttpRequest): HttpResponse = when (request.route) {
        "GET /stills" ->
            youTubeDesk.sheet(request.headers["x-loopivy-sheet"]?.toIntOrNull())?.let(::pictureResponse)
                ?: HttpResponse(NOT_FOUND)
        "GET /computers" -> computerDesk.list()
        "GET /found" -> computerDesk.find()
        "GET /address" -> computerDesk.address(Uri.decode(request.headers["x-loopivy-address"].orEmpty()))
        "GET /folder" -> computerDesk.open(Uri.decode(request.headers["x-loopivy-place"].orEmpty()))
        else -> HttpResponse(NOT_FOUND)
    }

    fun cancel() = running.cancel()
}

internal fun withText(request: HttpRequest, answer: (String) -> Int): Int {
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

/** The same bytes as [body]. Throws what [notAVideo] makes when they do not start like a video. */
fun checkedVideo(body: InputStream, notAVideo: () -> IOException): InputStream {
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
