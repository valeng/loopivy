package io.github.valeng.loopivy

import android.media.MediaDataSource
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.media.Change
import io.github.valeng.loopivy.media.changesForSpeed
import io.github.valeng.loopivy.shares.SharedFile
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** What has to change in each video that stays where it is, before this TV plays it. */
class Corrections(private val changesFor: (MediaDataSource) -> List<Change> = ::changesForSpeed) {
    /** By the video, its size and its date. A player can open the same one every few seconds. */
    private val known = ConcurrentHashMap<Triple<Place, Long, Long>, List<Change>>()

    /**
     * Empty when the video plays as it is. Slow the first time, and also when the video was changed since then. Closes
     * [file] when it cannot be read.
     */
    fun of(video: Place, file: SharedFile): List<Change> = try {
        known.getOrPut(Triple(video, file.sizeBytes, file.changedAtMillis)) { file.watched(changesFor) }
    } catch (e: IOException) {
        file.close()
        throw e
    }
}

/** [file] with [changes] in what arrives. Where it is, it stays as it was. */
class ChangedFile(private val file: SharedFile, private val changes: List<Change>) : SharedFile by file {
    override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
        val count = file.read(position, buffer, offset, length)
        for (change in changes) {
            change.bytes.forEachIndexed { number, byte ->
                val at = change.position + number - position
                if (at in 0 until count) buffer[offset + at.toInt()] = byte
            }
        }
        return count
    }
}
