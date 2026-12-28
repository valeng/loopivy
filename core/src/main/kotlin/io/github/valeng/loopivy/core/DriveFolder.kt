package io.github.valeng.loopivy.core

import java.io.File

/** Those of the containers that [startsLikeVideo] knows. */
private val VIDEO_ENDINGS = setOf("mp4", "m4v", "mov", "3gp", "mkv", "webm", "ts")

/** Folders that Windows and Android make on every drive. */
private val SYSTEM_FOLDERS = setOf("System Volume Information", "LOST.DIR", "Android")

/** Android makes these on every drive that it may write on, and most stay empty. */
private val ANDROID_FOLDERS = setOf(
    "Alarms", "Audiobooks", "DCIM", "Documents", "Download", "Movies", "Music", "Notifications", "Pictures", "Podcasts",
    "Recordings", "Ringtones",
)

/** A video on a USB drive. */
public data class DriveVideo(public val file: File, public val sizeBytes: Long) {
    /** What its clip is called. */
    public val name: String get() = clipNameOf(file.name)
}

/** What the user can choose from in one folder of a USB drive, each by name. */
public data class DriveFolder(public val folders: List<File>, public val videos: List<DriveVideo>)

/** Null when [folder] cannot be read, such as when the drive was pulled out. Slow. */
public fun driveFolderOf(folder: File): DriveFolder? {
    val all = folder.listFiles() ?: return null
    val (folders, files) = all.filterNot { isForSystem(it.name) }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, File::getName))
        .partition(File::isDirectory)
    val videos = files.filter { it.extension.lowercase() in VIDEO_ENDINGS }
    return DriveFolder(folders.filterNot(::isLeftEmpty), videos.map { DriveVideo(it, it.length()) })
}

private fun isLeftEmpty(folder: File): Boolean {
    if (folder.name !in ANDROID_FOLDERS) return false
    return driveFolderOf(folder)?.run { folders.isEmpty() && videos.isEmpty() } != false
}

/** Windows starts such names with a "$", and the rest of the world with a dot. */
private fun isForSystem(name: String) = name.startsWith('.') || name.startsWith('$') || name in SYSTEM_FOLDERS
