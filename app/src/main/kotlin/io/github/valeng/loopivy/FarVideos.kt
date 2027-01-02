package io.github.valeng.loopivy

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeng.loopivy.companion.ExplainedException
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.media.PictureSize
import io.github.valeng.loopivy.media.pictureOf
import io.github.valeng.loopivy.shares.ShareException
import io.github.valeng.loopivy.shares.ShareProblem
import io.github.valeng.loopivy.shares.SharedFile
import io.github.valeng.loopivy.shares.TemporaryCopies
import java.io.File
import java.io.IOException

/** Before a computer that was away is asked again. Each time can take seconds, and wake up a disk that sleeps. */
private const val ASK_AGAIN_MILLIS = 60_000L

/** For the start of a video. On a network that needs longer, the video would stop all the time. It plays then too. */
private const val FILL_MILLIS = 10_000L

/** Hands a video to Projectivy, which then reads it through Loopivy. */
fun interface HandOver {
    /** Closes [video] at the end. [onLost] when it cannot be read any more. */
    fun give(video: SharedFile, onLost: (IOException) -> Unit): ParcelFileDescriptor
}

/** This TV can only play what is on it, and there is no room for a copy. */
private class NoRoomException : ExplainedException(R.string.computer_too_large, "Too large for a copy", cause = null)

/**
 * The videos that stay on a computer or the phone, on the home network. Loopivy only reads them. Without a way to
 * [handOver] a video that is not on the TV, as on Android 6 and 7, one can play as soon as [copies] has it.
 */
