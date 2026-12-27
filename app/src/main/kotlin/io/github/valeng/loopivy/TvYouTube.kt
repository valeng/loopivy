package io.github.valeng.loopivy

import android.content.Context
import android.media.MediaFormat
import android.os.Build
import androidx.core.content.edit
import io.github.valeng.loopivy.companion.FoundVideo
import io.github.valeng.loopivy.companion.VideoVersion
import io.github.valeng.loopivy.companion.YouTube
import io.github.valeng.loopivy.companion.YouTubeException
import io.github.valeng.loopivy.companion.YouTubeNeed
import io.github.valeng.loopivy.companion.YouTubeProblem
import io.github.valeng.loopivy.companion.YouTubeVideo
import io.github.valeng.loopivy.core.clipNameOf
import io.github.valeng.loopivy.media.playsVideo
import java.io.Closeable
import java.io.File
import java.io.InputStream
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val NOTICE_READ = "notice_read"

/**
 * Where Android put the programs of the optional part, or null without it. Asked each time: after the part is added,
 * Android names another folder than the one Loopivy started with.
 */
fun Context.youTubePrograms(): File? =
    packageManager.getApplicationInfo(packageName, 0).nativeLibraryDir?.let(::File)
        ?.takeIf { File(it, "libpython.so").exists() }

/** YouTube on this TV, through yt-dlp in the optional part of Loopivy. [offer] shows how to add that part. */
class TvYouTube(
    private val context: Context,
    private val offer: () -> Unit,
    private val programs: () -> File? = context::youTubePrograms,
    private val sdk: Int = Build.VERSION.SDK_INT,
) : YouTube {
    private val memory = context.getSharedPreferences("youtube", Context.MODE_PRIVATE)
    private val home = File(context.noBackupFilesDir, "youtube")

    override val need: YouTubeNeed?
        get() = when {
            // Python in the part needs Android 7.
            sdk < Build.VERSION_CODES.N -> YouTubeNeed.GUIDE
            !memory.getBoolean(NOTICE_READ, false) -> YouTubeNeed.NOTICE
            programs() == null -> YouTubeNeed.PART.also { home.deleteRecursively() }
            else -> null
        }

    override fun agree() = memory.edit { putBoolean(NOTICE_READ, true) }

    override fun offerPart() = offer()

    override fun video(address: String): YouTubeVideo {
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val folder = programs() ?: throw YouTubeException(YouTubeProblem.BROKEN)
        home.mkdirs()
        return YtDlpVideo(YtDlp(folder, home, installed.toString()), address)
    }
}

private class YtDlpVideo(private val ytDlp: YtDlp, private val address: String) : YouTubeVideo, Closeable by ytDlp {
    /** Set by [lookUp]. */
    private lateinit var about: File

    override fun lookUp(): FoundVideo = try {
        about = ytDlp.lookUp(address)
        val video = JSONObject(about.readText())
        val versions = versionsIn(video, ::playsVideo).ifEmpty { throw YouTubeException(YouTubeProblem.NO_FORMAT) }
        // A title is no file name, so it can hold a slash and has no ending.
        val name = clipNameOf(video.optString("title").replace('/', ' ').replace('\\', ' ') + ".mp4")
        FoundVideo(name, versions)
    } catch (e: JSONException) {
        throw YouTubeException(YouTubeProblem.BROKEN, e)
    }

    override fun open(version: VideoVersion): InputStream = ytDlp.download(about, version.id)
}

/** What people call the resolutions. A wide film has fewer lines than its name says. */
private val RESOLUTIONS = listOf(144, 240, 360, 480, 720, 1080, 1440, 2160, 4320)

/** Fewer lines look blurry as a wallpaper. */
private const val FEWEST_LINES = 480

/** One of the files that YouTube has of a video. */
private class Format(about: JSONObject) {
    private val id = about.optString("format_id")
    private val codec = about.optString("vcodec")
    private val sizeBytes = about.optLong("filesize")
    val isH264 = codec.startsWith("avc1")
    val kind: String = if (isH264) MediaFormat.MIMETYPE_VIDEO_AVC else MediaFormat.MIMETYPE_VIDEO_VP9
    val width = about.optInt("width")
    val height = about.optInt("height")
    val speed = about.optInt("fps")
    val hasSound = about.optString("acodec") != "none"

    /** H.264, or VP9 without HDR, in one file of a known size. Both have played as a wallpaper on a real TV. */
    val isUsable = (isH264 || codec == "vp9" || codec.startsWith("vp09.00")) &&
        about.optString("protocol") == "https" && sizeBytes > 0

    val version = VideoVersion(id, lines(), speed, sizeBytes)

    private fun lines(): Int {
        val asWide = maxOf(minOf(width, height), maxOf(width, height) * 9 / 16)
        return RESOLUTIONS.minBy { abs(it - asWide) }
    }
}

/**
 * One version for each resolution, the sharpest first, of those that the TV [plays]. Nearly every TV plays H.264, so
 * that comes before VP9, but above 1080p YouTube only has VP9. A wallpaper has no sound, so without it is better.
 */
internal fun versionsIn(
    video: JSONObject,
    plays: (kind: String, width: Int, height: Int, speed: Int) -> Boolean,
): List<VideoVersion> {
    val formats = video.optJSONArray("formats") ?: JSONArray()
    val versions = (0 until formats.length()).map { Format(formats.getJSONObject(it)) }
        .filter { it.isUsable && plays(it.kind, it.width, it.height, it.speed) }
        .sortedWith(compareByDescending<Format> { it.speed }.thenByDescending { it.isH264 }.thenBy { it.hasSound })
        .map { it.version }.distinctBy { it.lines }.sortedByDescending { it.lines }
    return versions.filter { it.lines >= FEWEST_LINES }.ifEmpty { versions }
}
