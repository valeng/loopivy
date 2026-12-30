package io.github.valeng.loopivy.phone

import android.content.ContentResolver
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import androidx.core.database.getLongOrNull
import androidx.core.database.getStringOrNull
import io.github.valeng.loopivy.core.clipNameOf
import java.io.IOException

private const val MILLIS_PER_SECOND = 1000

private val PICTURE_SIZE = Size(320, 180)

/** Deep enough for every real folder. */
private const val MOST_DEPTH = 8

/** A video on this phone. [document] tells it from the others in its folder. */
data class PhoneVideo(
    val uri: Uri,
    val document: String,
    val name: String,
    val sizeBytes: Long,
    val changedAtMillis: Long,
)

/** The videos that Android lets the app read, because the user has chosen them or their folder. Slow. */
class PhoneVideos(private val resolver: ContentResolver) {
    /** Null when it is gone, or cannot be read now. */
    fun at(uri: Uri): PhoneVideo? = query(uri) { it.video(uri) }?.firstOrNull()

    /** The name of a folder. A dot in it is not the start of an ending. */
    fun nameOf(folder: Uri): String? =
        query(DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))) {
            it.text(Document.COLUMN_DISPLAY_NAME)
        }?.firstOrNull()

    /** All that are in the folder and in those inside it, by name. Null when the folder cannot be read now. */
    fun inFolder(folder: Uri): List<PhoneVideo>? {
        val top = DocumentsContract.getTreeDocumentId(folder)
        return inFolder(folder, top, 1)?.sortedBy { it.name.lowercase() }
    }

    private fun inFolder(tree: Uri, id: String, depth: Int): List<PhoneVideo>? {
        val rows = query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)) {
            val document = it.text(Document.COLUMN_DOCUMENT_ID).orEmpty()
            val type = it.text(Document.COLUMN_MIME_TYPE).orEmpty()
            val video = it.video(DocumentsContract.buildDocumentUriUsingTree(tree, document))
            video.takeUnless { row -> row.isHidden }?.let { row -> type to row }
        } ?: return null
        return rows.filterNotNull().flatMap { (type, row) ->
            when {
                type.startsWith("video/") -> listOf(row)
                type == Document.MIME_TYPE_DIR && depth < MOST_DEPTH ->
                    inFolder(tree, row.document, depth + 1).orEmpty()
                else -> emptyList()
            }
        }
    }

    /** Null when it is gone, or cannot be read now. */
    fun open(uri: Uri): ParcelFileDescriptor? = orNull { resolver.openFileDescriptor(uri, "r") }

    private fun <T> query(uri: Uri, read: (Cursor) -> T): List<T>? = orNull {
        resolver.query(uri, null, null, null, null)?.use { rows ->
            List(rows.count) { rows.moveToPosition(it).let { read(rows) } }
        }
    }
}

/** What other apps throw at someone who asks for a file: it is gone, not allowed any more, or their storage is out. */
private inline fun <T> orNull(ask: () -> T?): T? = try {
    ask()
} catch (e: IOException) {
    null.also { Log.i("Loopivy", "$e") }
} catch (e: SecurityException) {
    null.also { Log.i("Loopivy", "$e") }
} catch (e: IllegalArgumentException) {
    null.also { Log.i("Loopivy", "$e") }
}

/** Null when there is none, or when this Android cannot make one so easily. Slow. */
fun ContentResolver.pictureOf(video: Uri): Bitmap? =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) null else orNull { loadThumbnail(video, PICTURE_SIZE, null) }

/** Android's gallery also hides what lies in its bin this way. */
private val PhoneVideo.isHidden get() = document.substringAfterLast('/').startsWith('.')

private fun Cursor.video(uri: Uri) = PhoneVideo(
    uri = uri,
    document = text(Document.COLUMN_DOCUMENT_ID).orEmpty(),
    name = clipNameOf(text(Document.COLUMN_DISPLAY_NAME).orEmpty()),
    sizeBytes = number(Document.COLUMN_SIZE) ?: 0,
    changedAtMillis = number(Document.COLUMN_LAST_MODIFIED)
        ?: number(MediaStore.MediaColumns.DATE_MODIFIED)?.times(MILLIS_PER_SECOND) ?: 0,
)

private fun Cursor.text(column: String) = getColumnIndex(column).takeIf { it >= 0 }?.let(::getStringOrNull)

private fun Cursor.number(column: String) = getColumnIndex(column).takeIf { it >= 0 }?.let(::getLongOrNull)
