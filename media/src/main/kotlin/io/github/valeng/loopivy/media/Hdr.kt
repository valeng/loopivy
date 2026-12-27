package io.github.valeng.loopivy.media

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.Display.HdrCapabilities

/** A kind of HDR: its name for people, and Android's number for a screen that shows it. */
@SuppressLint("InlinedApi") // Plain numbers. An older Android reports none of them.
internal enum class Hdr(val title: String, val onScreen: Int) {
    DOLBY_VISION("Dolby Vision", HdrCapabilities.HDR_TYPE_DOLBY_VISION),

    /** Also HDR10+, which adds to it and plays without the addition. */
    HDR10("HDR10", HdrCapabilities.HDR_TYPE_HDR10),
    HLG("HLG", HdrCapabilities.HDR_TYPE_HLG),
}

/** The kinds of HDR that the screen shows now, by Android's numbers. Android 6 does not say. */
fun hdrOfScreen(context: Context): Set<Int> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return emptySet()
    val screen = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
    @Suppress("DEPRECATION") // The list that replaces it also has the kinds that the user turned off.
    return screen?.hdrCapabilities?.supportedHdrTypes?.toSet().orEmpty()
}
