package io.github.valeng.loopivy.phone

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Lets the user hide “Sharing is on”, or show it again. Android lets no app do that itself while it shares. */
@Composable
internal fun NoticeChoice() {
    val context = LocalContext.current
    var isShown by remember { mutableStateOf(context.showsNotice()) }
    // The user comes back from the settings, or has answered Android's question.
    LifecycleResumeEffect(Unit) {
        isShown = context.showsNotice()
        onPauseOrDispose { }
    }
    WideButton(if (isShown) R.string.notice_hide else R.string.notice_show, onClick = context::openNoticeSettings)
    HintText(stringResource(if (isShown) R.string.notice_hide_hint else R.string.notice_show_hint))
}

private fun Context.showsNotice() = NotificationManagerCompat.from(this).run {
    val importance = getNotificationChannelCompat(SHARING_CHANNEL)?.importance
    areNotificationsEnabled() && importance != NotificationManagerCompat.IMPORTANCE_NONE
}

/** The page of this one notification, or that of all when the app may show none. */
private fun Context.openNoticeSettings() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return openAppSettings()
    val page = if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_CHANNEL_ID, SHARING_CHANNEL)
    } else {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
    }
    try {
        startActivity(page.putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    } catch (_: ActivityNotFoundException) {
        openAppSettings()
    }
}
