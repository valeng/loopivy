package io.github.valeng.loopivy.phone

import android.app.Application
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/** Holds what the screen and the sharing in the background both need. */
class PhoneApp : Application() {
    val choices: Choices by lazy { Choices(File(filesDir, "sharing.json")) }

    val videos: PhoneVideos by lazy { PhoneVideos(contentResolver) }

    val versions: Versions by lazy { Versions(File(filesDir, "versions"), choices) }

    val shelf: LoopShelf by lazy { LoopShelf(choices, videos, nameOfPhone(), versions) { maker.wake() } }

    private val maker by lazy { VersionMaker(choices, videos, shelf, versions) }

    /** When the TV asked for something the last time, in milliseconds since the phone started. Null before. */
    var askedAt: Long? by mutableStateOf(null)

    /** The one that the user gave it, where Android tells. */
    private fun nameOfPhone(): String {
        val given = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME)
        } else {
            null
        }
        return given ?: Build.MODEL.orEmpty()
    }
}
