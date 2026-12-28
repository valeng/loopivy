package io.github.valeng.loopivy

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.annotation.RequiresApi
import io.github.valeng.loopivy.core.DriveFolder
import io.github.valeng.loopivy.core.driveFolderOf
import java.io.File
import java.io.Serializable

/** Where Android shows its drives, each under its own number. */
private const val STORAGE = "/storage"

/** A USB drive, a memory card, or a computer on the home network with an empty [root]. */
data class Drive(val name: String, val root: File)

/** What is plugged in now. An unreadable drive has a format that this TV does not know. */
data class Drives(val readable: List<Drive>, val hasUnreadable: Boolean = false)

/** Reads nothing from the drives themselves, and writes nothing on them. */
fun Context.findDrives(): Drives {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return Drives(findDrivesByPath())
    val plugged = getSystemService(StorageManager::class.java).storageVolumes.filter(StorageVolume::isRemovable)
    return Drives(
        readable = plugged.filter { isReadable(it.state) }
            .mapNotNull { volume -> volume.root?.let { Drive(volume.getDescription(this), it) } },
        hasUnreadable = plugged.any { it.state == Environment.MEDIA_UNMOUNTABLE },
    )
}

@get:RequiresApi(Build.VERSION_CODES.N)
private val StorageVolume.root: File?
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) directory else uuid?.let { File(STORAGE, it) }

/** Android 6 cannot list its drives, but it can say what each folder is. */
private fun findDrivesByPath(): List<Drive> = File(STORAGE).listFiles().orEmpty()
    // The state comes first: the other question is only allowed about a drive.
    .filter { isReadable(Environment.getExternalStorageState(it)) && Environment.isExternalStorageRemovable(it) }
    .map { Drive(it.name, it) }

private fun isReadable(state: String) =
    state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY

/** Where the user is on the drives. Without a [folder] at the start. The remote was last on [focused]. */
data class DrivePlace(val folder: File? = null, val focused: File? = null) : Serializable {
    private companion object {
        const val serialVersionUID = 1L
    }
}

/** What there is to see. */
sealed interface DriveView {
    data object NoDrive : DriveView

    data object Unreadable : DriveView

    data class Choice(val drives: List<Drive>) : DriveView

    /** [path] is for the user. Without a way [up], Back leaves the drives. */
    data class Inside(val folder: File, val path: String, val up: DrivePlace?, val content: DriveFolder) : DriveView
}

/** The closest thing to [wanted] that is there. A single drive opens by itself. Reads the drive, so it is slow. */
fun viewOf(drives: Drives, wanted: File?): DriveView {
    val drive = drives.readable.find { wanted?.startsWith(it.root) == true } ?: drives.readable.singleOrNull()
    return when {
        drive != null -> insideOf(drive, wanted?.takeIf { it.startsWith(drive.root) }, drives.readable.size > 1)
        drives.readable.isNotEmpty() -> DriveView.Choice(drives.readable)
        drives.hasUnreadable -> DriveView.Unreadable
        else -> DriveView.NoDrive
    }
}

/** The folder [wanted], or the root when [read] finds nothing there. Slow. */
fun insideOf(
    drive: Drive,
    wanted: File?,
    hasOthers: Boolean,
    read: (File) -> DriveFolder? = ::driveFolderOf,
): DriveView.Inside {
    val content = wanted?.let(read)
    val folder = if (content == null) drive.root else wanted
    val up = when {
        folder != drive.root -> DrivePlace(folder.parentFile, focused = folder)
        hasOthers -> DrivePlace(null, focused = folder)
        else -> null
    }
    // Android names the root after a number.
    val steps = folder.relativeTo(drive.root).invariantSeparatorsPath.split('/').filter(String::isNotEmpty)
    val path = (listOf(drive.name) + steps).joinToString(" › ")
    val shown = content ?: read(folder) ?: DriveFolder(emptyList(), emptyList())
    return DriveView.Inside(folder, path, up, shown)
}
