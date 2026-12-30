package io.github.valeng.loopivy.core

import io.github.valeng.loopivy.core.LibraryUnreadableException.Reason.DAMAGED
import io.github.valeng.loopivy.core.LibraryUnreadableException.Reason.NEWER_FORMAT
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CancellationException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var directory: File
    private val libraryFile get() = File(directory, "library.json")

    @Before
    fun setUp() {
        directory = File(folder.root, "library")
    }

    @Test
    fun `a new library is empty`() {
        assertEquals(Library(), open().library)
        assertEquals("a second start finds the same library", Library(), open().library)
    }

    @Test
    fun `an imported clip is still there after a restart`() {
        val video = ByteArray(200_000) { it.toByte() }
        val clip = open(now = { 42L }).import(source(video, "Sea.mp4"), {}) {}

        val reopened = open()
        assertEquals(listOf(clip), reopened.library.clips)
        assertEquals("Sea.mp4", clip.name)
        assertEquals(200_000L, clip.sizeBytes)
        assertEquals(42L, clip.addedAtMillis)
        assertArrayEquals(video, reopened.fileOf(clip).readBytes())
    }

    @Test
    fun `clips with the same name are kept side by side in the order they were added`() {
        val store = open()
        val first = store.import(source(byteArrayOf(1), "Sea.mp4"), {}) {}
        val second = store.import(source(byteArrayOf(2), "Sea.mp4"), {}) {}

        assertNotEquals(first.id, second.id)
        assertEquals(listOf(first, second), store.library.clips)
        assertArrayEquals(byteArrayOf(1), store.fileOf(first).readBytes())
        assertArrayEquals(byteArrayOf(2), store.fileOf(second).readBytes())
    }

    @Test
    fun `a clip's name cannot choose where its file goes`() {
        val store = open()
        val clip = store.import(source(byteArrayOf(1), "../../library.json"), {}) {}

        assertEquals(File(directory, "clips"), store.fileOf(clip).parentFile)
        assertEquals("../../library.json", open().library.clips.single().name)
    }

    @Test
    fun `verification sees the whole file before the clip joins the library`() {
        val store = open()
        var seen = byteArrayOf()
        store.import(source(byteArrayOf(1, 2, 3)), {}) { file ->
            seen = file.readBytes()
            assertEquals(Library(), store.library)
        }

        assertArrayEquals(byteArrayOf(1, 2, 3), seen)
    }

    @Test
    fun `a clip made on the TV gets the size that its file really has`() {
        val store = open(now = { 42L })
        val clip = store.create("Wave", ClipDraft(1_000) { it.write(byteArrayOf(1, 2, 3)) }) { file ->
            assertArrayEquals(byteArrayOf(1, 2, 3), file.readBytes())
            assertTrue("already in the library", store.library.clips.isEmpty())
        }

        assertEquals(listOf(clip), open().library.clips)
        assertEquals("Wave", clip.name)
        assertEquals(3L, clip.sizeBytes)
        assertEquals(42L, clip.addedAtMillis)
        assertArrayEquals(byteArrayOf(1, 2, 3), store.fileOf(clip).readBytes())
    }

    @Test
    fun `a clip that cannot be made changes nothing`() {
        val broken = ClipDraft(1) { throw IOException("cannot cut") }

        importChangesNothing(IOException::class.java) { it.create("Wave", broken) {} }
    }

    @Test
    fun `a clip deleted while another arrives stays deleted`() {
        val store = open()
        val old = store.import(source(byteArrayOf(1)), {}) {}
        val new = store.import(source(byteArrayOf(2)), {}) { store.delete(old.id) }

        assertEquals(listOf(new), store.library.clips)
    }

    @Test
    fun `opening a library does not write to it`() {
        open()
        libraryFile.setLastModified(1_000)

        open()
        assertEquals(1_000L, libraryFile.lastModified())
    }

    @Test
    fun `a clip that fails verification changes nothing`() {
        importChangesNothing(IOException::class.java) { store ->
            store.import(source(byteArrayOf(1)), {}) { throw IOException("cannot play") }
        }
    }

    @Test
    fun `a cancelled import changes nothing`() {
        importChangesNothing(CancellationException::class.java) { store ->
            store.import(source(byteArrayOf(1)), onProgress = { throw CancellationException() }) {}
        }
    }

    @Test
    fun `a transfer that is cut off changes nothing`() {
        val error = importChangesNothing(WrongSizeException::class.java) { store ->
            store.import(ClipSource("Sea", 3, ByteArrayInputStream(byteArrayOf(1, 2))), {}) {}
        }

        assertEquals(3L, error.expectedBytes)
        assertEquals(2L, error.receivedBytes)
    }

    @Test
    fun `a transfer that never ends is stopped at the announced size`() {
        val endless = object : InputStream() {
            override fun read() = 0
            override fun read(b: ByteArray, off: Int, len: Int) = len
        }

        importChangesNothing(WrongSizeException::class.java) { it.import(ClipSource("Sea", 3, endless), {}) {} }
    }

    @Test
    fun `a transfer longer than announced changes nothing`() {
        val oneByteAtATime = object : ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) {
            override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, 1)
        }

        importChangesNothing(WrongSizeException::class.java) { it.import(ClipSource("Sea", 3, oneByteAtATime), {}) {} }
    }

    @Test
    fun `the TV's own clock and free space are used by default`() {
        val before = System.currentTimeMillis()
        val clip = LibraryStore.open(directory).import(source(byteArrayOf(1)), {}) {}

        assertTrue(clip.addedAtMillis in before..System.currentTimeMillis())
    }

    @Test
    fun `progress counts the bytes up to the full size`() {
        val video = ByteArray(200_000)
        val progress = mutableListOf<Long>()
        open().import(source(video), onProgress = progress::add) {}

        assertEquals(200_000L, progress.last())
        assertTrue("reported along the way", progress.size > 1)
        assertEquals(progress.sorted(), progress)
    }

    @Test
    fun `a clip that would fill the TV is refused with the numbers to show`() {
        val reserve = 100L * 1024 * 1024
        val error = importChangesNothing(NotEnoughSpaceException::class.java, freeBytes = reserve + 2) { store ->
            store.import(source(byteArrayOf(1, 2, 3)), {}) {}
        }

        assertEquals(reserve + 3, error.neededBytes)
        assertEquals(reserve + 2, error.freeBytes)
        open(freeBytes = reserve + 3).import(source(byteArrayOf(1, 2, 3)), {}) {}
        assertThrows(NotEnoughSpaceException::class.java) {
            open(freeBytes = reserve + 2).create("Wave", ClipDraft(3) { error("must not start") }) {}
        }
    }

    @Test
    fun `what is only on loan counts as free, and leaves when a clip needs its room`() {
        val reserve = 100L * 1024 * 1024
        val asked = mutableListOf<Long>()
        val loan = object : SpaceOnLoan {
            override val sizeBytes = 10L

            override fun makeFree(bytes: Long) {
                asked += bytes
            }
        }
        val store = LibraryStore.open(directory, freeBytes = { reserve }, totalBytes = { 2 * reserve }, onLoan = loan)

        assertEquals(10L, store.room.bytes)
        assertEquals(reserve + 10, store.storage().freeBytes)
        assertThrows(NotEnoughSpaceException::class.java) { store.import(source(ByteArray(11)), {}) {} }
        assertEquals("nothing leaves in vain", emptyList<Long>(), asked)
        store.import(source(ByteArray(10)), {}) {}
        assertEquals(setOf(reserve + 10), asked.toSet())
    }

    @Test
    fun `when the library file cannot be written the import changes nothing`() {
        val store = open()
        blockLibraryFile()

        assertThrows(IOException::class.java) { store.import(source(byteArrayOf(1)), {}) {} }
        assertEquals(Library(), store.library)
        assertNoLeftovers(clips = 0)
    }

    @Test
    fun `an import that was running when the TV lost power leaves nothing behind`() {
        open()
        File(directory, "incoming/half").writeBytes(byteArrayOf(1))

        open()
        assertNoLeftovers(clips = 0)
    }

    @Test
    fun `the first clip plays without having to be chosen`() {
        val store = open()
        val first = store.import(source(byteArrayOf(1)), {}) {}

        assertEquals(first, store.library.chosenClip)
        assertEquals(first, open().library.chosenClip)
    }

    @Test
    fun `the chosen clip is remembered`() {
        val store = open()
        val first = store.import(source(byteArrayOf(1)), {}) {}
        val second = store.import(source(byteArrayOf(2)), {}) {}
        assertEquals("another import does not change what plays", first, store.library.chosenClip)

        store.choose(second.id)
        assertEquals(second, store.library.chosenClip)
        assertEquals(second, open().library.chosenClip)
    }

    @Test
    fun `only a clip in the library can be chosen`() {
        val store = open()

        assertThrows(IllegalArgumentException::class.java) { store.choose("gone") }
        assertEquals(Library(), store.library)
    }

    @Test
    fun `deleting removes that clip, its file and nothing else`() {
        val store = open()
        val first = store.import(source(byteArrayOf(1)), {}) {}
        val second = store.import(source(byteArrayOf(2)), {}) {}
        store.choose(second.id)

        store.delete(first.id)
        assertEquals(Library(listOf(second), second.id), store.library)
        assertEquals(store.library, open().library)
        assertFalse(store.fileOf(first).exists())
        assertTrue(store.fileOf(second).exists())
    }

    @Test
    fun `several clips go in one step, and unknown ones are skipped`() {
        val store = open()
        val (first, second, third) = List(3) { store.import(source(byteArrayOf(1)), {}) {} }

        store.delete(first.id, "gone", third.id)
        assertEquals(Library(listOf(second), second.id), store.library)
        assertEquals(store.library, open().library)
        assertNoLeftovers(clips = 1)

        store.delete()
        assertEquals(Library(listOf(second), second.id), store.library)
    }

    @Test
    fun `when the library file cannot be written, none of several clips go`() {
        val store = open()
        val clips = List(2) { store.import(source(byteArrayOf(1)), {}) {} }
        blockLibraryFile()

        assertThrows(IOException::class.java) { store.delete(clips[0].id, clips[1].id) }
        assertEquals(clips, store.library.clips)
        assertNoLeftovers(clips = 2)
    }

    @Test
    fun `a clip takes the place of another, with its name and the choice`() {
        val store = open()
        val (first, large, last) =
            listOf("First", "Large", "Last").map { store.import(source(byteArrayOf(1), it), {}, {}) }
        store.choose(large.id)
        val small = store.create("Large (small)", ClipDraft(1) { it.write(1) }, {})

        store.replace(large.id, small.id)

        assertEquals(listOf(first, small.copy(name = "Large"), last), open().library.clips)
        assertEquals(small.id, open().library.chosenClipId)
        assertFalse(store.fileOf(large).exists())
        assertTrue(store.fileOf(small).exists())
    }

    @Test
    fun `replacing a clip that is not chosen leaves the choice alone`() {
        val store = open()
        val (first, large) = listOf("First", "Large").map { store.import(source(byteArrayOf(1), it), {}, {}) }
        val small = store.create("Small", ClipDraft(1) { it.write(1) }, {})

        store.replace(large.id, small.id)
        assertEquals(first.id, store.library.chosenClipId)
    }

    @Test
    fun `the new clip stays the choice when it was chosen already`() {
        val store = open()
        val large = store.import(source(byteArrayOf(1)), {}, {})
        val small = store.create("Small", ClipDraft(1) { it.write(1) }, {})
        store.choose(small.id)

        store.replace(large.id, small.id)
        assertEquals(small.id, store.library.chosenClipId)
    }

    @Test
    fun `when the library file cannot be written, both clips stay`() {
        val store = open()
        val large = store.import(source(byteArrayOf(1)), {}, {})
        val small = store.create("Small", ClipDraft(1) { it.write(1) }, {})
        blockLibraryFile()

        assertThrows(IOException::class.java) { store.replace(large.id, small.id) }
        assertEquals(listOf(large, small), store.library.clips)
        assertTrue(store.fileOf(large).exists())
    }

    @Test
    fun `only a clip in the library can take the place of another`() {
        val store = open()
        val clip = store.import(source(byteArrayOf(1)), {}, {})
        assertThrows(IllegalArgumentException::class.java) { store.replace(clip.id, "gone") }
        assertThrows(IllegalArgumentException::class.java) { store.replace("gone", clip.id) }
        assertEquals(listOf(clip), store.library.clips)
    }

    @Test
    fun `the storage is measured again each time`() {
        var free = 500L
        val store = LibraryStore.open(directory, { Long.MAX_VALUE }, { 0L })
        repeat(2) { store.import(source(ByteArray(30)), {}) {} }
        val measured = LibraryStore.open(directory, { free }, { 0L }, totalBytes = { 1_000 })

        assertEquals(Storage(clipsBytes = 60, freeBytes = 500, totalBytes = 1_000), measured.storage())
        assertEquals(60, measured.storage().clipsBytes)
        free = 400
        assertEquals(400, measured.storage().freeBytes)
        assertEquals(directory.totalSpace, LibraryStore.open(directory).storage().totalBytes)
    }

    @Test
    fun `deleting the chosen clip leaves nothing chosen`() {
        val store = open()
        val clip = store.import(source(byteArrayOf(1)), {}) {}
        store.choose(clip.id)

        store.delete(clip.id)
        assertEquals(Library(), store.library)
    }

    @Test
    fun `deleting a clip twice is harmless`() {
        val store = open()
        val clip = store.import(source(byteArrayOf(1)), {}) {}

        store.delete(clip.id)
        store.delete(clip.id)
        assertEquals(Library(), store.library)
    }

    @Test
    fun `when the library file cannot be written a delete keeps the clip`() {
        val store = open()
        val clip = store.import(source(byteArrayOf(1)), {}) {}
        blockLibraryFile()

        assertThrows(IOException::class.java) { store.delete(clip.id) }
        assertEquals(listOf(clip), store.library.clips)
        assertTrue(store.fileOf(clip).exists())
    }

    private val clipsInSample = listOf(
        Clip("5f0c7f0e-6b0e-4a53-9a43-0d9b8d9f3c11", "Revontulet yöllä.mp4", 5_242_880, 1_798_065_600_000),
        Clip("0d5b6f8a-0f5b-4c0e-8f6f-2f3a1b7c9d22", "Sea \"loop\"", 7, 1_798_065_660_000),
        Clip(
            id = "91c7d2e4-6f3a-4b58-a0d9-3e5f7b1c2a46",
            name = "Järvi",
            sizeBytes = 734_003_200,
            addedAtMillis = 1_798_065_720_000,
            place = Place.OnDrive("1A2B-3C4D", "Videot/Järvi.mp4"),
        ),
        Clip(
            id = "3e8a5b17-c2d4-4f69-b1a0-7d6c9e2f4b58",
            name = "Metsä",
            sizeBytes = 1_073_741_824,
            addedAtMillis = 1_798_065_780_000,
            place = Place.OnComputer("nas.local", "Videot/Metsä.mp4"),
        ),
        Clip(
            id = "b7d2f9c4-8a1e-4d63-9c50-1e4f6a8b2d37",
            name = "Nuotio",
            sizeBytes = 268_435_456,
            addedAtMillis = 1_798_065_840_000,
            place = Place.OnPhone("6d1f3b2a-77c0-4b8e-a5d4-0c9e8f7a6b15", "f3/9c1e"),
        ),
    )

    @Test
    fun `format 6 is read and written exactly as the sample`() {
        val sample = sample("v6")
        write(sample)

        val store = open()
        assertEquals(
            Library(
                clips = clipsInSample,
                chosenClipId = "0d5b6f8a-0f5b-4c0e-8f6f-2f3a1b7c9d22",
                playlists = listOf(
                    Playlist(
                        id = "a4f1c2de-3b5a-4c6d-8e7f-90a1b2c3d4e5",
                        name = "Ilta",
                        clipIds = listOf(
                            "0d5b6f8a-0f5b-4c0e-8f6f-2f3a1b7c9d22",
                            "5f0c7f0e-6b0e-4a53-9a43-0d9b8d9f3c11",
                        ),
                        isRandom = true,
                    ),
                ),
                chosenPlaylistId = "a4f1c2de-3b5a-4c6d-8e7f-90a1b2c3d4e5",
                schedules = listOf(
                    Schedule(
                        id = "c7d3a1f0-5e2b-4b7a-9c1d-6f8e2a4b0d13",
                        wallpaperIds = listOf(
                            "0d5b6f8a-0f5b-4c0e-8f6f-2f3a1b7c9d22",
                            "a4f1c2de-3b5a-4c6d-8e7f-90a1b2c3d4e5",
                        ),
                        startMinute = 18 * 60,
                        endMinute = 6 * 60,
                        days = setOf(5, 6),
                        months = setOf(12, 1, 2),
                        occasion = Occasion.APP,
                        apps = setOf("com.example.films", "com.example.series"),
                    ),
                    Schedule("e2b94c56-7a0f-4d31-8b6e-1c5d9f3a7e24", occasion = Occasion.IDLE),
                ),
            ),
            store.library,
        )
        store.play("a4f1c2de-3b5a-4c6d-8e7f-90a1b2c3d4e5")
        assertEquals(sample, libraryFile.readText())
    }

    @Test
    fun `format 5 has every video on the TV`() {
        write(sample("v6"))
        val withPlaces = open().library
        write(sample("v5"))
        assertEquals(withPlaces.copy(clips = withPlaces.clips.filter { it.place == null }), open().library)
    }

    @Test
    fun `format 4 has the same schedules, on any occasion`() {
        write(sample("v5"))
        val withOccasions = open().library
        write(sample("v4"))
        val onAnyOccasion = withOccasions.schedules.map { it.copy(occasion = Occasion.ANY, apps = emptySet()) }
        assertEquals(withOccasions.copy(schedules = onAnyOccasion), open().library)
    }

    @Test
    fun `format 3 has one clip or playlist in a schedule, or none`() {
        write(sample("v4"))
        val withLists = open().library
        write(sample("v3"))
        val onlyThePlaylist = withLists.schedules.map { it.copy(wallpaperIds = it.wallpaperIds.drop(1)) }
        assertEquals(withLists.copy(schedules = onlyThePlaylist), open().library)
    }

    @Test
    fun `format 2 has the same clips and playlists, and no schedules`() {
        write(sample("v4"))
        val withSchedules = open().library
        write(sample("v2"))
        assertEquals(withSchedules.copy(schedules = emptyList()), open().library)
    }

    @Test
    fun `a library from a newer Loopivy is refused and left alone`() =
        refusedAndLeftAlone(NEWER_FORMAT, """{"formatVersion":7,"events":[]}""")

    @Test
    fun `a damaged library is refused and left alone`() {
        refusedAndLeftAlone(DAMAGED, "")
        refusedAndLeftAlone(DAMAGED, "[]")
        refusedAndLeftAlone(DAMAGED, "{}")
        refusedAndLeftAlone(DAMAGED, """{"formatVersion":0,"library":{"clips":[],"chosenClipId":null}}""")
        refusedAndLeftAlone(DAMAGED, """{"formatVersion":1,"library":{"clips":[{"id":"a"}],"chosenClipId":null}}""")
        refusedAndLeftAlone(DAMAGED, """{"formatVersion":3}""")
    }

    @Test
    fun `a missing library file is not mistaken for an empty library when there are clips`() {
        val store = open()
        val clip = store.import(source(byteArrayOf(1)), {}) {}
        libraryFile.delete()
        File(directory, "library.copy.json").delete()

        val error = assertThrows(LibraryUnreadableException::class.java) { open() }
        assertEquals(DAMAGED, error.reason)
        assertFalse(libraryFile.exists())
        assertTrue(store.fileOf(clip).exists())
    }

    private fun open(freeBytes: Long = Long.MAX_VALUE, now: () -> Long = { 0L }) =
        LibraryStore.open(directory, { freeBytes }, now)

    private fun source(bytes: ByteArray, name: String = "Clip") =
        ClipSource(name, bytes.size.toLong(), ByteArrayInputStream(bytes))

    private fun <T : Throwable> importChangesNothing(
        expected: Class<T>,
        freeBytes: Long = Long.MAX_VALUE,
        import: (LibraryStore) -> Unit,
    ): T {
        val kept = open().import(source(byteArrayOf(9)), {}) {}
        val store = open(freeBytes)

        val error = assertThrows(expected) { import(store) }
        assertEquals(Library(listOf(kept), kept.id), store.library)
        assertEquals(Library(listOf(kept), kept.id), open().library)
        assertNoLeftovers(clips = 1)
        return error
    }

    private fun assertNoLeftovers(clips: Int) {
        assertEquals(clips, File(directory, "clips").list().orEmpty().size)
        assertEquals(0, File(directory, "incoming").list().orEmpty().size)
    }

    private fun refusedAndLeftAlone(reason: LibraryUnreadableException.Reason, text: String) {
        write(text)

        val error = assertThrows(LibraryUnreadableException::class.java) { open() }
        assertEquals(text, reason, error.reason)
        assertEquals(text, libraryFile.readText())
    }

    private fun sample(format: String) = checkNotNull(javaClass.getResource("/library/$format.json")).readText()

    private fun write(text: String) {
        directory.mkdirs()
        libraryFile.writeText(text)
    }

    /** A folder with something in it cannot be replaced by a file, whoever runs the test. */
    private fun blockLibraryFile() {
        libraryFile.delete()
        File(libraryFile, "in the way").mkdirs()
    }
}
