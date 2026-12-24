package io.github.valeng.loopivy

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.valeng.loopivy.core.LibraryUnreadableException
import io.github.valeng.loopivy.core.LibraryUnreadableException.Reason
import io.github.valeng.loopivy.core.SetupStep

private enum class Screen { SETUP, LIBRARY, PHONE, STORAGE }

/** Which screen shows, and where Back leads. The library is home once the setup has been seen. */
@Composable
fun LoopivyScreens(
    setupSteps: List<SetupStep>,
    setupSeen: Boolean,
    onSetupSeen: () -> Unit,
    openClips: () -> Clips,
    onClose: () -> Unit,
) {
    val opened = remember { openOrReason(openClips) }
    var screen by rememberSaveable { mutableStateOf(if (setupSeen) Screen.LIBRARY else Screen.SETUP) }
    val clips = opened.clips

    BackHandler(enabled = screen != Screen.LIBRARY && setupSeen) { screen = Screen.LIBRARY }
    when {
        screen == Screen.SETUP -> SetupScreen(setupSteps) {
            onSetupSeen()
            screen = Screen.LIBRARY
        }
        clips == null -> UnreadableScreen(opened.reason, onClose)
        screen == Screen.PHONE -> LocalNetworkGate { PhoneScreen(clips, onLeave = { screen = Screen.LIBRARY }) }
        screen == Screen.STORAGE -> StorageScreen(clips, onLeave = { screen = Screen.LIBRARY })
        else -> LibraryScreen(
            clips = clips,
            onAdd = { screen = Screen.PHONE },
            onStorage = { screen = Screen.STORAGE },
            onSetup = { screen = Screen.SETUP },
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
