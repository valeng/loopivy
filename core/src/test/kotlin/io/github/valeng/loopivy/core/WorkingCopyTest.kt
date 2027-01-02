package io.github.valeng.loopivy.core

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Videos that Loopivy makes on a USB drive, in a folder of its own. */
class WorkingCopyTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val directory by lazy { File(folder.root, "library") }
    private val stick by lazy { folder.newFolder("1A2B-3C4D") }
    private val own by lazy { OwnFolder(stick, "Android/data/loopivy/files") }
    private val store by lazy { LibraryStore.open(directory, { Long.MAX_VALUE }, { 42L }) }

    @Before
    fun makeFolder() {
        assertTrue(own.folder.mkdirs())
    }

    @Test
    fun `it becomes a clip, and its video is on the drive`() {
        val lake = make()

        val place = lake.place as Place.OnDrive
        assertEquals("1A2B-3C4D", place.drive)
        assertEquals("video", File(stick, place.path).readText())
        assertEquals(listOf(File(stick, place.path)), filesOnDrive())
        assertEquals("a computer can play it too", "mp4", File(place.path).extension)
        assertEquals("Lake", lake.name)
        assertEquals("the size that its file really has", 5L, lake.sizeBytes)
        assertEquals(listOf(lake), LibraryStore.open(directory).library.clips)
        assertEquals("nothing on the TV", 0L, store.storage().clipsBytes)
        assertEquals(emptyList<String>(), File(directory, "clips").list()!!.toList())
    }

    @Test
    fun `two with the same name stay side by side`() {
        assertEquals(2, setOf(make().place, make().place).size)
        assertEquals(2, filesOnDrive().size)
    }

    @Test
    fun `the check gets the whole file before anything joins the library`() {
        make { file ->
            assertEquals("video", file.readText())
            assertEquals("no finished video yet", "part", file.extension)
            assertEquals(emptyList<Clip>(), store.library.clips)
            file.appendText("!")
        }

        assertEquals("it may also correct the file", "video!", filesOnDrive().single().readText())
    }

    @Test
    fun `a failure leaves nothing on the drive`() {
        assertThrows(IOException::class.java) { make { throw IOException("Cannot play") } }
        assertThrows(IOException::class.java) { make(draft = ClipDraft(5) { throw IOException("Pulled out") }) }

        assertEquals(emptyList<File>(), filesOnDrive())
        assertEquals(emptyList<Clip>(), store.library.clips)
    }

    @Test
    fun `when the library cannot be saved, the video goes again`() {
        make()
        val before = filesOnDrive()
        val list = File(directory, "library.json")
        assertTrue(list.delete() && File(list, "in the way").mkdirs())

        assertThrows(IOException::class.java) { make() }
        assertEquals(before, filesOnDrive())
    }

    @Test
    fun `a drive without enough room is not written to`() {
        val problem = assertThrows(DriveFullException::class.java) {
            make(draft = ClipDraft(Long.MAX_VALUE) { error("Not started") })
        }

        assertEquals(Long.MAX_VALUE, problem.neededBytes)
        assertTrue("measured on the drive", problem.freeBytes in 1 until Long.MAX_VALUE)
        assertEquals(emptyList<File>(), filesOnDrive())
    }

    @Test
    fun `a video may take the last byte of a drive`() {
        fun makeWith(freeBytes: Long) =
            store.createOnDrive(OwnFolder(stick, own.path) { freeBytes }, "Lake", draft(), verify = {})

        assertEquals(4, assertThrows(DriveFullException::class.java) { makeWith(freeBytes = 4) }.freeBytes)
        assertEquals("video", fileOf(makeWith(freeBytes = 5)).readText())
    }

    @Test
    fun `what was left when the drive was pulled out goes with the next one, and nothing else`() {
        val lake = make()
        val left = File(own.folder, "old.part").apply { writeText("half") }
        val others = listOf(File(stick, "mine.part"), File(own.folder, "from another TV.mp4"))
        others.forEach { it.writeText("whole") }

        val forest = make()
        assertFalse(left.exists())
        assertEquals((listOf(lake, forest).map(::fileOf) + others).toSet(), filesOnDrive().toSet())
    }

    private fun make(draft: ClipDraft = draft(), verify: (File) -> Unit = {}) =
        store.createOnDrive(own, "Lake", draft, verify)

    private fun draft() = ClipDraft(5) { it.write("video".toByteArray()) }

    private fun fileOf(clip: Clip) = File(stick, (clip.place as Place.OnDrive).path)

    private fun filesOnDrive() = stick.walk().filter(File::isFile).toList()
}
