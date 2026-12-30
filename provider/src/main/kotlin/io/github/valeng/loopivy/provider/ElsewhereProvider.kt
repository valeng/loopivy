package io.github.valeng.loopivy.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.FileNotFoundException

/** The address of a clip whose video is not stored on the TV. It has the clip's id, and not where the video is. */
internal fun Context.elsewhereUri(clipId: String): Uri =
    Uri.Builder().scheme("content").authority("$packageName.elsewhere").appendPath(clipId).build()

/** Lets Projectivy read such a video, and only that. FileProvider cannot, because it only knows fixed folders. */
class ElsewhereProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") onlyRead()
        val source = context?.applicationContext as PlayingClipSource
        val video = uri.lastPathSegment?.let(source::videoElsewhere) ?: throw FileNotFoundException("$uri is not here")
        return ParcelFileDescriptor.open(video, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    /** What FileProvider says about a clip on the TV. */
    override fun getType(uri: Uri): String = "application/octet-stream"

    override fun query(uri: Uri, columns: Array<String>?, where: String?, args: Array<String>?, order: String?) = null

    override fun insert(uri: Uri, values: ContentValues?): Uri = onlyRead()

    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?): Int = onlyRead()

    override fun delete(uri: Uri, where: String?, args: Array<String>?): Int = onlyRead()

    private fun onlyRead(): Nothing = throw SecurityException("Loopivy's clips are only for reading.")
}
