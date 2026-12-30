package io.github.valeng.loopivy.phone

import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.File
import java.io.FileNotFoundException
import org.robolectric.Robolectric

private const val AUTHORITY = "files.of.this.phone"

private val COLUMNS = arrayOf(
    Document.COLUMN_DOCUMENT_ID,
    Document.COLUMN_DISPLAY_NAME,
    Document.COLUMN_SIZE,
    Document.COLUMN_MIME_TYPE,
    Document.COLUMN_LAST_MODIFIED,
)

/** Android's own files, as an app sees them after the user has chosen one or a folder. An id is the way in [root]. */
class TestFiles : ContentProvider() {
    lateinit var root: File

    /** Such as after the user has taken back what the app may read. */
    var isLocked = false

    override fun onCreate() = true

    override fun query(
        uri: Uri,
        columns: Array<String>?,
        where: String?,
        values: Array<String>?,
        order: String?,
    ): Cursor {
        if (isLocked) throw SecurityException("No access to $uri")
        val file = fileOf(uri)
        val rows = if (uri.lastPathSegment == "children") file.listFiles().orEmpty().toList() else listOf(file)
        return MatrixCursor(COLUMNS).apply {
            rows.filter(File::exists).forEach {
                val type = if (it.isDirectory) Document.MIME_TYPE_DIR else getType(Uri.fromFile(it))
                addRow(arrayOf<Any?>(it.relativeTo(root).path, it.name, it.length(), type, it.lastModified()))
            }
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val file = fileOf(uri)
        if (isLocked || !file.exists()) throw FileNotFoundException("$uri")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun fileOf(uri: Uri) = File(root, DocumentsContract.getDocumentId(uri).removePrefix("root"))

    override fun getType(uri: Uri) = if (uri.path.orEmpty().endsWith(".mp4")) "video/mp4" else "image/jpeg"
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, where: String?, values: Array<String>?) = 0
    override fun update(uri: Uri, new: ContentValues?, where: String?, values: Array<String>?) = 0
}

fun filesIn(root: File): TestFiles {
    val info = ProviderInfo().apply { authority = AUTHORITY }
    return Robolectric.buildContentProvider(TestFiles::class.java).create(info).get().also { it.root = root }
}

fun videoAt(path: String): Uri = DocumentsContract.buildDocumentUri(AUTHORITY, path)

fun folderAt(path: String): Uri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, path)

/** What Android answers when the user has chosen several files. */
fun clipOf(vararg uris: Uri): ClipData =
    ClipData.newRawUri(null, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
