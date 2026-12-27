package io.github.valeng.loopivy.media

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import java.io.Closeable
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

private const val PIECE_BYTES = 1_000_000
private const val PARTIAL = 206
private const val TIMEOUT_MILLIS = 15_000

/**
 * The website did not give a piece of the video. [status] is its answer in HTTP, or null when the connection was lost.
 */
class WebVideoException(val status: Int?, cause: IOException? = null) :
    IOException("HTTP $status for a piece of a video", cause)

/** A video on a website, and the [headers] that the website wants to see. */
class WebAddress(val url: String, val headers: Map<String, String>, val sizeBytes: Long)

/**
 * Reads a video on a website without fetching all of it: only the pieces that are needed, each once. It keeps them in
 * [kept], which is gone from its folder at once, and from the disk after [close] or when the TV switches off.
 *
 * [onFetch] gets the bytes that this takes, before each request. Throw an [IOException] from it to stop. [close] stops
 * too, from any thread, but can wait for the network.
 */
@OptIn(UnstableApi::class)
class WebVideo(
    private val address: WebAddress,
    kept: File,
    private val pieceBytes: Int = PIECE_BYTES,
    private val onFetch: (Long) -> Unit,
) : Closeable {
    // An open file can still be used after it was deleted.
    private val file = RandomAccessFile(kept, "rw").also { kept.delete() }

    /** Where each piece is in [file], in the order they came. */
    private val pieces = mutableMapOf<Long, Long>()
    private var fetchedBytes = 0L

    @Volatile
    private var connection: HttpURLConnection? = null

    @Volatile
    private var closed = false

    /** After this nothing is asked any more. */
    @Volatile
    private var problem: IOException? = null

    val place = VideoPlace(Uri.parse(address.url), { Source() }) { problem }

    private fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
        val piece = position / pieceBytes
        val from = (position % pieceBytes).toInt()
        val start = pieces.getOrPut(piece) { fetchOnce(piece) }
        val count = minOf(length, pieceBytes - from)
        return usingFile {
            seek(start + from)
            read(buffer, offset, count)
        }
    }

    private fun fetchOnce(piece: Long): Long {
        problem?.let { throw it }
        return try {
            fetch(piece)
        } catch (e: IOException) {
            problem = e
            throw e
        }
    }

    /** Returns where it is in [file]. */
    private fun fetch(piece: Long): Long {
        val start = piece * pieceBytes
        val bytes = ByteArray(minOf(pieceBytes.toLong(), address.sizeBytes - start).toInt())
        fetchedBytes += bytes.size
        onFetch(fetchedBytes)
        try {
            DataInputStream(ask(start, start + bytes.size - 1).inputStream).use { it.readFully(bytes) }
        } catch (e: IOException) {
            throw e as? WebVideoException ?: WebVideoException(null, e)
        }
        return usingFile {
            length().also {
                seek(it)
                write(bytes)
            }
        }
    }

    private fun ask(first: Long, last: Long): HttpURLConnection {
        val next = URL(address.url).openConnection() as HttpURLConnection
        next.connectTimeout = TIMEOUT_MILLIS
        next.readTimeout = TIMEOUT_MILLIS
        for ((name, value) in address.headers) next.setRequestProperty(name, value)
        next.setRequestProperty("Accept-Encoding", "identity")
        next.setRequestProperty("Range", "bytes=$first-$last")
        connection = next
        if (closed) throw IOException("Closed")
        val size = next.takeIf { it.responseCode == PARTIAL }?.getHeaderField("Content-Range")?.substringAfter('/')
        if (size != address.sizeBytes.toString()) throw WebVideoException(next.responseCode)
        return next
    }

    /** Never while another thread closes it. */
    private fun <T> usingFile(action: RandomAccessFile.() -> T): T = synchronized(file) { file.action() }

    override fun close() {
        closed = true
        connection?.disconnect()
        usingFile { close() }
    }

    private inner class Source : BaseDataSource(true) {
        private var position = 0L
        private var left = 0L

        override fun open(dataSpec: DataSpec): Long {
            position = dataSpec.position
            left = if (dataSpec.length == C.LENGTH_UNSET.toLong()) address.sizeBytes - position else dataSpec.length
            return left
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (left <= 0) return C.RESULT_END_OF_INPUT
            val count = read(position, buffer, offset, minOf(length.toLong(), left).toInt())
            position += count
            left -= count
            return count
        }

        override fun getUri(): Uri = place.uri

        override fun close() = Unit
    }
}
