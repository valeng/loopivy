package io.github.valeng.loopivy.core

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/** A video on its way into the library. The caller closes [stream]. */
public class ClipSource(
    /** What the user sees. */
    public val name: String,
    public val sizeBytes: Long,
    public val stream: InputStream,
)

/** Fills the empty file of a new clip, and leaves it open. */
public fun interface ClipWriter {
    public fun write(output: FileOutputStream)
}

/** A clip that is ready to be written. It takes up about [sizeBytes]. */
public class ClipDraft(public val sizeBytes: Long, public val writer: ClipWriter)

/**
 * The clips on this TV. Everything is in one directory:
 * - `library.json`: the list of clips, the playlists, the schedules and the choice. [LibraryFile] keeps it safe
 * - `clips/<id>`: the videos
 * - `incoming/<id>`: imports that are not finished, and refused videos that wait
 * - `spare`: room that is given up to save the list when the TV is completely full
 *
 * The list is saved before memory changes, so a failed write leaves both as they were. Open one store per process.
 * Files go through `java.io`, because the newer Java file API needs Android 8.
 */
public class LibraryStore internal constructor(
    private val directory: File,
    private val freeBytes: () -> Long,
    internal val now: () -> Long,
    private val totalBytes: () -> Long,
    write: (File, ByteArray) -> Unit,
    private val onLoan: SpaceOnLoan = SpaceOnLoan.NONE,
) {
    private val clipsDirectory = File(directory, "clips")
    private val incomingDirectory = File(directory, "incoming")
    private val list = LibraryFile(directory, write)
    private val spareRoom = SpareRoom(File(directory, "spare"), write)

    public val waitingRoom: WaitingRoom = WaitingRoom(incomingDirectory)

    public val room: FreeRoom = FreeRoom(waitingRoom, onLoan, freeBytes)

    @Volatile
    public var library: Library = read()
        private set

    init {
        incomingDirectory.deleteRecursively()
        incomingDirectory.mkdirs()
        clipsDirectory.mkdirs()
        list.settle(library)
        spareRoom.keep()
    }

    /** Only of a clip that is stored on the TV. */
    public fun fileOf(clip: Clip): File = File(clipsDirectory, clip.id)

    /**
     * Copies, verifies and only then adds the clip. Whatever goes wrong, the library stays as it was.
     * It plays at once when nothing else is chosen.
     *
     * [onProgress] gets the bytes received so far. Throw from it to cancel.
     * [verify] gets the whole file. Throw from it to refuse the clip. It may also correct the file, and then has to
     * make sure that it is on the disk.
     */
    public fun import(source: ClipSource, onProgress: (Long) -> Unit, verify: (File) -> Unit): Clip {
        room.make(source.sizeBytes)
        return create(source.name, ClipDraft(source.sizeBytes) { copy(source, it, onProgress) }, verify)
    }

    /** The same for a clip that is made on the TV. */
    public fun create(name: String, draft: ClipDraft, verify: (File) -> Unit): Clip {
        room.check(draft.sizeBytes)

        val id = UUID.randomUUID().toString()
        val video = File(clipsDirectory, id)
        return draft.finish(File(incomingDirectory, id), video, verify) {
            Clip(id, name, video.length(), now()).also { update { with(it) } }
        }
    }

    /** For what does not remove a file of the TV: that takes [delete]. */
    @Synchronized
    internal fun update(change: Library.() -> Library): Unit = save(library.change())

    /** All of them or none. Ask the user first. This cannot be undone. */
    @Synchronized
    public fun delete(vararg clipIds: String) {
        val changed = library.without(clipIds.toSet())
        if (changed != library) remove(changed)
    }

    /**
     * Deletes a clip and puts another one in its place, with its name. If it was chosen, the other one is now.
     * Ask the user first. This cannot be undone.
     */
    @Synchronized
    public fun replace(clipId: String, withId: String): Unit = remove(library.replacing(clipId, withId))

    /** The clips that are not in [changed] go. Works also when the TV is completely full. */
    private fun remove(changed: Library) {
        val kept = changed.clips.map(Clip::id)
        val gone = library.clips.filter { it.id !in kept }
        try {
            try {
                save(changed)
            } catch (_: IOException) {
                spareRoom.giveUp()
                save(changed)
            }
            gone.forEach { fileOf(it).delete() }
        } finally {
            spareRoom.keep()
        }
    }

    /** Measured now, because other apps fill the TV too. */
    public fun storage(): Storage =
        Storage(library.storedClips.sumOf(Clip::sizeBytes), freeBytes() + onLoan.sizeBytes, totalBytes())

    private fun save(changed: Library) {
        list.save(changed)
        library = changed
    }

    private fun read(): Library {
        list.read(isLost = { it.place == null && !fileOf(it).exists() })?.let { return it }
        if (clipsDirectory.list().isNullOrEmpty()) return Library()
        throw LibraryUnreadableException(LibraryUnreadableException.Reason.DAMAGED)
    }

    public companion object {
        /** @throws LibraryUnreadableException when there is a library this app must not touch. */
        public fun open(
            directory: File,
            freeBytes: () -> Long = directory::getUsableSpace,
            now: () -> Long = System::currentTimeMillis,
            totalBytes: () -> Long = directory::getTotalSpace,
            onLoan: SpaceOnLoan = SpaceOnLoan.NONE,
        ): LibraryStore = LibraryStore(directory, freeBytes, now, totalBytes, ::writeSynced, onLoan)
    }
}

private fun copy(source: ClipSource, output: OutputStream, onProgress: (Long) -> Unit) {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var received = 0L
    while (received <= source.sizeBytes) {
        val count = source.stream.read(buffer)
        if (count == -1) break
        output.write(buffer, 0, count)
        received += count
        onProgress(received)
    }
    if (received != source.sizeBytes) throw WrongSizeException(source.sizeBytes, received)
}

/**
 * Writes and verifies [part], and only then it becomes [video], which [add] tells the library. Whatever goes wrong,
 * neither is left.
 */
internal inline fun ClipDraft.finish(part: File, video: File, verify: (File) -> Unit, add: () -> Clip): Clip {
    try {
        part.writeSynced(writer::write)
        verify(part)
        part.moveTo(video)
    } finally {
        part.delete()
    }
    return try {
        add()
    } catch (e: IOException) {
        video.delete()
        throw e
    }
}

/** On the disk before it returns, so losing power cannot leave a half-written file under its final name. */
internal inline fun File.writeSynced(write: (FileOutputStream) -> Unit) = FileOutputStream(this).use {
    write(it)
    it.fd.sync()
}

private fun writeSynced(file: File, bytes: ByteArray) = file.writeSynced { it.write(bytes) }

/** Replaces [target] in one step. */
internal fun File.moveTo(target: File) {
    if (!renameTo(target)) throw IOException("Could not move $this to $target")
}
