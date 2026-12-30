package io.github.valeng.loopivy

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.tv.material3.Text

/** Text over the whole width of a TV is hard to follow. */
private val TextWidth = 820.dp

/** More would push the buttons off the screen when each takes two lines. */
internal const val MOST_POINTS = 3

/** What the same steps say about an update, and about the part for YouTube links. Some name the version. */
private enum class Words(
    @StringRes val title: Int,
    @StringRes val checking: Int,
    @StringRes val downloading: Int,
    @StringRes val asking: Int,
    @StringRes val installed: Int,
    @StringRes val stop: Int,
    @StringRes val leave: Int,
) {
    UPDATE(
        R.string.update_title, R.string.update_checking, R.string.update_downloading, R.string.update_asking,
        R.string.update_installed, R.string.update_stop_detail, R.string.update_leave,
    ),
    PART(
        R.string.part_title, R.string.part_checking, R.string.part_downloading, R.string.part_asking,
        R.string.part_installed, R.string.part_stop_detail, R.string.part_leave,
    ),
}

private val Updates.words get() = if (offersPart) Words.PART else Words.UPDATE

/**
 * Every step of the update, with the switch for the [daily] look, or of adding the part for YouTube links. Leaving ends
 * what is running.
 */
@Composable
fun UpdateScreen(
    updates: Updates,
    onLeave: () -> Unit,
    daily: DailyLook? = null,
) = TvScreen(stringResource(updates.words.title)) {
    val state = updates.state
    val leave = rememberLeaving(state is UpdateState.Downloading, questionAbout(state, updates.words)) {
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
    if (daily != null && !state.isBusy) DailySwitch(daily)
}

/** The switch would only be in the way. */
private val UpdateState.isBusy
    get() = this is UpdateState.Checking || this is UpdateState.Ready && this !is UpdateState.Found

/** There is a release to install. */
@Composable
private fun ReadyStep(state: UpdateState.Ready, updates: Updates, onLeave: () -> Unit) {
    val version = state.install.release.version.toString()
    val install = { updates.install(state.install) }
    when (state) {
        is UpdateState.Found -> {
            Found(state.install, updates.installedVersion)
            Choices(R.string.update_install to install, R.string.update_not_now to onLeave)
        }
        is UpdateState.NotAllowed -> NotAllowed(onLeave)
        is UpdateState.Downloading -> {
            Progress(stringResource(updates.words.downloading, version), state.percent)
            Choices(R.string.update_cancel to updates::cancel)
        }
        is UpdateState.Installing -> {
            Explanation(stringResource(updates.words.asking, version))
            Choices(R.string.update_ask_again to install, R.string.update_not_now to onLeave)
        }
    }
}

@Composable
private fun OtherStep(state: UpdateState, updates: Updates, onLeave: () -> Unit) {
    val back = updates.words.leave to onLeave
    when (state) {
        is UpdateState.Checking -> {
            Explanation(stringResource(updates.words.checking))
            Choices(R.string.update_cancel to onLeave)
        }
        is UpdateState.UpToDate -> {
            Explanation(stringResource(R.string.update_up_to_date, updates.installedVersion))
            Choices(back)
        }
        is UpdateState.Installed -> {
            Explanation(stringResource(updates.words.installed, state.install.release.version.toString()))
            Choices(back)
        }
        is UpdateState.Failed -> {
            Explanation(stringResource(state.problem.text))
            Choices(R.string.update_try_again to updates::again, back)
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
private fun Found(
    install: Install,
    installedVersion: String,
) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val size = shortSize(install.sizeBytes)
    val detail = if (install.isPart) {
        Explanation(stringResource(R.string.part_found))
        stringResource(R.string.part_found_detail, size)
    } else {
        Explanation(stringResource(R.string.update_found, install.release.version.toString()))
        News(install.release.news)
        stringResource(R.string.update_found_detail, installedVersion, size)
    }
    HintText(detail, Modifier.width(TextWidth))
}

/** What is new, in short. All of it is on GitHub. */
@Composable
private fun News(points: List<String>) {
    for (point in points.take(MOST_POINTS)) {
        Text(
            text = stringResource(R.string.update_news_point, point),
            modifier = Modifier.width(TextWidth),
            style = Look.Hint,
            color = Look.Text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val others = points.size - MOST_POINTS
    if (others > 0) HintText(pluralStringResource(R.plurals.update_news_more, others, others))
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
private fun questionAbout(state: UpdateState, words: Words) = Question(
    text = stringResource(R.string.phone_stop_question),
    detail = stringResource(
        words.stop,
        (state as? UpdateState.Downloading)?.install?.release?.version?.toString().orEmpty(),
    ),
    keep = stringResource(R.string.update_stop_keep),
    confirm = stringResource(R.string.update_stop_confirm),
)
