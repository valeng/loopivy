package io.github.valeng.loopivy.phone

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.valeng.loopivy.Look
import io.github.valeng.loopivy.phonelink.Report
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** All that the user has chosen, and what became of it on the TV. */
internal fun LazyListScope.sharedChoices(app: PhoneApp) {
    val choices = app.choices
    val shown = app.shelf.shown
    if (choices.memory.choices.isEmpty()) return item { HintText(stringResource(R.string.shared_none)) }
    shown.forEach { (choice, videos) ->
        item(choice.id) { ChoiceRow(app, choice, videos) }
        if (choice.isFolder) items(videos.orEmpty(), key = SharedVideo::id) { VideoInFolder(app, it) }
    }
}

@Composable
private fun ChoiceRow(app: PhoneApp, choice: Choice, videos: List<SharedVideo>?) {
    val video = videos?.firstOrNull().takeUnless { choice.isFolder }
    var isAsking by remember { mutableStateOf(false) }
    Entry(choice.name, video) {
        when {
            videos == null && choice.isFolder -> HintText(stringResource(R.string.folder_missing))
            videos == null -> HintText(stringResource(R.string.video_missing))
            video == null -> HintText(pluralStringResource(R.plurals.folder_videos, videos.size, videos.size))
            else -> Fate(video, app.choices.memory.report)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (video != null) AgainButton(app, video)
            SmallButton(R.string.take_back, stringResource(R.string.take_back_named, choice.name)) { isAsking = true }
        }
    }
    if (isAsking) {
        val detail = if (choice.isFolder) R.string.take_back_folder else R.string.take_back_video
        TakeBackQuestion(choice.name, detail, { app.choices.remove(choice) }) { isAsking = false }
    }
}

@Composable
private fun TakeBackQuestion(name: String, @StringRes detail: Int, onYes: () -> Unit, onLeave: () -> Unit) = Question(
    title = stringResource(R.string.take_back_question, name),
    detail = stringResource(detail),
    yes = R.string.take_back,
    no = R.string.keep,
    onYes = {
        onLeave()
        onYes()
    },
    onNo = onLeave,
)

@Composable
private fun VideoInFolder(app: PhoneApp, video: SharedVideo) = Entry(video.name, video) {
    Fate(video, app.choices.memory.report)
    AgainButton(app, video)
}

/** What became of it on the TV. */
@Composable
private fun Fate(video: SharedVideo, report: Report) {
    val refusal = report.refused[video.id]
    when {
        video.id in report.taken -> DoneSign(stringResource(R.string.video_on_tv))
        refusal != null -> HintText(refusal.reason)
        else -> HintText(stringResource(R.string.video_waiting))
    }
}

/** For one that the user has deleted on the TV, or that the TV did not take. */
@Composable
private fun AgainButton(app: PhoneApp, video: SharedVideo) {
    if (video.id !in app.choices.memory.report.refused) return
    SmallButton(R.string.video_again, stringResource(R.string.video_again_named, video.name)) {
        app.choices.shareAgain(video.id)
    }
}

@Composable
private fun Entry(name: String, video: SharedVideo?, details: @Composable () -> Unit) = Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    if (video != null) Picture(video) else FolderSign()
    Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
        BasicText(name, style = Letters.Name, maxLines = 2, overflow = TextOverflow.Ellipsis)
        details()
    }
}

@Composable
private fun Picture(video: SharedVideo) {
    val resolver = LocalContext.current.contentResolver
    val picture by produceState<ImageBitmap?>(null, video.uri, video.changedAtMillis) {
        value = withContext(Dispatchers.IO) { resolver.pictureOf(video.uri)?.asImageBitmap() }
    }
    Frame { picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
}

@Composable
private fun FolderSign() = Frame { Image(painterResource(R.drawable.ic_folder), null, Modifier.size(28.dp)) }

@Composable
private fun Frame(content: @Composable () -> Unit) = Box(
    modifier = Modifier.size(width = 104.dp, height = 60.dp).clip(Look.PictureShape).background(Look.Raised),
    contentAlignment = Alignment.Center,
) { content() }
