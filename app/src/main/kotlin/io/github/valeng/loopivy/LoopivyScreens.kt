package io.github.valeng.loopivy

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.valeng.loopivy.companion.PhoneState
import io.github.valeng.loopivy.companion.homeNetworkAddress
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.LibraryUnreadableException
import io.github.valeng.loopivy.core.LibraryUnreadableException.Reason
import io.github.valeng.loopivy.core.SetupStep
import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Between two looks at the phone. */
private const val FOLLOW_MILLIS = 5_000L

private enum class Screen { SETUP, LIBRARY, PHONE, DRIVE, NETWORK, STORAGE, PLAYLISTS, SCHEDULES, UPDATE }

/** Back leads home, or from the storage to the screen that opened it. */
private class Route(
    screen: MutableState<Screen>,
    storageFrom: MutableState<Screen>,
    roomFor: MutableState<RoomFor?>,
    managed: MutableState<String?>,
    val drivePlace: MutableState<DrivePlace>,
    val networkPlace: NetworkPlace,
) {
    var screen by screen
    private var storageFrom by storageFrom
    var roomFor by roomFor
        private set
    var managed by managed
        private set

    /** To make room for a clip that did not fit. */
    fun openStorage(clip: RoomFor) = manage(clip, null)

    /** Opens on [clip]. */
    fun openManage(clip: Clip) = manage(null, clip.id)

    private fun manage(clip: RoomFor?, start: String?) {
        roomFor = clip
        managed = start
        storageFrom = screen
        screen = Screen.STORAGE
    }

    fun goBack() {
        screen = if (screen == Screen.STORAGE) storageFrom else Screen.LIBRARY
    }
}

@Composable
private fun rememberRoute(start: Screen): Route {
    val screen = rememberSaveable { mutableStateOf(start) }
    val storageFrom = rememberSaveable { mutableStateOf(Screen.LIBRARY) }
    val roomFor = rememberSaveable { mutableStateOf<RoomFor?>(null) }
    val managed = rememberSaveable { mutableStateOf<String?>(null) }
    val drivePlace = rememberSaveable { mutableStateOf(DrivePlace()) }
    val computer = rememberSaveable { mutableStateOf(ChosenComputer()) }
    val sharedPlace = rememberSaveable { mutableStateOf(DrivePlace()) }
    return remember { Route(screen, storageFrom, roomFor, managed, drivePlace, NetworkPlace(computer, sharedPlace)) }
}

/** Which screen shows, and where Back leads. The library is home once the setup has been seen. */
@Composable
fun LoopivyScreens(
    setupSteps: List<SetupStep>,
    setupSeen: Boolean,
    onSetupSeen: () -> Unit,
    openClips: () -> Clips,
    onClose: () -> Unit,
    updates: Updates,
    daily: DailyLook = (LocalContext.current.applicationContext as LoopivyApp).dailyLook,
    driveSource: DriveSource = LocalContext.current.let { remember(it) { DriveSource(it::findDrives) } },
    computers: Computers = (LocalContext.current.applicationContext as LoopivyApp).computers,
    findAddress: () -> InetAddress? = ::homeNetworkAddress,
) {
    val opened = remember { openOrReason(openClips) }
    val route = rememberRoute(if (setupSeen) Screen.LIBRARY else Screen.SETUP)
    val clips = opened.clips
    val toUpdate = {
        updates.check()
        route.screen = Screen.UPDATE
    }

    LaunchedEffect(clips) {
        withContext(Dispatchers.IO) {
            clips?.look()
            clips?.repair()
            clips?.askNetwork()
        }
    }
    FollowPhone(clips)
    FollowPress(daily) { if (!route.shows(updates)) toUpdate() }
    BackHandler(enabled = route.screen != Screen.LIBRARY && setupSeen) { route.goBack() }
    when {
        route.screen == Screen.SETUP -> SetupScreen(setupSteps) {
            onSetupSeen()
            route.screen = Screen.LIBRARY
        }
        route.screen == Screen.UPDATE -> UpdateScreen(updates, route::goBack, daily)
        clips == null -> UnreadableScreen(opened.reason, toUpdate, onClose)
        else -> CompositionLocalProvider(LocalClipPictures provides opened.pictures) {
            ClipsScreens(clips, updates, daily, route, toUpdate, driveSource, computers, findAddress)
        }
    }
}

