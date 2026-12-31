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
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.security.MessageDigest

/** Enough to tell the videos of a folder apart. */
private const val HASH_BYTES = 8

/** A video that the TV can play, under the [id] that the TV knows. */
data class SharedVideo(val id: String, val uri: Uri, val name: String, val sizeBytes: Long, val changedAtMillis: Long)

/** What the user has chosen, and the videos of it that are there now. Null when it cannot be read. */
data class SharedChoice(val choice: Choice, val videos: List<SharedVideo>?)

/**
 * The videos that the user shares, for the TV and for the screen. [name] is that of this phone. [onWanted] hears when
 * the TV waits for one of the [versions].
 */
class LoopShelf(
    private val choices: Choices,
    private val videos: PhoneVideos,
    private val name: String,
    private val versions: Versions,
    private val onWanted: () -> Unit = {},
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
        val wanted = wanted().map(SharedVideo::id)
        if (wanted.isNotEmpty()) onWanted()
        // The last try is not wanted any more while it runs.
        val inWork = wanted + listOfNotNull(versions.progress?.id)
        return Shelf(
            phone = choices.memory.phone,
            name = name,
            videos = all().filterNot(versions::isMissing).map(::asTheTvGetsIt),
            removed = choices.memory.removed,
            version = version,
            isMaking = inWork.any { it !in versions.missingBytes },
        )
    }

    private fun asTheTvGetsIt(video: SharedVideo): ShelfVideo {
        val file = versions.fileOf(video) ?: return video.run { ShelfVideo(id, name, sizeBytes, changedAtMillis) }
        return ShelfVideo(video.id, video.name, file.length(), file.lastModified())
    }

    /** Those that the TV refuses, and that this phone can still make a version of. */
    fun wanted(): List<SharedVideo> = choices.memory.run {
        if (isOn) all().filter { versions[it.id]?.isWanted == true } else emptyList()
    }

    override fun awaitNews(version: Int, millis: Long): Int = choices.awaitChange(version, millis)

    /** Looks at what is on the phone now. Slow. */
    @Synchronized
    fun look() {
        val memory = choices.memory
        shown = memory.choices.map { SharedChoice(it, memory.videosOf(it)) }
        versions.tidy(shown)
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
        val latest = all().find { it.id == id }?.let { videos.at(it.uri) }?.sharedAs(id) ?: return null
        val version = versions.fileOf(latest)
        return when {
            version != null -> OpenVideo(version.openToRead(), version.length(), version.lastModified())
            versions.isMissing(latest) -> null
            else -> openOriginal(latest)
        }
    }

    /** Null when it cannot be read now. */
    internal fun openOriginal(video: SharedVideo): ShelfFile? =
        videos.open(video.uri)?.let { OpenVideo(it, video.sizeBytes, video.changedAtMillis) }

    private fun all() = shown.flatMap { it.videos.orEmpty() }
}

private fun File.openToRead() = ParcelFileDescriptor.open(this, ParcelFileDescriptor.MODE_READ_ONLY)

private fun PhoneVideo.sharedAs(id: String) = SharedVideo(id, uri, name, sizeBytes, changedAtMillis)

/** The way to a file can be long, and is nobody's business. */
internal fun hashOf(document: String): String =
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
