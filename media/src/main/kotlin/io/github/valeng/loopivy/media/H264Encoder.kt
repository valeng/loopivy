package io.github.valeng.loopivy.media

import android.graphics.ImageFormat
import android.media.Image
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.muxer.BufferInfo
import java.io.Closeable
import java.nio.ByteBuffer

/** x264's usual quality. Lower is better and larger. See `docs/ENCODING.md`. */
private const val QUALITY = 23f

private const val KILO = 1000
private const val SEQUENCE_PARAMETERS = 7
private const val PICTURE_PARAMETERS = 8

/** No frame gets larger than this part of the picture without any compression, which is 1.5 bytes per pixel. */
private const val BYTES_PER_PIXEL = 2

private const val NO_TIME = -1L

/** The number for "it does not say" in the H.264 standard. */
private const val UNKNOWN = 2

/** The library from `media/src/main/cpp`, with x264 in it. */
internal object X264 {
    init {
        System.loadLibrary("loopivy_x264")
    }

    external fun open(sizes: IntArray, speed: Float, quality: Float, maxKilobits: Int, colors: IntArray): Long

    external fun parameters(handle: Long, type: Int): ByteArray?

    @Suppress("LongParameterList") // The three parts of a frame.
    external fun fill(handle: Long, luma: ByteBuffer, blue: ByteBuffer, red: ByteBuffer, layout: IntArray, bytes: Int)

    external fun encode(handle: Long, time: Long, out: ByteBuffer, about: LongArray): Int

    external fun close(handle: Long)
}

/**
 * Makes H.264 on the TV's processor. The encoder chips of TVs differ too much: the first one tried ran out of memory,
 * made stripes or lost sharpness, and changed colours.
 *
 * The frames to [add] have the size of [source]. [video] has the same size, or a smaller one of the same shape.
 *
 * @throws RemakeException when it cannot start.
 */
@OptIn(UnstableApi::class)
internal class H264Encoder(
    private val source: Format,
    private val video: Format,
    maxBitsPerSecond: Int,
    private val onFrame: (ByteBuffer, BufferInfo) -> Unit,
) : Closeable {
    private val handle = X264.open(
        intArrayOf(video.width, video.height, source.width, source.height),
        video.frameRate,
        QUALITY,
        maxBitsPerSecond / KILO,
        colorsOf(video.colorInfo),
    )
    private val out = ByteBuffer.allocateDirect(video.width * video.height * BYTES_PER_PIXEL)
    private val about = LongArray(3)

    init {
        if (handle == 0L) throw RemakeException("ENCODER_START")
    }

    /** What a file needs to know before the first frame. */
    fun format(): Format = video.buildUpon()
        .setSampleMimeType("video/avc")
        .setCodecs(null)
        .setInitializationData(listOf(SEQUENCE_PARAMETERS, PICTURE_PARAMETERS).map { X264.parameters(handle, it)!! })
        .build()

    fun add(frame: Image, timeMicros: Long) {
        val isExpected = frame.cropRect.run { width() == source.width && height() == source.height }
        if (!isExpected) throw RemakeException("FRAME_SIZE")
        val bytes = if (frame.format == ImageFormat.YCBCR_P010) 2 else 1
        val (luma, blue, red) = frame.planes
        val left = frame.cropRect.left
        val top = frame.cropRect.top
        val color = top / 2 * blue.rowStride + left / 2 * blue.pixelStride
        val layout = intArrayOf(
            top * luma.rowStride + left * bytes,
            color,
            color,
            luma.rowStride,
            blue.rowStride,
            blue.pixelStride,
        )
        X264.fill(handle, luma.buffer, blue.buffer, red.buffer, layout, bytes)
        encode(timeMicros)
    }

    /** x264 works on a few frames at the same time. These are the last ones. */
    fun finish() {
        do encode(NO_TIME) while (about[2] > 0)
    }

    private fun encode(timeMicros: Long) {
        val size = X264.encode(handle, timeMicros, out, about)
        if (size < 0) throw RemakeException("ENCODER")
        if (size == 0) return
        out.position(0).limit(size)
        val flags = if (about[1] == 1L) C.BUFFER_FLAG_KEY_FRAME else 0
        onFrame(out.slice(), BufferInfo(about[0], size, flags))
        out.clear()
    }

    override fun close() = X264.close(handle)
}

/** A clip that does not name its colours keeps that too, so that it looks as it did. */
@OptIn(UnstableApi::class)
private fun colorsOf(info: ColorInfo?): IntArray {
    val standard = standardOf(info?.colorSpace)
    val fullRange = if (info?.colorRange == C.COLOR_RANGE_FULL) 1 else 0
    return intArrayOf(standard, transferOf(info?.colorTransfer), standard, fullRange)
}

@Suppress("MagicNumber") // The numbers in the H.264 standard.
@OptIn(UnstableApi::class)
private fun standardOf(colorSpace: Int?): Int = when (colorSpace) {
    C.COLOR_SPACE_BT709 -> 1
    C.COLOR_SPACE_BT601 -> 6
    C.COLOR_SPACE_BT2020 -> 9
    else -> UNKNOWN
}

@Suppress("MagicNumber") // The numbers in the H.264 standard.
@OptIn(UnstableApi::class)
private fun transferOf(colorTransfer: Int?): Int = when (colorTransfer) {
    C.COLOR_TRANSFER_SDR -> 1
    C.COLOR_TRANSFER_SRGB -> 13
    else -> UNKNOWN
}
