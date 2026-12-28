package io.github.valeng.loopivy

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import io.github.valeng.loopivy.media.bestVideoHere
import io.github.valeng.loopivy.provider.PROJECTIVY_PACKAGE

/** For a report of a problem. No serial number, no name that the user gave the TV, and nothing about the clips. */
internal fun Context.factsAboutTv(): String = getString(
    R.string.report_facts,
    versionOf(packageName),
    versionOf(PROJECTIVY_PACKAGE) ?: "not installed",
    "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})",
    "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.SUPPORTED_ABIS.first()}",
    bestVideoHere(resources).ifEmpty { "?" },
)

/** Null when the app is not installed. Empty when it does not name its version. */
internal fun Context.versionOf(packageName: String): String? = try {
    packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
} catch (_: PackageManager.NameNotFoundException) {
    null
}
