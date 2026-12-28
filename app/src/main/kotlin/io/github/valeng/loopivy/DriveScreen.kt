package io.github.valeng.loopivy

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.valeng.loopivy.companion.Transfer
import io.github.valeng.loopivy.core.DriveVideo
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Between two looks at the drives. Android itself needs a while to find the videos on a new one. */
private const val LOOK_AGAIN_MILLIS = 2_000L

/** Where the drives and their videos come from. */
class DriveSource(val find: () -> Drives, val open: (File) -> InputStream = File::inputStream)

/** Where the screen for drives leads. */
class DriveWays(val toClips: () -> Unit, val toStorage: (RoomFor) -> Unit)

/** Adds clips from a USB drive. [place] outlives the screen, so the user comes back to the same folder. */
@Composable
fun DriveScreen(clips: Clips, source: DriveSource, place: MutableState<DrivePlace>, ways: DriveWays) {
    val context = LocalContext.current
    val copy = remember(clips) { DriveCopy(clips, source.open) { context.explain(it, R.string.drive_cut_off) } }
    val toList = {
        // The video is still on the drive, so its copy need not wait for an answer.
        clips.rescues.run { dropLater(waiting) }
        copy.leave()
    }
    LifecycleStartEffect(copy) { onStopOrDispose { copy.leave() } }
    WithRescues(clips, ways.toClips, onBack = toList) { onRescue ->
        val transfer = copy.transfer
        if (transfer == null) {
            Browser(clips, source.find, place, copy::start, ways.toClips)
        } else {
            CopyOnScreen(clips, transfer, copy::cancel, toList, ways, onRescue)
        }
    }
}

@Composable
private fun CopyOnScreen(
    clips: Clips,
    transfer: Transfer,
    onCancel: () -> Unit,
    onLeave: () -> Unit,
    ways: DriveWays,
    onRescue: (Rescue) -> Unit,
) = TvScreen(stringResource(R.string.drive_title), Modifier.keepScreenOn()) {
    val leave = rememberLeaving(transfer is Transfer.Moving, stopQuestion(transfer), onLeave)
    val roomFor = transfer.roomNeeded().takeIf { clips.library.clips.isNotEmpty() }
    TransferStatus(transfer)
    TransferButtons(
        transfer = transfer,
        first = R.string.drive_another to leave,
        onCancel = onCancel,
        others = listOfNotNull(
            roomFor?.let { R.string.phone_make_room to { ways.toStorage(it) } },
            clips.rescues.waiting.firstOrNull()?.let { R.string.rescue_open to { onRescue(it) } },
            R.string.phone_show_clips to ways.toClips,
        ),
    )
}

@Composable
private fun Browser(
    clips: Clips,
    find: () -> Drives,
    place: MutableState<DrivePlace>,
    onVideo: (DriveVideo) -> Unit,
    onLeave: () -> Unit,
) = TvScreen(stringResource(R.string.drive_title)) {
    val view = rememberDriveView(find, place.value.folder)
    val up = (view as? DriveView.Inside)?.up
    val back = { if (up == null) onLeave() else place.value = up }
    BackHandler(onBack = back)
    when (view) {
        // The first look takes a moment.
        null -> Unit
        DriveView.NoDrive -> {
            Message(R.string.drive_none, R.string.phone_show_clips, onLeave)
            HintText(stringResource(R.string.drive_none_hint), ReadingWidth)
        }
        DriveView.Unreadable -> Message(R.string.drive_unreadable, R.string.phone_show_clips, onLeave)
        is DriveView.Choice -> {
            HintText(stringResource(R.string.drive_choose))
            DriveList(view.drives.map { DriveEntry(it.root, it.name) }, clips, place, folder = null, onVideo)
        }
        is DriveView.Inside -> {
            val entries = entriesOf(view.content)
            HintText(view.path)
            if (entries.isEmpty()) Empty(up, back) else DriveList(entries, clips, place, view.folder, onVideo)
        }
    }
}

@Composable
private fun Empty(up: DrivePlace?, onBack: () -> Unit) =
    Message(R.string.drive_empty, if (up == null) R.string.phone_show_clips else R.string.go_back, onBack)

/** Looks again and again while the screen shows, because drives come and go. */
@Composable
private fun rememberDriveView(find: () -> Drives, folder: File?): DriveView? {
    val owner = LocalLifecycleOwner.current
    var view by remember { mutableStateOf<DriveView?>(null) }
    LaunchedEffect(owner, folder) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                view = withContext(Dispatchers.IO) { viewOf(find(), folder) }
                delay(LOOK_AGAIN_MILLIS)
            }
        }
    }
    return view
}
