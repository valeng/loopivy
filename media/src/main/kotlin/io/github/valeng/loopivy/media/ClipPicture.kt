package io.github.valeng.loopivy.media

import android.graphics.Bitmap
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.os.Build
import java.io.File

/** Lets Android pick a frame that shows something. */
private const val ANY_TIME = -1L

/** A picture to recognise the clip by, or null when there is none to get. Slow: not on the main thread. */
fun pictureOf(file: File, size: PictureSize): Bitmap? =
    pictureOfLargeVideo(placeOf(file), size) ?: pictureByAndroid(size) { setDataSource(file.path) }

/** The same for a video that is not on this TV. Reads only the parts that the picture needs. */
fun pictureOf(video: MediaDataSource, size: PictureSize): Bitmap? =
    pictureOfLargeVideo(placeOf(video), size) ?: pictureByAndroid(size) { setDataSource(video) }

@Suppress("TooGenericExceptionCaught") // For a file it cannot read, Android throws a plain RuntimeException.
private fun pictureByAndroid(size: PictureSize, open: MediaMetadataRetriever.() -> Unit): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.open()
        retriever.frame(size)
    } catch (_: RuntimeException) {
        null
    } finally {
        retriever.release()
    }
}

private fun MediaMetadataRetriever.frame(size: PictureSize): Bitmap? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        getScaledFrameAtTime(ANY_TIME, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, size.width, size.height)
    } else {
        ThumbnailUtils.extractThumbnail(frameAtTime, size.width, size.height, ThumbnailUtils.OPTIONS_RECYCLE_INPUT)
    }
