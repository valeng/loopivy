package io.github.valeng.loopivy

import android.content.Context
import androidx.core.content.edit
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.Library
import io.github.valeng.loopivy.core.Playlist
import io.github.valeng.loopivy.core.Round
import io.github.valeng.loopivy.core.Schedule
import io.github.valeng.loopivy.core.next

/**
 * Whose turn it is in each playlist, and in each schedule with several clips. Android may stop Loopivy between two
 * clips, and a schedule may play something else in between, so it is remembered. It is not in the library, because
 * losing it only starts a playlist again.
 */
class Turns(context: Context) {
    private val preferences = context.getSharedPreferences("turns", Context.MODE_PRIVATE)

    /** The clip that was chosen, or the next one of the playlist. */
    @Synchronized
    fun next(library: Library): Clip? {
        val round = library.playingPlaylist?.run { next(read(id)) } ?: return library.chosenClip
        preferences.edit {
            val here = library.playlists.map(Playlist::id) + library.schedules.map(Schedule::id)
            val gone = preferences.all.keys - here.toSet()
            gone.forEach(::remove)
            putString(round.playlistId, round.played.joinToString(SEPARATOR))
        }
        return library.clips.find { it.id == round.nowId }
    }

    private fun read(playlistId: String): Round? =
        preferences.getString(playlistId, null)?.let { Round(playlistId, it.split(SEPARATOR)) }

    private companion object {
        const val SEPARATOR = ","
    }
}
