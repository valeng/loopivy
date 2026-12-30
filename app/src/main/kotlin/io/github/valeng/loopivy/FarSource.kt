package io.github.valeng.loopivy

import android.graphics.Bitmap
import android.media.MediaDataSource
import android.util.Log
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.media.Change
import io.github.valeng.loopivy.media.PictureSize
import io.github.valeng.loopivy.media.changesForSpeed
import io.github.valeng.loopivy.media.pictureOf
import io.github.valeng.loopivy.shares.ShareException
import io.github.valeng.loopivy.shares.ShareProblem
import io.github.valeng.loopivy.shares.SharedFile
import io.github.valeng.loopivy.shares.SteadyFile
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Reads videos on computers, with the sign-ins that the TV remembers. Everything here is slow. */
class FarSource(
    private val computers: Computers,
    private val verify: (MediaDataSource) -> Unit,
    private val changesFor: (MediaDataSource) -> List<Change> = ::changesForSpeed,
) {
    private val opened = mutableMapOf<String, OpenedAs>()

    /** By the video, its size and its date there. A player can open the same one every few seconds. */
    private val changes = ConcurrentHashMap<Triple<Place.OnComputer, Long, Long>, List<Change>>()

    /** For a player. When this TV would refuse the video as it is, it gets what has to change on its way. */
    fun open(video: Place.OnComputer): SharedFile {
        val file = asItIs(video)
        return try {
            val seen = Triple(video, file.sizeBytes, file.changedAtMillis)
            val needed = changes.getOrPut(seen) { file.watched(changesFor) }
            if (needed.isEmpty()) file else ChangedFile(file, needed)
        } catch (e: IOException) {
            file.close()
            throw e
        }
    }

    private fun asItIs(video: Place.OnComputer) = SteadyFile { find(video) }

    /** Only to see whether it is there. */
    fun find(video: Place.OnComputer): SharedFile =
        (at(video.address) ?: throw ShareException(ShareProblem.SIGN_IN_NEEDED)).open(File(video.path))

    /**
     * [checkSize] comes first, and gets the size in bytes.
     *
     * @throws IOException when this TV cannot play it as it is, or the computer went away.
     */
    fun check(video: Place.OnComputer, checkSize: (Long) -> Unit) = asItIs(video).use {
        checkSize(it.sizeBytes)
        it.watched(verify)
    }

    /** Null when there is none to get. */
    fun pictureOf(video: Place.OnComputer, size: PictureSize): Bitmap? = try {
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
private fun <T> SharedFile.watched(look: (MediaDataSource) -> T): T {
    val video = FarVideo(this)
    val result = runCatching { look(video) }
    video.trouble?.let { throw it }
    return result.getOrThrow()
}

private class OpenedAs(val signIn: String, val computer: OpenComputer)
