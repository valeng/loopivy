package io.github.valeng.loopivy

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes

/** Amazon's own way to tell its TVs apart. */
private const val FIRE_TV = "amazon.hardware.fire_tv"

/** The switch that lets Loopivy install its update. Android 8 gave each app its own; before, one covers them all. */
enum class InstallSwitch(@StringRes val step: Int, @StringRes val place: Int) {
    APP(R.string.update_allow_app, R.string.update_place_app),
    ALL(R.string.update_allow_all, R.string.update_place_all),
    FIRE_APP(R.string.update_allow_app, R.string.update_place_fire_app),
    FIRE_ALL(R.string.update_allow_all, R.string.update_place_fire_all),
}

internal fun installSwitch(sdk: Int, isFireTv: Boolean): InstallSwitch {
    val perApp = sdk >= Build.VERSION_CODES.O
    return when {
        isFireTv -> if (perApp) InstallSwitch.FIRE_APP else InstallSwitch.FIRE_ALL
        else -> if (perApp) InstallSwitch.APP else InstallSwitch.ALL
    }
}

fun Context.installSwitch(): InstallSwitch =
    installSwitch(Build.VERSION.SDK_INT, packageManager.hasSystemFeature(FIRE_TV))

/** Asked each time, because the user can turn it off again. */
fun Context.mayInstallApps(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) packageManager.canRequestPackageInstalls() else allowsAllApps()

@Suppress("DEPRECATION") // Its replacement is for Android 8 and newer.
internal fun Context.allowsAllApps(): Boolean =
    Settings.Secure.getInt(contentResolver, Settings.Secure.INSTALL_NON_MARKET_APPS, 0) == 1

/** The closest screens first: a TV may lack any of them, and the text next to the button describes the way. */
internal fun InstallSwitch.settings(packageName: String): List<Intent> = when (this) {
    InstallSwitch.APP, InstallSwitch.FIRE_APP -> listOf(
        Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES", Uri.fromParts("package", packageName, null)),
        Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES"),
    )
    InstallSwitch.ALL -> listOf(Intent(Settings.ACTION_SECURITY_SETTINGS))
    InstallSwitch.FIRE_ALL -> listOf(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
} + Intent(Settings.ACTION_SETTINGS)

fun Context.openInstallSwitch() {
    for (screen in installSwitch().settings(packageName)) {
        if (opens(screen)) return
    }
}

private fun Context.opens(screen: Intent): Boolean = try {
    startActivity(screen)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    // Some makers keep the screen for their own apps.
    false
}
