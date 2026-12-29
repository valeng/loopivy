package io.github.valeng.loopivy

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import io.github.valeng.loopivy.companion.TvApp

/** Everything that a launcher shows, by name. Opens every app for its name, so not from the main thread. */
fun Context.tvApps(): List<TvApp> =
    listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
        .flatMap { packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0) }
        .map { it.activityInfo.packageName }
        .distinct()
        .map { TvApp(it, nameOfApp(it)) }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, TvApp::name))

/** Its package name when it is not on the TV any more. */
fun Context.nameOfApp(id: String): String = try {
    packageManager.getApplicationInfo(id, 0).loadLabel(packageManager).toString()
} catch (_: PackageManager.NameNotFoundException) {
    id
}
