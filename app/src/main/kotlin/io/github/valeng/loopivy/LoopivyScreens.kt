package io.github.valeng.loopivy

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.valeng.loopivy.companion.homeNetworkAddress
import io.github.valeng.loopivy.core.LibraryUnreadableException
import io.github.valeng.loopivy.core.LibraryUnreadableException.Reason
import io.github.valeng.loopivy.core.SetupStep
import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Screen { SETUP, LIBRARY, PHONE, STORAGE }

/** Back leads home, or to the phone's screen while a clip from there waits for room. */
private class Route(screen: MutableState<Screen>, roomFor: MutableState<RoomFor?>) {
    var screen by screen
    var roomFor by roomFor
        private set

    fun openStorage(clip: RoomFor?) {
        roomFor = clip
        screen = Screen.STORAGE
    }

    fun goBack() {
        screen = if (screen == Screen.STORAGE && roomFor != null) Screen.PHONE else Screen.LIBRARY
    }
}

/** Which screen shows, and where Back leads. The library is home once the setup has been seen. */
@Composable
fun LoopivyScreens(
    setupSteps: List<SetupStep>,
    setupSeen: Boolean,
    onSetupSeen: () -> Unit,
    openClips: () -> Clips,
    onClose: () -> Unit,
    findAddress: () -> InetAddress? = ::homeNetworkAddress,
) {
    val opened = remember { openOrReason(openClips) }
    val screen = rememberSaveable { mutableStateOf(if (setupSeen) Screen.LIBRARY else Screen.SETUP) }
    val roomFor = rememberSaveable { mutableStateOf<RoomFor?>(null) }
    val route = remember { Route(screen, roomFor) }
    val clips = opened.clips

    LaunchedEffect(clips) { withContext(Dispatchers.IO) { clips?.repair() } }
    BackHandler(enabled = route.screen != Screen.LIBRARY && setupSeen) { route.goBack() }
    when {
        route.screen == Screen.SETUP -> SetupScreen(setupSteps) {
            onSetupSeen()
            route.screen = Screen.LIBRARY
        }
        clips == null -> UnreadableScreen(opened.reason, onClose)
        route.screen == Screen.PHONE -> LocalNetworkGate {
            PhoneScreen(clips, route::goBack, route::openStorage, findAddress)
        }
        route.screen == Screen.STORAGE -> StorageScreen(clips, route.roomFor, route::goBack)
        else -> LibraryScreen(
            clips = clips,
            onAdd = { route.screen = Screen.PHONE },
            onStorage = { route.openStorage(null) },
            onSetup = { route.screen = Screen.SETUP },
        )
    }
}

private class Opened(val clips: Clips?, val reason: Reason?)

private fun openOrReason(openClips: () -> Clips): Opened = try {
    Opened(openClips(), null)
} catch (e: LibraryUnreadableException) {
    Opened(null, e.reason)
}

/** The library is still there and untouched, so the only button leaves. */
@Composable
private fun UnreadableScreen(reason: Reason?, onClose: () -> Unit) = TvScreen(stringResource(R.string.library_title)) {
    Message(
        text = if (reason == Reason.NEWER_FORMAT) R.string.library_newer else R.string.library_damaged,
        button = R.string.close,
        onClick = onClose,
    )
}
