package io.github.valeng.loopivy

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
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

/** Next to the list of clips in [ManageScreen]. */
val PanelWidth = 276.dp

/** The clip that did not fit, and how much has to be free for it. */
class RoomFor(val name: String, val neededBytes: Long) : Serializable {
    private companion object {
        const val serialVersionUID = 1L
    }
}

/** A clip, and what it can become. */
class Smaller(val clip: Clip, val shrink: Shrink)

/**
 * For one clip that is stored on the TV. Null until the file has been read, when it saves too little, and when it does
 * not help with what is asked.
 */
@Composable
private fun rememberSmaller(clips: Clips, chosen: List<Clip>, helps: Boolean): Smaller? {
    val clip = chosen.singleOrNull()?.takeIf { it.place == null }
    var smaller by remember(clip, helps) { mutableStateOf<Smaller?>(null) }
    LaunchedEffect(clip, helps) {
        if (clip != null && helps) {
            smaller = withContext(Dispatchers.IO) { clips.shrinkOf(clip) }?.let { Smaller(clip, it) }
        }
    }
    return smaller
}

/** What the TV gets back. A video that stays somewhere else takes nothing here. */
val List<Clip>.freedBytes: Long get() = filter { it.place == null }.sumOf(Clip::sizeBytes)

/** What to do next, in words. */
@Composable
private fun AdviceOn(storage: Storage, roomFor: RoomFor?, doomed: List<Clip>, isEmpty: Boolean) =
    if (roomFor == null) AdviceAbout(doomed, isEmpty) else AdviceFor(roomFor, storage, doomed)

@Composable
private fun AdviceAbout(doomed: List<Clip>, isEmpty: Boolean) = when {
    isEmpty -> Advice(null, stringResource(R.string.storage_empty))
    doomed.isEmpty() -> Advice(stringResource(R.string.storage_choose), stringResource(R.string.storage_choose_hint))
    else -> Advice(
        title = pluralStringResource(R.plurals.storage_chosen, doomed.size, doomed.size),
        detail = when (val freed = doomed.freedBytes) {
            0L -> pluralStringResource(R.plurals.manage_frees_nothing, doomed.size)
            else -> stringResource(R.string.storage_frees, shortSize(freed))
        },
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
    val chosen = doomed.freedBytes
    when {
        chosen >= missing ->
            ColorSign(Look.Mint, stringResource(R.string.storage_enough, shortSize(chosen)), Look.Mint)
        chosen > 0 -> ColorSign(Look.Blue, stringResource(R.string.storage_not_enough, shortSize(chosen)))
    }
}

@Composable
private fun Advice(title: String?, detail: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (title != null) Text(title, style = Look.Question)
        HintText(detail)
    }
}

/** [missing] is null when no clip is waiting for room. */
@Composable
private fun leaveText(missing: Long?) = stringResource(
    when (missing) {
        null -> R.string.storage_leave
        0L -> R.string.go_back
        else -> R.string.storage_keep
    },
)

/** Where the buttons of the panel lead. */
class PanelWays(
    val toDelete: () -> Unit,
    val toSmaller: (Smaller) -> Unit,
    val toTickAll: () -> Unit,
    val toLeave: () -> Unit,
)

/** Next to the clips that are [listed]: what to do with the [doomed] ones, which the user chose. */
@Composable
fun ManagePanel(
    clips: Clips,
    failed: Boolean,
    roomFor: RoomFor?,
    storage: Storage,
    listed: List<Clip>,
    doomed: List<Clip>,
    leaveButton: FocusRequester,
    ways: PanelWays,
) = Column(Modifier.width(PanelWidth), Arrangement.spacedBy(22.dp)) {
    if (failed) {
        Advice(null, stringResource(R.string.library_save_failed))
    } else {
        AdviceOn(storage, roomFor, doomed, isEmpty = listed.isEmpty())
    }
    val missing = roomFor?.let { storage.missingFor(it.neededBytes) }
    val smaller = rememberSmaller(clips, doomed, helps = (missing ?: 0) <= storage.clipsBytes)
    val deleteButton = remember { FocusRequester() }
    val first = if (doomed.isEmpty()) leaveButton else deleteButton
    // Always the first one, not the last one used: when the screen opens, Android itself focuses one here for a moment.
    val fromTheClips = Modifier.focusProperties { onEnter = { first.requestFocus() } }
    Column(fromTheClips.focusGroup(), Arrangement.spacedBy(14.dp)) {
        if (doomed.isNotEmpty()) {
            val text = pluralStringResource(R.plurals.storage_delete, doomed.size, doomed.size)
            WideTvButton(text, Modifier.focusRequester(deleteButton), ways.toDelete)
        }
        if (smaller != null) WideTvButton(stringResource(R.string.shrink_open)) { ways.toSmaller(smaller) }
        // Next to the longer text about a clip that did not fit, there is no place for it.
        if (roomFor == null && listed.size > 1) TickAllButton(isAll = doomed.size == listed.size, ways.toTickAll)
        WideTvButton(leaveText(missing), Modifier.focusRequester(leaveButton), ways.toLeave)
    }
}

@Composable
private fun TickAllButton(isAll: Boolean, onClick: () -> Unit) {
    val text = if (isAll) R.string.manage_choose_none else R.string.manage_choose_all
    WideTvButton(stringResource(text), onClick = onClick)
}
