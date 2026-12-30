package io.github.valeng.loopivy.phonelink

import java.util.concurrent.CopyOnWriteArrayList

/** The phone, with some videos that are only bytes. */
internal class TestShelf(private val videos: Map<String, ByteArray>) : VideoShelf {
    val reports = CopyOnWriteArrayList<Report>()
    val opened = CopyOnWriteArrayList<String>()

    @Volatile
    var closed = 0

    /** Such as when the user deletes the video while it plays. */
    @Volatile
    var isGone = false

    override fun shelf(report: Report): Shelf {
        reports += report
        val onShelf = videos.map { (id, bytes) -> ShelfVideo(id, "$id.mp4", bytes.size.toLong(), 42) }
        return Shelf("phone-1", "OnePlus 13", onShelf)
    }

    override fun open(id: String): ShelfFile? {
        val bytes = videos[id] ?: return null
        opened += id
        return object : ShelfFile {
            override val sizeBytes = bytes.size.toLong()
            override val changedAtMillis = 42L

            override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
                if (isGone) return -1
                val count = minOf(length, bytes.size - position.toInt())
                bytes.copyInto(buffer, offset, position.toInt(), position.toInt() + count)
                return count
            }

            override fun close() {
                closed++
            }
        }
    }
}
