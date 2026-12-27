package io.github.valeng.loopivy

import android.content.Context
import android.media.MediaFormat
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import io.github.valeng.loopivy.companion.VideoVersion
import io.github.valeng.loopivy.companion.YouTube
import io.github.valeng.loopivy.companion.YouTubeException
import io.github.valeng.loopivy.companion.YouTubeNeed
import io.github.valeng.loopivy.companion.YouTubeProblem
import io.github.valeng.loopivy.companion.YouTubeVideo
import java.io.Closeable
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.math.abs
import org.json.JSONObject

private const val NOTICE_READ = "notice_read"

/**
 * Where Android put the programs of the optional part, or null without it. Asked each time: after the part is added,
 * Android names another folder than the one Loopivy started with.
 */
fun Context.youTubePrograms(): File? =
    packageManager.getApplicationInfo(packageName, 0).nativeLibraryDir?.let(::File)
        ?.takeIf { File(it, "libpython.so").exists() }

/**
 * YouTube on this TV, through yt-dlp in the optional part of Loopivy. [offer] shows how to add that part. [close] it
 * when the phone page closes.
 */
class TvYouTube(
    private val context: Context,
    private val offer: () -> Unit,
    private val programs: () -> File? = context::youTubePrograms,
    private val sdk: Int = Build.VERSION.SDK_INT,
) : YouTube, Closeable {
    private val memory = context.getSharedPreferences("youtube", Context.MODE_PRIVATE)
    private val home = File(context.noBackupFilesDir, "youtube")
    private val ready = ReadyYtDlp()

    override val need: YouTubeNeed?
        get() = when {
            // Python in the part needs Android 7.
            sdk < Build.VERSION_CODES.N -> YouTubeNeed.GUIDE
            !memory.getBoolean(NOTICE_READ, false) -> YouTubeNeed.NOTICE
            programs() == null -> YouTubeNeed.PART.also { home.deleteRecursively() }
            else -> null
        }

    /**
     * Does the slow part of a look before there is a link. That asks YouTube for a film that everyone may use, so it
     * waits until the user has agreed to use YouTube.
     */
    fun prepare() {
        thread(name = "youtube-ready", isDaemon = true) {
            try {
                if (need == null) ytDlp().prepare()
            } catch (e: IOException) {
                // The look for a real link tries again, and tells the user.
                Log.w("Loopivy", e)
            }
        }
    }

    override fun agree() {
        memory.edit { putBoolean(NOTICE_READ, true) }
        prepare()
    }

    override fun offerPart() = offer()

    override fun video(address: String): YouTubeVideo = YtDlpVideo(ytDlp(), File(home, "fetched"), address)

    private fun ytDlp(): YtDlp {
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val folder = programs() ?: throw YouTubeException(YouTubeProblem.BROKEN)
        home.mkdirs()
        return YtDlp(folder, home, installed.toString(), ready)
    }

    override fun close() = ready.close()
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
    val versions = formatsIn(video).map(::Format)
        .filter { it.isUsable && plays(it.kind, it.width, it.height, it.speed) }
        .sortedWith(compareByDescending<Format> { it.speed }.thenByDescending { it.isH264 }.thenBy { it.hasSound })
        .map { it.version }.distinctBy { it.lines }.sortedByDescending { it.lines }
    return versions.filter { it.lines >= FEWEST_LINES }.ifEmpty { versions }
}
