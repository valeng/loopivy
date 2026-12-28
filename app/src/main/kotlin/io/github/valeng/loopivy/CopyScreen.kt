package io.github.valeng.loopivy

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.valeng.loopivy.companion.Transfer
import io.github.valeng.loopivy.core.DriveVideo
import java.io.File
import java.io.InputStream

/** Where folders with videos are, and what the screens say about them. */
class FolderSource(
    val words: FolderWords,
    /** To recognise a video by before the copy, or null. Slow. It can end early when nobody `isWanted` it any more. */
    val picture: (DriveVideo, isWanted: () -> Boolean) -> Bitmap?,
    val open: (File) -> InputStream,
    /** Ends a read that still waits. It has to return at once. */
    val stop: () -> Unit = {},
)

class FolderWords(
    @StringRes val title: Int,
    @StringRes val empty: Int,
    @StringRes val videoHint: Int,
    @StringRes val cutOff: Int,
)

/** Where the screens for drives and computers lead. */
class FolderWays(val toClips: () -> Unit, val toStorage: (RoomFor) -> Unit)

/** Shows [browser] until it calls its `onVideo`, and then the copy of that video into the library. */
@Composable
fun CopyScreen(
    clips: Clips,
    source: FolderSource,
    ways: FolderWays,
    browser: @Composable (onVideo: (DriveVideo) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val copy = remember(clips, source) { DriveCopy(clips, source) { context.explain(it, source.words.cutOff) } }
    val toList = {
        // The video is still where it was, so its copy need not wait for an answer.
        clips.rescues.run { dropLater(waiting) }
        copy.leave()
    }
    LifecycleStartEffect(copy) { onStopOrDispose { copy.leave() } }
    WithRescues(clips, ways.toClips, onBack = toList) { onRescue ->
        val transfer = copy.transfer
        if (transfer == null) {
            browser(copy::start)
        } else {
            CopyOnScreen(clips, source.words.title, transfer, copy::cancel, toList, ways, onRescue)
        }
    }
}

@Composable
private fun CopyOnScreen(
    clips: Clips,
    @StringRes title: Int,
    transfer: Transfer,
    onCancel: () -> Unit,
    onLeave: () -> Unit,
    ways: FolderWays,
    onRescue: (Rescue) -> Unit,
) = TvScreen(stringResource(title), Modifier.keepScreenOn()) {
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

/** An open folder. [onBack] leads out of it, and [backText] says where. */
@Composable
fun FolderOnScreen(
    view: DriveView.Inside,
    clips: Clips,
    source: FolderSource,
    place: MutableState<DrivePlace>,
    onVideo: (DriveVideo) -> Unit,
    @StringRes backText: Int,
    onBack: () -> Unit,
) = TvScreen(stringResource(source.words.title)) {
    val entries = entriesOf(view.content)
    HintText(view.path)
    if (entries.isEmpty()) {
        Message(source.words.empty, backText, onBack)
    } else {
        DriveList(entries, clips, source, place, view.folder, onVideo)
    }
}
