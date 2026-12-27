package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.core.ClipSource
import java.io.Closeable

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

/** One video on YouTube. [close] ends all work on it, from any thread. */
interface YouTubeVideo : Closeable {
    /**
     * Looks the video up, which can take two minutes, and starts to fetch it.
     *
     * @throws YouTubeException when YouTube does not give it.
     */
    fun open(): ClipSource
}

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
