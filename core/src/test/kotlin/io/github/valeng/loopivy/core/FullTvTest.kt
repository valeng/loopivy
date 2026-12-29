package io.github.valeng.loopivy.core

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Not one byte is free. Deleting clips is the way out, so it has to work. */
class FullTvTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var directory: File
    private lateinit var clips: List<Clip>
    private var capacity = Long.MAX_VALUE

    @Before
    fun setUp() {
        directory = File(folder.root, "library")
        val store = open()
        clips = List(3) { store.import(ClipSource("Clip", 1, ByteArrayInputStream(byteArrayOf(1))), {}) {} }
    }

    @Test
    fun `clips can be deleted, again and again`() {
        val store = open()
        for (count in 1..clips.size) {
            fillTheTv()
            store.delete(clips[count - 1].id)

            assertEquals(clips.drop(count), store.library.clips)
            assertEquals(clips.drop(count), open().library.clips)
            assertEquals(clips.size - count, File(directory, "clips").list().orEmpty().size)
        }
    }

    @Test
    fun `clips can be deleted after a restart on the full TV`() {
        fillTheTv()

        open().delete(clips[0].id, clips[1].id)
        assertEquals(listOf(clips[2]), open().library.clips)
    }

    @Test
    fun `a choice that cannot be saved leaves deleting possible`() {
        val store = open()
        fillTheTv()

        assertThrows(IOException::class.java) { store.choose(clips[1].id) }
        assertEquals(clips[0], store.library.chosenClip)
        store.delete(clips[2].id)
        assertEquals(clips.take(2), open().library.clips)
    }

    @Test
    fun `a delete that failed for another reason leaves deleting possible`() {
        val store = open()
        val list = File(directory, "library.json")
        val saved = list.readText()
        list.delete()
        File(list, "in the way").mkdirs()
        assertThrows(IOException::class.java) { store.delete(clips[0].id) }
        assertEquals(clips, store.library.clips)

        list.deleteRecursively()
        list.writeText(saved)
        File(directory, "library.json.tmp").delete()
        fillTheTv()
        store.delete(clips[0].id)
        assertEquals(clips.drop(1), open().library.clips)
    }

    @Test
    fun `clips can be deleted on the full TV right after an update to a new format`() {
        val list = File(directory, "library.json")
        list.writeText(list.readText().replace(Regex("""(?<="formatVersion":)\d+"""), "4"))
        File(directory, "library.copy.json").delete()
        val old = list.readText()
        fillTheTv()

        open().delete(clips[0].id)
        assertEquals(clips.drop(1), open().library.clips)
        assertEquals(old, File(directory, "library.v4.json").readText())
    }

    @Test
    fun `a library from before the spare room gets it when there is space`() {
        File(directory, "spare").delete()
        open()
        fillTheTv()

        open().delete(clips[0].id)
        assertEquals(clips.drop(1), open().library.clips)
    }

    @Test
    fun `without spare room the library opens and a failed delete changes nothing`() {
        File(directory, "spare").delete()
        fillTheTv()

        val store = open()
        assertThrows(IOException::class.java) { store.delete(clips[0].id) }
        assertEquals(clips, store.library.clips)
        assertEquals(clips, open().library.clips)
        assertEquals(clips.size, File(directory, "clips").list().orEmpty().size)
    }

    private fun open() = LibraryStore(directory, { Long.MAX_VALUE }, { 0L }, { Long.MAX_VALUE }, ::write)

    private fun fillTheTv() {
        capacity = usedBytes()
    }

    private fun usedBytes() = directory.walk().filter(File::isFile).sumOf(File::length)

    /** Like a real disk: the old content goes first, and what does not fit leaves an empty file. */
    private fun write(file: File, bytes: ByteArray) {
        file.writeBytes(byteArrayOf())
        if (usedBytes() + bytes.size > capacity) throw IOException("No space left on device")
        file.writeBytes(bytes)
    }
}
