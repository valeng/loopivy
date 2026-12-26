package io.github.valeng.loopivy

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.Storage
import io.github.valeng.loopivy.core.shortNameOf
import io.github.valeng.loopivy.media.Shrink
import java.io.Serializable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Next to the list of clips in [StorageScreen]. */
val PanelWidth = 276.dp

/** The clip that did not fit, and how much has to be free for it. */
class RoomFor(val name: String, val neededBytes: Long) : Serializable {
    private companion object {
        const val serialVersionUID = 1L
    }
}

/** A clip, and what it can become. */
class Smaller(val clip: Clip, val shrink: Shrink)

/** Null until the file has been read, when it saves too little, and when it does not help with what is asked. */
@Composable
fun rememberSmaller(clips: Clips, clip: Clip?, helps: Boolean): Smaller? {
    var smaller by remember(clip, helps) { mutableStateOf<Smaller?>(null) }
    LaunchedEffect(clip, helps) {
        if (clip != null && helps) {
            smaller = withContext(Dispatchers.IO) { clips.shrinkOf(clip) }?.let { Smaller(clip, it) }
        }
    }
    return smaller
}

/** What to do next, in words. */
@Composable
fun AdviceOn(storage: Storage, roomFor: RoomFor?, doomed: List<Clip>, isEmpty: Boolean) =
    if (roomFor == null) AdviceAbout(doomed, isEmpty) else AdviceFor(roomFor, storage, doomed)

@Composable
private fun AdviceAbout(doomed: List<Clip>, isEmpty: Boolean) = when {
    isEmpty -> Advice(null, stringResource(R.string.storage_empty))
    doomed.isEmpty() -> Advice(stringResource(R.string.storage_choose), stringResource(R.string.storage_choose_hint))
    else -> Advice(
        title = pluralStringResource(R.plurals.storage_chosen, doomed.size, doomed.size),
        detail = stringResource(R.string.storage_frees, shortSize(doomed.sumOf(Clip::sizeBytes))),
    )
}

@Composable
private fun AdviceFor(clip: RoomFor, storage: Storage, doomed: List<Clip>) {
    val name = shortNameOf(clip.name)
    val missing = storage.missingFor(clip.neededBytes)
    if (missing == 0L) {
        return Advice(stringResource(R.string.storage_room_now), stringResource(R.string.storage_send_again, name))
    }
    val detail = if (storage.clipsBytes >= missing) R.string.storage_needs else R.string.storage_never_fits
    Advice(
        title = stringResource(R.string.storage_did_not_fit, name),
        detail = stringResource(detail, shortSize(missing)),
    )
    val chosen = doomed.sumOf(Clip::sizeBytes)
    when {
        chosen >= missing ->
            ColorSign(Look.Mint, stringResource(R.string.storage_enough, shortSize(chosen)), Look.Mint)
        chosen > 0 -> ColorSign(Look.Blue, stringResource(R.string.storage_not_enough, shortSize(chosen)))
    }
}

@Composable
fun Advice(title: String?, detail: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (title != null) Text(title, style = Look.Question)
        HintText(detail)
    }
}

/** [missing] is null when no clip is waiting for room. */
@Composable
fun leaveText(missing: Long?) = stringResource(
    when (missing) {
        null -> R.string.storage_leave
        0L -> R.string.library_add
        else -> R.string.storage_keep
    },
)

/** Where the buttons of the panel lead. Without [toSmaller] that one does not show. */
class PanelWays(val toDelete: () -> Unit, val toSmaller: (() -> Unit)?, val toLeave: () -> Unit)

@Composable
fun PanelButtons(chosen: Int, leaveButton: FocusRequester, leaveText: String, ways: PanelWays) {
    val deleteButton = remember { FocusRequester() }
    val first = if (chosen > 0) deleteButton else leaveButton
    // Always the first one, not the last one used: when the screen opens, Android itself focuses one here for a moment.
    val fromTheClips = Modifier.focusProperties { onEnter = { first.requestFocus() } }
    Column(fromTheClips.focusGroup(), Arrangement.spacedBy(14.dp)) {
        if (chosen > 0) {
            val text = pluralStringResource(R.plurals.storage_delete, chosen, chosen)
            WideTvButton(text, Modifier.focusRequester(deleteButton), ways.toDelete)
        }
        ways.toSmaller?.let { WideTvButton(stringResource(R.string.shrink_open), onClick = it) }
        WideTvButton(leaveText, Modifier.focusRequester(leaveButton), ways.toLeave)
    }
}
