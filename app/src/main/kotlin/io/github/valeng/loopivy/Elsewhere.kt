package io.github.valeng.loopivy

import android.content.Context
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeng.loopivy.companion.ClipSpot
import io.github.valeng.loopivy.companion.ExplainedException
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.DriveVideo
import io.github.valeng.loopivy.core.Library
import io.github.valeng.loopivy.core.OwnFolder
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.core.link
import io.github.valeng.loopivy.media.ClipCannotPlayException
import io.github.valeng.loopivy.media.ClipProblem
import io.github.valeng.loopivy.media.PictureSize
import io.github.valeng.loopivy.media.hdrOfScreen
import io.github.valeng.loopivy.media.pictureOf
import io.github.valeng.loopivy.media.requirePlayableInPlace
import io.github.valeng.loopivy.shares.SharedFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The videos that stay on a USB drive or, in [far], on a computer or the phone: where they are, and which of them are
 * not here now. Only reads there. What Loopivy makes on a drive goes into the folders of its [own].
 */
class Elsewhere(
    private val findDrives: () -> Drives,
    val own: OwnFolders,
    val far: FarVideos? = null,
    private val handOver: HandOver? = null,
    private val corrections: Corrections = Corrections(),
    val verify: (File) -> Unit,
) {
    constructor(context: Context, far: FarVideos? = null, handOver: HandOver? = null) : this(
        context::findDrives,
        OwnFolders(context),
        far,
        handOver,
        verify = { requirePlayableInPlace(it, hdrOfScreen(context), isCorrected = handOver != null) },
    )

    /** The clips that cannot play, as of the last look. */
    var away: Set<String> by mutableStateOf(emptySet())
        private set

    /** The clips whose video is on its way to a copy on this TV, or will be. Until then something else plays. */
    var waiting: Set<String> by mutableStateOf(emptySet())
        private set

    /** The clips whose drive is here, but not their video. Also right after Android has found a drive. */
    @Volatile
    var unreadable: Set<String> = emptySet()
        private set

    private var hasLooked = false

    /** Asks Android, and reads no drive or computer, so it is quick. True when it brings news. */
    @Synchronized
    fun look(library: Library): Boolean {
        val linked = library.clips - library.storedClips.toSet()
        if (linked.isEmpty()) return false
        val drives = findDrives()
        val now = linked.filterNot { isHere(it, drives) }.map(Clip::id).toSet()
        val nowWaiting = linked.filter { far?.waitsForCopy(it) == true }.map(Clip::id).toSet()
        val isNews = !hasLooked || now != away || nowWaiting != waiting
        hasLooked = true
        away = now
        waiting = nowWaiting
        return isNews
    }

    private fun isHere(clip: Clip, drives: Drives) = when (val place = clip.place) {
        is Place.OnNetwork -> far?.isHere(place) == true
        else -> clip.id !in unreadable && drives.find(clip) != null
    }

    /** Tries to open every video on a drive, so it can take a while. True when it brings news. */
    fun read(library: Library): Boolean {
        val drives = findDrives()
        unreadable = library.clips.filter { clip -> drives.find(clip)?.opens() == false }.map(Clip::id).toSet()
        return look(library)
    }

    /** Only one thread at a time asks the network, one copies from there, and one waits for news from the phone. */
    internal val isAsking = AtomicBoolean()
    internal val isFetching = AtomicBoolean()
    internal val isFollowing = AtomicBoolean()

    /** The same for every video on a computer or the phone that [isAsked], and slower. */
    fun ask(library: Library, isAsked: (Place.OnNetwork) -> Boolean = { true }): Boolean {
        far?.ask(library.farVideos, isAsked)
        return look(library)
    }

    /**
     * Null when the video cannot be read. The next [look] knows that too. [onLost] when it goes away later, while it
     * plays.
     */
    fun open(clip: Clip, onLost: () -> Unit): ParcelFileDescriptor? {
        val place = clip.place
        return if (place is Place.OnNetwork) far?.open(place, onLost) else openOnDrive(clip, onLost)
    }

    private fun openOnDrive(clip: Clip, onLost: () -> Unit): ParcelFileDescriptor? = try {
        val video = fileOf(clip) ?: throw FileNotFoundException("The drive or its video is gone")
        throughLoopivy(clip, video, onLost) ?: ParcelFileDescriptor.open(video, ParcelFileDescriptor.MODE_READ_ONLY)
    } catch (_: IOException) {
        unreadable += clip.id
        null
    }

    /**
     * When something in the video has to change on its way, and for what Loopivy made: from Android 11 on, no other app
     * can read a file in Loopivy's own folder on a drive, not even one that Loopivy has opened for it. Null when
     * Projectivy can read the video itself, and on Android 6 and 7, which have no way through Loopivy.
     */
    private fun throughLoopivy(clip: Clip, video: File, onLost: () -> Unit): ParcelFileDescriptor? {
        val giver = handOver ?: return null
        val file = FileOnDrive(video)
        val needed = corrections.of(checkNotNull(clip.place), file)
        return if (needed.isEmpty() && clip.place !in own) {
            null.also { file.close() }
        } else {
            giver.give(ChangedFile(file, needed)) {
                unreadable += clip.id
                onLost()
            }
        }
    }

    /** Null while its drive is away, and for a video on the network that has no copy on this TV. */
    fun fileOf(clip: Clip): File? {
        val place = clip.place
        return if (place is Place.OnNetwork) far?.fileOf(place) else findDrives().find(clip)
    }

    fun placeOf(file: File): Place =
        rootOf(file).let { Place.OnDrive(it.name, file.relativeTo(it).invariantSeparatorsPath) }

    /** Where Loopivy may write on the drive of [video]. Only after a press. */
    fun ownFolderFor(video: File): OwnFolder = own.on(rootOf(video))

    private fun rootOf(file: File): File = findDrives().readable.find { file.startsWith(it.root) }?.root
        ?: throw FileNotFoundException("The drive of the video is gone")
}

