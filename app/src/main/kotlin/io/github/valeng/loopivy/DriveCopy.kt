package io.github.valeng.loopivy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.valeng.loopivy.companion.NotAVideoException
import io.github.valeng.loopivy.companion.RunningTransfer
import io.github.valeng.loopivy.companion.Transfer
import io.github.valeng.loopivy.companion.checkedVideo
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.DriveVideo
import java.io.IOException
import kotlin.concurrent.thread

/** Per cent. */
private const val ALL = 100

/** Copies one video at a time from [source] into the library. The source is only read. */
class DriveCopy(
    private val clips: Clips,
    private val source: FolderSource,
    explain: (IOException) -> String,
) {
    private val running = RunningTransfer(explain, ::show)
    private var left = true

    /** The video on its way or the last one, until [leave]. */
    var transfer: Transfer? by mutableStateOf(null)
        private set

    /** Set when the last video cannot play from its drive, but a version of it can. */
    var rescue: Rescue.OnDrive? by mutableStateOf(null)
        private set

    /** While Loopivy still checks the video before this one, that one shows instead. */
    fun start(video: DriveVideo) = begin { copy(video) }

    /** Adds the video without a copy. */
    fun link(video: DriveVideo) = begin {
        running.begin(Transfer.Receiving(video.name, 0)) {}
        // Nothing has to arrive, so what is left is the check.
        running.show(Transfer.Receiving(video.name, ALL))
        thread(name = "drive-link", isDaemon = true) {
            running.end {
                Transfer.Linked(video.name, clips.elsewhere.spotOf(link(clips, video)))
            }
        }
    }

    private fun link(clips: Clips, video: DriveVideo): Clip = try {
        source.link(clips, video)
    } catch (e: DriveRescueException) {
        rescue = e.rescue
        throw e
    }

    private fun begin(action: () -> Unit) {
        left = false
        rescue = null
        if (running.reserve()) action() else show()
    }

    private fun copy(video: DriveVideo) {
        running.begin(Transfer.Receiving(video.name, 0), source.stop)
        thread(name = "drive-copy", isDaemon = true) {
            running.finish {
                source.open(video.file).use {
                    val checked = checkedVideo(it, ::NotAVideoException)
                    val clip = ClipSource(video.name, video.sizeBytes, checked)
                    clips.add(clip) { bytes -> running.received(clip, bytes) }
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
