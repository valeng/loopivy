package io.github.valeng.loopivy.core

import io.github.valeng.loopivy.core.LibraryUnreadableException.Reason
import java.io.File
import java.io.IOException

private const val NAME = "library"

/**
 * The list of the clips, the playlists, the schedules and the choice. In [directory] are:
 * - `library.json`: the list
 * - `library.copy.json`: the same once more, for when the list gets damaged
 * - `library.v<format>.json`: the list as the last version with that format left it
 * - `library.damaged.json`: a list that could not be read, for a report
 */
internal class LibraryFile(private val directory: File, private val write: (File, ByteArray) -> Unit) {
    private val list = fileFor("")
    private val copy = fileFor(".copy")

    /** Known after [read]. */
    private var isListGood = false

    /**
     * Null when there is none. [isLost] tells which clips of the copy have no video: the copy can be one change ahead
     * of the list, and that change may not have worked out.
     *
     * @throws LibraryUnreadableException when there is one that this app must not touch.
     */
    fun read(isLost: (Clip) -> Boolean): Library? {
        val problem = try {
            if (list.exists()) return readList().also { isListGood = true }
            null
        } catch (e: LibraryUnreadableException) {
            e
        }
        if (problem?.reason == Reason.NEWER_FORMAT) throw problem
        val saved = readCopy()
        if (saved == null && problem != null) throw problem
        return saved?.run { without(clips.filter(isLost).map(Clip::id).toSet()) }
    }

    /**
     * Puts the files in order after [read] gave [library]: writes the copy that an older version did not have, or the
     * list when it is damaged or missing. Without room for that, the next [save] does it.
     */
    fun settle(library: Library) {
        try {
            if (!isListGood) return save(library)
            val text = list.readText()
            if (!copy.exists() || copy.readText() != text) replace(copy, text)
        } catch (_: IOException) {
            // Nothing is lost: the library is in memory, and at least one of the files has it.
        }
    }

    /** Whatever goes wrong, and whenever the power goes, the list is the old one or [library], and whole. */
    fun save(library: Library) {
        val text = encodeLibrary(library)
        if (decodeLibrary(text) != library) throw IOException("The list would not come back as it is")
        val new = prepare(list, text)
        keepOld()
        replace(copy, text)
        new.moveTo(list)
    }

    /** Before the first change in this format, or after damage. */
    private fun keepOld() {
        if (!list.exists()) return
        val text = list.readText()
        val format = formatOf(text)
        if (format != FORMAT_VERSION) replace(fileFor(if (format == null) ".damaged" else ".v$format"), text)
    }

    private fun readList(): Library = try {
        decodeLibrary(list.readText())
    } catch (e: IOException) {
        throw e as? LibraryUnreadableException ?: LibraryUnreadableException(Reason.DAMAGED, e)
    }

    private fun readCopy(): Library? = try {
        decodeLibrary(copy.readText())
    } catch (_: IOException) {
        null
    }

    private fun replace(file: File, text: String) = prepare(file, text).moveTo(file)

    /** Writes [text] next to [file], and makes sure that it is there. */
    private fun prepare(file: File, text: String): File {
        val new = File(directory, "${file.name}.tmp")
        try {
            write(new, text.toByteArray())
            if (new.readText() != text) throw IOException("${file.name} did not reach the disk whole")
        } catch (e: IOException) {
            new.delete()
            throw e
        }
        return new
    }

    private fun fileFor(kind: String) = File(directory, "$NAME$kind.json")
}
