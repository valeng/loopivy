package io.github.valeng.loopivy.companion

import android.content.res.Resources
import android.net.Uri
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.VIDEO_START_BYTES
import io.github.valeng.loopivy.core.VideoLink
import io.github.valeng.loopivy.core.clipNameOf
import io.github.valeng.loopivy.core.startsLikeVideo
import io.github.valeng.loopivy.core.videoLinkOf
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.net.HttpURLConnection
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

private const val ACCEPTED = 202
private const val CONFLICT = 409
private const val LENGTH_REQUIRED = 411
private const val TOO_LARGE = 413
private const val MAX_LINK_BYTES = 4_096
private const val PERCENT = 100

/** A clip as the phone shows it. */
data class TvClip(val name: String, val sizeBytes: Long, val isWallpaper: Boolean)

/** Where the clips go. */
interface ClipTarget {
    /** What is on the TV now. */
    val clips: List<TvClip>

    /**
     * Copies, checks and adds the clip. [onProgress] gets the bytes received so far.
     *
     * @throws IOException when it does not work out. Nothing may be left behind then.
     */
    fun add(source: ClipSource, onProgress: (Long) -> Unit)

    /** What happened and what to do next, for the user. */
    fun explain(problem: IOException): String
}

/** Takes one clip at a time, from the phone or from a link, and hands it to the library. */
internal class ClipReceiver(
    private val resources: Resources,
    private val target: ClipTarget,
    private val openLink: (String) -> HttpURLConnection,
    private val onChange: () -> Unit,
) {
    private val busy = AtomicBoolean()

    /** The connection of the running transfer. Closing it is what cancels. */
    @Volatile
    private var connection: Closeable? = null

    @Volatile
    private var cancelled = false

    @Volatile
    var transfer: Transfer? = null
        private set(value) {
            field = value
            onChange()
        }

    /**
     * Answers with an HTTP status. A browser often misses the answer when the TV stops in the middle of an upload, so
     * the page asks for [transfer] afterwards.
     */
    fun receive(request: HttpRequest, socket: Socket): Int {
        val size = request.length
        return when {
            size == null -> LENGTH_REQUIRED
            !busy.compareAndSet(false, true) -> CONFLICT
            else -> OK.also { take(request, size, socket) }
        }
    }

    /** Answers at once. The TV goes on by itself, also while the phone sleeps. */
    fun fetch(request: HttpRequest): Int {
        val size = request.length
        return when {
            size == null -> LENGTH_REQUIRED
            size > MAX_LINK_BYTES -> TOO_LARGE
            else -> fetch(String(request.body.readBytes()))
        }
    }

    private fun fetch(text: String): Int =
        if (busy.compareAndSet(false, true)) ACCEPTED.also { download(videoLinkOf(text)) } else CONFLICT

    private fun take(request: HttpRequest, size: Long, socket: Socket) {
        val name = begin(clipNameOf(Uri.decode(request.headers["x-loopivy-name"].orEmpty())), socket)
        finish(name) { ClipSource(name, size, checkedVideo(request.body, ::NotAVideoException)) }
    }

    private fun download(link: VideoLink?) {
        val download = LinkDownload(openLink)
        // Hanging up can wait for the network, and Cancel comes from the main thread.
        val name = begin(link?.name.orEmpty()) { thread(name = "link-cancel", isDaemon = true) { download.close() } }
        thread(name = "link-download", isDaemon = true) {
            download.use {
                finish(name) {
                    val (size, video) = it.start(link ?: throw LinkException(LinkProblem.NOT_A_LINK))
                    ClipSource(name, size, checkedVideo(video) { LinkException(LinkProblem.NOT_A_VIDEO) })
                }
            }
        }
    }

    /** From here on both screens show the clip, and it can be cancelled. Returns what to call it. */
    private fun begin(givenName: String, source: Closeable): String {
        val name = givenName.ifEmpty { resources.getString(R.string.transfer_unnamed) }
        cancelled = false
        connection = source
        transfer = Transfer.Receiving(name, 0)
        return name
    }

    private fun finish(name: String, open: () -> ClipSource) {
        try {
            val source = open()
            target.add(source) { showProgress(name, it, source.sizeBytes) }
            transfer = Transfer.Added(name)
        } catch (e: IOException) {
            transfer = if (cancelled) Transfer.Cancelled(name) else Transfer.Failed(name, target.explain(e))
        } finally {
            connection = null
            busy.set(false)
        }
    }

    /** Nothing is added, unless the whole clip has already arrived. */
    fun cancel() {
        val running = connection ?: return
        cancelled = true
        running.close()
    }

    private fun showProgress(name: String, received: Long, size: Long) {
        if (cancelled) throw IOException("Cancelled")
        val next = if (received >= size) {
            Transfer.Checking(name)
        } else {
            Transfer.Receiving(name, (received * PERCENT / size).toInt())
        }
        if (next != transfer) transfer = next
    }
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
