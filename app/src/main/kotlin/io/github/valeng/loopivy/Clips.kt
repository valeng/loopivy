package io.github.valeng.loopivy

import android.content.Context
import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeng.loopivy.companion.ClipTarget
import io.github.valeng.loopivy.companion.LinkException
import io.github.valeng.loopivy.companion.NotAVideoException
import io.github.valeng.loopivy.companion.Trim
import io.github.valeng.loopivy.companion.TrimPoints
import io.github.valeng.loopivy.companion.TvClip
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.ClipWriter
import io.github.valeng.loopivy.core.Library
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.NotEnoughSpaceException
import io.github.valeng.loopivy.core.Storage
import io.github.valeng.loopivy.media.ClipCannotPlayException
import io.github.valeng.loopivy.media.ClipCut
import io.github.valeng.loopivy.media.ClipCutException
import io.github.valeng.loopivy.media.ClipProblem
import io.github.valeng.loopivy.media.ExactCutException
import io.github.valeng.loopivy.media.PictureSize
import io.github.valeng.loopivy.media.canCutExactly
import io.github.valeng.loopivy.media.cutPointsOf
import io.github.valeng.loopivy.media.describe
import io.github.valeng.loopivy.media.exactCut
import io.github.valeng.loopivy.media.makePlayable
import io.github.valeng.loopivy.media.pictureOf
import io.github.valeng.loopivy.media.repairSpeed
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
    private val verify: (File) -> Unit = ::makePlayable,
    private val repair: (File) -> Boolean = ::repairSpeed,
    private val onChange: () -> Unit,
) : ClipTarget {
    var library: Library by mutableStateOf(store.library)
        private set

    val playing: PlayingClip? get() = store.library.chosenClip?.let { PlayingClip(it.name, fileOf(it)) }

    /** Measured each time. */
    val storage: Storage get() = store.storage()

    override val clips: List<TvClip>
        get() = store.library.run { clips.map { TvClip(it.id, it.name, it.sizeBytes, it.id == chosenClipId) } }

    fun fileOf(clip: Clip): File = store.fileOf(clip)

    override fun add(source: ClipSource, onProgress: (Long) -> Unit) = change {
        store.import(source, onProgress, verify)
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

    override fun trim(trim: Trim, onProgress: (Int) -> Unit) = change {
        val whole = existing(trim.clipId)
        val cut = trim.run {
            if (isExact) exactCut(whole, startMicros, endMicros) else ClipCut(whole, startMicros, endMicros)
        }
        val write = ClipWriter { file -> cut.writeTo(file) { onProgress((it * PERCENT / cut.sizeBytes).toInt()) } }
        store.create(trim.name, cut.sizeBytes, write, verify)
    }

    /** For clips that an earlier version let in. Opens every clip, so not from the main thread. */
    fun repair() {
        if (store.library.clips.count { repair(fileOf(it)) } > 0) onChange()
    }

    /** Writes to the disk, so not from the main thread. The same goes for [delete]. */
    fun choose(clip: Clip) = change { store.choose(clip.id) }

    /** All of them or none. Ask the user first. This cannot be undone. */
    fun delete(doomed: List<Clip>) = change { store.delete(*doomed.map(Clip::id).toTypedArray()) }

    override fun explain(problem: IOException): String = when (problem) {
        is ClipCannotPlayException -> problem.problem.describe(context.resources)
        is NotAVideoException -> ClipProblem.NoVideo.describe(context.resources)
        is ClipCutException -> context.getString(MediaText.string.clip_cannot_cut)
        is ExactCutException -> context.getString(MediaText.string.clip_cannot_cut_exactly, problem.code)
        is LinkException -> context.getString(problem.problem.text)
        is NotEnoughSpaceException -> context.getString(
            R.string.transfer_no_space,
            Formatter.formatShortFileSize(context, problem.neededBytes),
            Formatter.formatShortFileSize(context, problem.freeBytes),
        )
        else -> context.getString(R.string.transfer_cut_off)
    }

    private inline fun change(action: () -> Unit) {
        action()
        library = store.library
        onChange()
    }
}

private fun Clips.existing(clipId: String): File =
    fileOf(clipId) ?: throw ClipCutException("Clip $clipId is gone")
