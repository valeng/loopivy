package io.github.valeng.loopivy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.Library
import io.github.valeng.loopivy.core.Playlist
import java.util.UUID

/** All playlists, or the one that is open. Every change is saved at once, so Back never discards anything. */
@Composable
fun PlaylistsScreen(clips: Clips, onLeave: () -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    var lastId by rememberSaveable { mutableStateOf<String?>(null) }
    val changes = rememberLibraryChanges()
    val library = clips.library
    val id = lastId

    if (isOpen && id != null) {
        BackHandler { isOpen = false }
        PlaylistScreen(clips, changes, library.playlists.find { it.id == id } ?: newPlaylist(id, library)) {
            isOpen = false
        }
    } else {
        AllPlaylists(clips, changes.failed, lastId, onLeave) {
            lastId = it
            isOpen = true
        }
    }
}

/** It is saved with its first clip, so opening it and going back leaves nothing behind. */
@Composable
private fun newPlaylist(id: String, library: Library): Playlist {
    val texts = LocalResources.current
    val names = library.playlists.map(Playlist::name)
    val free = generateSequence(1, Int::inc).map { texts.getString(R.string.playlist_name, it) }.first { it !in names }
    return Playlist(id, free, emptyList())
}

@Composable
private fun AllPlaylists(
    clips: Clips,
    saveFailed: Boolean,
    lastId: String?,
    onLeave: () -> Unit,
    onOpen: (id: String) -> Unit,
) = TvScreen(stringResource(R.string.playlists_title)) {
    val playlists = clips.library.playlists
    val onNew = { onOpen(UUID.randomUUID().toString()) }

    if (saveFailed) BodyText(stringResource(R.string.library_save_failed))
    if (playlists.isEmpty()) {
        BodyText(stringResource(R.string.playlists_about), ReadingWidth)
        HintText(stringResource(R.string.playlists_timer), ReadingWidth)
        Choices(R.string.playlists_new to onNew, R.string.close to onLeave)
    } else {
        val pictures = rememberClipPictures(clips)
        val last = playlists.find { it.id == lastId } ?: playlists.first()
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            TvList(playlists, Playlist::id, Modifier.weight(1f), last) { playlist, place ->
                PlaylistRow(playlist, clips.library, pictures, place) { onOpen(playlist.id) }
            }
            Column(Modifier.width(PanelWidth), Arrangement.spacedBy(22.dp)) {
                HintText(stringResource(R.string.playlists_timer))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    WideTvButton(stringResource(R.string.playlists_new), onClick = onNew)
                    WideTvButton(stringResource(R.string.close), onClick = onLeave)
                }
            }
        }
    }
}

@Composable
private fun PlaylistRow(
    playlist: Playlist,
    library: Library,
    pictures: ClipPictures,
    modifier: Modifier,
    onClick: () -> Unit,
) = TvRow(modifier, onClick, startSpace = 8.dp) {
    val first = library.clips.find { it.id == playlist.clipIds.firstOrNull() }
    ClipPicture(first?.let(pictures::small), Modifier.size(width = 96.dp, height = 54.dp))
    Column(Modifier.weight(1f)) {
        Text(playlist.name, style = Look.Item, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (playlist == library.playingPlaylist) WallpaperSign()
    }
    Text(summaryOf(playlist), style = Look.Item)
}

@Composable
private fun summaryOf(playlist: Playlist): String {
    val count = playlist.clipIds.size
    val text = if (playlist.isRandom) R.plurals.playlist_at_random else R.plurals.playlist_in_order
    return if (count == 0) stringResource(R.string.playlist_no_clips) else pluralStringResource(text, count, count)
}
