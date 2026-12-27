package io.github.valeng.loopivy.core

import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val RESERVE = 100L * 1024 * 1024

/** A video that the TV cannot play waits for the user, who may want a version that does play. */
class RefusedVideoTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var directory: File
    private var room = 100L

    @Before
    fun setUp() {
        directory = File(folder.root, "library")
    }

    @Test
    fun `a refused video waits outside the library, with its name`() {
        val store = open()
        val problem = refuse(store, "Beach", 3)

        val waiting = store.waitingRoom.videos.single()
        assertEquals("Beach", waiting.name)
        assertArrayEquals(ByteArray(3), waiting.file.readBytes())
        assertEquals("too fast", problem.message)
        assertEquals(emptyList<Clip>(), store.library.clips)
        assertEquals(1, incoming().size)
    }

    @Test
    fun `dropping one deletes it and leaves the others`() {
        val store = open()
        refuse(store, "Beach", 3)
        refuse(store, "Rain", 4)
        val (beach, rain) = store.waitingRoom.videos

        store.waitingRoom.drop(beach)
        assertFalse(beach.file.exists())
        assertSame(rain, store.waitingRoom.videos.single())
        assertEquals(4L, rain.file.length())
    }

    @Test
    fun `none are left after a restart`() {
        refuse(open(), "Beach", 3)
        assertEquals(emptyList<RefusedVideo>(), open().waitingRoom.videos)
        assertEquals(emptyList<String>(), incoming())
    }

    @Test
    fun `they also make room for a clip that is still being made`() {
        val store = open()
        for (name in listOf("Beach", "Rain", "Sea")) refuse(store, name, 30)

        store.room.make(10)
        assertEquals("there was room", 3, store.waitingRoom.videos.size)
        store.room.make(40)
        assertEquals(listOf("Rain", "Sea"), store.waitingRoom.videos.map { it.name })

        val problem = assertThrows(NotEnoughSpaceException::class.java) { store.room.make(101) }
        assertEquals(RESERVE + 101, problem.neededBytes)
        assertEquals(RESERVE + 40, problem.freeBytes)
        assertEquals("none go for nothing", 2, store.waitingRoom.videos.size)
        store.room.make(100)
        assertEquals("this one just fits", 0, store.waitingRoom.videos.size)
    }

    @Test
    fun `the oldest make room for a new video, and no more than it needs`() {
        val store = open()
        for (name in listOf("Beach", "Rain", "Sea")) refuse(store, name, 30)

        store.import(source("Wind", 40), {}) {}
        assertEquals(listOf("Rain", "Sea"), store.waitingRoom.videos.map { it.name })
        store.import(source("Snow", 1), {}) {}
        assertEquals(listOf("Sea"), store.waitingRoom.videos.map { it.name })
        store.import(source("Fog", 29), {}) {}
        assertEquals("this one just fits", listOf("Sea"), store.waitingRoom.videos.map { it.name })
    }

    @Test
    fun `they stay when a new video does not fit without them either`() {
        val store = open()
        refuse(store, "Beach", 30)
        assertThrows(NotEnoughSpaceException::class.java) { store.import(source("Film", 101), {}) {} }
        assertEquals(1, store.waitingRoom.videos.size)

        store.import(source("Wind", 100), {}) {}
        assertEquals(emptyList<RefusedVideo>(), store.waitingRoom.videos)
    }

    @Test
    fun `the room for a new video is what is free without them`() {
        val store = open()
        refuse(store, "Beach", 30)

        assertEquals(100, store.room.bytes)
        assertEquals("asking changes nothing", 1, store.waitingRoom.videos.size)
    }

    @Test
    fun `a clip made on the TV does not push them out, because it is made from one`() {
        val store = open()
        refuse(store, "Beach", 60)
        assertThrows(NotEnoughSpaceException::class.java) { store.create("Beach", ClipDraft(41) {}, {}) }
        assertEquals(1, store.waitingRoom.videos.size)
        store.create("Beach", ClipDraft(40) { it.write(ByteArray(40)) }, {})
        assertEquals(1, store.waitingRoom.videos.size)
    }

    private fun refuse(store: LibraryStore, name: String, size: Int): IOException =
        assertThrows(IOException::class.java) {
            store.import(source(name, size), {}) { file ->
                store.waitingRoom.add(name, file)
                throw IOException("too fast")
            }
        }

    /** On a TV with [room] for videos. */
    private fun open() = LibraryStore.open(directory, freeBytes = { RESERVE + room - videoBytes() })

    private fun videoBytes() = listOf("clips", "incoming").sumOf { name ->
        File(directory, name).listFiles().orEmpty().sumOf(File::length)
    }

    private fun incoming() = File(directory, "incoming").list().orEmpty().toList()

    private fun source(name: String, size: Int) = ClipSource(name, size.toLong(), ByteArray(size).inputStream())
}
