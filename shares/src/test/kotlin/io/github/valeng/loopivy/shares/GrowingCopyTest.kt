package io.github.valeng.loopivy.shares

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val MEBIBYTE = 1_048_576

class GrowingCopyTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val bytes = Random(1).nextBytes(3 * MEBIBYTE + 77)
    private val far = FarFile(bytes)
    private val file by lazy { File(folder.root, "copy") }
    private val copy by lazy { GrowingCopy(file, far) }

    @Test
    fun `the whole video arrives, each part once`() {
        val reader = copy.reader()!!
        assertTrue(copy.grow())

        assertArrayEquals(bytes, file.readBytes())
        assertArrayEquals(bytes, reader.use { it.readAll() })
        assertEquals(listOf(0L, 1L, 2L, 3L).map { it * MEBIBYTE }, far.asked)
    }

    @Test
    fun `what the player waits for comes first, and then the rest`() {
        val reader = copy.reader()!!
        val part = ByteArray(77)
        val growing = CountDownLatch(1)
        far.beforeRead = { growing.countDown().also { Thread.sleep(100) } }
        thread { copy.grow() }
        assertTrue(growing.await(5, TimeUnit.SECONDS))

        assertEquals(77, reader.read(3L * MEBIBYTE, part, 0, 77))
        assertArrayEquals(bytes.copyOfRange(3 * MEBIBYTE, bytes.size), part)
        assertEquals(listOf(0L, 3L * MEBIBYTE), far.asked.take(2))
        assertArrayEquals(bytes, reader.readAll())
        assertEquals("nothing twice", 4, far.asked.size)
    }

    @Test
    fun `a computer that goes away ends it, but what is there still plays`() {
        far.beforeRead = { if (far.asked.size == 2) throw ShareException(ShareProblem.NO_ANSWER) }

        val reader = copy.reader()!!
        assertFalse(copy.grow())
        assertEquals(MEBIBYTE, reader.read(0, ByteArray(MEBIBYTE), 0, MEBIBYTE))
        val problem = assertThrows(ShareException::class.java) { reader.readAll() }
        assertEquals(ShareProblem.NO_ANSWER, problem.problem)
    }

    @Test
    fun `when the TV needs the room, the video goes on without a copy`() {
        far.beforeRead = { if (far.asked.size == 3) copy.giveUp() }

        val reader = copy.reader()!!
        assertFalse(copy.grow())
        assertEquals(0L, file.length())
        assertArrayEquals(bytes, reader.readAll())
    }

    @Test
    fun `a full disk does not stop the video`() {
        val full = GrowingCopy(File("/dev/full"), far)

        val reader = full.reader()!!
        assertFalse(full.grow())
        assertArrayEquals(bytes, reader.readAll())
    }

    @Test
    fun `the video on the computer stays open for the last one who reads it`() {
        val readers = List(2) { copy.reader()!! }
        copy.grow()
        readers[0].run {
            close()
            close()
        }
        assertEquals(0, far.closed)
        assertArrayEquals(bytes, readers[1].readAll())
        readers[1].close()
        assertEquals(1, far.closed)
        assertNull("too late", copy.reader())
    }

    private fun SharedFile.readAll(): ByteArray {
        val all = ByteArray(bytes.size)
        assertEquals(bytes.size, read(0, all, 0, all.size))
        assertEquals("the end", -1, read(sizeBytes, all, 0, 1))
        return all
    }
}
