package io.github.valeng.loopivy.phonelink

import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import kotlinx.serialization.json.Json

/** Both sides say it first. Change it when an older app would not understand, so that the user gets a clear message. */
internal const val VERSION: Int = 1

/** The TV starts with it. */
internal val HELLO: ByteArray = "LOOPIVY".toByteArray()

/** The most of a video in one answer. A player asks for much less at once, and every question takes time. */
public const val MOST_BYTES: Int = 1_048_576

/** Enough for the list of some ten thousand videos. */
internal const val LONGEST: Int = 4 * MOST_BYTES

/** What an answer starts with. */
internal const val HERE: Byte = 0
internal const val GONE: Byte = 1

/** So that nobody can send a question back as an answer. An answer is about the start of its question. */
internal val ABOUT_QUESTION: ByteArray = "question".toByteArray()

/** The phone can sleep, and then needs a moment. */
private const val CONNECT_MILLIS = 5_000
private const val ANSWER_MILLIS = 10_000

/** How long the phone waits for news. Routers forget a connection that is quiet for much longer. */
internal const val NEWS_MILLIS: Long = 4 * 60_000L

/** What a later version adds is no reason to fail. */
internal val json: Json = Json { ignoreUnknownKeys = true }

/** The user does not share this video, or it is not on the phone any more. */
public class GoneException : IOException("The phone does not have this video")

/** The app on the phone and the one on the TV do not understand each other. One of them has to be updated. */
public class VersionException(public val isPhoneOlder: Boolean) :
    IOException(if (isPhoneOlder) "The phone app is too old" else "Loopivy on the TV is too old")

/**
 * The TV talks to the phone at [address]. After an [IOException] other than a [GoneException], open another one. Not
 * for several threads at a time.
 *
 * @throws VersionException when one of the two is too old.
 * @throws IOException when the phone does not answer, also because it is linked with another TV.
 */
public class PhoneLine(address: InetSocketAddress, private val key: SealKey) : Closeable {
    private val socket = Socket()
    private val input by lazy { DataInputStream(socket.getInputStream().buffered()) }

    /** The phone answers one question after the other, so the first of these comes next. */
    private val onTheirWay = ArrayDeque<Asked>()

    init {
        try {
            socket.connect(address, CONNECT_MILLIS)
            socket.soTimeout = ANSWER_MILLIS
            socket.tcpNoDelay = true
            socket.getOutputStream().write(HELLO + VERSION.toByte())
            val version = input.readUnsignedByte()
            if (version != VERSION) throw VersionException(isPhoneOlder = version < VERSION)
        } catch (e: IOException) {
            socket.close()
            throw e
        }
    }

    /** What the phone shares now. Tells it what became of its videos on the TV. */
    public fun shelf(report: Report): Shelf = read(ask(Question.ForShelf(report)))

    /** Waits some minutes for a change by the user after this [version] of the [Shelf]. False when there was none. */
    public fun hasNews(version: Int): Boolean {
        socket.soTimeout = NEWS_MILLIS.toInt() + ANSWER_MILLIS
        return read<Int>(ask(Question.ForNews(version))) != version
    }

    /** @throws GoneException when the phone does not have it. */
    public fun open(id: String): ShelfVideo {
        val opened = read<OpenedVideo>(ask(Question.ForVideo(id)))
        return ShelfVideo(id, name = "", opened.sizeBytes, opened.changedAtMillis)
    }

    /** Asks for what [read] will want soon with the same numbers, so that it is on its way meanwhile. */
    public fun askAhead(id: String, position: Long, length: Int) {
        val wanted = Question.ForPart(id, position, minOf(length, MOST_BYTES))
        if (onTheirWay.none { it.question == wanted }) onTheirWay += send(wanted)
    }

    /**
     * At most [MOST_BYTES] of a video. Returns how many bytes, or -1 at its end.
     *
     * @throws GoneException when the phone does not have it.
     */
    public fun read(id: String, position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
        val wanted = Question.ForPart(id, position, minOf(length, MOST_BYTES))
        passOver { it != wanted }
        val answer = onTheirWay.removeFirstOrNull()?.let(::answerTo) ?: ask(wanted)
        val count = answer.size - 1
        if (count > length) throw IOException("More than the TV asked for")
        answer.copyInto(buffer, offset, 1)
        return if (count == 0) -1 else count
    }

    private inline fun <reified T> read(answer: ByteArray): T = try {
        json.decodeFromString(answer.decodeToString(1))
    } catch (e: IllegalArgumentException) {
        throw IOException("The answer makes no sense", e)
    }

    private fun ask(question: Question): ByteArray {
        passOver { true }
        return answerTo(send(question))
    }

    /** Whatever nobody wants any more comes all the same. */
    private inline fun passOver(isUnwanted: (Question) -> Boolean) {
        while (onTheirWay.firstOrNull()?.let { isUnwanted(it.question) } == true) {
            onTheirWay.removeFirst()
            input.readFrame()
        }
    }

    private fun send(question: Question): Asked {
        val sealed = key.seal(json.encodeToString(question).toByteArray(), ABOUT_QUESTION)
        socket.getOutputStream().write(frameOf(sealed))
        return Asked(question, sealed.copyOf(START_BYTES))
    }

    private fun answerTo(asked: Asked): ByteArray {
        val answer = key.open(input.readFrame(), asked.start)
            ?: throw IOException("The answer is not for this question")
        if (answer[0] != HERE) throw GoneException()
        return answer
    }

    override fun close(): Unit = socket.close()
}

/** A [question] that is with the phone, and how it started: its answer is about that. */
private class Asked(val question: Question, val start: ByteArray)

private const val INT_BYTES = 4

/** [sealed], with its size in front. In one piece, so that it leaves in one go. */
internal fun frameOf(sealed: ByteArray): ByteArray =
    ByteBuffer.allocate(INT_BYTES + sealed.size).putInt(sealed.size).put(sealed).array()

/** @throws IOException when there is no more, or too much. */
internal fun DataInputStream.readFrame(): ByteArray {
    val size = readInt()
    if (size !in SEAL_BYTES..LONGEST) throw IOException("No message has $size bytes")
    return ByteArray(size).also(::readFully)
}
