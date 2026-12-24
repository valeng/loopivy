package io.github.valeng.loopivy.companion

import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

/** The clip that is on its way to the TV, or the last one. */
sealed interface Transfer {
    val name: String

    data class Receiving(override val name: String, val percent: Int) : Transfer

    /** Everything has arrived. The TV is looking at whether it can play the clip. */
    data class Checking(override val name: String) : Transfer

    data class Added(override val name: String) : Transfer

    /** Stopped on the TV. Nothing was added, and the phone does not go on with its next clip. */
    data class Cancelled(override val name: String) : Transfer

    /** Nothing was added. [reason] says why and what to do, for the user. */
    data class Failed(override val name: String, val reason: String) : Transfer
}

val Transfer?.isRunning: Boolean get() = this is Transfer.Receiving || this is Transfer.Checking

/** The first bytes are not those of a video. */
class NotAVideoException : IOException("The file does not start like a video")

/** What `page.js` reads. */
internal fun Transfer?.toResponse(): HttpResponse {
    val status = when (this) {
        is Transfer.Receiving, is Transfer.Checking -> "running"
        is Transfer.Added -> "added"
        is Transfer.Cancelled -> "cancelled"
        is Transfer.Failed -> "failed"
        null -> "none"
    }
    val reason = (this as? Transfer.Failed)?.reason.orEmpty()
    val json = JSONObject().put("status", status).put("reason", reason)
    if (this is Transfer.Receiving) json.put("percent", percent)
    return jsonResponse(json)
}

internal fun List<TvClip>.toResponse(): HttpResponse = jsonResponse(
    JSONArray(
        map { JSONObject().put("name", it.name).put("bytes", it.sizeBytes).put("wallpaper", it.isWallpaper) },
    ),
)

private fun jsonResponse(json: Any) = HttpResponse(OK, "application/json", json.toString().toByteArray())
