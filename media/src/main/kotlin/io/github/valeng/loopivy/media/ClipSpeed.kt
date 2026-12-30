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

/**
 * The same for a video that stays where it is, because Loopivy only reads it. So one that [makePlayable] would change
 * is refused too, unless it [isCorrected]: whoever hands it to the player makes the [changesForSpeed].
 */
fun requirePlayableInPlace(file: File, screenHdr: Set<Int>, isCorrected: Boolean) =
    requirePlayableInPlace(videoTrackOf(file), placeOf(file), screenHdr, isCorrected)

/** The same for a video that is not on this TV, and always corrected. Reads only the parts that this needs. */
fun requirePlayableFromAfar(video: MediaDataSource, screenHdr: Set<Int>) =
    requirePlayableInPlace(videoTrackOf { setDataSource(video) }, placeOf(video), screenHdr, isCorrected = true)

private fun requirePlayableInPlace(video: MediaFormat, place: VideoPlace, screenHdr: Set<Int>, isCorrected: Boolean) {
    requirePlayable(video, screenHdr)
    val playback = refusedPlaybackOf(place) ?: return
    if (playback.slower == null) {
        playback.requireNotTooFast()
    } else if (!isCorrected) {
        throw ClipCannotPlayException(playback.tooFast)
    }
}

/**
 * What [fitSpeed] would change in a [video] that stays where it is. Nobody changes it there: whoever hands it to the
 * player puts these bytes in the place of the ones that arrive.
 *
 * Projectivy may be using the decoder at this moment, and one that is busy says nothing about the video. It is slowed
 * down then too, because nobody sees that, and a refusal would leave the screen black.
 */
fun changesForSpeed(video: MediaDataSource): List<Change> {
    val playback = playbackOf(placeOf(video))
    val slower = playback?.justBelow ?: return emptyList()
    val isFine = playback.answerTo(playback.speed) == Answer.YES
    return if (isFine) emptyList() else video.slowerClock(slower.toDouble() / playback.speed)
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
    val playback = refusedPlaybackOf(placeOf(file)) ?: return false
    val isSlower = playback.slower?.let { slowDown(file, it.toDouble() / playback.speed) } == true
    if (!isSlower) playback.requireNotTooFast()
    return isSlower
}

private fun slowDown(file: File, factor: Double): Boolean = OpenMp4(file).use { mp4 ->
    val changes = mp4.slowerClock(factor)
    if (changes.isNotEmpty()) mp4.make(changes)
    changes.isNotEmpty()
}

/** Null when the decoder does not refuse its speed. */
private fun refusedPlaybackOf(place: VideoPlace): Playback? =
    playbackOf(place)?.takeIf { it.answerTo(it.speed) == Answer.NO }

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

/** A decoder that is [BUSY] says nothing about the clip. */
private enum class Answer { YES, NO, BUSY }

private class Playback(private val video: MediaFormat, private val decoderName: String) {
    val speed: Float = video.getFloat(MediaFormat.KEY_FRAME_RATE)

    val tooFast: ClipProblem get() = ClipProblem.FrameRate(video.width, video.height, ceil(speed).toInt())

    /** The whole speed that this one is a tiny bit above, or null. */
    val justBelow: Float? = floor(speed).takeIf { it < speed && speed <= it * JUST_OVER }

    /** The same, when the decoder does not refuse that too. */
    val slower: Float? get() = justBelow?.takeIf { answerTo(it) != Answer.NO }

    /** For a speed that the decoder refuses. One that refuses every speed does so for another reason. */
    fun requireNotTooFast() {
        if (answerTo(FILM_SPEED) != Answer.NO) throw ClipCannotPlayException(tooFast)
    }

    fun answerTo(framesPerSecond: Float): Answer {
        video.setFloat(MediaFormat.KEY_FRAME_RATE, framesPerSecond)
        var decoder: MediaCodec? = null
        return try {
            decoder = MediaCodec.createByCodecName(decoderName)
            decoder.configure(video, null, null, 0)
            Answer.YES
        } catch (_: IllegalArgumentException) {
            Answer.NO
        } catch (_: IllegalStateException) {
            Answer.BUSY
        } catch (_: IOException) {
            Answer.BUSY
        } finally {
            decoder?.release()
        }
    }
}
