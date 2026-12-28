package io.github.valeng.loopivy

import android.content.Context
import androidx.core.content.edit
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.Library
import io.github.valeng.loopivy.core.Round
import io.github.valeng.loopivy.core.next

/**
 * Whose turn it is in the playlist that plays. Android may stop Loopivy between two clips, so it is remembered. It is
 * not in the library, because losing it only starts the playlist again.
 */
class Turns(context: Context) {
    private val preferences = context.getSharedPreferences("turns", Context.MODE_PRIVATE)

    /** The clip that was chosen, or the next one of the playlist. */
    @Synchronized
    fun next(library: Library): Clip? {
        val round = library.playingPlaylist?.next(read()) ?: return library.chosenClip
        preferences.edit {
            putString(PLAYLIST, round.playlistId)
            putString(PLAYED, round.played.joinToString(SEPARATOR))
        }
        return library.clips.find { it.id == round.nowId }
    }

    private fun read(): Round? {
        val playlistId = preferences.getString(PLAYLIST, null) ?: return null
        return Round(playlistId, preferences.getString(PLAYED, null).orEmpty().split(SEPARATOR))
    }

    private companion object {
        const val PLAYLIST = "playlist"
        const val PLAYED = "played"
        const val SEPARATOR = ","
    }
}
