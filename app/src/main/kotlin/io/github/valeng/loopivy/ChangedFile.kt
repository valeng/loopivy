package io.github.valeng.loopivy

import io.github.valeng.loopivy.media.Change
import io.github.valeng.loopivy.shares.SharedFile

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
