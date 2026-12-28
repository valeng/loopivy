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
import androidx.annotation.StringRes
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

/** What a screen says about the permission that it needs. */
private class PermissionWords(
    @StringRes val title: Int,
    @StringRes val why: Int,
    @StringRes val refused: Int,
    /** For when only the settings of the TV can help. */
    @StringRes val blocked: Int,
    val limit: Limit? = null,
)

/** The [permission] that Android gives instead when the user allows only a part, and what to say then. */
private class Limit(val permission: String, @StringRes val text: Int)

private val PHONE_WORDS = PermissionWords(
    title = R.string.phone_title,
    why = R.string.network_why,
    refused = R.string.network_refused,
    blocked = R.string.network_blocked,
)

private val COMPUTER_WORDS = PermissionWords(
    title = R.string.computer_title,
    why = R.string.computer_why,
    refused = R.string.computer_refused,
    blocked = R.string.computer_blocked,
)

@Composable
fun PhoneGate(content: @Composable () -> Unit) = LocalNetworkGate(PHONE_WORDS, content)

@Composable
fun ComputerGate(content: @Composable () -> Unit) = LocalNetworkGate(COMPUTER_WORDS, content)

/** Shows [content] once Loopivy may use the home network. Before Android 17 that is always. */
@Composable
private fun LocalNetworkGate(words: PermissionWords, content: @Composable () -> Unit) =
    if (Build.VERSION.SDK_INT < ASKS_FOR_LOCAL_NETWORK) {
        content()
    } else {
        PermissionGate(Manifest.permission.ACCESS_LOCAL_NETWORK, words, content)
    }

private val DRIVE_WORDS = PermissionWords(
    title = R.string.drive_title,
    why = R.string.drive_why,
    refused = R.string.drive_refused,
    blocked = R.string.drive_blocked,
    limit = Limit("android.permission.READ_MEDIA_VISUAL_USER_SELECTED", R.string.drive_some),
)

/** Shows [content] once Loopivy may read videos on a drive. Android 13 has a permission for videos alone. */
@Composable
fun DriveGate(content: @Composable () -> Unit) {
    val forVideos = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val permission =
        if (forVideos) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE
    PermissionGate(permission, DRIVE_WORDS, content)
}

/** Asks when it opens, and shows [content] after a yes. */
@Composable
private fun PermissionGate(permission: String, words: PermissionWords, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var allowed by remember { mutableStateOf(context.has(permission)) }
    var refused by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(RequestPermission()) {
        allowed = it
        refused = !it
    }
    val ask = { request.launch(permission) }

    LaunchedEffect(Unit) { if (!allowed) ask() }
    // The user may come back from the settings.
    LifecycleResumeEffect(Unit) {
        allowed = context.has(permission)
        onPauseOrDispose { }
    }

    if (allowed) {
        content()
    } else {
        TvScreen(stringResource(words.title)) {
            // Until the answer, Android's own question is in front of this.
            if (refused) {
                val limit = words.limit?.takeIf { context.has(it.permission) }
                Refused(words, limit, activity?.canAskFor(permission) == true, onAsk = ask, context::openAppSettings)
            } else {
                BodyText(stringResource(words.why))
            }
        }
    }
}

@Composable
private fun Refused(
    words: PermissionWords,
    limit: Limit?,
    canAskAgain: Boolean,
    onAsk: () -> Unit,
    onSettings: () -> Unit,
) = when {
    limit != null -> Message(limit.text, R.string.permission_open_settings, onSettings)
    canAskAgain -> Message(words.refused, R.string.permission_ask_again, onAsk)
    else -> Message(words.blocked, R.string.permission_open_settings, onSettings)
}

private fun Context.has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/** False after two refusals. Android then answers "no" without asking the user. */
private fun Activity.canAskFor(permission: String) = shouldShowRequestPermissionRationale(permission)

private fun Context.openAppSettings() = try {
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
} catch (_: ActivityNotFoundException) {
    // Some boxes leave this screen out. The text on ours describes the way there.
}
