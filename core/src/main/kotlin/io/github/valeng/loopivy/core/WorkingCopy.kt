package io.github.valeng.loopivy.core

import java.io.File
import java.util.UUID

private const val UNFINISHED = "part"

/** The folder at [path] on the USB drive at [root]. Only Loopivy uses it, but maybe on more than one TV. */
public class OwnFolder(
    internal val root: File,
    internal val path: String,
    private val usable: (File) -> Long = File::getUsableSpace,
) {
    public val folder: File = File(root, path)

    /** Measured each time, because others write to the drive too. */
    internal val freeBytes get() = usable(folder)
}

/**
 * Like [LibraryStore.create], but the video ends up in [own] on a USB drive. It is the only kind of file that Loopivy
 * ever writes to a drive.
 */
public fun LibraryStore.createOnDrive(own: OwnFolder, name: String, draft: ClipDraft, verify: (File) -> Unit): Clip {
    // From when a drive was pulled out. A finished one can belong to another TV.
    own.folder.listFiles().orEmpty().filter { it.extension == UNFINISHED }.forEach(File::delete)
    val freeBytes = own.freeBytes
    if (draft.sizeBytes > freeBytes) throw DriveFullException(draft.sizeBytes, freeBytes)

    val id = UUID.randomUUID().toString()
    val video = File(own.folder, "$id.mp4")
    return draft.finish(File(own.folder, "$id.$UNFINISHED"), video, verify) {
        link(name, video.length(), Place.OnDrive(own.root.name, "${own.path}/${video.name}"))
    }
}
