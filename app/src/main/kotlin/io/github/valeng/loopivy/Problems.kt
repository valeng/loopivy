package io.github.valeng.loopivy

import android.content.Context
import android.text.format.Formatter
import android.util.Log
import androidx.annotation.StringRes
import io.github.valeng.loopivy.companion.ExplainedException
import io.github.valeng.loopivy.companion.NotAVideoException
import io.github.valeng.loopivy.core.DriveFullException
import io.github.valeng.loopivy.core.NotEnoughSpaceException
import io.github.valeng.loopivy.media.ClipCannotPlayException
import io.github.valeng.loopivy.media.ClipCutException
import io.github.valeng.loopivy.media.ClipProblem
import io.github.valeng.loopivy.media.R as MediaText
import io.github.valeng.loopivy.media.RemakeException
import io.github.valeng.loopivy.media.describe
import io.github.valeng.loopivy.media.what
import java.io.IOException

/**
 * What happened and what to do next, for the user. [cutOff] is for a video that stopped arriving, because the advice
 * then depends on where it comes from.
 */
fun Context.explain(problem: IOException, @StringRes cutOff: Int): String {
    // The user gets our words. A bug report needs the real ones.
    Log.w("Loopivy", problem)
    return textFor(problem, cutOff)
}

/** Null when this TV did not refuse the video. */
private fun Context.refusal(problem: IOException): String? = when (problem) {
    is ClipCannotPlayException -> problem.problem.describe(resources)
    is RescueException -> getString(R.string.rescue_reason, problem.problem.what(resources))
    is DriveRescueException -> getString(R.string.drive_rescue_reason, problem.problem.what(resources))
    is NotAVideoException -> ClipProblem.NoVideo.describe(resources)
    else -> null
}

private fun Context.textFor(problem: IOException, @StringRes cutOff: Int): String = refusal(problem) ?: when (problem) {
    is ClipCutException -> getString(MediaText.string.clip_cannot_cut)
    is RemakeException -> getString(MediaText.string.clip_cannot_cut_exactly, problem.code)
    is ExplainedException -> getString(problem.text)
    is NotEnoughSpaceException -> noSpace(R.string.transfer_no_space, problem.neededBytes, problem.freeBytes)
    is DriveFullException -> noSpace(R.string.drive_no_space, problem.neededBytes, problem.freeBytes)
    else -> getString(cutOff)
}

private fun Context.noSpace(@StringRes text: Int, neededBytes: Long, freeBytes: Long) =
    getString(text, Formatter.formatShortFileSize(this, neededBytes), Formatter.formatShortFileSize(this, freeBytes))
