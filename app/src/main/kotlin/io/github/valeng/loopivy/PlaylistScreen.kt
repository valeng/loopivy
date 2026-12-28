package io.github.valeng.loopivy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.Playlist
import io.github.valeng.loopivy.core.deletePlaylist
import io.github.valeng.loopivy.core.edit
import io.github.valeng.loopivy.core.play

/** What fits in the title of the screen. */
private const val LONGEST_NAME = 40

/** What the buttons of one playlist do. */
private class PlaylistWays(
    val onEdit: (Playlist.() -> Playlist) -> Unit,
    val onPlay: () -> Unit,
    val onRename: () -> Unit,
    val onDelete: () -> Unit,
    val onLeave: () -> Unit,
)

private enum class Asking { NAME, DELETE }

/** One playlist: which clips are in it, how they play, and whether it is the wallpaper. */
@Composable
fun PlaylistScreen(clips: Clips, changes: LibraryChanges, playlist: Playlist, onLeave: () -> Unit) =
    TvScreen(playlist.name) {
        var asking by remember { mutableStateOf<Asking?>(null) }
        val ways = PlaylistWays(
            onEdit = { change -> changes.save { clips.change { edit(playlist, change) } } },
            onPlay = { changes.save { clips.change { play(playlist.id) } } },
            onRename = { asking = Asking.NAME },
            onDelete = { asking = Asking.DELETE },
            onLeave = onLeave,
        )

        if (changes.failed) BodyText(stringResource(R.string.library_save_failed))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            ClipsToPutIn(clips, playlist, Modifier.weight(1f), ways.onEdit)
            PlaylistPanel(
                playlist = playlist,
                isPlaying = playlist.id == clips.library.playingPlaylist?.id,
                isSaved = clips.library.playlists.any { it.id == playlist.id },
                ways = ways,
            )
        }
        when (asking) {
            null -> {}
            Asking.NAME -> NameDialog(playlist.name, onClose = { asking = null }) { name ->
                ways.onEdit { copy(name = name) }
            }
            Asking.DELETE -> ConfirmDialog(questionAbout(playlist)) { confirmed ->
                asking = null
                if (confirmed) {
                    changes.save { clips.change { deletePlaylist(playlist.id) } }
                    onLeave()
                }
            }
        }
    }

/** Every clip on the TV. The number is its turn. */
@Composable
private fun ClipsToPutIn(
    clips: Clips,
    playlist: Playlist,
    modifier: Modifier,
    onEdit: (Playlist.() -> Playlist) -> Unit,
) {
    val pictures = rememberClipPictures(clips)
    TvList(clips.library.clips, Clip::id, modifier) { clip, place ->
        val index = playlist.clipIds.indexOf(clip.id)
        val mark = when {
            index < 0 -> null
            playlist.isRandom -> ClipMark.Ticked
            else -> ClipMark.Place(index + 1)
        }
        ClipToMark(clip, pictures.small(clip), sign = null, mark, place) {
            onEdit { copy(clipIds = if (clip.id in clipIds) clipIds - clip.id else clipIds + clip.id) }
        }
    }
}

@Composable
private fun PlaylistPanel(playlist: Playlist, isPlaying: Boolean, isSaved: Boolean, ways: PlaylistWays) =
    Column(Modifier.width(PanelWidth), Arrangement.spacedBy(16.dp)) {
        val doneButton = remember { FocusRequester() }
        if (isPlaying) WallpaperSign()
        HintText(
            stringResource(if (playlist.isRandom) R.string.playlist_hint_random else R.string.playlist_hint_order),
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!isPlaying && playlist.clipIds.isNotEmpty()) {
                WideTvButton(stringResource(R.string.playlist_play)) {
                    // This button goes away.
                    doneButton.requestFocus()
                    ways.onPlay()
                }
            }
            if (playlist.clipIds.size > 1) {
                val other = if (playlist.isRandom) R.string.playlist_to_order else R.string.playlist_to_random
                WideTvButton(stringResource(other)) { ways.onEdit { copy(isRandom = !isRandom) } }
            }
            if (isSaved) {
                WideTvButton(stringResource(R.string.playlist_rename), onClick = ways.onRename)
                WideTvButton(stringResource(R.string.playlist_delete), onClick = ways.onDelete)
            }
            WideTvButton(
                stringResource(R.string.playlist_done),
                Modifier.focusRequester(doneButton),
                onClick = ways.onLeave,
            )
        }
    }

/** An empty name leaves the old one. */
@Composable
private fun NameDialog(old: String, onClose: () -> Unit, onName: (String) -> Unit) = PanelDialog(onClose) {
    val text = rememberTextFieldState(old)
    val save = {
        val name = text.text.trim().take(LONGEST_NAME).toString()
        if (name.isNotEmpty()) onName(name)
        onClose()
    }
    TvField(
        R.string.playlist_rename_label,
        text,
        Modifier.focusRequester(rememberFirstFocus()),
        onDone = save,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        TvButton(stringResource(R.string.playlist_rename_save), onClick = save)
        TvButton(stringResource(R.string.playlist_rename_cancel), onClick = onClose)
    }
}

@Composable
private fun questionAbout(playlist: Playlist) = Question(
    text = stringResource(R.string.playlist_delete_question, playlist.name),
    detail = stringResource(R.string.playlist_delete_detail),
    keep = stringResource(R.string.delete_keep),
    confirm = stringResource(R.string.library_delete),
)
