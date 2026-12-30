package io.github.valeng.loopivy

import android.content.Context
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.DriveVideo
import io.github.valeng.loopivy.core.OwnFolder
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.media.ClipProblem
import java.io.File
import java.io.IOException

/** What a drive with FAT32 can hold in one file. On the others too: a loop never gets that large. */
private const val LARGEST_BYTES = (4L shl 30) - 1

/**
 * The folder of its own that Android gives Loopivy on each USB drive. Loopivy writes nowhere else on a drive. It takes
 * no permission, on any Android, and when Loopivy is removed, Android deletes the folder.
 */
class OwnFolders(private val path: String, private val make: () -> List<File>) {
    constructor(context: Context) : this(
        "Android/data/${context.packageName}",
        { context.getExternalFilesDirs(null).filterNotNull() },
    )

    /** Whether Loopivy made the video at [place]. */
    operator fun contains(place: Place?): Boolean = place is Place.OnDrive && place.path.startsWith("$path/")

    /** The one on the drive at [root]. Only after a press, because Android makes the folder now. */
    fun on(root: File): OwnFolder {
        val folder = make().find { it.startsWith(File(root, path)) }
            ?: throw IOException("Android gives Loopivy no folder on $root")
        return OwnFolder(root, folder.relativeTo(root).invariantSeparatorsPath)
    }
}

/** This TV cannot play the video from its drive as it is, but Loopivy can put a version there that plays. */
class DriveRescueException(val rescue: Rescue.OnDrive, val problem: ClipProblem, cause: IOException) :
    IOException("Refused, but a version of it can play from the drive: $problem", cause)

/** The offer to make a version of [video] that plays. When there is none, the [refusal]. Slow. */
internal fun Clips.offerFor(video: DriveVideo, refusal: OnlyCopyException): IOException {
    val versions = findPlayable(video.file).filter { it.sizeBytes <= LARGEST_BYTES }
    return if (versions.isEmpty()) {
        refusal
    } else {
        DriveRescueException(Rescue.OnDrive(video, versions), refusal.problem, refusal)
    }
}

/** The version that Loopivy made of a video on a drive goes too, if the drive is here. The video itself stays. */
internal fun Clips.deleteVersions(gone: List<Clip>) =
    gone.filter { it.place in elsewhere.own }.forEach { elsewhere.fileOf(it)?.delete() }
