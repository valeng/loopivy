package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.core.ClipDraft
import java.io.Closeable
import java.io.InputStream

private const val PRECONDITION_REQUIRED = 428
private const val FAILED_DEPENDENCY = 424
private const val NOT_IMPLEMENTED = 501

/** What has to happen before the TV can get a video from YouTube. The phone knows each by its HTTP [status]. */
enum class YouTubeNeed(internal val status: Int) {
    /** The user reads the notice about rights, once. */
    NOTICE(PRECONDITION_REQUIRED),

    /** The user adds the optional part of Loopivy, on the TV. */
    PART(FAILED_DEPENDENCY),

    /** This TV cannot do it. The user saves the video another way. */
    GUIDE(NOT_IMPLEMENTED),
}

/** Gets videos from YouTube, for the phone page. */
interface YouTube {
    /** Null when a video can be fetched. */
    val need: YouTubeNeed?

    /** The user has read the notice about rights. */
    fun agree()

    /** Shows on the TV how to add the part. */
    fun offerPart()

    /** Asks nothing yet. */
    fun video(address: String): YouTubeVideo
}

/** One video on YouTube. [close] ends all work on it, from any thread. Between the two steps nothing runs. */
interface YouTubeVideo : Closeable {
    /**
     * Looks the video up, which can take two minutes.
     *
     * @throws YouTubeException when YouTube does not give it.
     */
    fun lookUp(): FoundVideo

    /**
     * Starts to fetch one of the versions from [lookUp].
     *
     * @throws YouTubeException also while reading, when YouTube breaks off.
     */
    fun open(version: VideoVersion): InputStream

    /**
     * Fetches only [excerpt] of a version. It starts at the last place before it where the video can be cut. [onFetch]
     * gets the bytes that this takes so far, before they are fetched. Throw from it to stop.
     *
     * @throws YouTubeException when YouTube does not give it.
     */
    fun excerpt(version: VideoVersion, excerpt: Excerpt, onFetch: (Long) -> Unit): ClipDraft

    /** One of the sheets with [Stills], as a picture file. */
    fun sheet(number: Int): ByteArray
}

/**
 * [versions] has at least one, the sharpest first. This TV plays them all. [durationMicros] is null when YouTube does
 * not say it, and then no part can be chosen.
 */
class FoundVideo(
    val name: String,
    val versions: List<VideoVersion>,
    val durationMicros: Long? = null,
    val stills: Stills? = null,
)

/** A part of a video. */
data class Excerpt(val startMicros: Long, val endMicros: Long)

/** YouTube's small pictures of a video, one for [everyMicros] of it, side by side on [sheets]. Sizes are of one. */
class Stills(
    val width: Int,
    val height: Int,
    val columns: Int,
    val rows: Int,
    val sheets: Int,
    val everyMicros: Long,
)

/** [lines] is what people call the resolution, such as 1080, and [speed] is in pictures per second. */
data class VideoVersion(val id: String, val lines: Int, val speed: Int, val sizeBytes: Long)

/** Why YouTube gave no clip. [text] says what to do, for the user. */
enum class YouTubeProblem(val text: Int) {
    /** Only for some people. Loopivy never tries a way round that. */
    LIMITED(R.string.youtube_limited),
    GONE(R.string.youtube_gone),
    NO_CONNECTION(R.string.youtube_no_connection),
    NO_FORMAT(R.string.youtube_no_format),

    /** YouTube may have changed, so an update of Loopivy can help. */
    BROKEN(R.string.youtube_broken),
}

class YouTubeException(val problem: YouTubeProblem, cause: Throwable? = null) :
    ExplainedException(problem.text, "YouTube: $problem", cause)
