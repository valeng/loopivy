package io.github.valeng.loopivy.companion

import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

private const val CANNOT_CUT = 422

/** Where a clip can start without re-encoding it, in microseconds. The end is free. */
class TrimPoints(val durationMicros: Long, val startsMicros: List<Long>, val canBeExact: Boolean)

/** The part of a clip to keep, as a new clip with this [name]. With [isExact] it may start anywhere. */
data class Trim(
    val clipId: String,
    val name: String,
    val startMicros: Long,
    val endMicros: Long,
    val isExact: Boolean = false,
)

/**
 * Shows the phone the clip that is being trimmed. A `<video>` cannot send the phone's secret along, so the clip gets an
 * address of its own that nobody can guess. It works for one clip, until the next one is opened or the phone has to go.
 */
internal class TrimDesk(private val target: ClipTarget) {
    private class Showing(val address: String, val clipId: String)

    @Volatile
    private var showing: Showing? = null

    fun open(clipId: String): HttpResponse = try {
        if (target.fileOf(clipId) == null) HttpResponse(NOT_FOUND) else show(clipId, target.trimPointsOf(clipId))
    } catch (e: IOException) {
        HttpResponse(CANNOT_CUT, body = target.explain(e).toByteArray())
    }

    private fun show(clipId: String, points: TrimPoints): HttpResponse {
        val address = "video/${newSecret(SECRET_LENGTH)}"
        showing = Showing(address, clipId)
        val json = JSONObject()
            .put("video", address)
            .put("duration", points.durationMicros)
            .put("starts", JSONArray(points.startsMicros))
            .put("exact", points.canBeExact)
        return jsonResponse(json)
    }

    /** Null when the request is not for a video. */
    fun play(request: HttpRequest): HttpResponse? = request.takeIf { it.route.startsWith("GET /video/") }?.let {
        val clip = showing?.takeIf { clip -> matches("GET /${clip.address}", it.route) }
        val file = clip?.let { open -> target.fileOf(open.clipId) }
        when {
            clip == null -> HttpResponse(FORBIDDEN)
            file == null -> HttpResponse(NOT_FOUND)
            else -> videoResponse(file, it.headers["range"])
        }
    }

    fun close() {
        showing = null
    }
}
