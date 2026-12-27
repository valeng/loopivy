package io.github.valeng.loopivy.core

import java.io.File

/** A video that this TV cannot play as it is. It is not a clip of the library. */
public class RefusedVideo internal constructor(public val name: String, public val file: File)

/**
 * Where refused videos wait until [drop], a restart, or a new video that needs their room. The caller makes sure that
 * [directory] is empty at first.
 */
public class WaitingRoom internal constructor(private val directory: File) {
    /** The oldest first. */
    @Volatile
    public var videos: List<RefusedVideo> = emptyList()
        private set

    internal val sizeBytes: Long get() = videos.sumOf { it.file.length() }

    /** Keeps the file of a video. For the `verify` step of an import that is about to refuse it. */
    @Synchronized
    public fun add(name: String, incoming: File): RefusedVideo {
        val file = File(directory, "refused-${incoming.name}")
        incoming.moveTo(file)
        return RefusedVideo(name, file).also { videos += it }
    }

    /** Deletes the file. */
    @Synchronized
    public fun drop(video: RefusedVideo) {
        videos -= video
        video.file.delete()
    }

    /** The oldest go until [neededBytes] are free. None go when that is not enough. */
    @Synchronized
    internal fun makeRoom(neededBytes: Long, freeBytes: () -> Long) {
        if (freeBytes() + sizeBytes < neededBytes) return
        while (freeBytes() < neededBytes && videos.isNotEmpty()) drop(videos.first())
    }
}
