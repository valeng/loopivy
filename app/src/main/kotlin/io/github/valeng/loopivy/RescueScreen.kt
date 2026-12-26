package io.github.valeng.loopivy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.valeng.loopivy.media.Shrink

private val WORDS = MakingWords(
    title = R.string.rescue_open,
    running = R.string.rescue_running,
    stopDetail = R.string.rescue_stop_detail,
    failed = R.string.rescue_failed,
    no = R.string.rescue_no,
    back = R.string.rescue_back,
)

/** Makes a version that plays of a video that this TV refused. After [onBack] the video still waits, unless dropped. */
@Composable
fun RescueScreen(clips: Clips, rescue: Rescue, onBack: () -> Unit, onDrop: () -> Unit, onShowClips: () -> Unit) {
    val video = rescue.video
    val making = remember {
        Making(video.name, video.file.length(), rescue.versions) { version, onProgress ->
            clips.rescue(rescue, version, onProgress)
        }
    }
    MakingScreen(
        clips = clips,
        making = making,
        words = WORDS,
        ways = MakingWays(onLeave = onBack, onNo = onDrop),
        offer = { Offer(rescue.versions) },
        result = { clip ->
            BodyText(stringResource(R.string.phone_added, clip.name), ReadingWidth)
            Choices(R.string.phone_show_clips to onShowClips, R.string.rescue_back to onBack)
        },
    )
}

@Composable
private fun Offer(versions: List<Shrink>) {
    val usual = versions.first()
    val full = versions.last()
    val detail = if (full == usual) {
        stringResource(R.string.rescue_detail, usual.width, usual.height)
    } else {
        stringResource(R.string.rescue_detail_two)
    }
    BodyText(detail, ReadingWidth)
    fewerPictures(usual.keepsOneIn, full.keepsOneIn)?.let { HintText(it, ReadingWidth) }
}

/** Null when no version leaves any out. */
@Composable
private fun fewerPictures(usual: Int, full: Int): String? = when {
    full == 1 -> null
    full == usual -> stringResource(R.string.rescue_fewer, usual)
    usual == 1 -> stringResource(R.string.rescue_fewer_full, full)
    else -> stringResource(R.string.rescue_fewer_each, usual, full)
}

/** Which videos wait for an answer, if any. */
@Composable
fun Waiting(rescues: List<Rescue>) {
    val first = rescues.firstOrNull() ?: return
    HintText(pluralStringResource(R.plurals.rescue_waiting, rescues.size, rescues.size, first.video.name), ReadingWidth)
}
