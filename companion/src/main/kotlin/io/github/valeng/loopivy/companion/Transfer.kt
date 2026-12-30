package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.core.Storage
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

    /** The TV is looking for it on YouTube. Nobody can tell how far that is, and [name] is not known yet. */
    data class Looking(override val name: String) : Moving {
        override val percent get() = 0
    }

    /** YouTube has it. The TV waits for the user to choose a version and a part, and does nothing meanwhile. */
    class Found(internal val about: FoundVideo, internal val video: YouTubeVideo) : Transfer {
        override val name get() = about.name
    }

    /** The TV is cutting it out of another clip. */
    data class Trimming(override val name: String, override val percent: Int) : Moving

    /** Everything has arrived. The TV is looking at whether it can play the clip. */
    data class Checking(override val name: String) : Transfer

    /** [change] is what the TV changed about the clip, for the user. */
    data class Added(override val name: String, val change: String? = null) : Transfer

    /** In the library, but its video stays where it is. */
    data class Linked(override val name: String, val spot: ClipSpot) : Transfer

    /** Stopped on the TV. Nothing was added, and the phone does not go on with its next clip. */
    data class Cancelled(override val name: String) : Transfer

    /**
     * Nothing was added. [reason] says why and what to do, for the user.
     * When the TV is too full, [neededBytes] is what has to be free. [youTube] is set when YouTube was the problem.
     */
    data class Failed(
        override val name: String,
        val reason: String,
        val neededBytes: Long? = null,
        val youTube: YouTubeProblem? = null,
    ) : Transfer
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

private val Transfer?.status: String
    get() = when (this) {
        is Transfer.Moving, is Transfer.Checking -> "running"
        is Transfer.Found -> "found"
        is Transfer.Added, is Transfer.Linked -> "added"
        is Transfer.Cancelled -> "cancelled"
        is Transfer.Failed -> "failed"
        null -> "none"
    }

/** What `page.js` reads. */
internal fun Transfer?.toResponse(roomBytes: Long): HttpResponse {
    val json = JSONObject().put("status", status).put("reason", reason.orEmpty())
        .put("looking", this is Transfer.Looking)
        .put("guide", (this as? Transfer.Failed)?.youTube != null)
    if (this is Transfer.Moving && this !is Transfer.Looking) json.put("percent", percent)
    if (this is Transfer.Found) about.addTo(json.put("room", roomBytes))
    return jsonResponse(json)
}

/** Leaves out what YouTube did not say. */
private fun FoundVideo.addTo(json: JSONObject) {
    val choices = versions.map {
        JSONObject().put("id", it.id).put("lines", it.lines).put("speed", it.speed).put("bytes", it.sizeBytes)
    }
    json.put("name", name).put("versions", JSONArray(choices)).putOpt("duration", durationMicros)
    val pictures = stills?.run {
        JSONObject().put("width", width).put("height", height).put("columns", columns).put("rows", rows)
            .put("sheets", sheets).put("every", everyMicros)
    }
    json.putOpt("stills", pictures)
}

internal fun List<TvClip>.toResponse(): HttpResponse = jsonResponse(
    JSONArray(
        map {
            JSONObject().put("id", it.id).put("name", it.name)
                .put("bytes", it.sizeBytes).put("wallpaper", it.isWallpaper).put("chosen", it.isChosen)
                .put("spot", it.spot.name.lowercase())
        },
    ),
)

internal fun Storage.toResponse(): HttpResponse =
    jsonResponse(JSONObject().put("clips", clipsBytes).put("other", otherBytes).put("free", freeBytes))

internal fun jsonResponse(json: Any) = HttpResponse(OK, "application/json", json.toString().toByteArray())
