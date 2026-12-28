package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.core.WebLink
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

private const val CONNECT_MILLIS = 15_000
private const val SILENCE_MILLIS = 30_000
private const val MAX_STEPS = 6
private val REDIRECTS = 300..399

/** Why a link gave no clip. [text] says what to do, for the user. */
enum class LinkProblem(val text: Int) {
    NOT_A_LINK(R.string.link_not_a_link),
    REFUSED(R.string.link_refused),
    NOT_A_VIDEO(R.string.link_not_a_video),
    NO_SIZE(R.string.link_no_size),
    CONNECTION_LOST(R.string.link_connection_lost),
}

fun openWebsite(address: String): HttpURLConnection = URL(address).openConnection() as HttpURLConnection

/** A problem with a [text] of its own for the user. */
abstract class ExplainedException(val text: Int, message: String, cause: Throwable?) : IOException(message, cause)

class LinkException(val problem: LinkProblem, cause: Throwable? = null) :
    ExplainedException(problem.text, "Link: $problem", cause)

/** The file behind one link. [close] ends the download from any thread. */
class LinkDownload(private val open: (String) -> HttpURLConnection) : Closeable {
    @Volatile
    private var connection: HttpURLConnection? = null

    @Volatile
    private var closed = false

    /** The size that the website announced, and the file itself. */
    fun start(link: WebLink): Pair<Long, InputStream> = lostOnFailure {
        val answer = follow(link)
        val size = answer.size ?: throw LinkException(LinkProblem.NO_SIZE)
        size to WebsiteStream(answer.inputStream, size)
    }

    /** All of a small file, or null when it is larger than [maxBytes]. GitHub may leave its size out. */
    fun read(link: WebLink, maxBytes: Int): ByteArray? = lostOnFailure {
        val answer = follow(link)
        val size = answer.size
        when {
            size == null -> answer.inputStream.use { it.readUpTo(maxBytes) }
            size > maxBytes -> null
            else -> WebsiteStream(answer.inputStream, size).use(InputStream::readBytes)
        }
    }

    override fun close() {
        closed = true
        connection?.disconnect()
    }

    /** Step by step instead of by itself, so that every address on the way is checked. */
    private fun follow(first: WebLink): HttpURLConnection {
        var link: WebLink = first
        repeat(MAX_STEPS) {
            val answer = ask(link)
            when (answer.responseCode) {
                OK -> return answer
                in REDIRECTS -> link = answer.getHeaderField("Location")?.let(link::redirectedTo) ?: refused()
                else -> refused()
            }
            answer.disconnect()
        }
        refused()
    }

    private fun ask(link: WebLink): HttpURLConnection {
        val next = open(link.address)
        next.instanceFollowRedirects = false
        next.connectTimeout = CONNECT_MILLIS
        next.readTimeout = SILENCE_MILLIS
        // Android asks for a compressed answer otherwise, and then hides the size.
        next.setRequestProperty("Accept-Encoding", "identity")
        connection = next
        if (closed) throw IOException("Closed")
        return next
    }

    private fun refused(): Nothing = throw LinkException(LinkProblem.REFUSED)
}

private val HttpURLConnection.size: Long? get() = getHeaderField("Content-Length")?.toLongOrNull()

private fun InputStream.readUpTo(maxBytes: Int): ByteArray? {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (bytes.size() <= maxBytes) {
        val count = read(buffer)
        if (count == -1) return bytes.toByteArray()
        bytes.write(buffer, 0, count)
    }
    return null
}

/** Tells a website that stops from one that is done. */
private class WebsiteStream(input: InputStream, private var remaining: Long) : FilterInputStream(input) {
    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) == -1) -1 else one[0].toUByte().toInt()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = lostOnFailure {
        val count = super.read(buffer, offset, length)
        if (count > 0) remaining -= count
        if (count == -1 && remaining > 0) throw LinkException(LinkProblem.CONNECTION_LOST)
        count
    }
}

private inline fun <T> lostOnFailure(action: () -> T): T = try {
    action()
} catch (e: LinkException) {
    throw e
} catch (e: IOException) {
    throw LinkException(LinkProblem.CONNECTION_LOST, e)
}
