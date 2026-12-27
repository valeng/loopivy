package io.github.valeng.loopivy.companion

import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

/** The clip that is on its way into the library, or the last one. */
sealed interface Transfer {
    val name: String

    /** Can still be cancelled. */
    sealed interface Moving : Transfer {
        val percent: Int
    }

    data class Receiving(override val name: String, override val percent: Int) : Moving

    /** The TV is cutting it out of another clip. */
    data class Trimming(override val name: String, override val percent: Int) : Moving

    /** Everything has arrived. The TV is looking at whether it can play the clip. */
    data class Checking(override val name: String) : Transfer

    /** [change] is what the TV changed about the clip, for the user. */
    data class Added(override val name: String, val change: String? = null) : Transfer

    /** Stopped on the TV. Nothing was added, and the phone does not go on with its next clip. */
    data class Cancelled(override val name: String) : Transfer

    /**
     * Nothing was added. [reason] says why and what to do, for the user.
     * When the TV is too full, [neededBytes] is what has to be free.
     */
    data class Failed(override val name: String, val reason: String, val neededBytes: Long? = null) : Transfer
}

val Transfer?.isRunning: Boolean get() = this is Transfer.Moving || this is Transfer.Checking

/** The first bytes are not those of a video. */
class NotAVideoException : IOException("The file does not start like a video")

/** What the user should know about how it went, or null. */
private val Transfer?.reason: String?
    get() = when (this) {
        is Transfer.Added -> change
        is Transfer.Failed -> reason
        else -> null
    }

/** What `page.js` reads. */
internal fun Transfer?.toResponse(): HttpResponse {
    val status = when (this) {
        is Transfer.Moving, is Transfer.Checking -> "running"
        is Transfer.Added -> "added"
        is Transfer.Cancelled -> "cancelled"
        is Transfer.Failed -> "failed"
        null -> "none"
    }
    val json = JSONObject().put("status", status).put("reason", reason.orEmpty())
    if (this is Transfer.Moving) json.put("percent", percent)
    return jsonResponse(json)
}

internal fun List<TvClip>.toResponse(): HttpResponse = jsonResponse(
    JSONArray(
        map {
            JSONObject().put("id", it.id).put("name", it.name)
                .put("bytes", it.sizeBytes).put("wallpaper", it.isWallpaper)
        },
    ),
)

internal fun jsonResponse(json: Any) = HttpResponse(OK, "application/json", json.toString().toByteArray())
