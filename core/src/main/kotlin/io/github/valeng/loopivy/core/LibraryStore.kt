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

/**
 * The clips on this TV. Everything is in one directory:
 * - `library.json`: the list of clips and the choice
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
    private val now: () -> Long,
    private val totalBytes: () -> Long,
    private val write: (File, ByteArray) -> Unit,
) {
    private val clipsDirectory = File(directory, "clips")
    private val incomingDirectory = File(directory, "incoming")
    private val libraryFile = File(directory, "library.json")
    private val spareRoom = SpareRoom(File(directory, "spare"), write)

    public val waitingRoom: WaitingRoom = WaitingRoom(incomingDirectory)

    @Volatile
    public var library: Library = read()
        private set

    init {
        incomingDirectory.deleteRecursively()
        incomingDirectory.mkdirs()
        clipsDirectory.mkdirs()
        if (!libraryFile.exists()) save(library)
        spareRoom.keep()
    }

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
        waitingRoom.makeRoom(source.sizeBytes + RESERVED_BYTES, freeBytes)
        return create(source.name, source.sizeBytes, { copy(source, it, onProgress) }, verify)
    }

    /**
     * The same for a clip that is made on the TV. It takes up about [neededBytes].
     */
    public fun create(
        name: String,
        neededBytes: Long,
        writer: ClipWriter,
        verify: (File) -> Unit,
    ): Clip {
        val withReserve = neededBytes + RESERVED_BYTES
        val free = freeBytes()
        if (withReserve > free) throw NotEnoughSpaceException(withReserve, free)

        val id = UUID.randomUUID().toString()
        val incoming = File(incomingDirectory, id)
        try {
            incoming.writeSynced(writer::write)
            verify(incoming)
            return Clip(id, name, incoming.length(), now()).also { add(it, incoming) }
        } finally {
            incoming.delete()
        }
    }

    @Synchronized
    public fun choose(clipId: String) {
        save(library.copy(chosenClipId = library.existing(clipId).id))
    }

    /** All of them or none. Ask the user first. This cannot be undone. */
    @Synchronized
    public fun delete(vararg clipIds: String) {
        val kept = library.clips.filter { it.id !in clipIds }
        if (kept != library.clips) remove(Library(kept, library.chosenClipId.takeIf { it !in clipIds }))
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

    /** The largest video that [import] has room for now. */
    public val roomBytes: Long get() = freeBytes() + waitingRoom.sizeBytes - RESERVED_BYTES

    /** Measured now, because other apps fill the TV too. */
    public fun storage(): Storage = Storage(library.clips.sumOf(Clip::sizeBytes), freeBytes(), totalBytes())

    @Synchronized
    private fun add(clip: Clip, incoming: File) {
        val file = fileOf(clip)
        incoming.moveTo(file)
        try {
            save(Library(library.clips + clip, library.chosenClipId ?: clip.id))
        } catch (e: IOException) {
            file.delete()
            throw e
        }
    }

    private fun save(changed: Library) {
        val temporary = File(directory, "library.json.tmp")
        write(temporary, encodeLibrary(changed).toByteArray())
        temporary.moveTo(libraryFile)
        library = changed
    }

    private fun read(): Library = when {
        libraryFile.exists() -> decodeLibrary(libraryFile.readText())
        clipsDirectory.list().isNullOrEmpty() -> Library()
        else -> throw LibraryUnreadableException(LibraryUnreadableException.Reason.DAMAGED)
    }

    public companion object {
        /** Kept free, because a full TV misbehaves and Projectivy needs room too. */
        private const val RESERVED_BYTES = 100L * 1024 * 1024

        /** @throws LibraryUnreadableException when there is a library this app must not touch. */
        public fun open(
            directory: File,
            freeBytes: () -> Long = directory::getUsableSpace,
            now: () -> Long = System::currentTimeMillis,
            totalBytes: () -> Long = directory::getTotalSpace,
        ): LibraryStore = LibraryStore(directory, freeBytes, now, totalBytes, ::writeSynced)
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

/** On the disk before it returns, so losing power cannot leave a half-written file under its final name. */
private inline fun File.writeSynced(write: (FileOutputStream) -> Unit) = FileOutputStream(this).use {
    write(it)
    it.fd.sync()
}

private fun writeSynced(file: File, bytes: ByteArray) = file.writeSynced { it.write(bytes) }

/** Replaces [target] in one step. */
internal fun File.moveTo(target: File) {
    if (!renameTo(target)) throw IOException("Could not move $this to $target")
}
