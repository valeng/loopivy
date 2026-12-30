package io.github.valeng.loopivy

import androidx.annotation.StringRes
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
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.core.Storage

/** For both texts, so that the bar next to it stays as it is. */
private val OrderWidth = 176.dp

/** By what the clips are in order. Each button leads to the next one. */
private enum class Order(@StringRes val button: Int) {
    SIZE(R.string.manage_by_size),
    NAME(R.string.manage_by_name),
    PLACE(R.string.manage_by_place),
}

private val ByName = compareBy(String.CASE_INSENSITIVE_ORDER, Clip::name)

/** What takes storage on the TV comes first, the biggest at the top. */
private val BySize = compareBy<Clip>({ it.place != null }, { -it.sizeBytes })

private val ByPlace = compareBy<Clip> {
    when (it.place) {
        null -> 0
        is Place.OnDrive -> 1
        is Place.OnComputer -> 2
        is Place.OnPhone -> 3
    }
}.then(ByName)

private fun List<Clip>.inOrder(order: Order) = sortedWith(
    when (order) {
        Order.SIZE -> BySize
        Order.NAME -> ByName
        Order.PLACE -> ByPlace
    },
)

/**
 * All clips, where they are and what each takes: to delete one or several, or to make one smaller. Opens on [start].
 * When something did not fit, only with what makes room for it.
 */
@Composable
fun ManageScreen(clips: Clips, roomFor: RoomFor?, start: String? = null, onLeave: () -> Unit) {
    val changes = rememberLibraryChanges()
    val order = rememberSaveable { mutableStateOf(Order.SIZE) }
    var shrinking by remember { mutableStateOf<Smaller?>(null) }
    val now = shrinking
    if (now == null) {
        ClipsToManage(clips, roomFor, start, changes, order, onShrink = { shrinking = it }, onLeave)
    } else {
        ShrinkScreen(clips, now.clip, now.shrink) { small ->
            shrinking = null
            if (small != null) changes.save { clips.replace(now.clip, small) }
        }
    }
}

/** Nothing is chosen for the user, and nothing goes without a question. */
@Composable
private fun ClipsToManage(
    clips: Clips,
    roomFor: RoomFor?,
    start: String?,
    changes: LibraryChanges,
    order: MutableState<Order>,
    onShrink: (Smaller) -> Unit,
    onLeave: () -> Unit,
) = TvScreen(stringResource(R.string.manage_title)) {
    val library = clips.library
    val pictures = rememberClipPictures(clips)
    val leaveButton = remember { FocusRequester() }
    var ticked by remember { mutableStateOf(emptySet<String>()) }
    var asking by remember { mutableStateOf(false) }
    // Only a clip that is stored here makes room when it goes.
    val listed = if (roomFor == null) library.clips else library.storedClips
    val doomed = listed.filter { it.id in ticked }
    val storage = rememberStorage(clips)

    StorageAndOrder(storage, order, listed)
    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        ClipsInOrder(clips, listed, start, pictures, order.value, ticked, Modifier.weight(1f)) { clip ->
            ticked = if (clip.id in ticked) ticked - clip.id else ticked + clip.id
        }
        val tickAll = { ticked = if (doomed.size == listed.size) emptySet() else listed.map(Clip::id).toSet() }
        val ways = PanelWays({ asking = true }, onShrink, tickAll, onLeave)
        ManagePanel(clips, changes.failed, roomFor, storage, listed, doomed, leaveButton, ways)
    }
    if (asking) {
        AskAbout(doomed, clips, pictures) { confirmed ->
            asking = false
            if (confirmed) {
                // The button to delete goes away with the clips.
                leaveButton.requestFocus()
                changes.save { clips.delete(doomed) }
            }
        }
    }
}

@Composable
private fun AskAbout(doomed: List<Clip>, clips: Clips, pictures: ClipPictures, onAnswer: (Boolean) -> Unit) =
    ConfirmDialog(questionAbout(doomed, clips), doomed.singleOrNull()?.let(pictures::small), onAnswer)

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
private fun StorageAndOrder(storage: Storage, order: MutableState<Order>, listed: List<Clip>) =
    Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
        StorageBar(storage, Modifier.weight(1f))
        if (listed.size > 1) {
            val orders = Order.entries.filter { it != Order.PLACE || listed.any { clip -> clip.place != null } }
            val next = orders[(orders.indexOf(order.value) + 1) % orders.size]
            WideTvButton(stringResource(next.button), Modifier.width(OrderWidth)) { order.value = next }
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

@Composable
private fun ClipsInOrder(
    clips: Clips,
    listed: List<Clip>,
    start: String?,
    pictures: ClipPictures,
    order: Order,
    ticked: Set<String>,
    modifier: Modifier,
    onTick: (Clip) -> Unit,
) {
    val inOrder = remember(listed, order) { listed.inOrder(order) }
    val first = inOrder.find { it.id == start } ?: inOrder.firstOrNull()
    TvList(inOrder, Clip::id, modifier, first, order) { clip, place ->
        val mark = if (clip.id in ticked) ClipMark.Ticked else null
        val sign = if (clip.id in clips.available.wallpaperIds) stringResource(R.string.library_wallpaper) else null
        ClipToMark(clip, pictures.small(clip), sign, mark, place, shortSpotOf(clip)) { onTick(clip) }
    }
}
