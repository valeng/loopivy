package io.github.valeng.loopivy.phone

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource

/** What became of it on the TV, and what this phone does about it. */
@Composable
internal fun Fate(app: PhoneApp, video: SharedVideo) {
    val report = app.choices.memory.report
    val refusal = report.refused[video.id]
    when {
        video.id in report.taken -> DoneSign(stringResource(R.string.video_on_tv))
        refusal != null -> HintText(refusal.reason)
        else -> HintText(stringResource(R.string.video_waiting))
    }
    VersionState(app, video, isRefused = refusal?.instead != null)
    // The TV has forgotten it by now, but the user still wants to know why there is another version on his TV.
    val reason = app.choices.memory.versions[video.id]?.reason
    if (refusal == null && reason != null) HintText(stringResource(R.string.version_reason, reason))
}

@Composable
private fun VersionState(app: PhoneApp, video: SharedVideo, isRefused: Boolean) {
    val version = app.choices.memory.versions[video.id]
    val progress = app.progressOf(video)
    val missing = app.versions.missingBytes[video.id]
    when {
        version == null -> Unit
        version.file != null -> HintText(stringResource(R.string.version_made, sizeText(version.sizeBytes)))
        missing != null -> HintText(stringResource(R.string.version_no_space, sizeText(missing)))
        progress != null -> HintText(stringResource(R.string.version_making, progress.percent))
        version.isWanted -> HintText(stringResource(R.string.version_next))
        // Not for a clip that the user has deleted on the TV.
        isRefused -> HintText(stringResource(R.string.version_failed))
    }
}

private fun PhoneApp.progressOf(video: SharedVideo) = versions.progress?.takeIf { it.id == video.id }

@Composable
private fun sizeText(bytes: Long) = Formatter.formatShortFileSize(LocalContext.current, bytes)

/** For one that the user has deleted on the TV, or that the TV did not take and this phone cannot help with. */
@Composable
internal fun AgainButton(app: PhoneApp, video: SharedVideo) {
    val isInWork = app.progressOf(video) != null || app.choices.memory.versions[video.id]?.isWanted == true
    if (isInWork || video.id !in app.choices.memory.report.refused) return
    SmallButton(R.string.video_again, stringResource(R.string.video_again_named, video.name)) {
        app.choices.shareAgain(video.id)
    }
}
