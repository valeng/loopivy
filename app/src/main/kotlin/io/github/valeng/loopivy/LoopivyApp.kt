package io.github.valeng.loopivy

import android.app.Application
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.LibraryUnreadableException
import io.github.valeng.loopivy.provider.PlayingClip
import io.github.valeng.loopivy.provider.PlayingClipSource
import io.github.valeng.loopivy.provider.announceClipChange
import java.io.File

/** Holds the one open library, for the screens and for the service that Projectivy starts, and the running update. */
class LoopivyApp : Application(), PlayingClipSource {
    /** @throws LibraryUnreadableException each time, until the library can be read. */
    val clips: Clips by lazy {
        Clips(this, LibraryStore.open(File(filesDir, "library")), onChange = ::announceClipChange)
    }

    val updates: Updates by lazy { Updates(this) }

    /** Projectivy keeps its wallpaper when the library cannot be read. The screen says what is wrong. */
    override fun playingClip(): PlayingClip? = try {
        clips.playing
    } catch (_: LibraryUnreadableException) {
        null
    }
}
