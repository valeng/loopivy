package io.github.valeng.loopivy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.NotEnoughSpaceException
import io.github.valeng.loopivy.media.Shrink
import io.github.valeng.loopivy.media.ShrinkException
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private val TextWidth = Modifier.width(720.dp)

private sealed interface ShrinkState {
    data object Offered : ShrinkState
    data class Running(val percent: Int) : ShrinkState
    data class Done(val small: Clip) : ShrinkState

    /** Without a [reason] it could not be saved. */
    data class Failed(val reason: String?) : ShrinkState
}

/** Makes the smaller version of [clip]. The clip itself is left alone. */
private class ShrinkWork(private val clips: Clips, private val clip: Clip, private val shrink: Shrink) {
    var state by mutableStateOf<ShrinkState>(ShrinkState.Offered)
        private set

    @Volatile
    private var cancelled = false

    fun begin() {
        cancelled = false
        state = ShrinkState.Running(0)
    }

    /** After [begin], and not on the main thread. */
    fun run() {
        state = try {
            ShrinkState.Done(clips.shrink(clip, shrink, ::show))
        } catch (e: IOException) {
            if (cancelled) ShrinkState.Offered else ShrinkState.Failed(reasonOf(e))
        }
    }

    private fun show(percent: Int) {
        if (cancelled) throw IOException("Cancelled")
        state = ShrinkState.Running(percent)
    }

    private fun reasonOf(problem: IOException): String? =
        if (problem is ShrinkException || problem is NotEnoughSpaceException) clips.explain(problem) else null

    /** Nothing is added, unless the smaller version is already there. */
    fun cancel() {
        cancelled = true
    }
}

/** [onLeave] gets the smaller version when it is to take the place of [clip]. Leaving the screen stops the work. */
@Composable
fun ShrinkScreen(clips: Clips, clip: Clip, shrink: Shrink, onLeave: (Clip?) -> Unit) {
    val scope = rememberCoroutineScope()
    val work = remember { ShrinkWork(clips, clip, shrink) }
    val state = work.state
    val running = state is ShrinkState.Running
    LifecycleStartEffect(work) { onStopOrDispose { work.cancel() } }

    TvScreen(stringResource(R.string.shrink_title), if (running) Modifier.keepScreenOn() else Modifier) {
        val leave = rememberLeaving(running, stopQuestion(), onLeave = { onLeave(null) })
        val atMost = stringResource(R.string.shrink_at_most, shortSize(shrink.sizeBytes))
        SizeChange(clip, if (state is ShrinkState.Done) shortSize(state.small.sizeBytes) else atMost)
        when (state) {
            ShrinkState.Offered -> Offer(shrink, leave) {
                work.begin()
                scope.launch(Dispatchers.IO) { work.run() }
            }
            is ShrinkState.Running -> {
                Progress(stringResource(R.string.shrink_running), state.percent)
                Choices(R.string.shrink_cancel to work::cancel)
            }
            is ShrinkState.Done -> Result(leave) { onLeave(state.small) }
            is ShrinkState.Failed -> {
                BodyText(state.reason ?: stringResource(R.string.library_save_failed), TextWidth)
                Choices(R.string.shrink_back to leave)
            }
        }
    }
}

@Composable
private fun stopQuestion() = Question(
    text = stringResource(R.string.shrink_stop_question),
    detail = stringResource(R.string.shrink_stop_detail),
    keep = stringResource(R.string.shrink_stop_keep),
    confirm = stringResource(R.string.shrink_stop_confirm),
)

/** What it is all about, so it stays on the screen from the offer to the result. */
@Composable
private fun SizeChange(clip: Clip, after: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(clip.name, style = Look.ClipName, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.shrink_before, shortSize(clip.sizeBytes)), style = Look.Question)
            Text("→", style = Look.Question, color = Look.Quiet)
            Text(after, style = Look.Question, color = Look.Mint)
        }
    }
}

@Composable
private fun Offer(shrink: Shrink, onLeave: () -> Unit, onStart: () -> Unit) {
    BodyText(stringResource(R.string.shrink_detail, shrink.width, shrink.height), TextWidth)
    HintText(stringResource(R.string.shrink_time))
    Choices(R.string.shrink_start to onStart, R.string.shrink_not_now to onLeave)
}

/** Back and the first button both keep everything. */
@Composable
private fun Result(onKeepBoth: () -> Unit, onReplace: () -> Unit) {
    BodyText(stringResource(R.string.shrink_done), TextWidth)
    HintText(stringResource(R.string.shrink_done_detail))
    Choices(R.string.shrink_keep_both to onKeepBoth, R.string.shrink_replace to onReplace)
}
