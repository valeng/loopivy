package io.github.valeng.loopivy.media

import android.media.MediaFormat
import java.io.File
import java.nio.ByteBuffer

internal const val H264_TURNED = "h264-turned.mp4"
internal const val HEVC_OPEN = "hevc-open.mkv"

internal fun resource(name: String) = File(ClipCutTest::class.java.classLoader!!.getResource(name)!!.toURI())

/** What is in each frame of the video, by the time it shows. */
internal fun framesOf(file: File): Map<Long, List<Byte>> = readVideo(file) { video, _ ->
    val frames = mutableMapOf<Long, List<Byte>>()
    while (video.sampleTime >= 0) {
        val buffer = ByteBuffer.allocate(video.sampleSize.toInt())
        video.readSampleData(buffer, 0)
        frames[video.sampleTime] = buffer.array().toList()
        video.advance()
    }
    frames
}

internal fun formatsOf(file: File): List<MediaFormat> = readVideo(file) { video, _ ->
    (0 until video.trackCount).map(video::getTrackFormat)
}
