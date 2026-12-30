package io.github.valeng.loopivy

import android.app.Application
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider

/** What the app asks for. A library can bring more along without a word. */
fun askedPermissions(): Set<String> {
    val app = ApplicationProvider.getApplicationContext<Application>()
    return app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        .requestedPermissions.orEmpty()
        .filterNot { it.startsWith(app.packageName) } // AndroidX makes one for the app's own use.
        .toSet()
}
