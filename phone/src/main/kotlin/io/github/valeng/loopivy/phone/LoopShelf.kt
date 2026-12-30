package io.github.valeng.loopivy.phone

import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import io.github.valeng.loopivy.phonelink.Report
import io.github.valeng.loopivy.phonelink.Shelf
import io.github.valeng.loopivy.phonelink.ShelfFile
import io.github.valeng.loopivy.phonelink.ShelfVideo
import io.github.valeng.loopivy.phonelink.VideoShelf
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.security.MessageDigest

/** Enough to tell the videos of a folder apart. */
private const val HASH_BYTES = 8

/** A video that the TV can play, under the [id] that the TV knows. */
data class SharedVideo(val id: String, val uri: Uri, val name: String, val sizeBytes: Long, val changedAtMillis: Long)

/** What the user has chosen, and the videos of it that are there now. Null when it cannot be read. */
data class SharedChoice(val choice: Choice, val videos: List<SharedVideo>?)

/** The videos that the user shares, for the TV and for the screen. [name] is that of this phone. */
class LoopShelf(
    private val choices: Choices,
    private val videos: PhoneVideos,
    private val name: String,
) : VideoShelf {
    /** What [look] has seen the last time. */
    var shown: List<SharedChoice> by mutableStateOf(emptyList())
        private set

    /** What the user had chosen then. */
    @Volatile
    private var lookedAt: Memory? = null

    override fun shelf(report: Report): Shelf {
        choices.heard(report)
        look()
        // Of what is on the list. Something newer is news for the TV.
        val version = lookedAt?.version ?: 0
        return Shelf(choices.memory.phone, name, all().map(SharedVideo::facts), choices.memory.removed, version)
    }

    override fun awaitNews(version: Int, millis: Long): Int = choices.awaitChange(version, millis)

    /** Looks at what is on the phone now. Slow. */
    @Synchronized
    fun look() {
        val memory = choices.memory
        shown = memory.choices.map { SharedChoice(it, memory.videosOf(it)) }
        lookedAt = memory
    }

    private fun Memory.videosOf(choice: Choice): List<SharedVideo>? {
        val uri = choice.uri.toUri()
        if (!choice.isFolder) return videos.at(uri)?.let { listOf(it.sharedAs(idOf(choice.id))) }
        return videos.inFolder(uri)?.map { it.sharedAs(idOf("${choice.id}/${hashOf(it.document)}")) }
    }

    override fun open(id: String): ShelfFile? {
        val seen = lookedAt
        val now = choices.memory
        // What the user has taken back since then must not open any more.
        if (seen == null || seen.choices != now.choices || seen.again != now.again) look()
        // The TV has to hear when it is not the same video any more.
        val latest = all().find { it.id == id }?.let { videos.at(it.uri) } ?: return null
        return videos.open(latest.uri)?.let { OpenVideo(it, latest.sizeBytes, latest.changedAtMillis) }
    }

    private fun all() = shown.flatMap { it.videos.orEmpty() }
}

private val SharedVideo.facts get() = ShelfVideo(id, name, sizeBytes, changedAtMillis)

private fun PhoneVideo.sharedAs(id: String) = SharedVideo(id, uri, name, sizeBytes, changedAtMillis)

/** The way to a file can be long, and is nobody's business. */
private fun hashOf(document: String): String =
    MessageDigest.getInstance("SHA-256").digest(document.toByteArray()).take(HASH_BYTES)
        .joinToString("") { "%02x".format(it) }

private class OpenVideo(
    file: ParcelFileDescriptor,
    override val sizeBytes: Long,
    override val changedAtMillis: Long,
) : ShelfFile {
    private val input: FileInputStream = ParcelFileDescriptor.AutoCloseInputStream(file)

    override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int =
        input.channel.read(ByteBuffer.wrap(buffer, offset, length), position)

    override fun close() = input.close()
}
