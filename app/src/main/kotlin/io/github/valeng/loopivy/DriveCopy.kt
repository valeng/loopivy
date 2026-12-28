package io.github.valeng.loopivy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeng.loopivy.companion.NotAVideoException
import io.github.valeng.loopivy.companion.RunningTransfer
import io.github.valeng.loopivy.companion.Transfer
import io.github.valeng.loopivy.companion.checkedVideo
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.DriveVideo
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.concurrent.thread

/** Copies one video at a time from a drive into the library. The drive is only read. */
class DriveCopy(
    private val clips: Clips,
    private val open: (File) -> InputStream,
    explain: (IOException) -> String,
) {
    private val running = RunningTransfer(explain, ::show)
    private var left = true

    /** The video on its way or the last one, until [leave]. */
    var transfer: Transfer? by mutableStateOf(null)
        private set

    /** While Loopivy still checks the video before this one, that one shows instead. */
    fun start(video: DriveVideo) {
        left = false
        if (running.reserve()) copy(video) else show()
    }

    private fun copy(video: DriveVideo) {
        running.begin(Transfer.Receiving(video.name, 0)) {}
        thread(name = "drive-copy", isDaemon = true) {
            running.finish {
                open(video.file).use {
                    val checked = checkedVideo(it, ::NotAVideoException)
                    val source = ClipSource(video.name, video.sizeBytes, checked)
                    clips.add(source) { bytes -> running.received(source, bytes) }
                }
            }
        }
    }

    fun cancel() = running.cancel()

    /** Also cancels. Nothing about the video shows after this. */
    @Synchronized
    fun leave() {
        left = true
        running.cancel()
        transfer = null
    }

    @Synchronized
    private fun show() {
        if (!left) transfer = running.latest
    }
}
