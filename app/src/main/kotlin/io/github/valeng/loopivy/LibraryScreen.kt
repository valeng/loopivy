package io.github.valeng.loopivy

import android.text.format.Formatter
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.Clip
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

/** The clips in a row, and the one that the remote was on last fills the screen, as it would as the wallpaper. */
@Composable
fun LibraryScreen(clips: Clips, onAdd: () -> Unit, onSetup: () -> Unit) {
    val library = clips.library
    var lastFocused by remember { mutableStateOf(library.chosenClipId) }
    val shown = library.clips.find { it.id == lastFocused } ?: library.chosenClip ?: library.clips.firstOrNull()

    if (shown == null) {
        NoClips(onAdd, onSetup)
    } else {
        TvTheme { ClipsOnScreen(clips, shown, onFocus = { lastFocused = it.id }, onAdd, onSetup) }
    }
}

@Composable
private fun NoClips(onAdd: () -> Unit, onSetup: () -> Unit) = TvScreen(stringResource(R.string.library_title)) {
    BodyText(stringResource(R.string.library_empty))
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        TvButton(stringResource(R.string.library_add), Modifier.focusRequester(rememberFirstFocus()), onAdd)
        TvButton(stringResource(R.string.library_setup), onClick = onSetup)
    }
}

@Composable
private fun ClipsOnScreen(
    clips: Clips,
    shown: Clip,
    onFocus: (Clip) -> Unit,
    onAdd: () -> Unit,
    onSetup: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val addButton = remember { FocusRequester() }
    val pictures = rememberClipPictures(clips, shown)
    var asking by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    val isWallpaper = shown.id == clips.library.chosenClipId

    fun save(change: () -> Unit) = scope.launch {
        saveFailed = !withContext(Dispatchers.IO) { succeeds(change) }
    }

    Box(Modifier.fillMaxSize().background(Look.Night)) {
        Backdrop(pictures.largest(shown))
        ScreenTitle(stringResource(R.string.library_title), Modifier.padding(OverscanMargin), Look.Body)
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(vertical = 27.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ClipFacts(shown, isWallpaper, saveFailed, SideMargin)
            ClipRow(clips, shown, pictures, onFocus, onChoose = { save { clips.choose(it) } })
            Row(SideMargin.focusRestorer(addButton).focusGroup(), Arrangement.spacedBy(14.dp)) {
                TvButton(stringResource(R.string.library_add), Modifier.focusRequester(addButton), onAdd)
                TvButton(stringResource(R.string.library_delete)) { asking = true }
                TvButton(stringResource(R.string.library_setup), onClick = onSetup)
            }
        }
    }
    if (asking) {
        ConfirmDialog(questionAbout(shown, isWallpaper), pictures.small(shown)) { confirmed ->
            asking = false
            if (confirmed) {
                // Another clip takes the place of this one, and the next OK should not be about that.
                addButton.requestFocus()
                save { clips.delete(shown) }
            }
        }
    }
}

private fun succeeds(change: () -> Unit): Boolean = try {
    change()
    true
} catch (_: IOException) {
    false
}

@Composable
private fun Backdrop(picture: ImageBitmap?) {
    if (picture != null) {
        Image(picture, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
    Box(Modifier.fillMaxSize().background(Shade))
}

@Composable
private fun ClipFacts(clip: Clip, isWallpaper: Boolean, saveFailed: Boolean, modifier: Modifier) {
    Column(modifier) {
        Text(clip.name, style = Look.ClipName, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (saveFailed) {
            BodyText(stringResource(R.string.library_save_failed))
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                if (isWallpaper) WallpaperSign() else HintText(stringResource(R.string.library_hint))
                HintText(Formatter.formatShortFileSize(LocalContext.current, clip.sizeBytes))
            }
        }
    }
}

@Composable
private fun WallpaperSign() {
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 18.dp, height = 12.dp).background(Look.Mint, RoundedCornerShape(3.dp)))
        Text(stringResource(R.string.library_wallpaper), style = Look.Hint, color = Look.Mint)
    }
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
                isWallpaper = clip.id == library.chosenClipId,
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

@Composable
private fun questionAbout(clip: Clip, isWallpaper: Boolean) = Question(
    text = stringResource(R.string.delete_question, clip.name),
    detail = stringResource(if (isWallpaper) R.string.delete_detail_playing else R.string.delete_detail),
    keep = stringResource(R.string.delete_keep),
    confirm = stringResource(R.string.library_delete),
)
