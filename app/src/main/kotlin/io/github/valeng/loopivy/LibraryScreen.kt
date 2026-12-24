package io.github.valeng.loopivy

import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.media.pictureOf
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Room for the focused row, which grows a little. */
private val ListMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp)

@Composable
fun LibraryScreen(clips: Clips, onAdd: () -> Unit, onSetup: () -> Unit) {
    val scope = rememberCoroutineScope()
    val addButton = rememberFirstFocus()
    var askAbout by remember { mutableStateOf<Clip?>(null) }
    var saveFailed by remember { mutableStateOf(false) }

    fun save(change: () -> Unit) = scope.launch {
        saveFailed = !withContext(Dispatchers.IO) { succeeds(change) }
    }

    TvScreen(stringResource(R.string.library_title)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = onAdd, modifier = Modifier.focusRequester(addButton)) {
                Text(stringResource(R.string.library_add))
            }
            OutlinedButton(onClick = onSetup) { Text(stringResource(R.string.library_setup)) }
        }
        if (saveFailed) BodyText(stringResource(R.string.library_save_failed))
        if (clips.library.clips.isEmpty()) {
            BodyText(stringResource(R.string.library_empty))
        } else {
            HintText(stringResource(R.string.library_hint))
            ClipList(clips, onChoose = { save { clips.choose(it) } }, onDelete = { askAbout = it })
        }
        askAbout?.let { clip ->
            DeleteQuestion(clip, isPlaying = clip == clips.library.chosenClip) { confirmed ->
                askAbout = null
                if (confirmed) {
                    // The row that has the focus is about to go.
                    addButton.requestFocus()
                    save { clips.delete(clip) }
                }
            }
        }
    }
}

private fun succeeds(change: () -> Unit): Boolean = try {
    change()
    true
} catch (_: IOException) {
    false
}

@Composable
private fun ClipList(clips: Clips, onChoose: (Clip) -> Unit, onDelete: (Clip) -> Unit) {
    val library = clips.library
    val pictures = rememberPictures(clips)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = ListMargin,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(library.clips, key = { it.id }, contentType = { "clip" }) { clip ->
            ClipRow(clip, clip.id == library.chosenClipId, pictures[clip.id], onChoose, onDelete)
        }
    }
}

/** One after the other, because a weak TV has few decoders and the wallpaper uses one. */
@Composable
private fun rememberPictures(clips: Clips): Map<String, ImageBitmap> {
    val pictures = remember { mutableStateMapOf<String, ImageBitmap>() }
    val all = clips.library.clips
    LaunchedEffect(all) {
        for (clip in all.filterNot { it.id in pictures }) {
            val picture = withContext(Dispatchers.IO) { pictureOf(clips.fileOf(clip)) }
            if (picture != null) pictures[clip.id] = picture.asImageBitmap()
        }
    }
    return pictures
}

@Composable
private fun ClipRow(
    clip: Clip,
    isPlaying: Boolean,
    picture: ImageBitmap?,
    onChoose: (Clip) -> Unit,
    onDelete: (Clip) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
        ListItem(
            selected = isPlaying,
            onClick = { onChoose(clip) },
            modifier = Modifier.weight(1f),
            leadingContent = { ClipPicture(picture) },
            headlineContent = {
                Text(
                    text = clip.name,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            supportingContent = {
                val size = Formatter.formatShortFileSize(LocalContext.current, clip.sizeBytes)
                val text = if (isPlaying) stringResource(R.string.library_playing, size) else size
                Text(text, style = MaterialTheme.typography.bodyLarge)
            },
        )
        OutlinedButton(onClick = { onDelete(clip) }) { Text(stringResource(R.string.library_delete)) }
    }
}

@Composable
private fun ClipPicture(picture: ImageBitmap?) {
    Box(Modifier.size(width = 112.dp, height = 63.dp).clip(MaterialTheme.shapes.small).background(Color.Black)) {
        if (picture != null) {
            Image(picture, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun DeleteQuestion(clip: Clip, isPlaying: Boolean, onAnswer: (Boolean) -> Unit) = ConfirmDialog(
    question = stringResource(R.string.delete_question, clip.name),
    detail = stringResource(if (isPlaying) R.string.delete_detail_playing else R.string.delete_detail),
    keep = stringResource(R.string.delete_keep),
    confirm = stringResource(R.string.library_delete),
    onAnswer = onAnswer,
)
