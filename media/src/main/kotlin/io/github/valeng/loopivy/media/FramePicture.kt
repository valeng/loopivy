package io.github.valeng.loopivy.media

import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.media.Image
import kotlin.math.min
import kotlin.math.roundToInt

/** Each dot of the picture is the average of this many dots across and down. */
private const val DOTS = 2

private const val BYTE = 0xFF
private const val OPAQUE = BYTE shl 24
private const val RED_SHIFT = 16
private const val GREEN_SHIFT = 8

private const val HALF_TURN = 180

/** The numbers in [colorOf] are fractions of this, as a power of two. */
private const val FRACTION_BITS = 10

/** The frame of a decoder, made to fit in [size] and turned clockwise by [degrees]. */
internal fun Image.toPicture(size: PictureSize, degrees: Int): Bitmap {
    val lying = degrees % HALF_TURN == 0
    val frame = cropRect
    val scale = min(
        (if (lying) size.width else size.height).toFloat() / frame.width(),
        (if (lying) size.height else size.width).toFloat() / frame.height(),
    )
    val width = (frame.width() * scale).roundToInt()
    val height = (frame.height() * scale).roundToInt()
    val bright = shrink(0, frame, width, height)
    val half = Rect(frame.left / 2, frame.top / 2, frame.right / 2, frame.bottom / 2)
    val blue = shrink(1, half, width, height)
    val red = shrink(2, half, width, height)
    val colors = IntArray(width * height) { colorOf(bright[it], blue[it], red[it]) }
    val picture = Bitmap.createBitmap(colors, width, height, Bitmap.Config.ARGB_8888)
    if (degrees == 0) return picture
    return Bitmap.createBitmap(picture, 0, 0, width, height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
}

/** Copies whole lines, because reading a decoder's memory byte by byte is very slow. */
private fun Image.shrink(plane: Int, frame: Rect, width: Int, height: Int): IntArray {
    val from = planes[plane]
    val highByte = if (format == ImageFormat.YCBCR_P010) 1 else 0
    val line = ByteArray(frame.width() * from.pixelStride)
    val columns = IntArray(width * DOTS) { it * frame.width() / (width * DOTS) * from.pixelStride + highByte }
    val sums = IntArray(width * height)
    for (row in 0 until height * DOTS) {
        val y = frame.top + row * frame.height() / (height * DOTS)
        from.buffer.position(y * from.rowStride + frame.left * from.pixelStride)
        from.buffer.get(line, 0, min(line.size, from.buffer.remaining()))
        val start = row / DOTS * width
        for (column in columns.indices) sums[start + column / DOTS] += line[columns[column]].toInt() and BYTE
    }
    for (dot in sums.indices) sums[dot] /= DOTS * DOTS
    return sums
}

/** BT.709 in its limited range, which is what large videos without HDR use. With HDR the picture is paler. */
@Suppress("MagicNumber") // From the standard, as fractions.
private fun colorOf(y: Int, u: Int, v: Int): Int {
    val bright = 1192 * (y - 16)
    val red = part(bright + 1836 * (v - 128))
    val green = part(bright - 218 * (u - 128) - 546 * (v - 128))
    val blue = part(bright + 2163 * (u - 128))
    return OPAQUE or (red shl RED_SHIFT) or (green shl GREEN_SHIFT) or blue
}

private fun part(fractions: Int): Int = (fractions shr FRACTION_BITS).coerceIn(0, BYTE)
