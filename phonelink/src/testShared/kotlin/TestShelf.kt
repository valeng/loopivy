package io.github.valeng.loopivy.phonelink

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** The phone, with some videos that are only bytes. */
internal class TestShelf(videos: Map<String, ByteArray> = emptyMap()) : VideoShelf {
    val videos = ConcurrentHashMap(videos)
    val removed = CopyOnWriteArrayList<String>()
    val reports = CopyOnWriteArrayList<Report>()
    val opened = CopyOnWriteArrayList<String>()

    @Volatile
    var closed = 0

    /** Such as when the user deletes a video that is on the list. */
    @Volatile
    var isGone = false

    /** When the videos were changed. */
    @Volatile
    var date = 42L

    /** Runs before each answer. */
    @Volatile
    var onShelf: () -> Unit = {}

    override fun shelf(report: Report): Shelf {
        reports += report
        onShelf()
        val onShelf = videos.toSortedMap().map { (id, bytes) -> ShelfVideo(id, "Video $id", bytes.size.toLong(), date) }
        return Shelf("phone-1", "OnePlus 13", onShelf, removed.toList())
    }

    override fun open(id: String): ShelfFile? {
        val bytes = videos[id] ?: return null
        opened += id
        return object : ShelfFile {
            override val sizeBytes = bytes.size.toLong()
            override val changedAtMillis = date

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
