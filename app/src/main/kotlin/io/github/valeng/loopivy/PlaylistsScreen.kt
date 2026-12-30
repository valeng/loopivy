package io.github.valeng.loopivy

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.Playlist
import io.github.valeng.loopivy.core.playlistIdsAt

private val PlaylistTexts = AllTexts(
    title = R.string.playlists_title,
    about = R.string.playlists_about,
    hint = R.string.playlists_timer,
    new = R.string.playlists_new,
)

@Composable
fun PlaylistsScreen(clips: Clips, onLeave: () -> Unit) {
    val library = clips.library
    AllOrOne(
        clips = clips,
        texts = PlaylistTexts,
        things = library.playlists,
        idOf = Playlist::id,
        onLeave = onLeave,
        row = { playlist, pictures, place, onOpen -> PlaylistRow(playlist, clips, pictures, place, onOpen) },
    ) { id, changes, onClose ->
        val newPlaylist = Playlist(id, LocalResources.current.newPlaylistName(library), emptyList())
        PlaylistScreen(clips, changes, library.playlists.find { it.id == id } ?: newPlaylist, onClose)
    }
}

@Composable
private fun PlaylistRow(
    playlist: Playlist,
    clips: Clips,
    pictures: ClipPictures,
    modifier: Modifier,
    onClick: () -> Unit,
) = TvRow(modifier, onClick, startSpace = 8.dp) {
    val first = clips.library.clips.find { it.id == playlist.clipIds.firstOrNull() }
    ClipPicture(first?.let(pictures::small), Modifier.size(width = 96.dp, height = 54.dp))
    Column(Modifier.weight(1f)) {
        OneLine(playlist.name)
        PlaylistSign(playlist, clips)
    }
    Text(summaryOf(playlist), style = Look.Item)
}

/** Whether it is the wallpaper. */
@Composable
fun PlaylistSign(playlist: Playlist, clips: Clips) = WallpaperSign(
    isNow = playlist.id in clips.available.playlistIdsAt(clips.moment),
    isChosen = playlist.id == clips.library.playingPlaylist?.id,
)

@Composable
private fun summaryOf(playlist: Playlist): String {
    val count = playlist.clipIds.size
    val text = if (playlist.isRandom) R.plurals.playlist_at_random else R.plurals.playlist_in_order
    return if (count == 0) stringResource(R.string.playlist_no_clips) else pluralStringResource(text, count, count)
}
