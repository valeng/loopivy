package io.github.valeng.loopivy.media

import android.media.MediaFormat
import java.io.File
import java.nio.ByteBuffer

internal const val H264_TURNED = "h264-turned.mp4"
internal const val HEVC_OPEN = "hevc-open.mkv"

/** Like the files that YouTube has above 1080p. Some frames in it never show by themselves. */
internal const val VP9_WEBM = "vp9.webm"

/**
 * 20 seconds, laid out like the H.264 files that YouTube has: in pieces of 2 seconds, with a list of them at the start.
 */
internal const val H264_IN_PIECES = "h264-in-pieces.mp4"

/**
 * A slow clip of 30 seconds at 10.05 frames per second, with its sound before the video. Built like a file from a
 * phone: the index comes last, and the video data and the header use 64-bit numbers.
 */
internal const val H264_JUST_OVER_10 = "h264-just-over-10-fps.mp4"

/** 10 grey frames in HLG, with the label of Dolby Vision profile 8.4, like a film from a phone. */
internal const val DOLBY_VISION_8 = "hevc-dolby-vision.mp4"

/** 10 grey frames in HDR10. */
internal const val HEVC_HDR10 = "hevc-hdr10.mp4"

/** 24 frames of 128 x 96, stored in the order they show: the fake decoder does not sort them. */
internal const val H264_120 = "h264-120-fps.mp4"

/** 12 grey frames in 4K. */
internal const val H264_4K_120 = "h264-4k-120-fps.mp4"

/** The same in a file that does not say how fast it is. */
internal const val H264_4K_120_SILENT = "h264-4k-120-fps.mkv"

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
