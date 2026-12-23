package io.github.valeng.loopivy

import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeng.loopivy.core.setupSteps
import io.github.valeng.loopivy.provider.PROJECTIVY_PACKAGE

/** Opened from the TV's app list and from Projectivy's plugin settings. */
class MainActivity : ComponentActivity() {
    private var projectivyInstalled by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SetupScreen(steps = setupSteps(projectivyInstalled), onClose = ::finish)
        }
    }

    /** Checked on every return, because the user may have just installed Projectivy. */
    override fun onResume() {
        super.onResume()
        projectivyInstalled = isInstalled(PROJECTIVY_PACKAGE)
    }
}

private fun Context.isInstalled(packageName: String): Boolean = try {
    packageManager.getPackageInfo(packageName, 0)
    true
} catch (_: PackageManager.NameNotFoundException) {
    false
}
