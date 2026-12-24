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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.Storage

private val PanelWidth = 276.dp

/** What each clip takes, and what to delete. Nothing is chosen for the user, and nothing goes without a question. */
@Composable
fun StorageScreen(clips: Clips, onLeave: () -> Unit) = TvScreen(stringResource(R.string.storage_title)) {
    val library = clips.library
    val changes = rememberLibraryChanges()
    val pictures = rememberClipPictures(clips)
    val leaveButton = remember { FocusRequester() }
    var ticked by remember { mutableStateOf(emptySet<String>()) }
    var asking by remember { mutableStateOf(false) }
    val doomed = library.clips.filter { it.id in ticked }

    StorageBar(rememberStorage(clips))
    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        ClipsBySize(clips, pictures, ticked, Modifier.weight(1f)) { clip ->
            ticked = if (clip.id in ticked) ticked - clip.id else ticked + clip.id
        }
        Column(Modifier.width(PanelWidth), Arrangement.spacedBy(22.dp)) {
            Advice(doomed, isEmpty = library.clips.isEmpty(), changes.failed)
            PanelButtons(doomed.size, leaveButton, onDelete = { asking = true }, onLeave)
        }
    }
    if (asking) {
        val picture = doomed.singleOrNull()?.let(pictures::small)
        ConfirmDialog(questionAbout(doomed, library.chosenClipId), picture) { confirmed ->
            asking = false
            if (confirmed) {
                // The button to delete goes away with the clips.
                leaveButton.requestFocus()
                changes.save { clips.delete(doomed) }
            }
        }
    }
}

/** Measured again after every change, and when the user comes back from deleting other apps. */
@Composable
fun rememberStorage(clips: Clips): Storage {
    var storage by remember { mutableStateOf(clips.storage) }
    LifecycleStartEffect(clips.library) {
        storage = clips.storage
        onStopOrDispose {}
    }
    return storage
}

@Composable
private fun StorageBar(storage: Storage) {
    val parts = listOf(
        Triple(R.string.storage_clips, storage.clipsBytes, Look.Blue),
        Triple(R.string.storage_other, storage.otherBytes, Look.Dim),
        Triple(R.string.storage_free, storage.freeBytes, Look.Raised),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(14.dp), Arrangement.spacedBy(4.dp)) {
            for ((_, bytes, color) in parts.filter { (_, bytes, _) -> bytes > 0 }) {
                Box(Modifier.weight(bytes.toFloat()).fillMaxHeight().background(color, RoundedCornerShape(4.dp)))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            for ((text, bytes, color) in parts) ColorSign(color, stringResource(text, shortSize(bytes)))
        }
    }
}

@Composable
private fun ClipsBySize(
    clips: Clips,
    pictures: ClipPictures,
    ticked: Set<String>,
    modifier: Modifier,
    onTick: (Clip) -> Unit,
) {
    val library = clips.library
    val bySize = remember(library.clips) { library.clips.sortedByDescending(Clip::sizeBytes) }
    var opening by remember { mutableStateOf(true) }
    LazyColumn(
        modifier = modifier.fillMaxHeight().focusRestorer(),
        // Room for the white line around the first and the last clip.
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(bySize, key = { it.id }, contentType = { "clip" }) { clip ->
            val isFirst = opening && clip == bySize.first()
            ClipToTick(
                clip = clip,
                picture = pictures.small(clip),
                isWallpaper = clip.id == library.chosenClipId,
                isTicked = clip.id in ticked,
                modifier = (if (isFirst) Modifier.focusRequester(rememberFirstFocus()) else Modifier)
                    .onFocusChanged { if (it.isFocused) opening = false },
                onClick = { onTick(clip) },
            )
        }
    }
}

@Composable
private fun ClipToTick(
    clip: Clip,
    picture: ImageBitmap?,
    isWallpaper: Boolean,
    isTicked: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(70.dp).semantics { toggleableState = ToggleableState(isTicked) },
        shape = ClickableSurfaceDefaults.shape(Look.ButtonShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Look.Panel,
            contentColor = Look.Text,
            focusedContainerColor = Look.Raised,
            focusedContentColor = Look.Text,
            pressedContainerColor = Look.Raised,
            pressedContentColor = Look.Text,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(4.dp, Color.White), shape = Look.ButtonShape),
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(start = 8.dp, end = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ClipPicture(picture, Modifier.size(width = 96.dp, height = 54.dp))
            Column(Modifier.weight(1f)) {
                Text(clip.name, style = Look.Item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (isWallpaper) WallpaperSign()
            }
            Text(shortSize(clip.sizeBytes), style = Look.Item)
            Tick(isTicked)
        }
    }
}

@Composable
private fun Tick(isOn: Boolean) {
    val shape = RoundedCornerShape(7.dp)
    val look = if (isOn) Modifier.background(Look.Blue, shape) else Modifier.border(2.dp, Look.Quiet, shape)
    Box(Modifier.size(28.dp).then(look)) {
        if (isOn) Image(painterResource(R.drawable.ic_tick), contentDescription = null, Modifier.fillMaxSize())
    }
}

@Composable
private fun Advice(doomed: List<Clip>, isEmpty: Boolean, saveFailed: Boolean) {
    val title = when {
        doomed.isEmpty() -> stringResource(R.string.storage_choose)
        else -> pluralStringResource(R.plurals.storage_chosen, doomed.size, doomed.size)
    }
    val detail = when {
        saveFailed -> stringResource(R.string.library_save_failed)
        isEmpty -> stringResource(R.string.storage_empty)
        doomed.isEmpty() -> stringResource(R.string.storage_choose_hint)
        else -> stringResource(R.string.storage_frees, shortSize(doomed.sumOf(Clip::sizeBytes)))
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!isEmpty) Text(title, style = Look.Question)
        HintText(detail)
    }
}

@Composable
private fun PanelButtons(chosen: Int, leaveButton: FocusRequester, onDelete: () -> Unit, onLeave: () -> Unit) {
    val deleteButton = remember { FocusRequester() }
    val first = if (chosen > 0) deleteButton else leaveButton
    Column(Modifier.focusRestorer(first).focusGroup(), Arrangement.spacedBy(14.dp)) {
        if (chosen > 0) {
            val text = pluralStringResource(R.plurals.storage_delete, chosen, chosen)
            WideTvButton(text, Modifier.focusRequester(deleteButton), onDelete)
        }
        WideTvButton(stringResource(R.string.storage_leave), Modifier.focusRequester(leaveButton), onLeave)
    }
}
