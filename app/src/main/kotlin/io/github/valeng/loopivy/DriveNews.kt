package io.github.valeng.loopivy

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlin.concurrent.thread

private val NEWS = setOf(
    Intent.ACTION_MEDIA_MOUNTED,
    Intent.ACTION_MEDIA_EJECT,
    Intent.ACTION_MEDIA_UNMOUNTED,
    Intent.ACTION_MEDIA_BAD_REMOVAL,
)

/** Android tells that a USB drive came or went, and starts Loopivy for that when it does not run. */
class DriveNews : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in NEWS) return
        val app = context.applicationContext as LoopivyApp
        val pending = goAsync()
        thread(name = "drive-news") {
            try {
                app.lookForDrives()
            } finally {
                pending.finish()
            }
        }
    }
}
