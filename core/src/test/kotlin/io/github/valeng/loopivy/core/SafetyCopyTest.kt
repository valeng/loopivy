package io.github.valeng.loopivy.core

import io.github.valeng.loopivy.core.LibraryUnreadableException.Reason.NEWER_FORMAT
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The list of the clips, playlists and schedules survives damage, a lost power supply and an update. */
class SafetyCopyTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val directory by lazy { File(folder.root, "library") }
    private val list get() = File(directory, "library.json")
    private val copy get() = File(directory, "library.copy.json")

    @Test
    fun `a damaged list comes back with every clip, playlist and schedule`() {
        val before = filled().library
        val good = list.readText()
        val damages = listOf<() -> Unit>(
            { list.writeText("") },
            { list.writeText(good.dropLast(20)) },
            { list.writeBytes(ByteArray(good.length)) },
            { list.writeText("""{"formatVersion":0}""") },
            { assertTrue(list.delete()) },
            { list.run { delete() && mkdirs() }.let(::assertTrue) },
        )
        damages.forEachIndexed { index, damage ->
            list.deleteRecursively()
            list.writeText(good)
            damage()

            assertEquals("damage $index", before, open().library)
        }
    }

    @Test
    fun `after damage the list is whole again at once, and the damaged one is kept for a report`() {
        val sea = filled().library.clips.first()
        val good = list.readText()
        list.writeText("damaged")
        val store = open()

        assertEquals(good, list.readText())
        assertEquals(good, copy.readText())
        assertEquals("damaged", File(directory, "library.damaged.json").readText())
        store.choose(sea.id)
        assertEquals(sea, open().library.chosenClip)
        assertEquals(list.readText(), copy.readText())
    }

    @Test
    fun `a list from a newer Loopivy is not replaced by the copy`() {
        filled()
        val newer = """{"formatVersion":99}"""
        list.writeText(newer)

        val error = assertThrows(LibraryUnreadableException::class.java) { open() }
        assertEquals(NEWER_FORMAT, error.reason)
        assertEquals(newer, list.readText())
    }

    @Test
    fun `a copy that is damaged too brings nothing back, and nothing is touched`() {
        filled()
        list.writeText("damaged")
        copy.writeText("damaged too")

        assertThrows(LibraryUnreadableException::class.java) { open() }
        assertEquals("damaged", list.readText())
        assertEquals("damaged too", copy.readText())
    }

    @Test
    fun `the first start after an update makes the copy, and leaves the list as it is`() {
        for (format in 1..6) {
            directory.deleteRecursively()
            val old = left(format)

            open()

            assertEquals(old, list.readText())
            assertEquals(old, copy.readText())
            assertEquals("nothing else", emptyList<String>(), keptLists())
        }
    }

    @Test
    fun `the first change in a new format keeps the list as the old version left it`() {
        for (format in 1..5) {
            directory.deleteRecursively()
            val old = left(format)
            val store = open()

            store.choose(store.library.clips.first().id)
            store.choose(store.library.clips.last().id)

            assertEquals(listOf("library.v$format.json"), keptLists())
            assertEquals(old, File(directory, "library.v$format.json").readText())
        }
    }

    @Test
    fun `a change in the same format keeps nothing extra`() {
        left(6)
        open().run { choose(library.clips.first().id) }

        assertEquals(emptyList<String>(), keptLists())
    }

    @Test
    fun `a list that did not reach the disk whole never replaces the old one`() {
        val before = filled().library
        val disks = listOf<(ByteArray) -> ByteArray>(
            { it.copyOf(it.size / 2) },
            { ByteArray(it.size) },
            { byteArrayOf() },
        )
        for (disk in disks) {
            val store = open { file, bytes -> file.writeBytes(disk(bytes)) }

            assertThrows(IOException::class.java) { store.choose(before.clips.first().id) }
            assertEquals(before, store.library)
            assertEquals(before, open().library)
        }
    }

    @Test
    fun `losing power at any step of a change leaves the library whole, as before or after it`() {
        left(4)
        val before = open().library
        val clip = before.clips.first()
        val after = before.copy(chosenClipId = clip.id, chosenPlaylistId = null)
        val old = File(folder.root, "old").also { directory.copyRecursively(it) }
        var step = 0
        var writes: Int
        do {
            step++
            directory.deleteRecursively()
            old.copyRecursively(directory)
            writes = 0
            val store = open { file, bytes ->
                if (++writes == step) {
                    file.writeBytes(bytes.copyOf(bytes.size / 2))
                    throw IOException("The power is gone")
                }
                file.writeBytes(bytes)
            }
            val worked = runCatching { store.choose(clip.id) }.isSuccess

            assertEquals("step $step", if (worked) after else before, open().library)
            // The list itself can still be damaged later.
            list.writeText("damaged")
            assertTrue("step $step", open().library in listOf(before, after))
        } while (writes >= step)
        assertTrue("$step", step > 3)
    }

    @Test
    fun `a clip whose video never arrived does not come back with the copy`() {
        val before = filled().library
        val store = open { file, bytes ->
            file.writeBytes(bytes)
            // From here on the list cannot be replaced, so the import fails when the copy already has the new clip.
            if (file.name.startsWith(copy.name)) {
                list.delete()
                File(list, "in the way").mkdirs()
            }
        }
        assertThrows(IOException::class.java) { store.add("Lost") }
        assertTrue(copy.readText().contains("Lost"))

        assertEquals(before, open().library)
    }

    @Test
    fun `without room for the copy the library still opens`() {
        val old = left(6)
        val store = open { _, _ -> throw IOException("No space left on device") }

        assertEquals(decodeLibrary(old), store.library)
        assertEquals(old, list.readText())
        assertFalse(copy.exists())
    }

    private fun keptLists() =
        directory.list()!!.filter { it.endsWith(".json") && it !in listOf(list.name, copy.name) }

    /** What the last version with that format left. */
    private fun left(format: Int): String {
        val sample = checkNotNull(javaClass.getResource("/library/v$format.json")).readText()
        File(directory, "clips").mkdirs()
        decodeLibrary(sample).clips.forEach { File(directory, "clips/${it.id}").writeText("video") }
        list.writeText(sample)
        return sample
    }

    private fun filled(): LibraryStore = open().apply {
        val sea = add("Sea")
        val forest = add("Forest")
        edit(Playlist("evening", "Evening", emptyList(), isRandom = true)) { copy(clipIds = listOf(forest.id, sea.id)) }
        play("evening")
        edit(Schedule("night", startMinute = 60)) { copy(wallpaperIds = listOf("evening", sea.id)) }
    }

    private fun LibraryStore.add(name: String) =
        import(ClipSource(name, 1, ByteArrayInputStream(byteArrayOf(1))), {}) {}

    private fun open(write: (File, ByteArray) -> Unit = File::writeBytes) =
        LibraryStore(directory, { Long.MAX_VALUE }, { 0 }, { Long.MAX_VALUE }, write)
}
