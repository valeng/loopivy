package io.github.valeng.loopivy.shares

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.BitSet
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * A copy of [video] in [file] that grows while the video plays, so that its next round needs no network. One thread
 * lets it [grow], and any number of players read it meanwhile. Closes [video] after the last one of them.
 */
public class GrowingCopy(file: File, private val video: SharedFile) {
    private val copy = RandomAccessFile(file, "rw")
    private val blocks = ((video.sizeBytes + BLOCK_BYTES - 1) / BLOCK_BYTES).toInt()

    private val lock = ReentrantLock()
    private val news = lock.newCondition()

    /** The parts that are in [copy]. */
    private val here = BitSet(blocks)

    /** A player waits for this part, or soon will. */
    private var wanted = 0
    private var isGrowing = true
    private var trouble: ShareException? = null

    /** The one that lets it grow is the first. */
    private var users = 1

    /** Fetches the parts that are missing. Returns whether the whole video is on the disk then. Slow. Call it once. */
    public fun grow(): Boolean = try {
        val block = ByteArray(minOf(BLOCK_BYTES.toLong(), video.sizeBytes).toInt())
        while (true) {
            val next = nextMissing() ?: break
            put(next, block, synchronized(video) { video.read(next.toLong() * BLOCK_BYTES, block, 0, block.size) })
        }
        lock.withLock { isGrowing.also { if (it) copy.fd.sync() } }
    } catch (e: ShareException) {
        lock.withLock { trouble = e }
        false
    } catch (_: IOException) {
        // The disk is full. The players read on without a copy.
        giveUp()
        false
    } finally {
        lock.withLock {
            isGrowing = false
            news.signalAll()
        }
        leave()
    }

    /** Null when nothing is missing, or it should not grow any more. */
    private fun nextMissing(): Int? = lock.withLock {
        val next = here.nextClearBit(wanted).takeIf { it < blocks } ?: here.nextClearBit(0)
        next.takeIf { isGrowing && it < blocks }
    }

    private fun put(number: Int, block: ByteArray, count: Int) = lock.withLock {
        if (isGrowing) {
            copy.seek(number.toLong() * BLOCK_BYTES)
            copy.write(block, 0, count)
            here.set(number)
            news.signalAll()
        }
    }

    /** Leaves the disk at once. The players read on without a copy. */
    public fun giveUp(): Unit = lock.withLock {
        isGrowing = false
        here.clear()
        try {
            copy.setLength(0)
        } catch (_: IOException) {
            // Then it goes with the file.
        }
        news.signalAll()
    }

    /** For one player. Null when nobody uses the copy any more, because it is closed then. */
    public fun reader(): SharedFile? = lock.withLock {
        if (users == 0) return null
        users++
        Reader()
    }

    private fun leave() {
        if (lock.withLock { --users } > 0) return
        copy.close()
        video.close()
    }

    /** Waits for the part. False when it does not come into the copy any more. */
    private fun awaitBlock(number: Int): Boolean {
        if (!here[number]) wanted = number
        while (isGrowing && !here[number]) news.await()
        if (!here[number]) trouble?.let { throw it }
        return here[number]
    }

    private fun readHere(position: Long, buffer: ByteArray, offset: Int, length: Int): Boolean = lock.withLock {
        awaitBlock((position / BLOCK_BYTES).toInt()).also { isHere ->
            if (isHere) {
                copy.seek(position)
                copy.readFully(buffer, offset, length)
            }
        }
    }

    private inner class Reader : SharedFile {
        private var isOpen = true
        override val sizeBytes = video.sizeBytes
        override val changedAtMillis = video.changedAtMillis

        override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int =
            readByBlock(position, length) { at, done, count ->
                if (!readHere(at, buffer, offset + done, count)) {
                    synchronized(video) { video.read(at, buffer, offset + done, count) }
                }
            }

        override fun close() {
            if (!isOpen) return
            isOpen = false
            leave()
        }
    }
}
