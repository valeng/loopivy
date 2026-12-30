package io.github.valeng.loopivy

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.DriveVideo
import io.github.valeng.loopivy.media.PictureSize
import io.github.valeng.loopivy.media.pictureOf
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Between two looks at the drives. Android itself needs a while to find the videos on a new one. */
private const val LOOK_AGAIN_MILLIS = 2_000L

/** Where the drives and their videos come from. */
class DriveSource(val find: () -> Drives, val open: (File) -> InputStream = File::inputStream)

private val DRIVE_WORDS =
    FolderWords(R.string.drive_title, R.string.drive_empty, R.string.drive_video_hint, R.string.drive_cut_off)

/** Adds clips from a USB drive. [place] outlives the screen, so the user comes back to the same folder. */
@Composable
fun DriveScreen(clips: Clips, drives: DriveSource, place: MutableState<DrivePlace>, ways: FolderWays) {
    val source = remember(drives) {
        FolderSource(DRIVE_WORDS, { video, _ -> pictureOf(video.file, PictureSize.SMALL) }, drives.open)
    }
    CopyScreen(clips, source, ways) { copy ->
        var chosen by remember { mutableStateOf<DriveVideo?>(null) }
        Browser(clips, source, drives.find, place, onVideo = { chosen = it }, ways.toClips)
        chosen?.let { video -> CopyOrPlay(video, { copy.start(video) }, { copy.link(video) }) { chosen = null } }
    }
}

/** A copy is the normal way, so that button comes first. */
@Composable
private fun CopyOrPlay(video: DriveVideo, onCopy: () -> Unit, onPlay: () -> Unit, onBack: () -> Unit) =
    PanelDialog(onBack) {
        Text(video.name, style = Look.Question, maxLines = 2, overflow = TextOverflow.Ellipsis)
        HintText(stringResource(R.string.drive_copy_or_play))
        Choices(R.string.drive_copy to onCopy, R.string.drive_play to onPlay)
    }

@Composable
private fun Browser(
    clips: Clips,
    source: FolderSource,
    find: () -> Drives,
    place: MutableState<DrivePlace>,
    onVideo: (DriveVideo) -> Unit,
    onLeave: () -> Unit,
) {
    val view = rememberDriveView(find, place.value.folder)
    val up = (view as? DriveView.Inside)?.up
    val back = { if (up == null) onLeave() else place.value = up }
    BackHandler(onBack = back)
    if (view is DriveView.Inside) {
        val backText = if (up == null) R.string.phone_show_clips else R.string.go_back
        FolderOnScreen(view, clips, source, place, onVideo, backText, back)
    } else {
        TvScreen(stringResource(R.string.drive_title)) {
            when (view) {
                DriveView.NoDrive -> {
                    Message(R.string.drive_none, R.string.phone_show_clips, onLeave)
                    HintText(stringResource(R.string.drive_none_hint), ReadingWidth)
                }
                DriveView.Unreadable -> Message(R.string.drive_unreadable, R.string.phone_show_clips, onLeave)
                is DriveView.Choice -> {
                    HintText(stringResource(R.string.drive_choose))
                    val entries = view.drives.map { DriveEntry(it.root, it.name) }
                    DriveList(entries, clips, source, place, folder = null, onVideo)
                }
                // The first look takes a moment.
                else -> Unit
            }
        }
    }
}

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
