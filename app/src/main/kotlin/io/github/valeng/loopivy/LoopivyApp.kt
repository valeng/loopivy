package io.github.valeng.loopivy

import android.app.Application
import android.util.Log
import io.github.valeng.loopivy.companion.homeNetworkAddress
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.LibraryUnreadableException
import io.github.valeng.loopivy.provider.PlayingClip
import io.github.valeng.loopivy.provider.PlayingClipSource
import io.github.valeng.loopivy.provider.announceClipChange
import io.github.valeng.loopivy.shares.ComputerFinder
import io.github.valeng.loopivy.shares.FileServer
import java.io.File

/** Holds the one open library, for the screens and for the service that Projectivy starts, and the running update. */
class LoopivyApp : Application(), PlayingClipSource {
    /** @throws LibraryUnreadableException each time, until the library can be read. */
    val clips: Clips by lazy {
        Clips(this, LibraryStore.open(File(filesDir, "library")), onChange = ::announceClipChange)
    }

    /** Shared folders on the home network. */
    val computers: Computers by lazy {
        val finder = ComputerFinder(::homeNetworkAddress) { Log.w("Loopivy", it) }
        Computers(getSharedPreferences("computers", MODE_PRIVATE), Vault(), finder::find) { address, signIn ->
            FileServer(address, signIn)
        }
    }

    val updates: Updates by lazy { Updates(this) }

    /** Projectivy keeps its wallpaper when the library cannot be read. The screen says what is wrong. */
    override fun playingClip(): PlayingClip? = try {
        clips.playing
    } catch (_: LibraryUnreadableException) {
        null
    }
}
