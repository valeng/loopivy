package io.github.valeng.loopivy

import android.content.Context
import android.text.format.Formatter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeng.loopivy.companion.ClipTarget
import io.github.valeng.loopivy.companion.LinkException
import io.github.valeng.loopivy.companion.NotAVideoException
import io.github.valeng.loopivy.companion.TvClip
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.Library
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.NotEnoughSpaceException
import io.github.valeng.loopivy.media.ClipCannotPlayException
import io.github.valeng.loopivy.media.ClipProblem
import io.github.valeng.loopivy.media.describe
import io.github.valeng.loopivy.media.requirePlayable
import io.github.valeng.loopivy.provider.PlayingClip
import java.io.File
import java.io.IOException

/** The library as the screens see it. Every change shows on screen and reaches Projectivy. */
class Clips(
    private val context: Context,
    private val store: LibraryStore,
    private val verify: (File) -> Unit = ::requirePlayable,
    private val onChange: () -> Unit,
) : ClipTarget {
    var library: Library by mutableStateOf(store.library)
        private set

    val playing: PlayingClip? get() = store.library.chosenClip?.let { PlayingClip(it.name, fileOf(it)) }

    override val clips: List<TvClip>
        get() = store.library.run { clips.map { TvClip(it.name, it.sizeBytes, isWallpaper = it.id == chosenClipId) } }

    fun fileOf(clip: Clip): File = store.fileOf(clip)

    override fun add(source: ClipSource, onProgress: (Long) -> Unit) = change {
        store.import(source, onProgress, verify)
    }

    /** Writes to the disk, so not from the main thread. The same goes for [delete]. */
    fun choose(clip: Clip) = change { store.choose(clip.id) }

    /** Ask the user first. This cannot be undone. */
    fun delete(clip: Clip) = change { store.delete(clip.id) }

    override fun explain(problem: IOException): String = when (problem) {
        is ClipCannotPlayException -> problem.problem.describe(context.resources)
        is NotAVideoException -> ClipProblem.NoVideo.describe(context.resources)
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
