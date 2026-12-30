package io.github.valeng.loopivy.media

import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaFormat
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import java.io.File
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.floor

/** Slowed down by more than this, a clip would be a different one. The owner's phone is off by 1.0004. */
internal const val JUST_OVER = 1.01f

/** Films have it, so a decoder that refuses even this does so for another reason. */
internal const val FILM_SPEED = 24f

/**
 * Refuses a clip that this TV cannot show as a wallpaper, and slows down one that is only just too fast. Use it as the
 * `verify` step of an import. [screenHdr] is what [hdrOfScreen] says.
 *
 * @throws ClipCannotPlayException with the reason to show.
 */
fun makePlayable(file: File, screenHdr: Set<Int>) {
    requirePlayable(file, screenHdr)
    fitSpeed(file)
}

/** The same for a video that Loopivy only reads. So one that [makePlayable] would change is refused too. */
fun requirePlayableAsIs(file: File, screenHdr: Set<Int>) =
    requirePlayableAsIs(videoTrackOf(file), placeOf(file), screenHdr)

/** The same for a video that is not on this TV. Reads only the parts that this needs. */
fun requirePlayableAsIs(video: MediaDataSource, screenHdr: Set<Int>) =
    requirePlayableAsIs(videoTrackOf { setDataSource(video) }, placeOf(video), screenHdr)

private fun requirePlayableAsIs(video: MediaFormat, place: VideoPlace, screenHdr: Set<Int>) {
    requirePlayable(video, screenHdr)
    val playback = playbackOf(place) ?: return
    if (playback.startsAt(playback.speed)) return
    val slower = listOf(floor(playback.speed), FILM_SPEED)
    if (slower.any(playback::startsAt)) throw ClipCannotPlayException(playback.tooFast)
}

/**
 * The same as [makePlayable] for a clip that is in the library already. One that is far too fast stays: only the user
 * deletes clips.
 *
 * @return true when the clip was changed.
 */
fun repairSpeed(file: File): Boolean = try {
    fitSpeed(file)
} catch (_: IOException) {
    false
}

/**
 * Phones often film slightly faster than they say, such as 60.02 frames per second instead of 60. Projectivy's player
 * tells the decoder that exact number, and some decoders then refuse to start: the screen stays black. Android's own
 * reader rounds the number, so [requirePlayable] cannot see it. This asks the decoder itself.
 *
 * A refused clip gets the nearest speed that the decoder takes. It lasts slightly longer, with every frame as it was.
 *
 * @return true when the clip was changed.
 * @throws ClipCannotPlayException when it is far too fast.
 */
internal fun fitSpeed(file: File): Boolean {
    val playback = playbackOf(placeOf(file))
    if (playback == null || playback.startsAt(playback.speed)) return false
    val slower = floor(playback.speed)
    val justOver = playback.speed <= slower * JUST_OVER && playback.startsAt(slower)
    val slowedDown = justOver && slowDown(file, slower.toDouble() / playback.speed)
    if (!slowedDown && playback.startsAt(FILM_SPEED)) throw ClipCannotPlayException(playback.tooFast)
    return slowedDown
}

private fun slowDown(file: File, factor: Double): Boolean = OpenMp4(file).use { mp4 ->
    val changes = mp4.slowerClock(factor)
    if (changes.isNotEmpty()) mp4.make(changes)
    changes.isNotEmpty()
}

/**
 * The clip as Projectivy's player reads it, which is Media3 too. Null when it cannot read the file, or has no speed to
 * tell the decoder: only MP4 files give one.
 */
@OptIn(UnstableApi::class)
private fun playbackOf(place: VideoPlace): Playback? {
    val video = try {
        readVideo(place) { _, format -> format }.takeIf { it.containsKey(MediaFormat.KEY_FRAME_RATE) }
    } catch (_: ClipCutException) {
        null
    }
    return video?.let { hardwareDecodersFor(it.mimeType).firstOrNull()?.let { decoder -> Playback(it, decoder.name) } }
}

private class Playback(private val video: MediaFormat, private val decoderName: String) {
    val speed: Float = video.getFloat(MediaFormat.KEY_FRAME_RATE)

    val tooFast: ClipProblem get() = ClipProblem.FrameRate(video.width, video.height, ceil(speed).toInt())

    /** Only a clear no counts. A decoder that is busy says nothing about the clip. */
    fun startsAt(framesPerSecond: Float): Boolean {
        video.setFloat(MediaFormat.KEY_FRAME_RATE, framesPerSecond)
        var decoder: MediaCodec? = null
        return try {
            decoder = MediaCodec.createByCodecName(decoderName)
            decoder.configure(video, null, null, 0)
            true
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: IllegalStateException) {
            true
        } catch (_: IOException) {
            true
        } finally {
            decoder?.release()
        }
    }
}
