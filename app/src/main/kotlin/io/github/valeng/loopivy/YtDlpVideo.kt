package io.github.valeng.loopivy

import io.github.valeng.loopivy.companion.Excerpt
import io.github.valeng.loopivy.companion.FoundVideo
import io.github.valeng.loopivy.companion.LinkDownload
import io.github.valeng.loopivy.companion.Stills
import io.github.valeng.loopivy.companion.VideoVersion
import io.github.valeng.loopivy.companion.YouTubeException
import io.github.valeng.loopivy.companion.YouTubeProblem
import io.github.valeng.loopivy.companion.YouTubeVideo
import io.github.valeng.loopivy.companion.openWebsite
import io.github.valeng.loopivy.core.ClipDraft
import io.github.valeng.loopivy.core.clipNameOf
import io.github.valeng.loopivy.core.webLinkOf
import io.github.valeng.loopivy.media.ClipCut
import io.github.valeng.loopivy.media.WebAddress
import io.github.valeng.loopivy.media.WebVideo
import io.github.valeng.loopivy.media.WebVideoException
import io.github.valeng.loopivy.media.playsVideo
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val MILLIS_PER_SECOND = 1_000
private const val MICROS_PER_SECOND = 1_000_000
private const val WAIT_MILLIS = 250L

/** A sheet has about a tenth of this. */
private const val LARGEST_SHEET_BYTES = 2_000_000

/**
 * A video on YouTube, found by [ytDlp]. What is fetched for a part of it is kept in [fetched] until [close]. [open] is
 * for the still pictures.
 */
internal class YtDlpVideo(
    private val ytDlp: YtDlp,
    private val fetched: File,
    private val address: String,
    private val open: (String) -> HttpURLConnection = ::openWebsite,
    private val plays: (kind: String, width: Int, height: Int, speed: Int) -> Boolean = ::playsVideo,
) : YouTubeVideo {
    /** Set by [lookUp]. */
    private lateinit var about: File

    /** The addresses of the sheets with still pictures. */
    @Volatile
    private var sheets: List<String> = emptyList()

    @Volatile
    private var web: WebVideo? = null

    @Volatile
    private var closed = false

    override fun lookUp(): FoundVideo = readingAnswer {
        about = ytDlp.lookUp(address)
        val video = JSONObject(about.readText())
        val versions = versionsIn(video, plays).ifEmpty { throw YouTubeException(YouTubeProblem.NO_FORMAT) }
        // A title is no file name, so it can hold a slash and has no ending.
        val name = clipNameOf(video.optString("title").replace('/', ' ').replace('\\', ' ') + ".mp4")
        val storyboard = storyboardIn(video)
        sheets = storyboard?.sheets.orEmpty()
        val duration = (video.optDouble("duration", 0.0) * MICROS_PER_SECOND).toLong()
        FoundVideo(name, versions, duration.takeIf { it > 0 }, storyboard?.stills)
    }

    override fun open(version: VideoVersion): InputStream = ytDlp.download(about, version.id)

    override fun excerpt(version: VideoVersion, excerpt: Excerpt, onFetch: (Long) -> Unit): ClipDraft =
        fromYouTube {
            val format = readingAnswer {
                formatsIn(JSONObject(about.readText())).first { it.optString("format_id") == version.id }
            }
            // YouTube refuses who comes earlier, some seconds after the look.
            while (System.currentTimeMillis() < format.optLong("available_at") * MILLIS_PER_SECOND) {
                onFetch(0)
                Thread.sleep(WAIT_MILLIS)
            }
            val headers = format.optJSONObject("http_headers") ?: JSONObject()
            val address = WebAddress(
                format.getString("url"),
                headers.keys().asSequence().associateWith(headers::getString),
                version.sizeBytes,
            )
            val video = WebVideo(address, fetched, onFetch = onFetch)
            web = video
            // Closed while it started.
            if (closed) video.close()
            val cut = ClipCut(video.place, excerpt.startMicros, excerpt.endMicros)
            ClipDraft(cut.sizeBytes) { file -> fromYouTube { cut.writeTo(file) {} } }
        }

    override fun sheet(number: Int): ByteArray = LinkDownload(open).use {
        val link = webLinkOf(sheets[number]) ?: throw YouTubeException(YouTubeProblem.BROKEN)
        val (size, picture) = it.start(link)
        if (size > LARGEST_SHEET_BYTES) throw YouTubeException(YouTubeProblem.BROKEN)
        picture.readBytes()
    }

    override fun close() {
        closed = true
        ytDlp.close()
        web?.close()
    }
}

private fun <T> readingAnswer(action: () -> T): T = try {
    action()
} catch (e: JSONException) {
    throw YouTubeException(YouTubeProblem.BROKEN, e)
}

/** Says what a problem on the way means. Any other one is not YouTube's. */
private fun <T> fromYouTube(action: () -> T): T = try {
    action()
} catch (e: WebVideoException) {
    throw YouTubeException(if (e.status == null) YouTubeProblem.NO_CONNECTION else YouTubeProblem.BROKEN, e)
}

internal class Storyboard(val stills: Stills, val sheets: List<String>)

/** The largest of YouTube's still pictures, or null without any. yt-dlp lists them as formats too. */
internal fun storyboardIn(video: JSONObject): Storyboard? {
    val largest = formatsIn(video).filter(::hasStills).maxByOrNull { it.optInt("width") } ?: return null
    val sheets = largest.getJSONArray("fragments").objects().map { it.optString("url") }
    val (width, height, columns, rows) = STILLS_NUMBERS.map(largest::getInt)
    val every = (MICROS_PER_SECOND / largest.getDouble("fps")).toLong()
    return Storyboard(Stills(width, height, columns, rows, sheets.size, every), sheets)
}

private val STILLS_NUMBERS = listOf("width", "height", "columns", "rows", "fps")

/** With all that is needed to find a picture in them. */
private fun hasStills(format: JSONObject) = format.optString("format_note") == "storyboard" &&
    format.has("fragments") && STILLS_NUMBERS.all { format.optDouble(it) > 0 }

internal fun formatsIn(video: JSONObject): List<JSONObject> = video.optJSONArray("formats")?.objects().orEmpty()

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map(::getJSONObject)
