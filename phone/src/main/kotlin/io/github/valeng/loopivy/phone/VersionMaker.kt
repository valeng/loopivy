package io.github.valeng.loopivy.phone

import android.media.MediaDataSource
import android.util.Log
import io.github.valeng.loopivy.media.Cut
import io.github.valeng.loopivy.media.Target
import io.github.valeng.loopivy.media.cutPointsOf
import io.github.valeng.loopivy.media.versionFor
import io.github.valeng.loopivy.phonelink.ShelfFile
import io.github.valeng.loopivy.phonelink.Wish
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

private const val PERCENT = 100
private const val IDLE_SECONDS = 10L

/** Nothing is wrong with the video, so this does not count as a try. */
private class NotNowException(message: String) : IOException(message)

/** Makes what the TV would play instead of the videos that it refuses, one after the other, in the background. */
class VersionMaker(
    private val choices: Choices,
    private val videos: PhoneVideos,
    private val shelf: LoopShelf,
    private val versions: Versions,
    private val begin: (MediaDataSource, Target) -> Cut = ::versionFor,
) {
    /** While one works, one more can wait, to see what is new then. Nobody needs a third. */
    private val worker = ThreadPoolExecutor(
        1,
        1,
        IDLE_SECONDS,
        TimeUnit.SECONDS,
        ArrayBlockingQueue(1),
        { Thread(it, "make-version") },
        ThreadPoolExecutor.DiscardPolicy(),
    ).apply { allowCoreThreadTimeOut(true) }

    /** There may be something to do. */
    fun wake() = worker.execute(::makeAll)

    /** Each once. One that fails comes again when the TV asks the next time. */
    private fun makeAll() {
        val tried = mutableSetOf<String>()
        while (true) {
            val video = shelf.wanted().find { tried.add(it.id) } ?: return
            choices.memory.versions[video.id]?.let { make(video, it.wish) }
        }
    }

    private fun make(video: SharedVideo, wish: Wish) {
        versions.progress = Progress(video.id, 0)
        versions.countTry(video, 1)
        try {
            val file = shelf.openOriginal(video) ?: throw NotNowException("$video is gone")
            file.use { make(video, wish, OriginalVideo(it)) }
            versions.keep(video)
        } catch (e: NotNowException) {
            Log.i("Loopivy", "$e")
            versions.countTry(video, -1)
        } catch (e: IOException) {
            Log.w("Loopivy", e)
        } finally {
            versions.unfinished.delete()
            versions.progress = null
        }
    }

    private fun make(video: SharedVideo, wish: Wish, original: OriginalVideo) {
        val cut = begin(original, Target(wish.width, wish.height, wish.pixelsPerBit, wish.keepsOneIn))
        if (!versions.hasRoomFor(video, cut.sizeBytes)) throw NotNowException("No room for ${cut.sizeBytes} bytes")
        cut.writeTo(versions.unfinished) { done ->
            if (!isStillWanted(video, wish)) throw NotNowException("The user has changed his mind")
            versions.progress = Progress(video.id, (done * PERCENT / cut.sizeBytes).toInt())
        }
        original.requireWholeRead()
        requireVersionOf(video)
    }

    private fun requireVersionOf(video: SharedVideo) {
        if (cutPointsOf(versions.unfinished).startsMicros.isEmpty()) throw IOException("Nothing in the version")
        if (!isStillTheSame(video)) throw NotNowException("$video has changed")
    }

    private fun isStillWanted(video: SharedVideo, wish: Wish) =
        choices.memory.run { isOn && versions[video.id]?.wish == wish }

    private fun isStillTheSame(video: SharedVideo) =
        videos.at(video.uri)?.run { sizeBytes == video.sizeBytes && changedAtMillis == video.changedAtMillis } == true
}

/** It is on the disk then. */
private fun Cut.writeTo(file: File, onProgress: (Long) -> Unit) = FileOutputStream(file).use {
    writeTo(it, onProgress)
    it.fd.sync()
}

private class OriginalVideo(private val file: ShelfFile) : MediaDataSource() {
    @Volatile
    private var problem: IOException? = null

    /** Who reads a video takes a problem for its end, so the version would be too short. */
    fun requireWholeRead() {
        problem?.let { throw it }
    }

    override fun getSize() = file.sizeBytes

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int = try {
        file.read(position, buffer, offset, size)
    } catch (e: IOException) {
        problem = e
        throw e
    }

    /** It is opened several times. Whoever opened [file] closes it. */
    override fun close() = Unit
}
