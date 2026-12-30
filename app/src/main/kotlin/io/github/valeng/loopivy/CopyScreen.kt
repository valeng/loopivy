package io.github.valeng.loopivy

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.tv.material3.Text
import io.github.valeng.loopivy.companion.Transfer
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.DriveVideo
import java.io.File
import java.io.InputStream

/** Where folders with videos are, and what the screens say about them. */
class FolderSource(
    val words: FolderWords,
    /** To recognise a video by before the copy, or null. Slow. It can end early when nobody `isWanted` it any more. */
    val picture: (DriveVideo, isWanted: () -> Boolean) -> Bitmap?,
    val open: (File) -> InputStream,
    /** Adds a clip whose video stays where it is. Slow. */
    val link: (Clips, DriveVideo) -> Clip,
    /** Ends a read that still waits. It has to return at once. */
    val stop: () -> Unit = {},
)

class FolderWords(
    @StringRes val title: Int,
    @StringRes val empty: Int,
    @StringRes val videoHint: Int,
    @StringRes val cutOff: Int,
    val copyOrPlay: CopyOrPlayWords,
)

/** For the question whether to copy a video. */
class CopyOrPlayWords(@StringRes val about: Int, @StringRes val play: Int)

/** A copy is the normal way, so that button comes first. */
@Composable
private fun CopyOrPlay(
    video: DriveVideo,
    words: CopyOrPlayWords,
    onCopy: () -> Unit,
    onPlay: () -> Unit,
    onBack: () -> Unit,
) = PanelDialog(onBack) {
    Text(video.name, style = Look.Question, maxLines = 2, overflow = TextOverflow.Ellipsis)
    HintText(stringResource(words.about))
    Choices(R.string.drive_copy to onCopy, words.play to onPlay)
}

/** Where the screens for drives and computers lead. */
class FolderWays(val toClips: () -> Unit, val toStorage: (RoomFor) -> Unit)

/** Shows [browser] until the user has chosen a video and how to add it, and then how that goes. */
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
            var chosen by remember { mutableStateOf<DriveVideo?>(null) }
            browser { chosen = it }
            chosen?.let {
                CopyOrPlay(it, source.words.copyOrPlay, { copy.start(it) }, { copy.link(it) }) { chosen = null }
            }
        } else {
            CopyOnScreen(clips, source.words.title, transfer, copy, toList, ways, onRescue)
        }
    }
}

@Composable
private fun CopyOnScreen(
    clips: Clips,
    @StringRes title: Int,
    transfer: Transfer,
    copy: DriveCopy,
    onLeave: () -> Unit,
    ways: FolderWays,
    onRescue: (Rescue) -> Unit,
) = TvScreen(stringResource(title), Modifier.keepScreenOn()) {
    val leave = rememberLeaving(transfer is Transfer.Moving, stopQuestion(transfer), onLeave)
    val roomFor = transfer.roomNeeded().takeIf { clips.library.storedClips.isNotEmpty() }
    val onDrive = copy.rescue
    TransferStatus(transfer)
    TransferButtons(
        transfer = transfer,
        first = R.string.drive_another to leave,
        onCancel = copy::cancel,
        others = listOfNotNull(
            roomFor?.let { R.string.phone_make_room to { ways.toStorage(it) } },
            onDrive?.let { R.string.drive_make to { onRescue(it) } },
            onDrive?.let { R.string.drive_copy to { copy.start(it.video) } },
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
