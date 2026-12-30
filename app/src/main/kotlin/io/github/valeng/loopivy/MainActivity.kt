package io.github.valeng.loopivy

import android.content.Context
import android.content.Intent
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
        projectivyInstalled = versionOf(PROJECTIVY_PACKAGE) != null
        // Without Projectivy nothing works, so its setup step comes first again.
        setupSeen = memory.getBoolean(SETUP_SEEN, false) && projectivyInstalled
        // When Android opens the screen again, it brings the same press along.
        if (savedInstanceState == null) follow(intent)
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

    /** What was running has ended when Loopivy went to the background, so nothing is lost by going to the update. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    private fun follow(intent: Intent) {
        if (intent.opensUpdate) (application as LoopivyApp).dailyLook.isPressed = true
    }

    /** Checked on every return, because the user may have just installed Projectivy. */
    override fun onResume() {
        super.onResume()
        projectivyInstalled = versionOf(PROJECTIVY_PACKAGE) != null
    }

    private fun rememberSetup() {
        setupSeen = true
        memory.edit { putBoolean(SETUP_SEEN, true) }
    }
}
