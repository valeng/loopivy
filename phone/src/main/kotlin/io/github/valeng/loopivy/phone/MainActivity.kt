package io.github.valeng.loopivy.phone

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeng.loopivy.phonelink.SealKey

/** What the page on the phone has asked for, while the user has not answered. [key] is null when it is not complete. */
class LinkRequest(val key: SealKey?)

/** The one screen of the app. Opened by the user, or by the page that the TV shows on the phone. */
class MainActivity : ComponentActivity() {
    private val app get() = application as PhoneApp
    private var request by mutableStateOf<LinkRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The screen is dark in every theme of the phone, so its clock and icons have to be light.
        val dark = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(dark, dark)
        // When Android opens the screen again, it brings the same link along.
        if (savedInstanceState == null) follow(intent)
        setContent {
            SharingScreen(app)
            request?.let { LinkAnswer(it, app.choices.memory.key != null, ::link) { request = null } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    private fun follow(intent: Intent) {
        val key = intent.data?.takeIf { intent.action == Intent.ACTION_VIEW }?.let(::keyIn) ?: return
        if (key.key != null && key.key.letters == app.choices.memory.key) link(key.key) else request = key
    }

    private fun keyIn(link: Uri) = LinkRequest(link.lastPathSegment?.let(SealKey::of))

    private fun link(key: SealKey) {
        request = null
        app.askedAt = null
        app.choices.link(key)
        updateSharing()
    }

    /** Android may have ended the sharing, such as after "Stop" in its list of active apps. */
    override fun onStart() {
        super.onStart()
        if (app.choices.memory.isOn) updateSharing()
    }
}
