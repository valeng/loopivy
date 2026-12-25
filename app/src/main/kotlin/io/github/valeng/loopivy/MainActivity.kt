package io.github.valeng.loopivy

import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import io.github.valeng.loopivy.core.setupSteps
import io.github.valeng.loopivy.provider.PROJECTIVY_PACKAGE

private const val SETUP_SEEN = "setup_seen"

/** Opened from the TV's app list and from Projectivy's plugin settings. */
class MainActivity : ComponentActivity() {
    private val memory by lazy { getSharedPreferences("app", Context.MODE_PRIVATE) }
    private var projectivyInstalled by mutableStateOf(false)
    private var setupSeen by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        projectivyInstalled = isInstalled(PROJECTIVY_PACKAGE)
        // Without Projectivy nothing works, so its setup step comes first again.
        setupSeen = memory.getBoolean(SETUP_SEEN, false) && projectivyInstalled
        setContent {
            LoopivyScreens(
                setupSteps = setupSteps(projectivyInstalled),
                setupSeen = setupSeen,
                onSetupSeen = ::rememberSetup,
                openClips = { (application as LoopivyApp).clips },
                onClose = ::finish,
                updates = (application as LoopivyApp).updates,
            )
        }
    }

    /** Checked on every return, because the user may have just installed Projectivy. */
    override fun onResume() {
        super.onResume()
        projectivyInstalled = isInstalled(PROJECTIVY_PACKAGE)
    }

    private fun rememberSetup() {
        setupSeen = true
        memory.edit { putBoolean(SETUP_SEEN, true) }
    }
}

private fun Context.isInstalled(packageName: String): Boolean = try {
    packageManager.getPackageInfo(packageName, 0)
    true
} catch (_: PackageManager.NameNotFoundException) {
    false
}
