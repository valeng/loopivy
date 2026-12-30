package io.github.valeng.loopivy

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.DriveFolder
import io.github.valeng.loopivy.core.DriveVideo
import io.github.valeng.loopivy.core.Place
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val PICTURE_SHAPE = 16f / 9

/** A drive, a folder or a [video]. */
class DriveEntry(val file: File, val name: String, val video: DriveVideo? = null)

fun entriesOf(folder: DriveFolder): List<DriveEntry> =
    folder.folders.map { DriveEntry(it, it.name) } + folder.videos.map { DriveEntry(it.file, it.name, it) }

/** The list, and next to it more about what the remote is on. */
@Composable
fun ColumnScope.DriveList(
    entries: List<DriveEntry>,
    clips: Clips,
    source: FolderSource,
    place: MutableState<DrivePlace>,
    folder: File?,
    onVideo: (DriveVideo) -> Unit,
) = Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
    // Another folder is another list, with its own place for the remote.
    key(folder) {
        val start = remember { entries.indexOfFirst { it.file == place.value.focused }.coerceAtLeast(0) }
        val startFile = remember { entries[start].file }
        var opening by remember { mutableStateOf(true) }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            state = rememberLazyListState(initialFirstVisibleItemIndex = start),
            // Room for the white line around the first and the last one.
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(entries, key = { it.file.path }, contentType = { it.video != null }) { entry ->
                val isStart = opening && entry.file == startFile
                val focus = if (isStart) Modifier.focusRequester(rememberFirstFocus()) else Modifier
                EntryRow(
                    entry = entry,
                    sign = entry.video?.let(clips::signOf),
                    modifier = focus.onFocusChanged {
                        if (it.isFocused) {
                            opening = false
                            place.value = DrivePlace(folder, entry.file)
                        }
                    },
                ) { entry.video?.let(onVideo) ?: run { place.value = DrivePlace(entry.file) } }
            }
        }
        About(entries.find { it.file == place.value.focused }?.video, source)
    }
}

/** Whether the video is in the library, and how. The name and the size together tell it well enough. */
private fun Clips.signOf(video: DriveVideo): Int? {
    val same = library.clips.filter { it.name == video.name && it.sizeBytes == video.sizeBytes }
    return when {
        same.isEmpty() -> null
        same.any { it.place == null } -> R.string.drive_already
        same.any { it.place is Place.OnComputer } -> R.string.computer_plays
        else -> R.string.drive_plays
    }
}

@Composable
private fun EntryRow(entry: DriveEntry, @StringRes sign: Int?, modifier: Modifier, onClick: () -> Unit) =
    TvRow(modifier, onClick) {
        RowIcon(if (entry.video == null) R.drawable.ic_folder else R.drawable.ic_video)
        Column(Modifier.weight(1f)) {
            Text(entry.name, style = Look.Item, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            if (sign != null) ColorSign(Look.Mint, stringResource(sign), Look.Mint)
        }
        entry.video?.let { Text(shortSize(it.sizeBytes), style = Look.Item) }
    }

/** About the [video] that the remote is on. Without one it is on a folder. */
@Composable
private fun About(video: DriveVideo?, source: FolderSource) = Column(
    modifier = Modifier.width(PanelWidth),
    verticalArrangement = Arrangement.spacedBy(16.dp),
) {
    if (video == null) {
        HintText(stringResource(R.string.drive_folder_hint))
    } else {
        ClipPicture(rememberPicture(video, source), Modifier.fillMaxWidth().aspectRatio(PICTURE_SHAPE))
        HintText(stringResource(source.words.videoHint))
    }
}

/** Only of the one video that the remote stays on: a drive can hold thousands. */
@Composable
private fun rememberPicture(video: DriveVideo, source: FolderSource): ImageBitmap? {
    val oneAtATime = remember { Mutex() }
    var picture by remember(video) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(video) {
        delay(STAYS_MILLIS)
        picture = oneAtATime.withLock {
            withContext(Dispatchers.IO) { source.picture(video) { isActive } }?.asImageBitmap()
        }
    }
    return picture
}
