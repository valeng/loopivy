package io.github.valeng.loopivy.media

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.os.Build
import java.io.File

private const val WIDTH = 320
private const val HEIGHT = 180

/** Lets Android pick a frame that shows something. */
private const val ANY_TIME = -1L

/** A small picture to recognise the clip by, or null when there is none to get. Slow: not on the main thread. */
@Suppress("TooGenericExceptionCaught") // For a file it cannot read, Android throws a plain RuntimeException.
fun pictureOf(file: File): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(file.path)
        retriever.smallFrame()
    } catch (_: RuntimeException) {
        null
    } finally {
        retriever.release()
    }
}

private fun MediaMetadataRetriever.smallFrame(): Bitmap? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        getScaledFrameAtTime(ANY_TIME, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, WIDTH, HEIGHT)
    } else {
        ThumbnailUtils.extractThumbnail(frameAtTime, WIDTH, HEIGHT, ThumbnailUtils.OPTIONS_RECYCLE_INPUT)
    }
