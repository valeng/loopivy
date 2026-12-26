package io.github.valeng.loopivy.media

import android.graphics.Rect
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaCrypto
import android.media.MediaFormat
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowMediaCodec
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter.from

/** Brightness and the two colour parts, as a decoder gives them. */
internal class Yuv(val y: Int, val u: Int, val v: Int)

private const val WIDTH = 3840
private const val HEIGHT = 2160

/** Decoders leave space after each line and below the picture. Nobody may see what is in it. */
private const val SPARE_DOTS = 64
private const val SPARE_LINES = 16

private const val YUV_PICTURE = 1
private const val PLANES = 3
private const val INFO_BYTES = 104

/** What Robolectric's decoder lacks: the frame as an [Image], with Android's own class for it. */
@Implements(MediaCodec::class)
class ShadowPictureDecoder : ShadowMediaCodec() {
    @Implementation
    fun getOutputImage(@Suppress("UNUSED_PARAMETER") index: Int): Image? = frame?.invoke()

    companion object {
        var frame: (() -> Image)? = null
    }
}

/** Each sample that reaches the decoder is noted in [samples]. */
internal fun addPictureDecoder(
    samples: MutableList<Int> = mutableListOf(),
    software: Boolean = false,
    maxWidth: Int = 4096,
    maxHeight: Int = 2176,
    speed: Int = 60,
    takes: (MediaFormat) -> Boolean = { true },
) {
    val profile = CodecProfileLevel.AVCProfileHigh
    addDecoder(H264, maxWidth, maxHeight, profile = profile, software = software, speed = speed)
    val codec = object : ShadowMediaCodec.CodecConfig.Codec {
        override fun process(input: ByteBuffer, output: ByteBuffer) {
            samples += input.remaining()
            output.put(1)
        }

        override fun onConfigured(format: MediaFormat, surface: Surface?, crypto: MediaCrypto?, flags: Int) =
            require(takes(format))
    }
    ShadowMediaCodec.addDecoder(decoderName(software), ShadowMediaCodec.CodecConfig(1 shl 16, 1 shl 16, codec))
}

/** A frame in the layout of most hardware decoders, 4K unless told otherwise. A 10-bit one has its high byte last. */
internal fun frameOf(
    bytes: Int = 1,
    width: Int = WIDTH,
    height: Int = HEIGHT,
    color: (x: Int, y: Int) -> Yuv,
): Image {
    val stride = width + SPARE_DOTS
    val lines = height + SPARE_LINES
    val data = ByteBuffer.allocateDirect(stride * lines * bytes * 3 / 2)
    fun put(at: Int, value: Int) {
        if (bytes == 2) data.put(at, 0x40)
        data.put(at + bytes - 1, value.toByte())
    }
    val chroma = stride * lines * bytes
    for (y in 0 until height) for (x in 0 until width) put((y * stride + x) * bytes, color(x, y).y)
    for (y in 0 until height step 2) for (x in 0 until width step 2) {
        val at = chroma + (y / 2 * stride + x) * bytes
        put(at, color(x, y).u)
        put(at + bytes, color(x, y).v)
    }
    val info = ByteBuffer.allocate(INFO_BYTES).order(ByteOrder.nativeOrder())
    val depth = if (bytes == 2) 10 else 8
    val planes = listOf(
        listOf(0, bytes, stride * bytes, 1, 1),
        listOf(chroma, 2 * bytes, stride * bytes, 2, 2),
        listOf(chroma + bytes, 2 * bytes, stride * bytes, 2, 2),
    )
    (listOf(YUV_PICTURE, PLANES, width, height, depth, bytes * 8) + planes.flatten()).forEach(info::putInt)
    info.rewind()
    return ReflectionHelpers.callConstructor(
        Class.forName("android.media.MediaCodec\$MediaImage"),
        from(ByteBuffer::class.java, data),
        from(ByteBuffer::class.java, info),
        from(Boolean::class.javaPrimitiveType, true),
        from(Long::class.javaPrimitiveType, 0L),
        from(Int::class.javaPrimitiveType, 0),
        from(Int::class.javaPrimitiveType, 0),
        from(Rect::class.java, Rect(0, 0, width, height)),
    ) as Image
}
