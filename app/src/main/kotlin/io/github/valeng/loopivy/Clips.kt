package io.github.valeng.loopivy

import android.content.Context
import android.graphics.Bitmap
import android.text.format.Formatter
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeng.loopivy.companion.ClipTarget
import io.github.valeng.loopivy.companion.ExplainedException
import io.github.valeng.loopivy.companion.NotAVideoException
import io.github.valeng.loopivy.companion.Trim
import io.github.valeng.loopivy.companion.TrimPoints
import io.github.valeng.loopivy.companion.TvClip
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.ClipDraft
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.ClipWriter
import io.github.valeng.loopivy.core.Library
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.NotEnoughSpaceException
import io.github.valeng.loopivy.core.Storage
import io.github.valeng.loopivy.core.smallNameOf
import io.github.valeng.loopivy.media.ClipCannotPlayException
import io.github.valeng.loopivy.media.ClipCut
import io.github.valeng.loopivy.media.ClipCutException
import io.github.valeng.loopivy.media.ClipProblem
import io.github.valeng.loopivy.media.Cut
import io.github.valeng.loopivy.media.PictureSize
import io.github.valeng.loopivy.media.RemakeException
import io.github.valeng.loopivy.media.Shrink
import io.github.valeng.loopivy.media.bestVideoHere
import io.github.valeng.loopivy.media.canCutExactly
import io.github.valeng.loopivy.media.cutPointsOf
import io.github.valeng.loopivy.media.describe
import io.github.valeng.loopivy.media.exactCut
import io.github.valeng.loopivy.media.hdrOfScreen
import io.github.valeng.loopivy.media.makePlayable
import io.github.valeng.loopivy.media.pictureOf
import io.github.valeng.loopivy.media.playWithoutDolbyVision
import io.github.valeng.loopivy.media.playableVersionsOf
import io.github.valeng.loopivy.media.repairSpeed
import io.github.valeng.loopivy.media.shrinkOf
import io.github.valeng.loopivy.media.what
import io.github.valeng.loopivy.media.R as MediaText
import io.github.valeng.loopivy.provider.PlayingClip
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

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
    findPlayable: (File) -> List<Shrink> = ::playableVersionsOf,
    private val onChange: () -> Unit,
) : ClipTarget {
    var library: Library by mutableStateOf(store.library)
        private set

    val playing: PlayingClip? get() = store.library.chosenClip?.let { PlayingClip(it.name, fileOf(it)) }

    val rescues = Rescues(store.waitingRoom, verify, findPlayable)

    /** Measured each time. */
    val storage: Storage get() = store.storage()

    override val clips: List<TvClip>
        get() = store.library.run { clips.map { TvClip(it.id, it.name, it.sizeBytes, it.id == chosenClipId) } }

    override val bestVideo: String get() = bestVideoHere(context.resources)

    override val roomBytes: Long get() = store.room.bytes

    fun fileOf(clip: Clip): File = store.fileOf(clip)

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
            change { create(name, ready.sizeBytes, ready.writer, verify) }
        } finally {
            rescues.update()
        }
    }

    override fun fileOf(clipId: String): File? = store.library.clips.find { it.id == clipId }?.let(store::fileOf)

    override fun pictureOf(clipId: String): ByteArray? {
        val picture = fileOf(clipId)?.let { pictureOf(it, PictureSize.SMALL) } ?: return null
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

    /** Adds a clip that the TV makes itself. */
    fun make(name: String, cut: Cut, onProgress: (Int) -> Unit): Clip {
        val write = ClipWriter { file -> cut.writeTo(file) { onProgress((it * PERCENT / cut.sizeBytes).toInt()) } }
        return change { create(name, cut.sizeBytes, write, verify) }
    }

    /** For clips that an earlier version let in. Opens every clip, so not from the main thread. */
    fun repair() {
        if (store.library.clips.count { repair(fileOf(it)) } > 0) onChange()
    }

    override fun explain(problem: IOException): String {
        // The user gets our words. A bug report needs the real ones.
        Log.w("Loopivy", problem)
        return context.textFor(problem)
    }

    /** Writes to the disk, so not from the main thread. */
    fun <T> change(action: LibraryStore.() -> T): T {
        val result = store.action()
        library = store.library
        onChange()
        return result
    }
}

/** Not from the main thread, like all the others here. */
fun Clips.choose(clip: Clip) = change { choose(clip.id) }

/** All of them or none. Ask the user first. This cannot be undone. */
fun Clips.delete(doomed: List<Clip>) = change { delete(*doomed.map(Clip::id).toTypedArray()) }

/** Deletes [large], and [small] takes its place. Ask the user first. This cannot be undone. */
fun Clips.replace(large: Clip, small: Clip) = change { replace(large.id, small.id) }

/** Null when making the clip smaller does not help. */
fun Clips.shrinkOf(clip: Clip): Shrink? = findShrink(fileOf(clip))

/** Adds the smaller version as a clip of its own. [clip] stays until [replace]. */
fun Clips.shrink(clip: Clip, shrink: Shrink, onProgress: (Int) -> Unit): Clip =
    make(smallNameOf(clip.name), shrink, onProgress)

private fun Clips.existing(clipId: String): File =
    fileOf(clipId) ?: throw ClipCutException("Clip $clipId is gone")

private fun Context.textFor(problem: IOException): String = when (problem) {
    is ClipCannotPlayException -> problem.problem.describe(resources)
    is RescueException -> getString(R.string.rescue_reason, problem.problem.what(resources))
    is NotAVideoException -> ClipProblem.NoVideo.describe(resources)
    is ClipCutException -> getString(MediaText.string.clip_cannot_cut)
    is RemakeException -> getString(MediaText.string.clip_cannot_cut_exactly, problem.code)
    is ExplainedException -> getString(problem.text)
    is NotEnoughSpaceException -> getString(
        R.string.transfer_no_space,
        Formatter.formatShortFileSize(this, problem.neededBytes),
        Formatter.formatShortFileSize(this, problem.freeBytes),
    )
    else -> getString(R.string.transfer_cut_off)
}
