package io.github.valeng.loopivy

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import io.github.valeng.loopivy.companion.YouTube
import io.github.valeng.loopivy.companion.YouTubeException
import io.github.valeng.loopivy.companion.YouTubeNeed
import io.github.valeng.loopivy.companion.YouTubeProblem
import io.github.valeng.loopivy.companion.YouTubeVideo
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.clipNameOf
import io.github.valeng.loopivy.media.playsH264
import java.io.Closeable
import java.io.File
import org.json.JSONException
import org.json.JSONObject

private const val NOTICE_READ = "notice_read"

/** Sharper H.264 does not exist on YouTube. */
private const val MOST_LINES = 1080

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
    override fun open(): ClipSource = try {
        fetch(ytDlp.lookUp(address))
    } catch (e: JSONException) {
        throw YouTubeException(YouTubeProblem.BROKEN, e)
    }

    private fun fetch(about: File): ClipSource {
        val video = JSONObject(about.readText())
        val format = bestFormatIn(video, ::playsH264) ?: throw YouTubeException(YouTubeProblem.NO_FORMAT)
        // A title is no file name, so it can hold a slash and has no ending.
        val name = clipNameOf(video.optString("title").replace('/', ' ').replace('\\', ' ') + ".mp4")
        return ClipSource(name, format.sizeBytes, ytDlp.download(about, format.id))
    }
}

/** One of the files that YouTube has of a video. */
internal class Format(about: JSONObject) {
    val id: String = about.optString("format_id")
    val width = about.optInt("width")
    val height = about.optInt("height")
    val speed = about.optInt("fps")
    val sizeBytes = about.optLong("filesize")
    val hasSound = about.optString("acodec") != "none"

    /** One MP4 file with H.264, which nearly every TV plays, of a known size. */
    val isUsable = about.optString("vcodec").startsWith("avc1") && about.optString("ext") == "mp4" &&
        about.optString("protocol") == "https" && sizeBytes > 0 && minOf(width, height) in 1..MOST_LINES
}

/** The sharpest and smoothest one that the TV [plays]. A wallpaper has no sound, so without it is better. */
internal fun bestFormatIn(video: JSONObject, plays: (width: Int, height: Int, speed: Int) -> Boolean): Format? {
    val formats = video.optJSONArray("formats") ?: return null
    return (0 until formats.length()).map { Format(formats.getJSONObject(it)) }
        .filter { it.isUsable && plays(it.width, it.height, it.speed) }
        .maxWithOrNull(compareBy<Format> { it.width * it.height }.thenBy { it.speed }.thenBy { !it.hasSound })
}
