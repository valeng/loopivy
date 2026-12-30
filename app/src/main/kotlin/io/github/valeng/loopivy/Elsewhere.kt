package io.github.valeng.loopivy

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeng.loopivy.companion.ClipSpot
import io.github.valeng.loopivy.companion.ExplainedException
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.DriveVideo
import io.github.valeng.loopivy.core.Library
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.core.link
import io.github.valeng.loopivy.media.ClipCannotPlayException
import io.github.valeng.loopivy.media.ClipProblem
import io.github.valeng.loopivy.media.hdrOfScreen
import io.github.valeng.loopivy.media.requirePlayableAsIs
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.concurrent.thread

/** The videos that stay on a USB drive: where they are, and which of them are not here now. Only reads the drives. */
class Elsewhere(private val findDrives: () -> Drives, val verify: (File) -> Unit) {
    constructor(context: Context) : this(context::findDrives, { requirePlayableAsIs(it, hdrOfScreen(context)) })

    /** The clips that cannot play, as of the last look. */
    var away: Set<String> by mutableStateOf(emptySet())
        private set

    /** The clips whose drive is here, but not their video. Also right after Android has found a drive. */
    @Volatile
    var unreadable: Set<String> = emptySet()
        private set

    private var hasLooked = false

    /** Asks Android and reads no drive, so it is quick. True when it brings news. */
    @Synchronized
    fun look(library: Library): Boolean {
        val linked = library.clips - library.storedClips.toSet()
        if (linked.isEmpty()) return false
        val drives = findDrives()
        val now = linked.filter { it.id in unreadable || drives.find(it) == null }.map(Clip::id).toSet()
        val isNews = !hasLooked || now != away
        hasLooked = true
        away = now
        return isNews
    }

    /** Tries to open every video, so it can take a while. True when it brings news. */
    fun read(library: Library): Boolean {
        val drives = findDrives()
        unreadable = library.clips.filter { clip -> drives.find(clip)?.opens() == false }.map(Clip::id).toSet()
        return look(library)
    }

    /** Null when the video cannot be read. The next [look] knows that too. */
    fun open(clip: Clip): File? {
        val video = fileOf(clip)
        if (video?.opens() == true) return video
        unreadable += clip.id
        return null
    }

    /** Null while its drive is away. */
    fun fileOf(clip: Clip): File? = findDrives().find(clip)

    /** Null when [file] is on no drive. */
    fun placeOf(file: File): Place? = findDrives().readable.find { file.startsWith(it.root) }
        ?.let { Place.OnDrive(it.root.name, file.relativeTo(it.root).invariantSeparatorsPath) }
}

fun Elsewhere.spotOf(clip: Clip): ClipSpot = when {
    clip.place == null -> ClipSpot.TV
    clip.id in away -> ClipSpot.AWAY
    else -> ClipSpot.DRIVE
}

/** Android names the root of a drive after the number that the drive got when it was formatted. */
private fun Drives.find(clip: Clip): File? = when (val place = clip.place) {
    is Place.OnDrive -> readable.find { it.root.name == place.drive }?.let { File(it.root, place.path) }
    null -> null
}

/** Android can list a video that it does not let us open yet. */
private fun File.opens() = try {
    inputStream().close()
    true
} catch (_: IOException) {
    false
}

private class OnlyCopyException(cause: IOException) :
    ExplainedException(R.string.drive_only_copy, "The video would have to be changed", cause)

/** Adds a clip whose video stays on its drive. Reads the drive, so not from the main thread. */
fun Clips.link(video: DriveVideo): Clip {
    val place = elsewhere.placeOf(video.file) ?: throw FileNotFoundException("The drive of the video is gone")
    try {
        elsewhere.verify(video.file)
    } catch (e: ClipCannotPlayException) {
        throw if (e.problem == ClipProblem.NoVideo) e else OnlyCopyException(e)
    }
    return change { link(video.name, video.sizeBytes, place) }
}

/** After a drive came or went, and when Loopivy opens. Reads the drives, so not from the main thread. */
fun Clips.look() {
    // First what is quick, because a drive can take seconds to start.
    if (elsewhere.look(library)) change {}
    if (elsewhere.read(library)) change {}
}

/** Projectivy opens the video of a clip that is not stored on the TV. When that fails, it soon gets another clip. */
fun Clips.open(clipId: String): File? {
    val clip = library.clips.find { it.id == clipId && it.place != null } ?: return null
    return elsewhere.open(clip) ?: null.also { change {} }
}

/** Right after a drive is plugged in, Android first has to find its videos. So Loopivy tries again now and then. */
internal fun Clips.lookForUnreadable() {
    if (elsewhere.unreadable.isNotEmpty()) thread(name = "elsewhere") { if (elsewhere.read(library)) change {} }
}
