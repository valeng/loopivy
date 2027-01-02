package io.github.valeng.loopivy

import android.graphics.Bitmap
import android.media.MediaDataSource
import android.util.Log
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.media.PictureSize
import io.github.valeng.loopivy.media.Stream
import io.github.valeng.loopivy.media.Target
import io.github.valeng.loopivy.media.pictureOf
import io.github.valeng.loopivy.media.streamOf
import io.github.valeng.loopivy.media.targetFor
import io.github.valeng.loopivy.shares.ShareException
import io.github.valeng.loopivy.shares.ShareProblem
import io.github.valeng.loopivy.shares.SharedFile
import io.github.valeng.loopivy.shares.SteadyFile
import io.github.valeng.loopivy.shares.measureSpeed
import java.io.File
import java.io.IOException

/** Reads videos on computers, with the sign-ins that the TV remembers, and on the [phone]. Everything here is slow. */
class FarSource(
    private val computers: Computers,
    private val verify: (MediaDataSource) -> Unit,
    private val corrections: Corrections = Corrections(),
    val phone: LoopPhone? = null,
    private val findInstead: (MediaDataSource, (Stream) -> Boolean) -> Target? = ::targetFor,
    private val findStream: (MediaDataSource) -> Stream? = ::streamOf,
    private val measure: (SharedFile) -> Long = SharedFile::measureSpeed,
) {
    private val opened = mutableMapOf<String, OpenedAs>()

    /** For a player. When this TV would refuse the video as it is, it gets what has to change on its way. */
    fun open(video: Place.OnNetwork): SharedFile {
        val file = asItIs(video)
        val needed = corrections.of(video, file)
        return if (needed.isEmpty()) file else ChangedFile(file, needed)
    }

    private fun asItIs(video: Place.OnNetwork) = SteadyFile { find(video) }

    /** Only to see whether it is there. */
    fun find(video: Place.OnNetwork): SharedFile = when (video) {
        is Place.OnComputer ->
            (at(video.address) ?: throw ShareException(ShareProblem.SIGN_IN_NEEDED)).open(File(video.path))
        is Place.OnPhone -> (phone ?: throw ShareException(ShareProblem.NO_ANSWER)).find(video)
    }

    /**
     * [checkSize] comes first, and gets the size in bytes.
     *
     * @throws IOException when this TV cannot play it as it is, or the computer went away.
     */
    fun check(video: Place.OnNetwork, checkSize: (Long) -> Unit) = asItIs(video).use {
        checkSize(it.sizeBytes)
        it.watched(verify)
    }

    /** What the phone could make of [video], for this TV to play, and that [arrives]. Null when nothing helps. */
    fun insteadOf(video: Place.OnPhone, arrives: (Stream) -> Boolean): Target? =
        asItIs(video).use { file -> file.watched { findInstead(it, arrives) } }

    /** What [video] asks of the network. Null when it does not say how long it lasts. */
    fun streamOf(video: Place.OnNetwork): Stream? = asItIs(video).use { it.watched(findStream) }

    /** How many bits of [video] arrive per second. */
    fun speedOf(video: Place.OnNetwork): Long = asItIs(video).use(measure)

    /** Null when there is none to get. */
    fun pictureOf(video: Place.OnNetwork, size: PictureSize): Bitmap? = try {
        asItIs(video).use { pictureOf(FarVideo(it), size) }
    } catch (e: IOException) {
        Log.w("Loopivy", e)
        null
    }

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

/** A computer that went away meanwhile says nothing about the video, whatever [look] says then. */
internal fun <T> SharedFile.watched(look: (MediaDataSource) -> T): T {
    val video = FarVideo(this)
    val result = runCatching { look(video) }
    video.trouble?.let { throw it }
    return result.getOrThrow()
}

private class OpenedAs(val signIn: String, val computer: OpenComputer)
