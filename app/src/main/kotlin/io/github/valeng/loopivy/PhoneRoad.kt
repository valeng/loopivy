package io.github.valeng.loopivy

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.media.Stream
import io.github.valeng.loopivy.media.Target
import io.github.valeng.loopivy.shares.SharedFile
import io.github.valeng.loopivy.shares.TemporaryCopies
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.floor

/**
 * So many times faster than the video, the Wi-Fi has to be. At 1.3 times, a simulation of an uneven one still stopped,
 * and some seconds of a video need more than the others.
 */
private const val SPARE = 1.5

/** Long enough for what the phone could make of a video, and for the next videos in its folder. */
private const val VALID_MILLIS = 30_000L

/** Before a wallpaper that it was too slow for gets another try. Each reads some 30 MB, and costs the phone battery. */
private const val TRY_AGAIN_MILLIS = 5 * 60_000L

private const val BITS_PER_MEGABIT = 1_000_000

/** A video would stop again and again. What the Wi-Fi [brings], and what the video [needs], in Mbit/s. */
class TooSlowException private constructor(val brings: Long, val needs: Long) :
    IOException("The Wi-Fi brings $brings Mbit/s, and the video needs $needs") {
    /** Both in bits per second. Rounded so that they never look the same. */
    constructor(speed: Double, needed: Double) :
        this(floor(speed / BITS_PER_MEGABIT).toLong(), ceil(needed / BITS_PER_MEGABIT).toLong())
}

/** Bits per second. */
private val Stream.needed get() = bitsPerSecond * SPARE

/**
 * Whether the videos of the phone arrive in time. One that has room for a copy always does, because another clip plays
 * until the copy is there. Any other [canStream] only on a Wi-Fi that is fast enough. Everything here is slow.
 */
class PhoneRoad(
    private val source: FarSource,
    private val copies: TemporaryCopies,
    private val canStream: Boolean,
    private val now: () -> Long,
) {
    /** The wallpapers that the Wi-Fi was too slow for, and when. Another clip plays as long as there is one. */
    var slow: Map<Place, Long> by mutableStateOf(emptyMap())
        private set

    /** When, and how many bits per second. */
    private var measured: Pair<Long, Long>? = null

    /** @throws TooSlowException when [video] has no room for a copy, and the Wi-Fi is too slow for it. */
    fun check(video: Place.OnPhone) {
        if (source.find(video).use(SharedFile::sizeBytes) > copies.limit) checkSpeed(video)
    }

    /** For a wallpaper without a copy. One that the Wi-Fi is too slow for is among the [slow] ones then. */
    fun isFastFor(video: Place.OnPhone): Boolean = try {
        checkSpeed(video)
        slow -= video
        true
    } catch (e: TooSlowException) {
        Log.i("Loopivy", "Another clip plays: ${e.message}")
        slow += video to now()
        false
    }

    /** Whether that was only a short time ago. */
    fun wasTooSlowFor(video: Place?): Boolean = slow[video]?.let { now() - it < TRY_AGAIN_MILLIS } == true

    /** Only the ones that are [here] stay among the [slow] ones. */
    fun forgetAllBut(here: Set<Place>) {
        slow = slow.filterKeys { it in here }
    }

    private fun checkSpeed(video: Place.OnPhone) {
        val needed = source.streamOf(video)?.needed ?: return
        val speed = speedOf(video)
        if (speed < needed) throw TooSlowException(speed.toDouble(), needed)
    }

    /** What the phone could make of [video], for this TV to play. Null when nothing helps. */
    fun insteadOf(video: Place.OnPhone): Target? = source.insteadOf(video) {
        it.sizeBytes <= copies.limit || (canStream && speedOf(video) >= it.needed)
    }

    /** One at a time, because two would share the Wi-Fi. */
    @Synchronized
    private fun speedOf(video: Place.OnPhone): Long {
        measured?.let { (at, speed) -> if (now() - at < VALID_MILLIS) return speed }
        return source.speedOf(video).also {
            measured = now() to it
            Log.i("Loopivy", "The phone gives ${it / BITS_PER_MEGABIT} Mbit/s")
        }
    }
}
