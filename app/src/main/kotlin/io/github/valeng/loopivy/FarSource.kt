package io.github.valeng.loopivy

import android.graphics.Bitmap
import android.media.MediaDataSource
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

/** Reads videos on computers, with the sign-ins that the TV remembers. Everything here is slow. */
class FarSource(private val computers: Computers, private val verify: (MediaDataSource) -> Unit) {
    private val opened = mutableMapOf<String, OpenedAs>()

    /** For a player. */
    fun open(video: Place.OnComputer): SharedFile = SteadyFile { find(video) }

    /** Only to see whether it is there. */
    fun find(video: Place.OnComputer): SharedFile =
        (at(video.address) ?: throw ShareException(ShareProblem.SIGN_IN_NEEDED)).open(File(video.path))

    /**
     * [checkSize] comes first, and gets the size in bytes.
     *
     * @throws IOException when this TV cannot play it as it is, or the computer went away.
     */
    fun check(video: Place.OnComputer, checkSize: (Long) -> Unit) = open(video).use {
        checkSize(it.sizeBytes)
        val far = FarVideo(it)
        try {
            verify(far)
        } catch (e: IOException) {
            throw far.trouble ?: e
        }
    }

    /** Null when there is none to get. */
    fun pictureOf(video: Place.OnComputer, size: PictureSize): Bitmap? = try {
        open(video).use { pictureOf(FarVideo(it), size) }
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

private class OpenedAs(val signIn: String, val computer: OpenComputer)
