package io.github.valeng.loopivy.shares

import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/** After that long without a player that reads, another app has better use for the memory. */
private const val IDLE_MILLIS = 10_000L

/** The picture stands still meanwhile, so this is long. After it, another clip plays. */
private const val PATIENCE_MILLIS = 5_000L

/** One of so many parts stays for a player that jumps back: in the file, picture and sound take turns. */
private const val ONE_BEHIND_IN = 4

/**
 * Keeps [most] parts of [video] in memory around the place where it plays, so that the picture goes on when the network
 * pauses. The player takes a video from Loopivy for a file on the TV, and keeps only about a second of it itself. It
 * also opens the video again at each jump, so all openings share the parts. After the end comes the start, because a
 * wallpaper is a loop. Closes [video] when nobody uses it any more.
 */
public class Lookahead(
    internal val video: SharedFile,
    private val most: Int,
    private val idleMillis: Long = IDLE_MILLIS,
    private val patienceMillis: Long = PATIENCE_MILLIS,
) {
    private val count = ((video.sizeBytes + BLOCK_BYTES - 1) / BLOCK_BYTES).toInt()
    private val behind = most / ONE_BEHIND_IN
    private val ahead = most - behind - 1

    private val lock = ReentrantLock()
    private val news = lock.newCondition()

    private val here = mutableMapOf<Int, ByteArray>()

    /** The part that a player has read last. */
    private var hand = 0

    /** Players stand still until these are here, so they come first, wherever they are. */
    private val urgent = mutableListOf<Int>()
    private var readAt = 0L
    private var users = 0
    private var isFetching = false
    private var isClosed = false
    private var trouble: IOException? = null

    /** For one player. Null when nobody has used it for a while, because it is closed then. */
    public fun reader(): SharedFile? = lock.withLock { if (isClosed) null else Reader() }

    /**
     * Fetches the start of the video, for a player that comes soon. False when that takes longer than [millis]. Slow.
     *
     * @throws IOException when the video does not come.
     */
    public fun fill(millis: Long): Boolean = lock.withLock {
        hand = 0
        wake()
        awaitNews(millis) { true.takeIf { missing() == null } } ?: false
    }

    /** What [find] finds, or null after so many [millis]. */
    private inline fun <T> awaitNews(millis: Long, find: () -> T?): T? {
        var left = TimeUnit.MILLISECONDS.toNanos(millis)
        while (true) {
            find()?.let { return it }
            trouble?.let {
                trouble = null
                throw it
            }
            if (left <= 0) return null
            left = news.awaitNanos(left)
        }
    }

    private fun wake() {
        readAt = System.nanoTime()
        news.signalAll()
        // The player hears about trouble when it wants something that is missing. Only then this tries again.
        if (isFetching || trouble != null) return
        isFetching = true
        thread(name = "far-ahead", isDaemon = true) { fetch() }
    }

    private fun fetch() {
        try {
            while (true) {
                val number = awaitMissing() ?: break
                val part = roomForPart()
                val start = number.toLong() * BLOCK_BYTES
                video.readAll(start, part, minOf(BLOCK_BYTES.toLong(), video.sizeBytes - start).toInt())
                lock.withLock {
                    here[number] = part
                    news.signalAll()
                }
            }
        } catch (e: IOException) {
            lock.withLock { trouble = e }
        }
        lock.withLock {
            isFetching = false
            news.signalAll()
            closeIfUnused()
        }
    }

    /** Null, and nothing is here any more, when nobody has read for a while. */
    private fun awaitMissing(): Int? = lock.withLock {
        while (true) {
            missing()?.let { return it }
            val left = readAt + TimeUnit.MILLISECONDS.toNanos(idleMillis) - System.nanoTime()
            if (left <= 0) break
            news.awaitNanos(left)
        }
        here.clear()
        null
    }

    private fun missing(): Int? = urgent.find { it !in here }
        ?: (0..minOf(ahead, count - 1)).map { (hand + it) % count }.find { it !in here }

    /** That of a part that no player wants soon, or new memory. */
    private fun roomForPart(): ByteArray = lock.withLock {
        val leaving = here.keys.filterNot(::isWanted).maxByOrNull { (it - hand).mod(count) }
        leaving?.takeIf { here.size >= most }?.let(here::remove)
    } ?: ByteArray(BLOCK_BYTES)

    private fun isWanted(number: Int) =
        number in urgent || (number - hand).mod(count) <= ahead || (hand - number).mod(count) <= behind

    private fun closeIfUnused() {
        if (users > 0 || isFetching || isClosed) return
        isClosed = true
        here.clear()
        video.close()
    }

    private fun awaitPart(number: Int): ByteArray {
        hand = number
        here[number]?.let { return it.also { wake() } }
        urgent += number
        try {
            wake()
            return awaitNews(patienceMillis) { here[number] } ?: throw ShareException(ShareProblem.NO_ANSWER)
        } finally {
            urgent -= number
        }
    }

    private inner class Reader : SharedFile {
        private var isOpen = true.also { users++ }
        override val sizeBytes = video.sizeBytes
        override val changedAtMillis = video.changedAtMillis

        override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int =
            readByBlock(position, length) { at, done, count ->
                lock.withLock {
                    val from = (at % BLOCK_BYTES).toInt()
                    awaitPart((at / BLOCK_BYTES).toInt()).copyInto(buffer, offset + done, from, from + count)
                }
            }

        override fun close() = lock.withLock {
            if (isOpen) users--
            isOpen = false
            closeIfUnused()
        }
    }
}
