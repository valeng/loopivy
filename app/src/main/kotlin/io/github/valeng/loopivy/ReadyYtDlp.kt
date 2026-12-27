package io.github.valeng.loopivy

import java.io.Closeable
import java.io.IOException
import kotlin.concurrent.thread

/** "Big Buck Bunny" by the Blender Foundation, which everyone may use. */
internal const val FREE_FILM = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"

/** Start the lines with an answer in `youtube_looks.py`, among all else that yt-dlp says. */
private const val FOUND = '='
private const val REFUSED = '!'

/** The text of `youtube_looks.py`. It does the slow steps of a look once, before there is a link. */
internal val LOOKS: String by lazy {
    checkNotNull(Looks::class.java.getResource("/youtube_looks.py")).readText()
}

/** A program that runs [LOOKS]. It ends by itself when Loopivy does, because then nobody can ask any more. */
internal class Looks(private val process: Process) : Closeable {
    /** What yt-dlp knows about a video, or its words when YouTube does not give it. */
    class Answer(val isRefusal: Boolean, val text: String)

    private val lines = process.inputStream.bufferedReader()

    /** Null when the program ended. */
    fun ask(address: String): Answer? = try {
        process.outputStream.run {
            write("$address\n".toByteArray())
            flush()
        }
        generateSequence(lines::readLine).firstOrNull { it.startsWith(FOUND) || it.startsWith(REFUSED) }
            ?.let { Answer(it.startsWith(REFUSED), it.drop(1)) }
    } catch (_: IOException) {
        null
    }

    override fun close() = process.destroy()
}

/** Keeps one [Looks] for all videos, so that a look only has to do what is different for each. */
class ReadyYtDlp : Closeable {
    private var waiting: Looks? = null
    private var isTaken = false

    @Volatile
    private var closed = false

    /** Starts one, unless there is one. */
    @Synchronized
    internal fun prepare(start: () -> Looks) {
        if (!closed && !isTaken && waiting == null) waiting = start()
    }

    /** [giveBack] has to follow. */
    @Synchronized
    internal fun take(start: () -> Looks): Looks {
        val looks = waiting ?: start()
        waiting = null
        isTaken = true
        return looks
    }

    /** Null when it ended. */
    @Synchronized
    internal fun giveBack(looks: Looks?) {
        isTaken = false
        if (closed) looks?.close() else waiting = looks
    }

    /** Returns at once, also while one starts. */
    override fun close() {
        closed = true
        thread(name = "youtube-end") { end() }
    }

    @Synchronized
    private fun end() {
        waiting?.close()
        waiting = null
    }
}
