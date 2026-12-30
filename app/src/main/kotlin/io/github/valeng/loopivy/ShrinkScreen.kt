package io.github.valeng.loopivy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.media.Shrink

private val WORDS = MakingWords(
    title = R.string.shrink_title,
    running = R.string.shrink_running,
    stopDetail = R.string.shrink_stop_detail,
    failed = R.string.shrink_failed,
    notSaved = R.string.library_save_failed,
    no = R.string.shrink_not_now,
    back = R.string.shrink_back,
)

/** Makes a smaller version of [clip]. [onLeave] gets it when it is to take the place of [clip]. */
@Composable
fun ShrinkScreen(clips: Clips, clip: Clip, shrink: Shrink, onLeave: (Clip?) -> Unit) {
    val making = remember {
        Making(clip.name, clip.sizeBytes, listOf(shrink)) { version, onProgress ->
            clips.shrink(clip, version, onProgress)
        }
    }
    val leave = { onLeave(null) }
    MakingScreen(
        clips = clips,
        making = making,
        words = WORDS,
        ways = MakingWays(onLeave = leave, onNo = leave),
        offer = { BodyText(stringResource(R.string.shrink_detail, shrink.width, shrink.height), ReadingWidth) },
        result = { small -> Result(onKeepBoth = leave) { onLeave(small) } },
    )
}

/** Back and the first button both keep everything. */
@Composable
private fun Result(onKeepBoth: () -> Unit, onReplace: () -> Unit) {
    BodyText(stringResource(R.string.shrink_done), ReadingWidth)
    HintText(stringResource(R.string.shrink_done_detail))
    Choices(R.string.shrink_keep_both to onKeepBoth, R.string.shrink_replace to onReplace)
}
