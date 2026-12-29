package io.github.valeng.loopivy.core

import java.io.File
import java.io.IOException

/** Enough for a list of about five hundred clips, its copy, and the one of an older version. */
private const val SPARE_BYTES = 256 * 1024

/**
 * A [file] that only takes up room, so that a completely full TV still has a way out.
 * Give it up only for what frees more than it takes, such as deleting clips.
 */
internal class SpareRoom(private val file: File, private val write: (File, ByteArray) -> Unit) {
    /** Without room for it the library still works, so then a later call tries again. */
    fun keep() {
        if (file.length() == SPARE_BYTES.toLong()) return
        try {
            write(file, ByteArray(SPARE_BYTES))
        } catch (_: IOException) {
            file.delete()
        }
    }

    /** Call [keep] afterwards. */
    fun giveUp() {
        file.delete()
    }
}