class FarVideos(
    val source: FarSource,
    internal val copies: TemporaryCopies,
    private val handOver: HandOver?,
    private val now: () -> Long = SystemClock::elapsedRealtime,
) {
    /** The one that has to be copied before it can play. */
    var fetched: Place.OnNetwork? by mutableStateOf(null)
        private set

    /** For the videos of the phone. Without [handOver] they need a copy. */
    val road = PhoneRoad(source, copies, canStream = handOver != null, now)

    /** The videos that could be opened the last time. None until the first time. */
    @Volatile
    private var here: Set<Place.OnNetwork> = emptySet()
        set(value) {
            field = value
            uncopied = uncopied intersect value
            road.forgetAllBut(value)
        }

    /** Those that find no room for a copy, and play as they come. Their start is in memory first. */
    @Volatile
    private var uncopied: Set<Place.OnNetwork> = emptySet()

    /** Not on their device any more, or too large. Asking again and again would only keep its disk awake. */
    @Volatile
    private var gone: Set<Place.OnNetwork> = emptySet()

    @Volatile
    private var askedAt: Long? = null

    @Volatile
    private var isAsking = false

    /** Asks no computer, so it is quick. */
    fun isHere(video: Place.OnNetwork): Boolean = copies.has(video.name) || (handOver != null && video in here)

    /**
     * Whether its device gives it, and it should still have a copy on this TV before it plays, or at least its start in
     * memory. Straight from a phone, a video in 4K froze up to 7 times a second (the owner's TV, 2026-12-31).
     */
    fun waitsForCopy(clip: Clip): Boolean {
        val video = clip.place as? Place.OnNetwork ?: return false
        return handOver != null && video in here && video !in uncopied && !copies.has(video.name)
    }

    /** Copies those of [clips] that wait for it, one after the other. The copies of the others stay. Very slow. */
    fun fetchFor(clips: List<Clip>) {
        val stay = clips.mapNotNull { it.place as? Place.OnNetwork }.names
        for (video in clips.filter(::isFetchDue).map { it.place as Place.OnNetwork }) {
            fetch(video, stay) { if (video !is Place.OnPhone || road.isFastFor(video)) fill(video) }
        }
    }

    /** Then it plays from the first picture on, although it is too large for a copy. */
    private fun fill(video: Place.OnNetwork) {
        val began = now()
        val isFull = copies.uncopied.fill(video.name, FILL_MILLIS) { source.open(video) }
        Log.i("Loopivy", "Read the start of a video in ${now() - began} ms, all of it: $isFull")
        uncopied += video
    }

    /** Whether one of [videos] is away, and it is time to [ask] again. */
    fun isDue(videos: List<Place.OnNetwork>): Boolean {
        val last = askedAt ?: return videos.isNotEmpty()
        return !isAsking && now() - last >= ASK_AGAIN_MILLIS && videos.any { it !in gone && !isHere(it) }
    }

    /** Tries to open every video that [isAsked], and drops what is left of all others than [videos]. Slow. */
    @Synchronized
    fun ask(videos: List<Place.OnNetwork>, isAsked: (Place.OnNetwork) -> Boolean = { true }) {
        isAsking = true
        askedAt = now()
        try {
            tidy(videos)
            gone = gone.filterNot(isAsked).toSet()
            val answering = videos.filter(isAsked).groupBy { it.host }.values.flatMap(::answering)
            here = here.filterNot(isAsked).toSet() + answering
            if (handOver == null) here.filterNot(::isHere).forEach { fetch(it, videos.names) { gone += it } }
        } finally {
            askedAt = now()
            isAsking = false
        }
    }

    private fun fetch(video: Place.OnNetwork, stay: Set<String>, onNoRoom: () -> Unit) {
        fetched = video
        val began = now()
        try {
            if (copies.fetch(video.name, stay) { source.open(video) }) {
                // For a report about a wallpaper that comes late. Which video it is stays private.
                Log.i("Loopivy", "Copied ${fileOf(video)?.length()} bytes in ${now() - began} ms")
            } else {
                onNoRoom()
            }
        } catch (e: IOException) {
            lose(video, e)
        } finally {
            fetched = null
        }
    }

    /** The ones that can be opened, of [videos] on one device. After no answer, it is not asked for the others. */
    private fun answering(videos: List<Place.OnNetwork>): List<Place.OnNetwork> {
        var isAway = false
        return videos.filter { video ->
            !isAway && try {
                source.find(video).use { copies.dropUnless(video.name, it) }
                true
            } catch (e: ShareException) {
                Log.i("Loopivy", "A video on the network is away: ${e.problem}")
                if (e.problem == ShareProblem.GONE) gone += video else isAway = true
                false
            }
        }
    }

    /**
     * From the TV when it has a copy, and otherwise from the computer, with a copy for the next time. Null when the
     * computer does not give it. [onLost] when that happens later, while the video plays. Slow.
     */
    fun open(video: Place.OnNetwork, onLost: () -> Unit): ParcelFileDescriptor? = try {
        val copy = fileOf(video)
        // For a report about a wallpaper that stops. Which video it is stays private.
        Log.i("Loopivy", "Projectivy opens ${if (copy == null) "a video on the network" else "the copy of one"}")
        if (copy != null) {
            ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY)
        } else {
            handOver?.give(copies.open(video.name) { source.open(video) }) {
                lose(video, it)
                onLost()
            }
        }
    } catch (e: IOException) {
        lose(video, e)
        null
    }

    private fun lose(video: Place.OnNetwork, problem: IOException) {
        Log.w("Loopivy", problem)
        if (problem is ShareException && problem.problem == ShareProblem.GONE) {
            here -= video
            gone += video
        } else {
            here = here.filterNot { it.host == video.host }.toSet()
            askedAt = now()
        }
    }

    /**
     * @throws TooSlowException when the Wi-Fi is too slow for a video of the phone.
     * @throws IOException when this TV cannot play it as it is, or the computer went away. Slow.
     */
    fun check(video: Place.OnNetwork) {
        source.check(video) { if (handOver == null && !copies.fits(it)) throw NoRoomException() }
        if (video is Place.OnPhone) road.check(video)
        here += video
    }
}

/** Whether [FarVideos.fetchFor] can help [clip] now. */
fun FarVideos.isFetchDue(clip: Clip): Boolean = waitsForCopy(clip) && !road.wasTooSlowFor(clip.place)

/** Only [videos] can still have a copy on the TV. */
fun FarVideos.tidy(videos: List<Place.OnNetwork>) = copies.keepOnly(videos.names)

/** The copy of it on this TV, or null. */
fun FarVideos.fileOf(video: Place.OnNetwork): File? = copies.fileOf(video.name)

/** Null for one that is away. Slow. */
fun FarVideos.pictureOf(video: Place.OnNetwork, size: PictureSize): Bitmap? =
    if (isHere(video)) source.pictureOf(video, size) else null

private val List<Place.OnNetwork>.names get() = map { it.name }.toSet()

private val Place.OnNetwork.name
    get() = when (this) {
        is Place.OnComputer -> "$address/$path"
        is Place.OnPhone -> "phone:$phone/$video"
    }
