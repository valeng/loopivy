package io.github.valeng.loopivy.shares

import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test

/** What a player asks for at once, through Android. */
private const val PART = 131_072
private const val MEBIBYTE = 1_048_576

class SteadyFileTest {
    @get:Rule
    val samba = TestServer()

    private val bytes = Random(1).nextBytes(3 * MEBIBYTE + 77)

    @Test
    fun `a video arrives as it is, in the parts that the player wants`() {
        File(samba.films, "Wave.mp4").writeBytes(bytes)

        samba.server().use { server ->
            val video = SteadyFile { server.openAnywhere(File("Films/Wave.mp4")) }
            assertArrayEquals(bytes, video.use { it.readAll() })
        }
    }

    @Test
    fun `it goes on after the connection was lost`() {
        File(samba.films, "Wave.mp4").writeBytes(bytes)

        samba.server().use { server ->
            SteadyFile { server.openAnywhere(File("Films/Wave.mp4")) }.use { video ->
                assertEquals(PART, video.read(0, ByteArray(PART), 0, PART))
                samba.stop()
                samba.start()
                assertArrayEquals(bytes, video.readAll())
            }
        }
    }

    @Test
    fun `it does not go on with another video that has the same name now`() {
        File(samba.films, "Wave.mp4").writeBytes(bytes)

        samba.server().use { server ->
            SteadyFile { server.openAnywhere(File("Films/Wave.mp4")) }.use { video ->
                video.read(0, ByteArray(PART), 0, PART)
                samba.stop()
                File(samba.films, "Wave.mp4").appendText("longer")
                samba.start()
                assertEquals(ShareProblem.GONE, assertThrows(ShareException::class.java) { video.readAll() }.problem)
            }
        }
    }

    @Test
    fun `without an answer it says so`() {
        File(samba.films, "Wave.mp4").writeBytes(bytes)

        samba.server().use { server ->
            val video = SteadyFile { server.openAnywhere(File("Films/Wave.mp4")) }
            video.read(0, ByteArray(PART), 0, PART)
            samba.stop()
            val problem = assertThrows(ShareException::class.java) {
                video.read(2L * MEBIBYTE, ByteArray(PART), 0, PART)
            }
            assertEquals(ShareProblem.NO_ANSWER, problem.problem)
        }
    }

    @Test
    fun `it asks the computer once for many small parts`() {
        val far = FarFile(bytes)
        SteadyFile { far }.use { it.readAll() }

        assertEquals(listOf(0L, 1L, 2L, 3L).map { it * MEBIBYTE }, far.asked)
        assertEquals(1, far.closed)
    }

    /** For Android, fewer bytes than it asked for are the end of the file. */
    @Test
    fun `a computer that sends little at a time still fills each part`() {
        val far = FarFile(bytes, atMost = 50_000)

        assertArrayEquals(bytes, SteadyFile { far }.readAll())
    }

    @Test
    fun `a video that became shorter is no longer the same one`() {
        val video = SteadyFile { FarFile(bytes, sizeBytes = bytes.size + 5L) }

        val problem = assertThrows(ShareException::class.java) { video.readAll() }
        assertEquals(ShareProblem.GONE, problem.problem)
    }

    @Test
    fun `after the end there is nothing`() {
        val video = SteadyFile { FarFile(bytes) }

        assertEquals(-1, video.read(bytes.size.toLong(), ByteArray(5), 0, 5))
        assertEquals(7, video.read(bytes.size - 7L, ByteArray(20), 3, 10))
    }

    private fun SharedFile.readAll(): ByteArray {
        val all = ByteArray(bytes.size)
        for (position in all.indices step PART) {
            val wanted = minOf(PART, all.size - position)
            assertEquals(wanted, read(position.toLong(), all, position, wanted))
        }
        return all
    }

    private class FarFile(
        private val bytes: ByteArray,
        private val atMost: Int = Int.MAX_VALUE,
        override val sizeBytes: Long = bytes.size.toLong(),
    ) : SharedFile {
        val asked = mutableListOf<Long>()
        var closed = 0

        override fun read(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
            asked += position
            val count = minOf(length, atMost, bytes.size - position.toInt())
            if (count <= 0) return -1
            bytes.copyInto(buffer, offset, position.toInt(), position.toInt() + count)
            return count
        }

        override fun close() {
            closed++
        }
    }
}
