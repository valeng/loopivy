package io.github.valeng.loopivy.media

import android.content.res.Resources
import java.io.IOException

/** Why this TV cannot show a clip as a wallpaper. */
sealed interface ClipProblem {
    /** Not a video, or damaged. */
    data object NoVideo : ClipProblem

    /** The screen does not show this kind of HDR, so the colours would be wrong. */
    data class Hdr(val kind: String) : ClipProblem

    /** Nothing in the TV's hardware decodes it. */
    data class Codec(val codec: String) : ClipProblem

    /** The hardware decodes this codec, but not this form of it, such as 10-bit colour. */
    data class Profile(val codec: String) : ClipProblem

    data class Size(val width: Int, val height: Int) : ClipProblem

    /** The size is fine, but not at this speed. */
    data class FrameRate(val width: Int, val height: Int, val framesPerSecond: Int) : ClipProblem
}

/** What happened and what to do next, for the user. */
fun ClipProblem.describe(resources: Resources): String = "${what(resources)} ${resources.getString(advice)}"

/** Only what happened. */
fun ClipProblem.what(resources: Resources): String = when (this) {
    ClipProblem.NoVideo -> resources.getString(R.string.clip_no_video)
    is ClipProblem.Hdr -> resources.getString(R.string.clip_hdr, kind)
    is ClipProblem.Codec -> resources.getString(R.string.clip_codec, codec)
    is ClipProblem.Profile -> resources.getString(R.string.clip_profile, codec)
    is ClipProblem.Size -> resources.getString(R.string.clip_size, width, height)
    is ClipProblem.FrameRate -> resources.getString(R.string.clip_frame_rate, width, height, framesPerSecond)
}

private val ClipProblem.advice: Int
    get() = when (this) {
        ClipProblem.NoVideo -> R.string.clip_no_video_advice
        is ClipProblem.Hdr -> R.string.clip_hdr_advice
        is ClipProblem.Codec -> R.string.clip_codec_advice
        is ClipProblem.Profile -> R.string.clip_profile_advice
        is ClipProblem.Size -> R.string.clip_size_advice
        is ClipProblem.FrameRate -> R.string.clip_frame_rate_advice
    }

class ClipCannotPlayException(val problem: ClipProblem, cause: Throwable? = null) :
    IOException("The clip cannot play on this TV: $problem", cause)