/** Then an update that is under way goes on. */
private fun Route.shows(updates: Updates) = screen == Screen.UPDATE && updates.state is UpdateState.Ready

/** Goes [toUpdate] after a press on the notification about a new version. */
@Composable
private fun FollowPress(daily: DailyLook, toUpdate: () -> Unit) = LaunchedEffect(daily.isPressed) {
    if (daily.isPressed) toUpdate()
    daily.isPressed = false
}

/** The screens that need the library. */
@Composable
private fun ClipsScreens(
    clips: Clips,
    updates: Updates,
    daily: DailyLook,
    route: Route,
    toUpdate: () -> Unit,
    driveSource: DriveSource,
    computers: Computers,
    findAddress: () -> InetAddress?,
) {
    if (daily.isOn == null) return DailyQuestion(daily)
    when (route.screen) {
        Screen.PHONE -> PhoneGate {
            PhoneScreen(clips, updates, computers, PhoneWays(route::goBack, route::openStorage, toUpdate), findAddress)
        }
        Screen.DRIVE -> DriveGate {
            DriveScreen(clips, driveSource, route.drivePlace, FolderWays(route::goBack, route::openStorage))
        }
        Screen.NETWORK -> ComputerGate {
            NetworkScreen(clips, computers, route.networkPlace, FolderWays(route::goBack, route::openStorage))
        }
        Screen.STORAGE -> ManageScreen(clips, route.roomFor, route.managed, route::goBack)
        Screen.PLAYLISTS -> PlaylistsScreen(clips, route::goBack)
        Screen.SCHEDULES -> SchedulesScreen(clips, route::goBack)
        else -> LibraryScreen(
            clips = clips,
            version = updates.installedVersion,
            waiting = daily.waiting,
            ways = LibraryWays(
                toPhone = { route.screen = Screen.PHONE },
                toDrive = { route.screen = Screen.DRIVE },
                toNetwork = { route.screen = Screen.NETWORK },
                toPlaylists = { route.screen = Screen.PLAYLISTS },
                toSchedules = { route.screen = Screen.SCHEDULES },
                toManage = route::openManage,
                toSetup = { route.screen = Screen.SETUP },
                toUpdate = toUpdate,
            ),
        )
    }
}

private class Opened(val clips: Clips?, val reason: Reason?) {
    val pictures = clips?.let { ClipPictures(it::pictureOf) }
}

private fun openOrReason(openClips: () -> Clips): Opened = try {
    Opened(openClips(), null)
} catch (e: LibraryUnreadableException) {
    Opened(null, e.reason)
}

/** The library is still there and untouched. */
@Composable
private fun UnreadableScreen(reason: Reason?, onUpdate: () -> Unit, onClose: () -> Unit) =
    TvScreen(stringResource(R.string.library_title)) {
        if (reason == Reason.NEWER_FORMAT) {
            BodyText(stringResource(R.string.library_newer))
            Choices(R.string.library_update to onUpdate, R.string.close to onClose)
        } else {
            Message(R.string.library_damaged, R.string.close, onClose)
        }
    }

/** While Loopivy is open, what the user chooses on the phone appears within seconds. */
@Composable
private fun FollowPhone(clips: Clips?) {
    val phone = clips?.elsewhere?.far?.source?.phone ?: return
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(clips, phone.state == PhoneState.NONE) {
        if (phone.state == PhoneState.NONE) return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                withContext(Dispatchers.IO) { clips.askPhone() }
                delay(FOLLOW_MILLIS)
            }
        }
    }
}
