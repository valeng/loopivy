package io.github.valeng.loopivy

import androidx.annotation.StringRes
import io.github.valeng.loopivy.companion.LinkDownload
import io.github.valeng.loopivy.companion.LinkException
import io.github.valeng.loopivy.companion.LinkProblem
import io.github.valeng.loopivy.companion.openWebsite
import io.github.valeng.loopivy.core.LATEST_RELEASE
import io.github.valeng.loopivy.core.AppVersion
import io.github.valeng.loopivy.core.Release
import io.github.valeng.loopivy.core.WebLink
import io.github.valeng.loopivy.core.ReleaseFile
import io.github.valeng.loopivy.core.releaseAddress
import io.github.valeng.loopivy.core.releaseIn
import io.github.valeng.loopivy.core.webLinkOf
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.security.MessageDigest

private const val ALL = 100

/** Far more than GitHub's answer and the checksum need. */
private const val MAX_TEXT_BYTES = 1_000_000

/** Why there is no update. [text] says what to do, for the user. */
enum class UpdateProblem(@StringRes val text: Int) {
    NO_CONNECTION(R.string.update_no_connection),
    NO_ANSWER(R.string.update_no_answer),
    NO_ROOM(R.string.update_no_room),
    DAMAGED(R.string.update_damaged),
    NOT_OURS(R.string.update_not_ours),
    NOT_INSTALLED(R.string.update_not_installed),
    NO_PART(R.string.part_none),
    NO_ROOM_FOR_PART(R.string.part_no_room),
}

class UpdateException(val problem: UpdateProblem, cause: Throwable? = null) : IOException("Update: $problem", cause)

/** Loopivy's releases on GitHub. [close] ends what is running from any thread. */
class ReleaseSite(open: (String) -> HttpURLConnection = ::openWebsite) : Closeable {
    private val download = LinkDownload(open)

    fun latest(): Release = releaseAt(LATEST_RELEASE)

    fun release(version: AppVersion): Release = releaseAt(releaseAddress(version))

    private fun releaseAt(address: String) = explained {
        val link = checkNotNull(webLinkOf(address))
        releaseIn(read(link)) ?: throw UpdateException(UpdateProblem.NO_ANSWER)
    }

    /** Writes [published] to [file], and ends well only when it is what was published. */
    fun download(published: ReleaseFile, file: File, onProgress: (percent: Int) -> Unit) = explained {
        val expected = published.checksumIn(read(published.checksum)) ?: throw UpdateException(UpdateProblem.NO_ANSWER)
        val (size, apk) = download.start(published.link)
        val actual = if (size == published.sizeBytes) apk.use { copy(it, size, file, onProgress) } else null
        if (actual != expected) throw UpdateException(UpdateProblem.DAMAGED)
    }

    override fun close() = download.close()

    private fun read(link: WebLink): String {
        val (size, text) = download.start(link)
        if (size > MAX_TEXT_BYTES) throw UpdateException(UpdateProblem.NO_ANSWER)
        return text.use { it.readBytes().decodeToString() }
    }
}

/** The SHA-256 of what was copied. */
private fun copy(source: InputStream, size: Long, file: File, onProgress: (Int) -> Unit): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var done = 0L
    var shown = -1
    file.outputStream().use { out ->
        while (true) {
            val count = source.read(buffer)
            if (count == -1) break
            out.write(buffer, 0, count)
            digest.update(buffer, 0, count)
            done += count
            val percent = (done * ALL / size).toInt()
            if (percent != shown) onProgress(percent)
            shown = percent
        }
    }
    return digest.digest().toHex()
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

private inline fun <T> explained(action: () -> T): T = try {
    action()
} catch (e: UpdateException) {
    throw e
} catch (e: LinkException) {
    val lost = e.problem == LinkProblem.CONNECTION_LOST
    throw UpdateException(if (lost) UpdateProblem.NO_CONNECTION else UpdateProblem.NO_ANSWER, e)
} catch (e: IOException) {
    // The connection has its own exception, so this is the TV's storage.
    throw UpdateException(UpdateProblem.NO_ROOM, e)
}
