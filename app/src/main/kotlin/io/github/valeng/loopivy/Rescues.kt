package io.github.valeng.loopivy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.RefusedVideo
import io.github.valeng.loopivy.core.WaitingRoom
import io.github.valeng.loopivy.media.ClipCannotPlayException
import io.github.valeng.loopivy.media.ClipProblem
import io.github.valeng.loopivy.media.Shrink
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread

/** A [video] that this TV refused, and the [versions] of it that would play. The larger one comes last. */
class Rescue(val video: RefusedVideo, val versions: List<Shrink>)

/** The video was refused, and waits as a [Rescue]. */
class RescueException(val problem: ClipProblem, cause: Throwable) :
    IOException("Refused, but it can be made to play: $problem", cause)

/** What this TV refused and could play after all, while the user decides. */
class Rescues(
    private val room: WaitingRoom,
    private val verify: (File) -> Unit,
    private val findPlayable: (File) -> List<Shrink>,
) {
    /** The oldest first. */
    var waiting: List<Rescue> by mutableStateOf(emptyList())
        private set

    /** @throws IOException when the video is refused. If there is a version that plays, the video waits. */
    fun verifyOrKeep(name: String, file: File) = try {
        verify(file)
    } catch (e: ClipCannotPlayException) {
        val video = room.add(name, file)
        val versions = findPlayable(video.file)
        if (versions.isEmpty()) {
            room.drop(video)
            throw e
        }
        update(Rescue(video, versions))
        throw RescueException(e.problem, e)
    }

    /** Shows only the ones that are still there. */
    @Synchronized
    fun update(added: Rescue? = null) {
        waiting = (waiting + listOfNotNull(added)).filter { it.video in room.videos }
    }

    /** The videos go, and with them the chance to make versions that play. */
    fun drop(unwanted: List<Rescue>) {
        unwanted.forEach { room.drop(it.video) }
        update()
    }

    /** For the main thread, also when the screen is gone already. */
    fun dropLater(unwanted: List<Rescue>) {
        thread(name = "drop-refused") { drop(unwanted) }
    }
}

/** Adds one of the versions that play, and drops the video. */
fun Clips.rescue(rescue: Rescue, version: Shrink, onProgress: (Int) -> Unit): Clip =
    make(rescue.video.name, version, onProgress).also { rescues.drop(listOf(rescue)) }
