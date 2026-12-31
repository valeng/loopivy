package io.github.valeng.loopivy.phone

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The first Android that asks the user before an app may talk to the home network. */
private const val ASKS_FOR_LOCAL_NETWORK = 37
private const val HOME_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"
private const val NOTICE = "android.permission.POST_NOTIFICATIONS"

/** Lets the user choose. What he chooses is shared at once. */
class Picks(val videos: () -> Unit, val folder: () -> Unit)

/** Android's own list of files tells the names, which its photo picker hides. Neither needs a permission. */
@Composable
internal fun rememberPicks(app: PhoneApp): Picks {
    val scope = rememberCoroutineScope()
    val videos = rememberLauncherForActivityResult(OpenMultipleDocuments()) { chosen ->
        scope.launch(Dispatchers.IO) { app.share(chosen) }
    }
    val folder = rememberLauncherForActivityResult(OpenDocumentTree()) { chosen ->
        if (chosen != null) scope.launch(Dispatchers.IO) { app.shareFolder(chosen) }
    }
    return Picks({ videos.launch(arrayOf("video/*")) }, { folder.launch(null) })
}

private fun PhoneApp.share(chosen: List<Uri>) = chosen.forEach { uri ->
    keep(uri)
    choices.add(uri.toString(), videos.at(uri)?.name.orEmpty(), isFolder = false)
}

private fun PhoneApp.shareFolder(folder: Uri) {
    keep(folder)
    choices.add(folder.toString(), videos.nameOf(folder).orEmpty(), isFolder = true)
}

/** Android forgets otherwise that the app may read it, when the phone starts again. */
private fun Context.keep(uri: Uri) =
    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)

/** Whether the TV can reach the phone at all. */
internal class NetworkAccess(val isAllowed: Boolean, val ask: () -> Unit)

/** Asks when it first shows. After a second no, only the settings of the phone can help. */
@Composable
internal fun rememberNetworkAccess(onAllowed: () -> Unit): NetworkAccess {
    if (Build.VERSION.SDK_INT < ASKS_FOR_LOCAL_NETWORK) return NetworkAccess(isAllowed = true) {}
    val context = LocalContext.current
    val activity = LocalActivity.current
    var isAllowed by remember { mutableStateOf(context.mayUseNetwork()) }
    var isRefused by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(RequestPermission()) {
        isAllowed = it
        isRefused = !it
        if (it) onAllowed()
    }
    // The user may come back from the settings.
    LifecycleResumeEffect(Unit) {
        isAllowed = context.mayUseNetwork()
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) { if (!isAllowed) request.launch(HOME_NETWORK) }
    return NetworkAccess(isAllowed) {
        val canAsk = !isRefused || activity?.shouldShowRequestPermissionRationale(HOME_NETWORK) == true
        if (canAsk) request.launch(HOME_NETWORK) else context.openAppSettings()
    }
}

/** Asks once whether the app may show that it shares, from Android 13 on. It shares after a no too. */
@Composable
internal fun AskForNotice(onAllowed: () -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val activity = LocalActivity.current ?: return
    var isAsked by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(RequestPermission()) { if (it) onAllowed() }
    LaunchedEffect(Unit) {
        // Android wants to see a reason once the user has said no. That no counts.
        val isAnswered = activity.shouldShowRequestPermissionRationale(NOTICE) ||
            activity.checkSelfPermission(NOTICE) == PackageManager.PERMISSION_GRANTED
        if (!isAsked && !isAnswered) request.launch(NOTICE)
        isAsked = true
    }
}

/** Before Android 17 every app may. */
internal fun Context.mayUseNetwork() = Build.VERSION.SDK_INT < ASKS_FOR_LOCAL_NETWORK ||
    checkSelfPermission(HOME_NETWORK) == PackageManager.PERMISSION_GRANTED

internal fun Context.openAppSettings() = try {
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
} catch (_: ActivityNotFoundException) {
    // The text next to the button says where to look.
}
