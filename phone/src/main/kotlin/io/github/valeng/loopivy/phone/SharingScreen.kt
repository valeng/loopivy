package io.github.valeng.loopivy.phone

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.valeng.loopivy.Look
import io.github.valeng.loopivy.phonelink.SealKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** A little longer than the TV waits between two questions while all is well. */
private const val HERE_MILLIS = 6 * 60_000L
private const val LOOK_MILLIS = 5_000L

private val Margin = PaddingValues(horizontal = 18.dp, vertical = 20.dp)

/** Everything that the app has to show and to do. */
@Composable
fun SharingScreen(app: PhoneApp) {
    val memory = app.choices.memory
    val picks = rememberPicks(app)
    LookAtVideos(app.shelf, memory)

    Box(Modifier.fillMaxSize().background(Look.Night), Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxHeight(),
            contentPadding = WindowInsets.safeDrawing.asPaddingValues() + Margin,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { Title() }
            item { if (memory.key == null) HowToLink() else SharingPanel(app) }
            item { ChooseButtons(picks) }
            item { Header(R.string.shared_title) }
            sharedChoices(app)
            if (memory.key != null) item { ForgetButton(app) }
        }
    }
}

@Composable
private fun Title() = Row(
    horizontalArrangement = Arrangement.spacedBy(14.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Image(painterResource(R.drawable.ic_launcher), null, Modifier.size(48.dp).clip(Look.ButtonShape))
    BasicText(stringResource(R.string.app_name), Modifier.semantics { heading() }, style = Letters.Title)
}

@Composable
private fun HowToLink() = Panel {
    Header(R.string.link_title)
    val steps = listOf(R.string.link_step_open, R.string.link_step_scan, R.string.link_step_press)
    steps.forEachIndexed { index, text -> NumberedStep(index + 1, text) }
}

@Composable
private fun SharingPanel(app: PhoneApp) = Panel {
    val context = LocalContext.current
    val access = rememberNetworkAccess(context::updateSharing)
    val share = { isOn: Boolean ->
        app.choices.share(isOn)
        context.updateSharing()
    }
    if (!app.choices.memory.isOn) {
        Header(R.string.sharing_off)
        BodyText(stringResource(R.string.sharing_off_text))
        return@Panel WideButton(R.string.sharing_start, isMain = true) { share(true) }
    }
    Header(R.string.sharing_on)
    if (access.isAllowed) {
        // Android asks one thing at a time, and without the network there is nothing to show.
        AskForNotice(context::updateSharing)
        TvState(app.askedAt, context::openAppSettings)
    } else {
        BodyText(stringResource(R.string.network_refused))
        WideButton(R.string.network_allow, isMain = true, onClick = access.ask)
    }
    WideButton(R.string.sharing_stop) { share(false) }
    if (access.isAllowed) NoticeChoice()
}

/** The TV asks now and then, so it is there as long as its last question is not old. */
@Composable
private fun TvState(askedAt: Long?, openSettings: () -> Unit) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(LOOK_MILLIS)
        }
    }
    if (askedAt != null && now - askedAt < HERE_MILLIS) {
        DoneSign(stringResource(R.string.tv_here))
    } else {
        BodyText(stringResource(R.string.tv_away))
        HintText(stringResource(R.string.tv_away_hint))
        WideButton(R.string.open_settings, onClick = openSettings)
    }
}

@Composable
private fun ChooseButtons(picks: Picks) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    WideButton(R.string.choose_videos, isMain = true, onClick = picks.videos)
    WideButton(R.string.choose_folder, onClick = picks.folder)
    HintText(stringResource(R.string.choose_hint))
}

@Composable
private fun ForgetButton(app: PhoneApp) {
    val context = LocalContext.current
    var isAsking by remember { mutableStateOf(false) }
    WideButton(R.string.forget) { isAsking = true }
    if (isAsking) {
        Question(
            title = stringResource(R.string.forget_question),
            detail = stringResource(R.string.forget_detail),
            yes = R.string.forget,
            no = R.string.link_no,
            onYes = {
                isAsking = false
                app.choices.forgetTv()
                context.updateSharing()
            },
            onNo = { isAsking = false },
        )
    }
}

/** Asks the user whether the TV of the page, and not some website, may link. */
@Composable
fun LinkAnswer(request: LinkRequest, isLinked: Boolean, onLink: (SealKey) -> Unit, onLeave: () -> Unit) {
    val key = request.key ?: return Question(
        title = stringResource(R.string.link_title),
        detail = stringResource(R.string.link_broken),
        yes = R.string.ok,
        no = null,
        onYes = onLeave,
        onNo = onLeave,
    )
    val warning = if (isLinked) "\n\n" + stringResource(R.string.link_replaces) else ""
    Question(
        title = stringResource(R.string.link_question),
        detail = stringResource(R.string.link_detail) + warning,
        yes = R.string.link_yes,
        no = R.string.link_no,
        onYes = { onLink(key) },
        onNo = onLeave,
    )
}

/** While the screen shows, a new video in a folder appears by itself. */
@Composable
private fun LookAtVideos(shelf: LoopShelf, memory: Memory) {
    LaunchedEffect(memory.choices, memory.again) {
        while (true) {
            withContext(Dispatchers.IO) { shelf.look() }
            delay(LOOK_MILLIS)
        }
    }
}
