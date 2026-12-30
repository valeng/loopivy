package io.github.valeng.loopivy

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.valeng.loopivy.companion.ClipSpot
import io.github.valeng.loopivy.core.AppVersion
import io.github.valeng.loopivy.core.Clip

private val SideMargin = Modifier.padding(horizontal = 48.dp)

/** Of the button under the remote, at each side. What scrolls cuts off the rest. */
private val ButtonGrowth = 4.dp

/**
 * Keeps the text readable on any picture, and leaves the picture clear between the title and the name of the clip. For
 * one row of clips, and for two. Each stop is a part of the height, with how dark it is there.
 */
private val Shades = listOf(
    shadeOf(0f to 0.8f, 0.16f to 0.66f, 0.23f to 0.15f, 0.46f to 0.64f, 0.66f to 0.9f, 1f to 1f),
    shadeOf(0f to 0.8f, 0.16f to 0.66f, 0.23f to 0.15f, 0.3f to 0.64f, 0.5f to 0.9f, 1f to 1f),
)

private fun shadeOf(vararg stops: Pair<Float, Float>): Brush =
    Brush.verticalGradient(*stops.map { (at, dark) -> at to Look.Night.copy(alpha = dark) }.toTypedArray())

/** Where the buttons of the clips lead. */
class LibraryWays(
    val toPhone: () -> Unit,
    val toDrive: () -> Unit,
    val toNetwork: () -> Unit,
    val toPlaylists: () -> Unit,
    val toSchedules: () -> Unit,
    val toStorage: () -> Unit,
    val toSetup: () -> Unit,
    val toUpdate: () -> Unit,
)

/** The clips, and the one that the remote was on last fills the screen behind them, as it would as the wallpaper. */
@Composable
fun LibraryScreen(clips: Clips, version: String, ways: LibraryWays, waiting: AppVersion? = null) {
    val library = clips.library
    var lastFocused by remember { mutableStateOf(clips.playing.wallpaperIds.firstOrNull()) }
    val shown = library.clips.find { it.id == lastFocused } ?: library.chosenClip ?: library.clips.firstOrNull()
    val corner = versionText(version, waiting)

    if (shown == null) {
        NoClips(corner, ways)
    } else {
        TvTheme { ClipsOnScreen(clips, shown, corner, onFocus = { lastFocused = it.id }, ways) }
    }
}

/** The version that is here, and the one that is [waiting] on GitHub. */
@Composable
private fun versionText(version: String, waiting: AppVersion?): String =
    if (waiting == null) {
        stringResource(R.string.library_version, version)
    } else {
        stringResource(R.string.library_version_waiting, version, waiting.toString())
    }

@Composable
private fun NoClips(
    corner: String,
    ways: LibraryWays,
) = TvScreen(stringResource(R.string.library_title), corner = corner) {
    BodyText(stringResource(R.string.library_empty))
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        TvButton(stringResource(R.string.library_add), Modifier.focusRequester(rememberFirstFocus()), ways.toPhone)
        TvButton(stringResource(R.string.library_add_drive), onClick = ways.toDrive)
        TvButton(stringResource(R.string.library_add_computer), onClick = ways.toNetwork)
        TvButton(stringResource(R.string.library_setup), onClick = ways.toSetup)
        TvButton(stringResource(R.string.library_update), onClick = ways.toUpdate)
    }
}

