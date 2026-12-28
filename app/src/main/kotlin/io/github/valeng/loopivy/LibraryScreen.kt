package io.github.valeng.loopivy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.Library

private val SideMargin = Modifier.padding(horizontal = 48.dp)

/** Keeps the text readable on any picture, and leaves the middle of the picture clear. */
private val Shade = Brush.verticalGradient(
    0f to Look.Night.copy(alpha = 0.8f),
    0.11f to Look.Night.copy(alpha = 0.66f),
    0.24f to Look.Night.copy(alpha = 0.1f),
    0.45f to Look.Night.copy(alpha = 0.64f),
    0.66f to Look.Night.copy(alpha = 0.92f),
    1f to Look.Night,
)

/** Where the buttons of the clips lead. */
class LibraryWays(
    val toPhone: () -> Unit,
    val toDrive: () -> Unit,
    val toNetwork: () -> Unit,
    val toPlaylists: () -> Unit,
    val toStorage: () -> Unit,
    val toSetup: () -> Unit,
    val toUpdate: () -> Unit,
)

/** The clips in a row, and the one that the remote was on last fills the screen, as it would as the wallpaper. */
@Composable
fun LibraryScreen(clips: Clips, version: String, ways: LibraryWays) {
    val library = clips.library
    var lastFocused by remember { mutableStateOf(library.wallpaperIds.firstOrNull()) }
    val shown = library.clips.find { it.id == lastFocused } ?: library.chosenClip ?: library.clips.firstOrNull()

    if (shown == null) {
        NoClips(version, ways)
    } else {
        TvTheme { ClipsOnScreen(clips, shown, version, onFocus = { lastFocused = it.id }, ways) }
    }
}

@Composable
private fun NoClips(version: String, ways: LibraryWays) = TvScreen(stringResource(R.string.library_title)) {
    BodyText(stringResource(R.string.library_empty))
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        TvButton(stringResource(R.string.library_add), Modifier.focusRequester(rememberFirstFocus()), ways.toPhone)
        TvButton(stringResource(R.string.library_add_drive), onClick = ways.toDrive)
        TvButton(stringResource(R.string.library_add_computer), onClick = ways.toNetwork)
        TvButton(stringResource(R.string.library_setup), onClick = ways.toSetup)
        TvButton(stringResource(R.string.library_update), onClick = ways.toUpdate)
    }
    Spacer(Modifier.weight(1f))
    VersionText(version, Modifier.align(Alignment.End))
}

/** In the bottom right corner, for who has to tell it to someone. On two lines when the buttons need the room. */
@Composable
private fun VersionText(version: String, modifier: Modifier = Modifier) =
    Text(stringResource(R.string.library_version, version), modifier, style = Look.Hint, textAlign = TextAlign.End)

