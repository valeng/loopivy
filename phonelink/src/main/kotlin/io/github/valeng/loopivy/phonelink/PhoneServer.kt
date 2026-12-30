package io.github.valeng.loopivy.phonelink

import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.Socket

/** Where the TV tries first. */
public const val PHONE_PORT: Int = 47_219

/** How the phone app announces itself on the home network, for when it moves. Its name there is that of its [Shelf]. */
public const val PHONE_SERVICE: String = "_loopivy._tcp"

/** For someone who has not shown yet that he has the key. */
private const val STRANGER_MILLIS = 5_000

/** A player can be quiet for a while. Then the TV calls again. */
private const val QUIET_MILLIS = 60_000

/** Every address of the phone, so that it still answers after it changed the Wi-Fi. */
private val EVERYWHERE: InetAddress? = null

/**
 * The phone lets the TV that has the same [key] read what is on the [shelf]. Hears [onQuestion] before each answer.
 * Listens until it is closed.
 */
public class PhoneServer internal constructor(
    private val key: SealKey,
    private val shelf: VideoShelf,
    private val onQuestion: () -> Unit,
    address: InetAddress?,
    private val version: Int = VERSION,
) : Closeable {
    public constructor(key: SealKey, shelf: VideoShelf, onQuestion: () -> Unit) :
        this(key, shelf, onQuestion, EVERYWHERE)

    private val server = HomeServer("phone-shelf", address, PHONE_PORT, ::serve).also(HomeServer::start)

    public val port: Int get() = server.port

    override fun close(): Unit = server.close()

    private fun serve(socket: Socket) {
        socket.soTimeout = STRANGER_MILLIS
        socket.tcpNoDelay = true
        val input = DataInputStream(socket.getInputStream().buffered())
        if (!ByteArray(HELLO.size).also(input::readFully).contentEquals(HELLO)) return
        val isSameVersion = input.readUnsignedByte() == version
        socket.getOutputStream().write(version)
        if (isSameVersion) Visit(shelf).use { it.answerAll(socket, input) }
    }

    private fun Visit.answerAll(socket: Socket, input: DataInputStream) {
        while (true) {
            val sealed = input.readFrame()
            val question = key.open(sealed, ABOUT_QUESTION) ?: return
            socket.soTimeout = QUIET_MILLIS
            onQuestion()
            val answer = answer(question.decodeToString())
            socket.getOutputStream().write(frameOf(key.seal(answer, about = sealed.copyOf(START_BYTES))))
        }
    }
}

/** One connection of the TV. Its last video stays open for the next part. */
private class Visit(private val shelf: VideoShelf) : Closeable {
    private var id: String? = null
    private var file: ShelfFile? = null

    fun answer(question: String): ByteArray = when (val asked = questionIn(question)) {
        is Question.ForShelf -> here(json.encodeToString(shelf.shelf(asked.report)))
        is Question.ForVideo -> open(asked.id)?.let { here(json.encodeToString(it.facts)) }
        is Question.ForPart -> open(asked.id)?.part(asked.position, asked.length)
        is Question.ForNews -> here(json.encodeToString(shelf.awaitNews(asked.version, NEWS_MILLIS)))
    } ?: byteArrayOf(GONE)

    private fun questionIn(text: String): Question = try {
        json.decodeFromString(text)
    } catch (e: IllegalArgumentException) {
        throw IOException("The question makes no sense", e)
    }

    private fun open(wanted: String): ShelfFile? {
        if (wanted != id) {
            close()
            file = shelf.open(wanted)
            id = wanted.takeIf { file != null }
        }
        return file
    }

    override fun close() {
        file?.close()
        file = null
        id = null
    }
}

private val ShelfFile.facts get() = OpenedVideo(sizeBytes, changedAtMillis)

private fun here(text: String) = byteArrayOf(HERE) + text.toByteArray()

/** Null when the video ends before it should. Only [HERE] after its end. */
private fun ShelfFile.part(position: Long, length: Int): ByteArray? {
    if (position < 0 || length < 0) throw IOException("No video has $length bytes at $position")
    val wanted = minOf(length.toLong(), MOST_BYTES.toLong(), (sizeBytes - position).coerceAtLeast(0)).toInt()
    val answer = ByteArray(1 + wanted)
    var done = 0
    while (done < wanted) {
        val count = read(position + done, answer, 1 + done, wanted - done)
        if (count <= 0) return null
        done += count
    }
    return answer
}
