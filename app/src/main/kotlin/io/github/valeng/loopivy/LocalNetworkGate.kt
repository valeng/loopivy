package io.github.valeng.loopivy

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect

/** The first Android that asks the user before an app may talk to the home network. */
private const val ASKS_FOR_LOCAL_NETWORK = 37

/** Shows [content] once Loopivy may use the home network. Before Android 17 that is always. */
@Composable
fun LocalNetworkGate(content: @Composable () -> Unit) {
    if (Build.VERSION.SDK_INT < ASKS_FOR_LOCAL_NETWORK) content() else AskForLocalNetwork(content)
}

@RequiresApi(ASKS_FOR_LOCAL_NETWORK)
@Composable
private fun AskForLocalNetwork(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var allowed by remember { mutableStateOf(context.mayUseLocalNetwork()) }
    var refused by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(RequestPermission()) {
        allowed = it
        refused = !it
    }
    val ask = { request.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) }

    LaunchedEffect(Unit) { if (!allowed) ask() }
    // The user may come back from the settings.
    LifecycleResumeEffect(Unit) {
        allowed = context.mayUseLocalNetwork()
        onPauseOrDispose { }
    }

    if (allowed) {
        content()
    } else {
        TvScreen(stringResource(R.string.phone_title)) {
            // Until the answer, Android's own question is in front of this.
            if (refused) {
                Refused(canAskAgain = activity?.canAskForLocalNetwork() == true, onAsk = ask, context::openAppSettings)
            } else {
                BodyText(stringResource(R.string.network_why))
            }
        }
    }
}

@Composable
private fun Refused(canAskAgain: Boolean, onAsk: () -> Unit, onSettings: () -> Unit) =
    if (canAskAgain) {
        Message(R.string.network_refused, R.string.network_ask_again, onAsk)
    } else {
        Message(R.string.network_blocked, R.string.network_open_settings, onSettings)
    }

@RequiresApi(ASKS_FOR_LOCAL_NETWORK)
private fun Context.mayUseLocalNetwork() =
    checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

/** False after two refusals. Android then answers "no" without asking the user. */
@RequiresApi(ASKS_FOR_LOCAL_NETWORK)
private fun Activity.canAskForLocalNetwork() =
    shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_LOCAL_NETWORK)

private fun Context.openAppSettings() = try {
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
} catch (_: ActivityNotFoundException) {
    // Some boxes leave this screen out. The text on ours describes the way there.
}
