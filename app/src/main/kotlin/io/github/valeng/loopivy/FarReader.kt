package io.github.valeng.loopivy

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import androidx.annotation.RequiresApi
import io.github.valeng.loopivy.shares.SharedFile
import java.io.IOException

/** Answers Android, which asks for each part of [video] that Projectivy reads. */
@RequiresApi(Build.VERSION_CODES.O)
class FarReader(
    private val video: SharedFile,
    private val onLost: (IOException) -> Unit,
    private val onEnd: () -> Unit = {},
) : ProxyFileDescriptorCallback() {
    override fun onGetSize() = video.sizeBytes

    override fun onRead(offset: Long, size: Int, data: ByteArray): Int = try {
        video.read(offset, data, 0, size).coerceAtLeast(0)
    } catch (e: IOException) {
        onLost(e)
        throw ErrnoException("read", OsConstants.EIO, e)
    }

    override fun onRelease() {
        onEnd()
        try {
            video.close()
        } catch (_: IOException) {
            // A computer that went away has nothing left to close.
        }
    }
}

/**
 * Looks like a file for Projectivy, and Loopivy fetches what it reads. Each has a thread of its own, because a computer
 * can be slow.
 */
fun Context.asFile(video: SharedFile, onLost: (IOException) -> Unit): ParcelFileDescriptor {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) throw IOException("Needs Android 8")
    val thread = HandlerThread("far-video").apply { start() }
    val reader = FarReader(video, onLost, onEnd = thread::quitSafely)
    return try {
        getSystemService(StorageManager::class.java)
            .openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, reader, Handler(thread.looper))
    } catch (e: IOException) {
        reader.onRelease()
        throw e
    }
}
