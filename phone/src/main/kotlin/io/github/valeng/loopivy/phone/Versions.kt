package io.github.valeng.loopivy.phone

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeng.loopivy.phonelink.Report
import io.github.valeng.loopivy.phonelink.Wish
import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable

/** So that the phone itself still has room to work. */
private const val RESERVE_BYTES = 500_000_000L

private const val UNFINISHED = "making.part"

/** Also counts those that ended with the app, so that a video which brings it down does not do so forever. */
private const val MOST_TRIES = 3

/** What the TV would play instead of a video that it refuses. Once this phone has made it, it is in [file]. */
@Serializable
data class PlayableVersion(
    val wish: Wish,
    val file: String? = null,
    val sizeBytes: Long = 0,
    val tries: Int = 0,
    /** Why the TV wants it, in words for the user. Null when an older app has made it. */
    val reason: String? = null,
) {
    /** The same, as if this phone had never tried to make it. */
    internal fun unmade() = copy(file = null, sizeBytes = 0, tries = 0)

    /** Whether this phone has not made it yet, and can still try. */
    val isWanted: Boolean get() = file == null && tries < MOST_TRIES
}

/** The version that is being made now, for the video with this [id]. */
data class Progress(val id: String, val percent: Int)

/** The versions that the TV plays, of videos that it refuses. They are in a [folder] of the app. For any thread. */
class Versions(
    private val folder: File,
    private val choices: Choices,
    private val freeBytes: () -> Long = folder::getUsableSpace,
) {
    var progress: Progress? by mutableStateOf(null)
        internal set

    /** How much more free storage a version needs before this phone can make it, by the id of its video. */
    var missingBytes: Map<String, Long> by mutableStateOf(emptyMap())
        private set

    /** Null when there is none of the [video] as it is now. */
    fun fileOf(video: SharedVideo): File? {
        val name = choices.memory.versions[video.id]?.file
        return if (name == video.versionName) File(folder, name).takeIf(File::exists) else null
    }

    /** Whether the TV has the clip, and would only show black, because its version is not here. */
    fun isMissing(video: SharedVideo): Boolean = choices.memory.run {
        video.id in versions && video.id in report.taken && fileOf(video) == null
    }

    /** Whether there is room for [neededBytes] more. */
    internal fun hasRoomFor(video: SharedVideo, neededBytes: Long): Boolean {
        val missing = neededBytes + RESERVE_BYTES - folder.apply(File::mkdirs).let { freeBytes() }
        missingBytes = if (missing > 0) missingBytes + (video.id to missing) else missingBytes - video.id
        return missing <= 0
    }

    /** Where to make the next one. Only one is made at a time. */
    internal val unfinished: File get() = File(folder.apply(File::mkdirs), UNFINISHED)

    /** The [unfinished] one is complete. */
    @Synchronized
    internal fun keep(video: SharedVideo) {
        val file = File(folder, video.versionName)
        if (!unfinished.renameTo(file)) throw IOException("Could not move $unfinished to $file")
        val sizeBytes = file.length()
        choices.change {
            with(video.id) { it.copy(file = file.name, sizeBytes = sizeBytes, tries = 0) }.withoutRefusal(video.id)
        }
    }

    /** Counts [more] tries to make the version of the [video]. */
    internal fun countTry(video: SharedVideo, more: Int) =
        choices.change { with(video.id) { it.copy(tries = it.tries + more) } }

    /** Only versions of videos that are [shown] stay. What cannot be read now may come back. */
    @Synchronized
    internal fun tidy(shown: List<SharedChoice>) {
        val now = shown.flatMap { it.videos.orEmpty() }.associateBy(SharedVideo::id)
        val unreadable = shown.filter { it.videos == null }.map { it.choice.id }
        val lost = choices.memory.versions.filter { (id, version) ->
            version.file != null && now[id]?.let(::fileOf) == null && unreadable.none(id::isFrom)
        }
        choices.change { lost.keys.fold(this) { memory, id -> memory.with(id) { it.unmade() } } }
        val kept = choices.memory.versions.values.mapNotNull(PlayableVersion::file)
        val isIdle = progress == null
        folder.listFiles().orEmpty().filter { if (it.name == UNFINISHED) isIdle else it.name !in kept }
            .forEach(File::delete)
    }
}

/** Another one when the video changes. */
private val SharedVideo.versionName get() = "${hashOf(id)}-$sizeBytes-$changedAtMillis.mp4"

/** Changes the version of the video with this [id], if the TV wants one. */
private fun Memory.with(id: String, edit: (PlayableVersion) -> PlayableVersion): Memory {
    val version = versions[id] ?: return this
    return copy(versions = versions + (id to edit(version)))
}

/** The TV has not seen the version yet. */
private fun Memory.withoutRefusal(id: String) = copy(report = report.copy(refused = report.refused - id))

/**
 * The first answer of the TV counts, so that versions do not go in a circle. When it wants nothing instead of one that
 * is made, the user has deleted the clip there, or the TV refuses even that.
 */
internal fun Memory.versionsAfter(report: Report): Map<String, PlayableVersion> {
    val new = report.refused.filterKeys(::isShared).mapNotNull { (id, refusal) ->
        refusal.instead?.let { id to PlayableVersion(it, reason = refusal.reason) }
    }
    return new.toMap() + versions.mapValues { (id, version) ->
        val isUseless = version.file != null && report.refused[id]?.let { it.instead == null } == true
        if (isUseless) version.unmade().copy(tries = MOST_TRIES) else version
    }
}
