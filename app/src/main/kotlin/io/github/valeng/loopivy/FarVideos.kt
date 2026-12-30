package io.github.valeng.loopivy

import android.graphics.Bitmap
import android.media.MediaDataSource
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.media.PictureSize
import io.github.valeng.loopivy.media.pictureOf
import io.github.valeng.loopivy.shares.ShareException
import io.github.valeng.loopivy.shares.ShareProblem
import io.github.valeng.loopivy.shares.SharedFile
import io.github.valeng.loopivy.shares.SteadyFile
import java.io.File
import java.io.IOException

/** Before a computer that was away is asked again. Each time can take seconds, and wake up a disk that sleeps. */
private const val ASK_AGAIN_MILLIS = 60_000L

/** Hands a video to Projectivy, which then reads it through Loopivy. */
fun interface HandOver {
    /** Closes [video] at the end. [onLost] when it cannot be read any more. */
    fun give(video: SharedFile, onLost: (IOException) -> Unit): ParcelFileDescriptor
}

/** The videos that stay on a computer on the home network. Loopivy only reads them. */
class FarVideos(
    private val computers: Computers,
    private val verify: (MediaDataSource) -> Unit,
    private val handOver: HandOver,
    private val now: () -> Long = SystemClock::elapsedRealtime,
) {
    private val opened = mutableMapOf<String, OpenedAs>()

    /** The videos that could be opened the last time. None until the first time. */
    @Volatile
    private var here: Set<Place.OnComputer> = emptySet()

    /** The ones that are no longer on their computer. Looking for them again and again would keep its disk awake. */
    @Volatile
    private var gone: Set<Place.OnComputer> = emptySet()

    @Volatile
    private var askedAt: Long? = null

    /** From memory, so it is quick. */
    fun isHere(video: Place.OnComputer): Boolean = video in here

    /** Whether one of [videos] is away, and it is time to [ask] again. */
    fun isDue(videos: List<Place.OnComputer>): Boolean {
        val isOver = askedAt?.let { now() - it >= ASK_AGAIN_MILLIS } ?: true
        return isOver && !(here + gone).containsAll(videos)
    }

    /** Tries to open every video. Slow. */
    @Synchronized
    fun ask(videos: List<Place.OnComputer>) {
        askedAt = now()
        gone = emptySet()
        here = videos.groupBy { it.address }.values.flatMap(::answering).toSet()
        askedAt = now()
    }

    /** The ones that can be opened, of [videos] on one computer. After no answer, it is not asked for the others. */
    private fun answering(videos: List<Place.OnComputer>): List<Place.OnComputer> {
        var isAway = false
        return videos.filter { video ->
            !isAway && try {
                videoAt(video).close()
                true
            } catch (e: ShareException) {
                Log.i("Loopivy", "A video on a computer is away: ${e.problem}")
                if (e.problem == ShareProblem.GONE) gone += video else isAway = true
                false
            }
        }
    }

    /** Null when the computer does not give it. [onLost] when that happens later, while the video plays. Slow. */
    fun open(video: Place.OnComputer, onLost: () -> Unit): ParcelFileDescriptor? = try {
        handOver.give(SteadyFile { videoAt(video) }) {
            lose(video, it)
            onLost()
        }
    } catch (e: IOException) {
        lose(video, e)
        null
    }

    private fun lose(video: Place.OnComputer, problem: IOException) {
        Log.w("Loopivy", problem)
        if (problem is ShareException && problem.problem == ShareProblem.GONE) {
            here -= video
            gone += video
        } else {
            here = here.filterNot { it.address == video.address }.toSet()
            askedAt = now()
        }
    }

    /** @throws IOException when this TV cannot play it as it is, or the computer went away. Slow. */
    fun check(video: Place.OnComputer) = SteadyFile { videoAt(video) }.use {
        val far = FarVideo(it)
        try {
            verify(far)
        } catch (e: IOException) {
            throw far.trouble ?: e
        }
        here += video
    }

    /** Null for one that is away. Slow. */
    fun pictureOf(video: Place.OnComputer, size: PictureSize): Bitmap? = try {
        if (isHere(video)) SteadyFile { videoAt(video) }.use { pictureOf(FarVideo(it), size) } else null
    } catch (e: IOException) {
        Log.w("Loopivy", e)
        null
    }

    private fun videoAt(place: Place.OnComputer): SharedFile =
        (at(place.address) ?: throw ShareException(ShareProblem.SIGN_IN_NEEDED)).open(File(place.path))

    /** Null for one that the user has forgotten. Each stays open, until the user signs in there again. */
    private fun at(address: String): OpenComputer? = synchronized(opened) {
        val signIn = computers.lockedSignInFor(address)
        val before = opened[address]
        when {
            signIn == null -> null.also { opened.remove(address) }
            before?.signIn == signIn -> before.computer
            else -> OpenComputer(address, typed = null, computers).also { opened[address] = OpenedAs(signIn, it) }
        }
    }
}

private class OpenedAs(val signIn: String, val computer: OpenComputer)
