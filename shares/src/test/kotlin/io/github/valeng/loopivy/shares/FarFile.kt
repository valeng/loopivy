package io.github.valeng.loopivy.shares

import java.util.concurrent.CopyOnWriteArrayList

/** A file on a computer that is not there. It gives at most [atMost] bytes at a time. */
internal class FarFile(
    private val bytes: ByteArray,
    private val atMost: Int = Int.MAX_VALUE,
    override val sizeBytes: Long = bytes.size.toLong(),
    override val changedAtMillis: Long = 42,
) : SharedFile {
    /** From where. */
    val asked = CopyOnWriteArrayList<Long>()

    @Volatile
    var closed = 0

    @Volatile
    var beforeRead: () -> Unit = {}

    override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
        asked += position
        beforeRead()
        val count = minOf(length, atMost, bytes.size - position.toInt())
        if (count <= 0) return -1
        bytes.copyInto(buffer, offset, position.toInt(), position.toInt() + count)
        return count
    }

    override fun close() {
        closed++
    }
}

internal fun waitUntil(isTrue: () -> Boolean) {
    repeat(200) { if (isTrue()) return else Thread.sleep(25) }
    throw AssertionError("It did not happen")
}
