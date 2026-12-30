package io.github.valeng.loopivy

import android.content.res.Resources
import io.github.valeng.loopivy.companion.TvPlaylists
import io.github.valeng.loopivy.core.Library
import io.github.valeng.loopivy.core.Playlist
import io.github.valeng.loopivy.core.deletePlaylist
import io.github.valeng.loopivy.core.edit
import io.github.valeng.loopivy.core.newPlaylistName
import io.github.valeng.loopivy.core.play
import io.github.valeng.loopivy.core.playlistIdsAt

/** The same playlists as on the TV, for the phone page. */
class PhonePlaylists(private val clips: Clips, private val resources: Resources) : TvPlaylists {
    override val all: List<Playlist> get() = clips.library.playlists

    override val playingIds: Set<String> get() = clips.available.playlistIdsAt(clips.moment)

    override val chosenId: String? get() = clips.library.playingPlaylist?.id

    override val newName: String get() = resources.newPlaylistName(clips.library)

    override fun edit(playlist: Playlist, change: Playlist.() -> Playlist) = clips.change { edit(playlist, change) }

    override fun play(playlistId: String) = clips.change { play(playlistId) }

    override fun delete(playlistId: String) = clips.change { deletePlaylist(playlistId) }
}

/** Such as "Playlist 2". */
fun Resources.newPlaylistName(library: Library): String =
    library.newPlaylistName { getString(R.string.playlist_name, it) }
