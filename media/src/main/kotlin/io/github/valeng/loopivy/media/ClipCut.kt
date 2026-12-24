package io.github.valeng.loopivy.media

import android.media.MediaFormat
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.Mp4OrientationData
import androidx.media3.inspector.MediaExtractorCompat
import androidx.media3.muxer.BufferInfo
import androidx.media3.muxer.Mp4Muxer
import androidx.media3.muxer.MuxerException
import androidx.media3.muxer.SeekableMuxerOutput
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer

/** This clip cannot be cut without re-encoding, or its file cannot be read. */
class ClipCutException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Closer together than this, places to start are the same to the user. */
private const val START_STEP_MICROS = 100_000L

/** Where a clip can start without re-encoding it: at its keyframes. The end is free, give or take a few frames. */
class CutPoints(val durationMicros: Long, val startsMicros: List<Long>)

/** Jumps from keyframe to keyframe, so a long clip does not have to be read. */
@OptIn(UnstableApi::class)
fun cutPointsOf(file: File): CutPoints = readVideo(file) { video, format ->
    if (!format.containsKey(MediaFormat.KEY_DURATION)) throw ClipCutException("No duration in $file")
    val starts = mutableListOf<Long>()
    var time = video.sampleTime
    while (time > (starts.lastOrNull() ?: -1)) {
        starts += time
        video.seekTo(time + START_STEP_MICROS, MediaExtractorCompat.SEEK_TO_NEXT_SYNC)
        time = video.sampleTime
    }
    CutPoints(format.getLong(MediaFormat.KEY_DURATION), starts)
}

/** One frame, in the order of the file. That is often not the order in which they show. */
private class Frame(val time: Long, val size: Int)

/**
 * The part of a clip from the last keyframe at or before the wanted start, to the wanted end. The video is copied as it
 * is, and the sound is left out: a wallpaper is silent.
 *
 * @throws ClipCutException when there is nothing to cut.
 */
@OptIn(UnstableApi::class)
class ClipCut(private val file: File, private val startMicros: Long, endMicros: Long) {
    private val frames = readVideo(file) { video, _ ->
        video.seekTo(startMicros, MediaExtractorCompat.SEEK_TO_PREVIOUS_SYNC)
        framesUntil(endMicros, video).completeUntil(endMicros)
    }

    /** Of the video itself. The list of frames in the new file comes on top, and is small. */
    val sizeBytes: Long = frames.sumOf { it.size.toLong() }

    init {
        if (frames.isEmpty()) throw ClipCutException("No frames from $startMicros to $endMicros in $file")
    }

    /**
     * Writes an MP4 file and leaves [output] open. [onProgress] gets the bytes written so far, up to [sizeBytes]. Throw
     * from it to stop.
     */
    fun writeTo(output: FileOutputStream, onProgress: (Long) -> Unit): Unit = readVideo(file) { video, format ->
        video.seekTo(startMicros, MediaExtractorCompat.SEEK_TO_PREVIOUS_SYNC)
        try {
            // Media3 would keep 400 kB free at the start of the file, for a web stream that starts sooner.
            Mp4Muxer.Builder(KeptOpen(output)).setAttemptStreamableOutputEnabled(false).build()
                .use { copy(video, format, it, onProgress) }
        } catch (e: MuxerException) {
            throw ClipCutException("Cannot write this video", e)
        }
    }

    private fun copy(video: MediaExtractorCompat, format: MediaFormat, muxer: Mp4Muxer, onProgress: (Long) -> Unit) {
        val kept = MediaFormatUtil.createFormatFromMediaFormat(format)
        val track = muxer.addTrack(kept)
        // The muxer does not take this one from the format. A phone turns most of its videos this way.
        muxer.addMetadataEntry(Mp4OrientationData(kept.rotationDegrees))
        val first = frames.first().time
        val buffer = ByteBuffer.allocateDirect(frames.maxOf { it.size })
        var written = 0L
        for (frame in frames) {
            while (video.sampleTime != frame.time) {
                if (!video.advance()) throw ClipCutException("$file changed")
            }
            val flags = video.sampleFlags and C.BUFFER_FLAG_KEY_FRAME
            buffer.clear()
            video.readSampleData(buffer, 0)
            muxer.writeSampleData(track, buffer, BufferInfo(frame.time - first, frame.size, flags))
            written += frame.size
            onProgress(written)
        }
    }
}

/** Every frame that can matter: up to and with the first keyframe at or after [end]. */
@OptIn(UnstableApi::class)
private fun framesUntil(end: Long, video: MediaExtractorCompat): List<Frame> {
    val first = video.sampleTime
    val frames = mutableListOf<Frame>()
    var done = first < 0
    while (!done) {
        val frame = Frame(video.sampleTime, video.sampleSize.toInt())
        // One that shows before the first needs the part that is cut away.
        if (frame.time >= first) frames += frame
        done = frame.time >= end && video.sampleFlags and C.BUFFER_FLAG_KEY_FRAME != 0 || !video.advance()
    }
    return frames
}

/**
 * The longest beginning of the list that ends before [end] and has no hole. Frames need others that are stored before
 * them, so only the last ones in the file can go, and none of those may show before one that stays.
 */
private fun List<Frame>.completeUntil(end: Long): List<Frame> {
    var nextShown = Long.MAX_VALUE
    val shownAfter = LongArray(size)
    for (index in indices.reversed()) {
        shownAfter[index] = nextShown
        nextShown = minOf(nextShown, this[index].time)
    }
    var lastShown = -1L
    var count = 0
    forEachIndexed { index, frame ->
        lastShown = maxOf(lastShown, frame.time)
        if (lastShown < minOf(end, shownAfter[index])) count = index + 1
    }
    return take(count)
}

/** The caller still has to make sure that the file is on the disk. */
@OptIn(UnstableApi::class)
private class KeptOpen(output: FileOutputStream) : SeekableMuxerOutput by SeekableMuxerOutput.of(output) {
    override fun close() = Unit
}
