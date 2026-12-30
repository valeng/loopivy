package io.github.valeng.loopivy

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.Storage

/** For both texts, so that the bar next to it stays as it is. */
private val OrderWidth = 176.dp

/** What each clip takes, and what to delete or make smaller. */
@Composable
fun StorageScreen(clips: Clips, roomFor: RoomFor?, onLeave: () -> Unit) {
    val changes = rememberLibraryChanges()
    val byName = rememberSaveable { mutableStateOf(false) }
    var shrinking by remember { mutableStateOf<Smaller?>(null) }
    val now = shrinking
    if (now == null) {
        ClipsToDelete(clips, roomFor, changes, byName, onShrink = { shrinking = it }, onLeave)
    } else {
        ShrinkScreen(clips, now.clip, now.shrink) { small ->
            shrinking = null
            if (small != null) changes.save { clips.replace(now.clip, small) }
        }
    }
}

/** Nothing is chosen for the user, and nothing goes without a question. */
@Composable
private fun ClipsToDelete(
    clips: Clips,
    roomFor: RoomFor?,
    changes: LibraryChanges,
    byName: MutableState<Boolean>,
    onShrink: (Smaller) -> Unit,
    onLeave: () -> Unit,
) = TvScreen(stringResource(R.string.storage_title)) {
    val library = clips.library
    val pictures = rememberClipPictures(clips)
    val leaveButton = remember { FocusRequester() }
    var ticked by remember { mutableStateOf(emptySet<String>()) }
    var asking by remember { mutableStateOf(false) }
    // A clip that stays on a drive takes nothing here. It goes with "Delete" under the clips.
    val stored = library.storedClips
    val doomed = stored.filter { it.id in ticked }
    val storage = rememberStorage(clips)

    StorageAndOrder(storage, byName, hasOrder = stored.size > 1)
    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        ClipsInOrder(clips, pictures, byName.value, ticked, Modifier.weight(1f)) { clip ->
            ticked = if (clip.id in ticked) ticked - clip.id else ticked + clip.id
        }
        Column(Modifier.width(PanelWidth), Arrangement.spacedBy(22.dp)) {
            if (changes.failed) {
                Advice(null, stringResource(R.string.library_save_failed))
            } else {
                AdviceOn(storage, roomFor, doomed, isEmpty = stored.isEmpty())
            }
            val missing = roomFor?.let { storage.missingFor(it.neededBytes) }
            val smaller = rememberSmaller(clips, doomed.singleOrNull(), helps = (missing ?: 0) <= storage.clipsBytes)
            val ways = PanelWays({ asking = true }, smaller?.let { { onShrink(it) } }, onLeave)
            PanelButtons(doomed.size, leaveButton, leaveText(missing), ways)
        }
    }
    if (asking) {
        val picture = doomed.singleOrNull()?.let(pictures::small)
        ConfirmDialog(questionAbout(doomed, library), picture) { confirmed ->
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
private fun StorageAndOrder(storage: Storage, byName: MutableState<Boolean>, hasOrder: Boolean) =
    Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
        StorageBar(storage, Modifier.weight(1f))
        if (hasOrder) {
            val other = if (byName.value) R.string.storage_by_size else R.string.storage_by_name
            WideTvButton(stringResource(other), Modifier.width(OrderWidth)) { byName.value = !byName.value }
        }
    }

@Composable
private fun StorageBar(storage: Storage, modifier: Modifier) {
    val parts = listOf(
        Triple(R.string.storage_clips, storage.clipsBytes, Look.Blue),
        Triple(R.string.storage_other, storage.otherBytes, Look.Dim),
        Triple(R.string.storage_free, storage.freeBytes, Look.Raised),
    )
    Column(modifier, Arrangement.spacedBy(8.dp)) {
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

/** By name, or the biggest first. */
@Composable
private fun ClipsInOrder(
    clips: Clips,
    pictures: ClipPictures,
    byName: Boolean,
    ticked: Set<String>,
    modifier: Modifier,
    onTick: (Clip) -> Unit,
) {
    val library = clips.library
    val inOrder = remember(library.clips, byName) {
        if (byName) {
            library.storedClips.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, Clip::name))
        } else {
            library.storedClips.sortedByDescending(Clip::sizeBytes)
        }
    }
    TvList(inOrder, Clip::id, modifier, order = byName) { clip, place ->
        val mark = if (clip.id in ticked) ClipMark.Ticked else null
        val sign = if (clip.id in library.wallpaperIds) stringResource(R.string.library_wallpaper) else null
        ClipToMark(clip, pictures.small(clip), sign, mark, place) { onTick(clip) }
    }
}