@Composable
private fun ClipsOnScreen(
    clips: Clips,
    shown: Clip,
    corner: String,
    onFocus: (Clip) -> Unit,
    ways: LibraryWays,
) {
    val changes = rememberLibraryChanges()
    val addButton = remember { FocusRequester() }
    val pictures = rememberClipPictures(clips, shown)
    var asking by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Look.Night)) {
        Backdrop(pictures.largest(shown), Shades[clipRows(clips.library.clips.size) - 1])
        Column(Modifier.padding(OverscanMargin)) {
            ScreenTitle(stringResource(R.string.library_title), corner)
            AlmostFull(clips, Modifier.align(Alignment.End))
        }
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(vertical = 27.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ClipFacts(shown, clips, changes.failed, SideMargin)
            ClipGrid(clips, shown, pictures, onFocus, onChoose = { changes.save { clips.choose(it) } })
            Row(
                // They fit, unless the text is larger or the font wider. Then the row moves along with the remote.
                modifier = Modifier.padding(horizontal = 48.dp - ButtonGrowth).focusRestorer(addButton).focusGroup()
                    .horizontalScroll(rememberScrollState()).padding(horizontal = ButtonGrowth),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AddButton(ways, Modifier.focusRequester(addButton))
                TvButton(stringResource(R.string.playlists_title), onClick = ways.toPlaylists)
                TvButton(stringResource(R.string.schedules_title), onClick = ways.toSchedules)
                TvButton(stringResource(R.string.library_delete)) { asking = true }
                TvButton(stringResource(R.string.storage_title), onClick = ways.toStorage)
                TvButton(stringResource(R.string.library_setup), onClick = ways.toSetup)
                TvButton(stringResource(R.string.library_update), onClick = ways.toUpdate)
            }
        }
    }
    if (asking) {
        ConfirmDialog(questionAbout(listOf(shown), clips.library), pictures.small(shown)) { confirmed ->
            asking = false
            if (confirmed) {
                // Another clip takes the place of this one, and the next OK should not be about that.
                addButton.requestFocus()
                changes.save { clips.delete(listOf(shown)) }
            }
        }
    }
}

/** Asks in a panel where the video is. */
@Composable
private fun AddButton(ways: LibraryWays, modifier: Modifier) {
    var isOpen by remember { mutableStateOf(false) }
    TvButton(stringResource(R.string.library_add_clip), modifier) { isOpen = true }
    if (isOpen) {
        PanelDialog(onBack = { isOpen = false }) {
            Text(stringResource(R.string.library_add_from), style = Look.Question)
            Choices(
                R.string.library_add to ways.toPhone,
                R.string.library_add_drive to ways.toDrive,
                R.string.library_add_computer to ways.toNetwork,
            )
        }
    }
}

@Composable
private fun AlmostFull(clips: Clips, modifier: Modifier) {
    val storage = rememberStorage(clips)
    if (storage.isAlmostFull) {
        HintText(stringResource(R.string.storage_almost_full, shortSize(storage.freeBytes)), modifier)
    }
}

@Composable
private fun Backdrop(picture: ImageBitmap?, shade: Brush) {
    if (picture != null) {
        Image(picture, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
    Box(Modifier.fillMaxSize().background(shade))
}

@Composable
private fun ClipFacts(clip: Clip, clips: Clips, saveFailed: Boolean, modifier: Modifier) {
    Column(modifier) {
        ClipTitle(clip.name)
        if (saveFailed) {
            BodyText(stringResource(R.string.library_save_failed))
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                SignOrHint(clip, clips)
                HintText(shortSize(clip.sizeBytes))
                if (clips.elsewhere.spotOf(clip) == ClipSpot.DRIVE) HintText(stringResource(R.string.library_on_drive))
            }
        }
    }
}

/** What the clip does as the wallpaper, or how to make it that. */
@Composable
private fun SignOrHint(clip: Clip, clips: Clips) {
    val playing = clips.playing
    val isNow = clip.id in playing.wallpaperIds
    val isChosen = clip.id in clips.available.wallpaperIds
    // Several clips of a schedule take turns too, but have no name.
    val playlist = clips.library.playlists.find { it.id == playing.playingPlaylist?.id }
    when {
        clip.id in clips.elsewhere.away -> {
            val isWaiting = clip.id in clips.library.wallpaperIds
            val text = if (isWaiting) R.string.library_away_wallpaper else R.string.library_away
            ColorSign(Look.Dim, stringResource(text))
        }
        isNow && playlist != null ->
            ColorSign(Look.Mint, stringResource(R.string.library_takes_turns, playlist.name), Look.Mint)
        isNow || isChosen -> WallpaperSign(isNow, isChosen)
        else -> HintText(stringResource(R.string.library_hint))
    }
}
