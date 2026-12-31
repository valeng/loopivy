package io.github.valeng.loopivy.shares

import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val MB = 1_000_000

class TemporaryCopiesTest {
    @get:Rule
    val disk = TemporaryFolder()

    private val folder by lazy { File(disk.root, "copies") }
    private val lake = Random(1).nextBytes(2 * MB)

    /** Without the copies, 40 MB are free: that is room for 10 MB of them. */
    private var others = 0L
    private fun free() = 40L * MB - others - folder.listFiles().orEmpty().sumOf { it.length() }

    private fun copies() = TemporaryCopies(folder, freeBytes = ::free)

    @Test
    fun `the first round comes from the computer, and the next one from the TV`() {
        val copies = copies()
        val far = FarFile(lake)
        assertNull(copies.fileOf("nas/Lake"))

        copies.open("nas/Lake") { far }.use { assertArrayEquals(lake, it.readAll()) }
        waitUntil { copies.fileOf("nas/Lake") != null }
        assertArrayEquals(lake, copies.fileOf("nas/Lake")!!.readBytes())
        waitUntil { far.closed == 1 }
        assertNotNull("also after a restart", copies().fileOf("nas/Lake"))
        assertNull(copies.fileOf("nas/Sea"))
    }

    @Test
    fun `two players share one copy`() {
        val copies = copies()
        val go = CountDownLatch(1)
        val far = FarFile(lake).apply { beforeRead = { go.await() } }
        var opened = 0
        val players = List(2) { copies.open("nas/Lake") { far.also { opened++ } } }
        go.countDown()

        for (player in players) player.use { assertArrayEquals(lake, it.readAll()) }
        assertEquals(1, opened)
    }

    @Test
    fun `a copy goes on after the player has left`() {
        val copies = copies()
        copies.open("nas/Lake") { FarFile(lake) }.close()

        waitUntil { copies.fileOf("nas/Lake") != null }
    }

    @Test
    fun `a video that is too large plays without a copy`() {
        others = 33L * MB // Leaves room for 1.75 MB.
        val copies = copies()
        assertFalse(copies.fits(lake.size.toLong()))

        copies.open("nas/Lake") { FarFile(lake) }.use { assertArrayEquals(lake, it.readAll()) }
        assertFalse(copies.fetch("nas/Lake", emptySet()) { FarFile(lake) })
        assertEquals(0, folder.list()!!.size)
    }

    @Test
    fun `a player that opens a video without a copy again gets what is in memory already`() {
        others = 33L * MB
        val copies = copies()
        val far = FarFile(lake)
        var opened = 0
        val open = { far.also { opened++ } }
        assertTrue(copies.uncopied.fill("nas/Lake", millis = 5_000, open))

        far.beforeRead = { throw AssertionError("It is in memory") }
        repeat(3) { copies.open("nas/Lake", open).use { assertArrayEquals(lake, it.readAll()) } }
        assertEquals(1, opened)
        assertEquals(0, folder.list()!!.size)
    }

    @Test
    fun `the copy that was not used for the longest time makes room for a new one`() {
        val copies = copies()
        for ((age, name) in listOf("a", "b", "c", "d", "e").withIndex()) {
            assertTrue(copies.fetch(name, emptySet()) { FarFile(lake) })
            folder.listFiles()!!.maxBy { it.lastModified() }.setLastModified(1_000_000L * (age + 1))
        }
        copies.fileOf("a")
        val others = setOf("a", "b", "c", "d", "e")
        assertFalse("they take turns with it", copies.fetch("f", others) { FarFile(lake) })
        assertTrue(copies.has("b"))
        copies.open("f") { FarFile(lake) }.close()

        waitUntil { copies.has("f") }
        assertEquals(listOf("a", "c", "d", "e", "f"), listOf("a", "b", "c", "d", "e", "f").filter(copies::has))
    }

    @Test
    fun `the copies leave when a clip needs their room`() {
        val copies = copies()
        for (name in listOf("a", "b")) copies.fetch(name, emptySet()) { FarFile(lake) }
        copies.makeFree(36L * MB)
        assertEquals("they were not in the way", 2, folder.list()!!.size)

        copies.makeFree(37L * MB)
        assertEquals("one is enough", 1, folder.list()!!.size)
        assertEquals(2L * MB, copies.sizeBytes)
    }

    @Test
    fun `a copy that still grows leaves too, and its video plays on`() {
        val copies = copies()
        val go = CountDownLatch(1)
        val far = FarFile(lake)
        far.beforeRead = { if (far.asked.size == 2) go.await() }
        copies.open("nas/Lake") { far }.use { player ->
            waitUntil { copies.sizeBytes > 0 }
            copies.makeFree(40L * MB)
            assertEquals(0L, copies.sizeBytes)
            go.countDown()
            assertArrayEquals(lake, player.readAll())
        }
        assertNull(copies.fileOf("nas/Lake"))
    }

    @Test
    fun `another video with the same name gets another copy`() {
        val copies = copies()
        copies.fetch("nas/Lake", emptySet()) { FarFile(lake) }
        copies.dropUnless("nas/Lake", FarFile(lake))
        assertNotNull(copies.fileOf("nas/Lake"))

        copies.dropUnless("nas/Lake", FarFile(lake, changedAtMillis = 43))
        assertNull(copies.fileOf("nas/Lake"))
    }

    @Test
    fun `only the copies of the clips that are left stay`() {
        val copies = copies()
        for (name in listOf("a", "b")) copies.fetch(name, emptySet()) { FarFile(lake) }
        copies.keepOnly(setOf("b", "c"))

        assertFalse(copies.has("a"))
        assertTrue(copies.has("b"))
    }

    @Test
    fun `half a copy is no copy, also after a restart`() {
        val copies = copies()
        val far = FarFile(lake)
        far.beforeRead = { if (far.asked.size == 2) throw ShareException(ShareProblem.GONE) }

        assertThrows(ShareException::class.java) { copies.fetch("nas/Lake", emptySet()) { far } }
        assertNull(copies.fileOf("nas/Lake"))
        assertEquals(0, folder.list()!!.size)
        File(folder, "left.part").writeText("half")
        copies()
        assertEquals(0, folder.list()!!.size)
    }

    private fun SharedFile.readAll() =
        ByteArray(sizeBytes.toInt()).also { assertEquals(it.size, read(0, it, 0, it.size)) }
}
