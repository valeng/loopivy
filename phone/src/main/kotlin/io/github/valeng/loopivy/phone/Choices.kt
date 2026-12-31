package io.github.valeng.loopivy.phone

import android.util.AtomicFile
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.util.writeText
import io.github.valeng.loopivy.phonelink.Report
import io.github.valeng.loopivy.phonelink.SealKey
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Between the id of a video and how often the user has shared it again. */
private const val AGAIN = '~'

private val json = Json { ignoreUnknownKeys = true }

/** A video, or a folder with all videos in it, that the user shares with the TV. */
@Serializable
data class Choice(val id: String, val uri: String, val name: String, val isFolder: Boolean)

/** What the app remembers. */
@Serializable
data class Memory(
    /** Stays the same for as long as the app is installed. */
    val phone: String = newId(),
    /** Of the TV that is linked. */
    val key: String? = null,
    val isOn: Boolean = false,
    val choices: List<Choice> = emptyList(),
    /** What the user has taken back, until the TV has let go of it. */
    val removed: List<String> = emptyList(),
    /** How often the user has shared a video again, by its first id. */
    val again: Map<String, Int> = emptyMap(),
    /** What became of the videos on the TV, when it asked the last time. */
    val report: Report = Report(),
    /** By the id of the video. */
    val versions: Map<String, PlayableVersion> = emptyMap(),
) {
    /** Another one when the user has changed something, or a version for the TV has come or gone. */
    val version: Int get() = listOf(choices, again, versions.mapValues { it.value.file.orEmpty() }).hashCode()

    /** The id that the TV knows for the video whose id was [first] in the beginning. */
    fun idOf(first: String): String = again[first]?.let { "$first$AGAIN$it" } ?: first
}

private fun newId() = UUID.randomUUID().toString()

/** Whether it, or the folder that it is in, is [id]. */
private fun String.isIn(id: String) = this == id || substringBefore('/') == id

/** The same, also for a video that the user has shared again. */
internal fun String.isFrom(choice: String) = substringBefore(AGAIN).isIn(choice)

/** Remembers what the user shares, with which TV. For any thread. */
class Choices(file: File) {
    private val file = AtomicFile(file)
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()

    var memory: Memory by mutableStateOf(read())
        private set

    init {
        // So that the phone has its id from the start.
        write(memory)
    }

    /** Another TV may play other videos as they are. */
    fun link(key: SealKey) = change {
        val kept = if (key.letters == this.key) versions else emptyMap()
        copy(key = key.letters, isOn = true, report = Report(), versions = kept)
    }

    fun forgetTv() = change { copy(key = null, isOn = false, report = Report(), versions = emptyMap()) }

    fun share(isOn: Boolean) = change { copy(isOn = isOn) }

    /** One that is chosen already comes back to the TV, if the user has deleted it there. */
    fun add(uri: String, name: String, isFolder: Boolean) = change {
        val known = choices.find { it.uri == uri }
            ?: return@change copy(choices = choices + Choice(newId(), uri, name, isFolder))
        val lost = report.refused.filter { (id, refusal) ->
            refusal.instead == null && id.isFrom(known.id)
        }
        lost.keys.fold(this, Memory::shareAgain)
    }

    fun remove(choice: Choice) = change {
        copy(
            choices = choices - choice,
            removed = removed + idOf(choice.id),
            again = again.filterKeys { !it.isIn(choice.id) },
            versions = versions.filterKeys { !it.isFrom(choice.id) },
        )
    }

    /** The TV takes the video with this [id] for a new one. */
    fun shareAgain(id: String) = change { shareAgain(id) }

    /** The TV has told what became of the videos. */
    fun heard(report: Report) = change {
        val known = report.taken + report.refused.keys
        copy(
            report = report,
            removed = removed.filter { gone -> known.any { it.isIn(gone) } },
            versions = versionsAfter(report),
        )
    }

    /** [edit] gets what the app remembers now. */
    internal fun change(edit: Memory.() -> Memory) = lock.withLock {
        val new = memory.edit()
        if (new != memory) {
            write(new)
            memory = new
            changed.signalAll()
        }
    }

    /** Waits until the user has changed something after this [version], but not longer than [millis]. */
    fun awaitChange(version: Int, millis: Long): Int = lock.withLock {
        var left = TimeUnit.MILLISECONDS.toNanos(millis)
        while (memory.version == version && left > 0) left = changed.awaitNanos(left)
        memory.version
    }

    private fun read(): Memory = try {
        json.decodeFromString(file.readFully().decodeToString())
    } catch (_: IOException) {
        Memory() // The first start.
    } catch (e: IllegalArgumentException) {
        Log.w("Loopivy", e)
        Memory()
    }

    private fun write(new: Memory) = try {
        file.writeText(json.encodeToString(new))
    } catch (e: IOException) {
        // On a full phone it lasts until the app ends.
        Log.w("Loopivy", e)
        Unit
    }
}

private fun Memory.shareAgain(id: String): Memory {
    val first = id.substringBefore(AGAIN)
    if (id != idOf(first)) return this
    return copy(
        removed = removed + id,
        again = again + (first to (again[first] ?: 0) + 1),
        versions = versions - id,
    )
}

/** Whether the TV knows a shared video by this [id]. */
internal fun Memory.isShared(id: String) =
    choices.any { id.isFrom(it.id) } && id == idOf(id.substringBefore(AGAIN))
