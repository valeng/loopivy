package io.github.valeng.loopivy

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.tv.material3.Text
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.DriveFullException
import io.github.valeng.loopivy.core.NotEnoughSpaceException
import io.github.valeng.loopivy.media.ClipCannotPlayException
import io.github.valeng.loopivy.media.RemakeException
import io.github.valeng.loopivy.media.Shrink
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** What the screen says around the work itself. */
class MakingWords(
    @StringRes val title: Int,
    @StringRes val running: Int,
    @StringRes val stopDetail: Int,
    /** With room for a technical code. */
    @StringRes val failed: Int,
    /** When the new version could not be written. */
    @StringRes val notSaved: Int,
    @StringRes val no: Int,
    @StringRes val back: Int,
)

/** A new version of a video that takes [sizeBytes] now. [run] makes the one that the user chose from [versions]. */
class Making(
    val name: String,
    val sizeBytes: Long,
    val versions: List<Shrink>,
    /** Not for the main thread. */
    val run: (version: Shrink, onProgress: (Int) -> Unit) -> Clip,
)

/** Back leads to [onLeave], also after a failure. [onNo] is a no to the offer. */
class MakingWays(val onLeave: () -> Unit, val onNo: () -> Unit)

private sealed interface MakingState {
    data object Offered : MakingState
    data class Running(val percent: Int) : MakingState
    data class Done(val clip: Clip) : MakingState
    data class Failed(val problem: IOException) : MakingState
}

/** The video itself is left alone. */
private class MakingWork(private val making: Making) {
    var state by mutableStateOf<MakingState>(MakingState.Offered)
        private set

    /** The chosen one, or all of them while the user chooses. */
    var versions by mutableStateOf(making.versions)
        private set

    @Volatile
    private var cancelled = false

    fun begin(version: Shrink) {
        cancelled = false
        versions = listOf(version)
        state = MakingState.Running(0)
    }

    /** After [begin], and not on the main thread. */
    fun run() {
        state = try {
            MakingState.Done(making.run(versions.single(), ::show))
        } catch (e: IOException) {
            if (cancelled) offerAgain() else MakingState.Failed(e)
        }
    }

    private fun offerAgain(): MakingState {
        versions = making.versions
        return MakingState.Offered
    }

    private fun show(percent: Int) {
        if (cancelled) throw IOException("Cancelled")
        state = MakingState.Running(percent)
    }

    /** Nothing is added, unless the new version is already there. */
    fun cancel() {
        cancelled = true
    }
}

/** From the offer to the result. Leaving the screen stops the work. */
@Composable
fun MakingScreen(
    clips: Clips,
    making: Making,
    words: MakingWords,
    ways: MakingWays,
    offer: @Composable () -> Unit,
    result: @Composable (Clip) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val work = remember { MakingWork(making) }
    val state = work.state
    val running = state is MakingState.Running
    LifecycleStartEffect(work) { onStopOrDispose { work.cancel() } }

    TvScreen(stringResource(words.title), if (running) Modifier.keepScreenOn() else Modifier) {
        rememberLeaving(running, stopQuestion(words), ways.onLeave)
        SizeChange(making, if (state is MakingState.Done) shortSize(state.clip.sizeBytes) else atMost(work.versions))
        when (state) {
            MakingState.Offered -> {
                offer()
                HintText(stringResource(R.string.shrink_time))
                val starts = making.versions.map { version ->
                    startText(version, isOnly = making.versions.size == 1) to {
                        work.begin(version)
                        scope.launch(Dispatchers.IO) { work.run() }
                        Unit
                    }
                }
                ChoicesIn(starts + (stringResource(words.no) to ways.onNo))
            }
            is MakingState.Running -> {
                Progress(stringResource(words.running), state.percent)
                Choices(R.string.shrink_cancel to work::cancel)
            }
            is MakingState.Done -> result(state.clip)
            is MakingState.Failed -> {
                BodyText(reasonOf(state.problem, clips, words), ReadingWidth)
                Choices(words.back to ways.onLeave)
            }
        }
    }
}

@Composable
private fun startText(version: Shrink, isOnly: Boolean) =
    if (isOnly) stringResource(R.string.shrink_start) else pictureOf(version)

/** Such as "3840 × 2160". */
@Composable
private fun pictureOf(version: Shrink) = stringResource(R.string.making_picture, version.width, version.height)

@Composable
private fun atMost(versions: List<Shrink>): String {
    val sizes = versions.map { shortSize(it.sizeBytes) }
    val size = if (sizes.size == 1) sizes.single() else stringResource(R.string.making_or, sizes.first(), sizes.last())
    return stringResource(R.string.shrink_at_most, size)
}

@Composable
private fun reasonOf(problem: IOException, clips: Clips, words: MakingWords): String = when (problem) {
    is RemakeException -> stringResource(words.failed, problem.code)
    is NotEnoughSpaceException, is DriveFullException, is ClipCannotPlayException -> clips.explain(problem)
    else -> stringResource(words.notSaved)
}

@Composable
private fun stopQuestion(words: MakingWords) = Question(
    text = stringResource(R.string.shrink_stop_question),
    detail = stringResource(words.stopDetail),
    keep = stringResource(R.string.shrink_stop_keep),
    confirm = stringResource(R.string.shrink_stop_confirm),
)

/** What it is all about, so it stays on the screen from the offer to the result. */
@Composable
private fun SizeChange(making: Making, after: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ClipTitle(making.name)
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.shrink_before, shortSize(making.sizeBytes)), style = Look.Question)
            Text("→", style = Look.Question, color = Look.Quiet)
            Text(after, style = Look.Question, color = Look.Mint)
        }
    }
}
