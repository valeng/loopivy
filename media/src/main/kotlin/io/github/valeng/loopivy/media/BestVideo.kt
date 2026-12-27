package io.github.valeng.loopivy.media

import android.annotation.SuppressLint
import android.content.res.Resources
import android.media.MediaFormat

/** The kind that needs the smallest file for the same picture comes first. See `docs/ENCODING.md`. */
@SuppressLint("InlinedApi") // Plain text. An older Android has no decoder of that name.
private val KINDS = listOf(
    MediaFormat.MIMETYPE_VIDEO_AV1,
    MediaFormat.MIMETYPE_VIDEO_HEVC,
    MediaFormat.MIMETYPE_VIDEO_VP9,
    MediaFormat.MIMETYPE_VIDEO_AVC,
)

private val SIZES = listOf(Triple("4K", 3840, 2160), Triple("1080p", 1920, 1080), Triple("720p", 1280, 720))

/** Pictures per second. */
private val SPEEDS = listOf(60, 30)

/**
 * The kinds of video that this TV's hardware plays, best first, each with the most that it plays. Empty when the TV
 * reports none. Android can take a while to list its decoders, so not from the main thread.
 */
fun bestVideoHere(resources: Resources): String = KINDS.mapNotNull { mostOf(it, resources) }.joinToString()

/** A larger picture counts for more than a faster one. */
private fun mostOf(kind: String, resources: Resources): String? =
    SIZES.flatMap { size -> SPEEDS.map { size to it } }.firstNotNullOfOrNull { (size, speed) ->
        val (name, width, height) = size
        val codec = videoOf(kind, width, height, speed).codecName
        if (!playsVideo(kind, width, height, speed)) return@firstNotNullOfOrNull null
        resources.getString(R.string.best_video, codec, name, speed)
    }

/** Whether this TV's hardware plays this [kind], a MIME type, in this size, with [speed] pictures per second. */
fun playsVideo(kind: String, width: Int, height: Int, speed: Int): Boolean =
    problemWith(videoOf(kind, width, height, speed)) == null

private fun videoOf(kind: String, width: Int, height: Int, speed: Int): MediaFormat =
    MediaFormat.createVideoFormat(kind, width, height).apply { setInteger(MediaFormat.KEY_FRAME_RATE, speed) }
