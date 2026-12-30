package io.github.valeng.loopivy

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeng.loopivy.companion.ClipTarget
import io.github.valeng.loopivy.companion.Trim
import io.github.valeng.loopivy.companion.TrimPoints
import io.github.valeng.loopivy.companion.TvClip
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.ClipDraft
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.Launcher
import io.github.valeng.loopivy.core.Library
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.Moment
import io.github.valeng.loopivy.core.OwnFolder
import io.github.valeng.loopivy.core.Storage
import io.github.valeng.loopivy.core.at
import io.github.valeng.loopivy.core.choose
import io.github.valeng.loopivy.core.createOnDrive
import io.github.valeng.loopivy.core.scheduleAt
import io.github.valeng.loopivy.core.smallNameOf
import io.github.valeng.loopivy.core.whileAway
import io.github.valeng.loopivy.media.ClipCut
import io.github.valeng.loopivy.media.ClipCutException
import io.github.valeng.loopivy.media.Cut
import io.github.valeng.loopivy.media.PictureSize
import io.github.valeng.loopivy.media.Shrink
import io.github.valeng.loopivy.media.bestVideoHere
import io.github.valeng.loopivy.media.canCutExactly
import io.github.valeng.loopivy.media.cutPointsOf
import io.github.valeng.loopivy.media.exactCut
import io.github.valeng.loopivy.media.hdrOfScreen
import io.github.valeng.loopivy.media.makePlayable
import io.github.valeng.loopivy.media.pictureOf
import io.github.valeng.loopivy.media.playWithoutDolbyVision
import io.github.valeng.loopivy.media.playableVersionsOf
import io.github.valeng.loopivy.media.repairSpeed
import io.github.valeng.loopivy.media.shrinkOf
import io.github.valeng.loopivy.provider.PlayingClip
import io.github.valeng.loopivy.shares.ShareException
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Calendar

private const val PERCENT = 100
private const val JPEG_QUALITY = 85

/** The library as the screens see it. Every change shows on screen and reaches Projectivy. */
class Clips(
    private val context: Context,
    private val store: LibraryStore,
    private val verify: (File) -> Unit = { makePlayable(it, hdrOfScreen(context)) },
    private val withoutDolby: (File) -> String? = { playWithoutDolbyVision(it, hdrOfScreen(context)) },
    private val repair: (File) -> Boolean = ::repairSpeed,
    val findShrink: (File) -> Shrink? = ::shrinkOf,
    val findPlayable: (File) -> List<Shrink> = ::playableVersionsOf,
    private val now: () -> Calendar = Calendar::getInstance,
    val elsewhere: Elsewhere = Elsewhere(context),
    private val onChange: () -> Unit,
) : ClipTarget {
    var library: Library by mutableStateOf(store.library)
        private set

    internal val resources: Resources get() = context.resources

    /** Only in memory. When Android has stopped Loopivy, the launcher tells it again with the next event. */
    @Volatile
    var launcher: Launcher = Launcher()

    /**
     * Whether Projectivy has had a clip since the last change, and since Loopivy started: an update takes away its
     * permission to read the clip that it has.
     */
    @Volatile
    var isAnswered: Boolean = false

    /** Decides which schedule is on. */
    val moment: Moment get() = Moment(now(), launcher)

    /** [library] without the clips that cannot play now. */
    internal val here: Library get() = library.whileAway(elsewhere.away)

    /** The same without those that wait for their copy, as long as there is something else to play. */
    val available: Library
        get() {
            val ready = here.whileAway(elsewhere.waiting)
            return if (ready.clips.isEmpty()) here else ready
        }

    /** The same with what plays now, which a schedule may decide. */
    val playing: Library get() = available.at(moment)

    val turns = Turns(context)

    override val playlists = PhonePlaylists(this, context.resources)

    override val schedules = PhoneSchedules(this, context)

    val rescues = Rescues(store.waitingRoom, verify, findPlayable)

    /** Measured each time. */
    override val storage: Storage get() = store.storage()

    override val clips: List<TvClip>
        get() {
            val playingIds = playing.wallpaperIds
            val chosenIds = available.wallpaperIds
            return library.clips.map {
                TvClip(it.id, it.name, it.sizeBytes, it.id in playingIds, it.id in chosenIds, elsewhere.spotOf(it))
            }
        }

    override val bestVideo: String get() = bestVideoHere(context.resources)

    override val facts: String get() = context.factsAboutTv()

    override val roomBytes: Long get() = store.room.bytes

    /** Null while it is away. */
    fun fileOf(clip: Clip): File? = if (clip.place == null) store.fileOf(clip) else elsewhere.fileOf(clip)

    override fun add(source: ClipSource, onProgress: (Long) -> Unit): String? {
        var hdr: String? = null
        try {
            change {
                import(source, onProgress) {
                    hdr = withoutDolby(it)
                    rescues.verifyOrKeep(source.name, it)
                }
            }
        } finally {
            // Some may have made room for this one.
            rescues.update()
        }
        return hdr?.let { context.getString(R.string.phone_without_dolby, it) }
    }

    override fun add(name: String, draft: (makeRoom: (Long) -> Unit) -> ClipDraft) {
        try {
            val ready = draft(store.room::make)
            change { create(name, ready, verify) }
        } finally {
            rescues.update()
        }
    }

    override fun fileOf(clipId: String): File? = library.clips.find { it.id == clipId }?.let(::fileOf)

    override fun pictureOf(clipId: String): ByteArray? {
        val clip = library.clips.find { it.id == clipId }
        val picture = clip?.let { pictureOf(it, PictureSize.SMALL) } ?: return null
        val jpeg = ByteArrayOutputStream()
        picture.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, jpeg)
        return jpeg.toByteArray()
    }

    override fun trimPointsOf(clipId: String): TrimPoints {
        val clip = existing(clipId)
        return cutPointsOf(clip).run { TrimPoints(durationMicros, startsMicros, canCutExactly(clip)) }
    }

    override fun trim(trim: Trim, onProgress: (Int) -> Unit) {
        val whole = existing(trim.clipId)
        val cut = trim.run {
            if (isExact) exactCut(whole, startMicros, endMicros) else ClipCut(whole, startMicros, endMicros)
        }
        make(trim.name, cut, onProgress)
    }

    /** Adds a clip that the TV makes itself. Its video is on the TV, or in [own] on a USB drive. */
    fun make(name: String, cut: Cut, onProgress: (Int) -> Unit, own: OwnFolder? = null): Clip {
        val draft = ClipDraft(cut.sizeBytes) { file ->
            cut.writeTo(file) { onProgress((it * PERCENT / cut.sizeBytes).toInt()) }
        }
        return change { if (own == null) create(name, draft, verify) else createOnDrive(own, name, draft, verify) }
    }

    /** For clips that an earlier version let in. Opens every clip on the TV, so not from the main thread. */
    fun repair() {
        if (library.storedClips.count { repair(store.fileOf(it)) } == 0) return
        isAnswered = false
        onChange()
    }

    /** A computer only breaks off here while a video is copied. What is wrong with a folder comes explained. */
    override fun explain(problem: IOException): String {
        val isFromComputer = problem is ShareException
        return context.explain(problem, if (isFromComputer) R.string.computer_cut_off else R.string.transfer_cut_off)
    }

    /** Writes to the disk, so not from the main thread. */
    fun <T> change(action: LibraryStore.() -> T): T {
        val result = store.action()
        library = store.library
        isAnswered = false
        onChange()
        fetchWallpaper()
        return result
    }
}