@Composable
private fun ClipsOnScreen(
    clips: Clips,
    shown: Clip,
    version: String,
    onFocus: (Clip) -> Unit,
    ways: LibraryWays,
) {
    val changes = rememberLibraryChanges()
    val addButton = remember { FocusRequester() }
    val pictures = rememberClipPictures(clips, shown)
    var asking by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Look.Night)) {
        Backdrop(pictures.largest(shown))
        ScreenTitle(stringResource(R.string.library_title), Modifier.padding(OverscanMargin))
        AlmostFull(clips, Modifier.align(Alignment.TopEnd).padding(OverscanMargin))
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(vertical = 27.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ClipFacts(shown, clips.library, changes.failed, SideMargin)
            ClipRow(clips, shown, pictures, onFocus, onChoose = { changes.save { clips.choose(it) } })
            Row(
                modifier = SideMargin.fillMaxWidth().focusRestorer(addButton).focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                TvButton(stringResource(R.string.library_add_clip), Modifier.focusRequester(addButton)) {
                    adding = true
                }
                TvButton(stringResource(R.string.playlists_title), onClick = ways.toPlaylists)
                TvButton(stringResource(R.string.library_delete)) { asking = true }
                TvButton(stringResource(R.string.storage_title), onClick = ways.toStorage)
                TvButton(stringResource(R.string.library_setup), onClick = ways.toSetup)
                TvButton(stringResource(R.string.library_update), onClick = ways.toUpdate)
                Spacer(Modifier.weight(1f))
                VersionText(version)
            }
        }
    }
    if (adding) {
        PanelDialog(onBack = { adding = false }) {
            Text(stringResource(R.string.library_add_from), style = Look.Question)
            Choices(
                R.string.library_add to ways.toPhone,
                R.string.library_add_drive to ways.toDrive,
                R.string.library_add_computer to ways.toNetwork,
            )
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

@Composable
private fun AlmostFull(clips: Clips, modifier: Modifier) {
    val storage = rememberStorage(clips)
    if (storage.isAlmostFull) {
        HintText(stringResource(R.string.storage_almost_full, shortSize(storage.freeBytes)), modifier)
    }
}

@Composable
private fun Backdrop(picture: ImageBitmap?) {
    if (picture != null) {
        Image(picture, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
    Box(Modifier.fillMaxSize().background(Shade))
}

@Composable
private fun ClipFacts(clip: Clip, library: Library, saveFailed: Boolean, modifier: Modifier) {
    Column(modifier) {
        ClipTitle(clip.name)
        if (saveFailed) {
            BodyText(stringResource(R.string.library_save_failed))
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                wallpaperSign(clip, library)?.let { ColorSign(Look.Mint, it, Look.Mint) }
                    ?: HintText(stringResource(R.string.library_hint))
                HintText(shortSize(clip.sizeBytes))
            }
        }
    }
}

/** Null when the clip is not the wallpaper. */
@Composable
private fun wallpaperSign(clip: Clip, library: Library): String? = when {
    clip.id !in library.wallpaperIds -> null
    else -> library.playingPlaylist?.let { stringResource(R.string.library_takes_turns, it.name) }
        ?: stringResource(R.string.library_wallpaper)
}

/** Opens with the focus on [shown], and gives it back to the last clip when the focus comes up from the buttons. */
@Composable
private fun ClipRow(
    clips: Clips,
    shown: Clip,
    pictures: ClipPictures,
    onFocus: (Clip) -> Unit,
    onChoose: (Clip) -> Unit,
) {
    val library = clips.library
    val state = rememberLazyListState(initialFirstVisibleItemIndex = library.clips.indexOf(shown))
    var opening by remember { mutableStateOf(true) }
    LazyRow(
        modifier = Modifier.focusRestorer(),
        state = state,
        // Room for the clip under the remote, which grows.
        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        items(library.clips, key = { it.id }, contentType = { "clip" }) { clip ->
            val isShown = clip.id == shown.id
            ClipTile(
                name = clip.name,
                picture = pictures.small(clip),
                isShown = isShown,
                isWallpaper = clip.id in library.wallpaperIds,
                modifier = if (isShown && opening) Modifier.focusRequester(rememberFirstFocus()) else Modifier,
                onFocus = {
                    opening = false
                    onFocus(clip)
                },
                onClick = { onChoose(clip) },
            )
        }
    }
}

@Composable
private fun ClipTile(
    name: String,
    picture: ImageBitmap?,
    isShown: Boolean,
    isWallpaper: Boolean,
    modifier: Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit,
) {
    // Also without the focus, so that "Delete" is clear about which clip it means.
    val quietBorder = if (isShown) Border(BorderStroke(2.dp, Look.Quiet), shape = Look.PictureShape) else Border.None
    Surface(
        onClick = onClick,
        modifier = modifier
            .size(width = 144.dp, height = 81.dp)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .semantics { contentDescription = name },
        shape = ClickableSurfaceDefaults.shape(Look.PictureShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.15f),
        border = ClickableSurfaceDefaults.border(
            border = quietBorder,
            focusedBorder = Border(BorderStroke(4.dp, Color.White), shape = Look.PictureShape),
        ),
    ) {
        ClipPicture(picture, Modifier.fillMaxSize())
        if (isWallpaper) {
            Box(
                Modifier.align(Alignment.BottomStart).padding(8.dp).size(width = 24.dp, height = 16.dp)
                    .background(Look.Mint, RoundedCornerShape(4.dp))
                    .border(2.dp, Look.Night, RoundedCornerShape(4.dp)),
            )
        }
    }
}
