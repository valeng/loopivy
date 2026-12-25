package io.github.valeng.loopivy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.valeng.loopivy.core.Release

/** Text over the whole width of a TV is hard to follow. */
private val TextWidth = 820.dp

/** Every step of the update. Leaving ends what is running. */
@Composable
fun UpdateScreen(updates: Updates, onLeave: () -> Unit) = TvScreen(stringResource(R.string.update_title)) {
    val state = updates.state
    val leave = rememberLeaving(state is UpdateState.Downloading, questionAbout(state)) {
        updates.cancel()
        onLeave()
    }
    LifecycleResumeEffect(updates) {
        updates.onReturn()
        onPauseOrDispose { }
    }
    // Each step has its own buttons, and the first of them gets the focus.
    key(state::class) {
        if (state is UpdateState.Ready) ReadyStep(state, updates, leave) else OtherStep(state, updates, leave)
    }
}

/** There is a release to install. */
@Composable
private fun ReadyStep(state: UpdateState.Ready, updates: Updates, onLeave: () -> Unit) {
    val version = state.release.version.toString()
    val install = { updates.install(state.release) }
    when (state) {
        is UpdateState.Found -> {
            Found(state.release, updates.installedVersion)
            Choices(R.string.update_install to install, R.string.update_not_now to onLeave)
        }
        is UpdateState.NotAllowed -> NotAllowed(onLeave)
        is UpdateState.Downloading -> {
            Progress(stringResource(R.string.update_downloading, version), state.percent)
            Choices(R.string.update_cancel to updates::cancel)
        }
        is UpdateState.Installing -> {
            Explanation(stringResource(R.string.update_asking, version))
            Choices(R.string.update_ask_again to install, R.string.update_not_now to onLeave)
        }
    }
}

@Composable
private fun OtherStep(state: UpdateState, updates: Updates, onLeave: () -> Unit) {
    val back = R.string.update_leave to onLeave
    when (state) {
        is UpdateState.Checking -> {
            Explanation(stringResource(R.string.update_checking))
            Choices(R.string.update_cancel to onLeave)
        }
        is UpdateState.UpToDate -> {
            Explanation(stringResource(R.string.update_up_to_date, updates.installedVersion))
            Choices(back)
        }
        is UpdateState.Installed -> {
            Explanation(stringResource(R.string.update_installed, state.release.version.toString()))
            Choices(back)
        }
        is UpdateState.Failed -> {
            Explanation(stringResource(state.problem.text))
            Choices(R.string.update_try_again to updates::check, back)
        }
        else -> {
            Explanation(stringResource(R.string.update_idle))
            Choices(R.string.update_check to updates::check, back)
        }
    }
}

@Composable
private fun Explanation(text: String) = BodyText(text, Modifier.width(TextWidth))

@Composable
private fun Found(release: Release, installedVersion: String) = Column {
    Explanation(stringResource(R.string.update_found, release.version.toString()))
    HintText(
        text = stringResource(R.string.update_found_detail, installedVersion, shortSize(release.sizeBytes)),
        modifier = Modifier.width(TextWidth),
    )
}

@Composable
private fun NotAllowed(onLeave: () -> Unit) {
    val context = LocalContext.current
    val switch = remember(context) { context.installSwitch() }
    Explanation(stringResource(R.string.update_not_allowed))
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        NumberedStep(1, stringResource(switch.step))
        NumberedStep(2, stringResource(R.string.update_come_back))
    }
    Choices(R.string.update_open_settings to context::openInstallSwitch, R.string.update_not_now to onLeave)
    HintText(stringResource(switch.place), Modifier.width(TextWidth))
}

@Composable
private fun questionAbout(state: UpdateState) = Question(
    text = stringResource(R.string.update_stop_question),
    detail = stringResource(
        R.string.update_stop_detail,
        (state as? UpdateState.Downloading)?.release?.version?.toString().orEmpty(),
    ),
    keep = stringResource(R.string.update_stop_keep),
    confirm = stringResource(R.string.update_stop_confirm),
)