val Library.farVideos: List<Place.OnNetwork> get() = clips.mapNotNull { it.place as? Place.OnNetwork }

fun Elsewhere.spotOf(clip: Clip): ClipSpot = when (clip.place) {
    null -> ClipSpot.TV
    is Place.OnDrive -> if (clip.id in away) ClipSpot.DRIVE_AWAY else ClipSpot.DRIVE
    is Place.OnComputer -> if (clip.id in away) ClipSpot.COMPUTER_AWAY else ClipSpot.COMPUTER
    is Place.OnPhone -> if (clip.id in away) ClipSpot.PHONE_AWAY else ClipSpot.PHONE
}

private class FileOnDrive(file: File) : SharedFile {
    private val video = RandomAccessFile(file, "r")
    override val sizeBytes = video.length()
    override val changedAtMillis = file.lastModified()

    override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
        video.seek(position)
        return video.read(buffer, offset, length)
    }

    override fun close() = video.close()
}

/** Android names the root of a drive after the number that the drive got when it was formatted. */
private fun Drives.find(clip: Clip): File? = when (val place = clip.place) {
    is Place.OnDrive -> readable.find { it.root.name == place.drive }?.let { File(it.root, place.path) }
    else -> null
}

/** Android can list a video that it does not let us open yet. */
private fun File.opens() = try {
    inputStream().close()
    true
} catch (_: IOException) {
    false
}

class OnlyCopyException(@StringRes text: Int, cause: ClipCannotPlayException) :
    ExplainedException(text, "The video would have to be changed", cause) {
    val problem = cause.problem
}

/** Adds a clip whose video stays on its drive. Reads the drive, so not from the main thread. */
fun Clips.link(video: DriveVideo): Clip = try {
    link(video, elsewhere.placeOf(video.file), R.string.drive_only_copy) { elsewhere.verify(video.file) }
} catch (e: OnlyCopyException) {
    throw offerFor(video, e)
}

/** The same for a video that stays on the computer at [address]. */
fun Clips.link(video: DriveVideo, address: String): Clip {
    val far = checkNotNull(elsewhere.far) { "No computers" }
    val place = Place.OnComputer(address, video.file.invariantSeparatorsPath)
    return link(video, place, R.string.computer_only_copy) { far.check(place) }
}

private fun Clips.link(video: DriveVideo, place: Place, @StringRes onlyCopy: Int, check: () -> Unit): Clip {
    try {
        check()
    } catch (e: ClipCannotPlayException) {
        throw if (e.problem == ClipProblem.NoVideo) e else OnlyCopyException(onlyCopy, e)
    }
    return change { link(video.name, video.sizeBytes, place) }
}

/** To recognise the clip by. Null when there is none to get, or its video is away. Slow. */
fun Clips.pictureOf(clip: Clip, size: PictureSize): Bitmap? {
    val file = fileOf(clip) ?: return (clip.place as? Place.OnNetwork)?.let { elsewhere.far?.pictureOf(it, size) }
    return pictureOf(file, size)
}

/** After a drive came or went, and when Loopivy opens. Reads the drives, so not from the main thread. */
fun Clips.look() {
    // First what is quick, because a drive can take seconds to start.
    if (elsewhere.look(library)) change {}
    if (elsewhere.read(library)) change {}
}

/** Projectivy opens the video of a clip that is not stored on the TV. When that fails, it soon gets another clip. */
fun Clips.open(clipId: String): ParcelFileDescriptor? {
    val clip = library.clips.find { it.id == clipId && it.place != null } ?: return null
    return elsewhere.open(clip, onLost = { change {} }) ?: null.also { change {} }
}