/** The wallpaper at this time. When a playlist plays, each call moves on to the next clip. */
fun Clips.next(): PlayingClip? {
    isAnswered = true
    elsewhere.look(library)
    lookForUnreadable()
    fetchWallpaper()
    followPhone()
    return turns.next(playing)?.let { PlayingClip(it.id, it.name, if (it.place == null) fileOf(it) else null) }
}

/**
 * The wallpaper after an [event], when that puts another schedule on, or ends one. Otherwise null, so that what plays
 * goes on. Unless that is out of date: Projectivy does not always ask when its home opens. When it comes out of idle at
 * that moment, it only tells that.
 */
fun Clips.clipAfter(event: Launcher.() -> Launcher): PlayingClip? = synchronized(this) {
    val before = available.scheduleAt(moment)
    launcher = launcher.event()
    if (isAnswered && available.scheduleAt(moment) == before) null else next()
}

/** Not from the main thread, like all the others below. */
fun Clips.choose(clip: Clip) = change { choose(clip.id) }

/** All of them or none. Ask the user first. This cannot be undone. */
fun Clips.delete(doomed: List<Clip>) {
    change { delete(*doomed.map(Clip::id).toTypedArray()) }
    deleteVersions(doomed)
    elsewhere.far?.tidy(library.farVideos)
}

/** Deletes [large], and [small] takes its place. Ask the user first. This cannot be undone. */
fun Clips.replace(large: Clip, small: Clip) = change { replace(large.id, small.id) }

/** Null when making the clip smaller does not help. */
fun Clips.shrinkOf(clip: Clip): Shrink? = fileOf(clip)?.let(findShrink)

/** Adds the smaller version as a clip of its own. [clip] stays until [replace]. */
fun Clips.shrink(clip: Clip, shrink: Shrink, onProgress: (Int) -> Unit): Clip =
    make(smallNameOf(clip.name), shrink, onProgress)

private fun Clips.existing(clipId: String): File =
    fileOf(clipId) ?: throw ClipCutException("Clip $clipId is gone")
