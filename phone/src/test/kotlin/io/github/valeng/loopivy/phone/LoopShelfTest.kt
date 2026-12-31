package io.github.valeng.loopivy.phone

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.phonelink.Report
import io.github.valeng.loopivy.phonelink.ShelfFile
import java.io.File
import kotlin.concurrent.thread
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LoopShelfTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var files: TestFiles
    private lateinit var choices: Choices
    private lateinit var shelf: LoopShelf
    private val versions by lazy { Versions(File(folder.root, "versions"), choices) }

    @Before
    fun open() {
        files = filesIn(folder.newFolder("phone"))
        choices = Choices(File(folder.root, "sharing.json"))
        val resolver = ApplicationProvider.getApplicationContext<Application>().contentResolver
        shelf = LoopShelf(choices, PhoneVideos(resolver), "OnePlus 13", versions)
    }

    private fun put(path: String, text: String = path) = File(files.root, path).apply {
        parentFile!!.mkdirs()
        writeText(text)
        setLastModified(1_000_000)
    }

    private val videos get() = shelf.shelf(Report()).videos

    private fun ShelfFile.text() = ByteArray(sizeBytes.toInt()).also {
        assertEquals(it.size, read(0, it, 0, it.size))
    }.decodeToString()

    @Test
    fun `a single video is on the shelf with its name, size and date`() {
        put("Beach.mp4", "waves")
        choices.add(videoAt("Beach.mp4").toString(), "Beach", isFolder = false)

        val video = videos.single()
        assertEquals("Beach", video.name)
        assertEquals(5L, video.sizeBytes)
        assertEquals(1_000_000L, video.changedAtMillis)
        assertEquals(choices.memory.choices.single().id, video.id)
        assertEquals("OnePlus 13", shelf.shelf(Report()).name)
        assertEquals(choices.memory.phone, shelf.shelf(Report()).phone)
    }

    @Test
    fun `a folder shares all videos in it, also those in folders inside, but nothing else`() {
        listOf("b.mp4", "a.mp4", "Trips/c.mp4", "photo.jpg", ".trashed-1.mp4").forEach { put("Films/$it") }
        put("other.mp4")
        choices.add(folderAt("Films").toString(), "Films", isFolder = true)

        val films = choices.memory.choices.single().id
        assertEquals(listOf("a", "b", "c"), videos.map { it.name })
        assertTrue(videos.all { it.id.startsWith("$films/") })
        assertEquals(3, videos.map { it.id }.toSet().size)
    }

    @Test
    fun `a video in a folder keeps its id when others come and go`() {
        put("Films/b.mp4")
        choices.add(folderAt("Films").toString(), "Films", isFolder = true)
        val before = videos.single()

        put("Films/a.mp4")

        assertEquals(before, videos.single { it.name == "b" })
    }

    @Test
    fun `the TV reads a video from the middle, and hears where it ends`() {
        put("Films/a.mp4", "0123456789")
        choices.add(folderAt("Films").toString(), "Films", isFolder = true)

        shelf.open(videos.single().id)!!.use {
            val buffer = ByteArray(6)
            assertEquals(4, it.read(3, buffer, 1, 4))
            assertArrayEquals("\u00003456\u0000".toByteArray(), buffer)
            assertEquals(-1, it.read(10, buffer, 0, 1))
            assertEquals(videos.single().changedAtMillis, it.changedAtMillis)
            assertEquals("0123456789", it.text())
        }
    }

    @Test
    fun `the TV can open a video before it has asked for the list, as after a restart of the phone`() {
        put("Films/a.mp4")
        choices.add(folderAt("Films").toString(), "Films", isFolder = true)
        val id = videos.single().id
        val resolver = ApplicationProvider.getApplicationContext<Application>().contentResolver

        val restarted = LoopShelf(choices, PhoneVideos(resolver), "OnePlus 13", versions)

        restarted.open(id)!!.use { assertEquals("Films/a.mp4", it.text()) }
    }

    @Test
    fun `the TV can read nothing that the user does not share, or not any more`() {
        put("Films/a.mp4")
        choices.add(folderAt("Films").toString(), "Films", isFolder = true)
        val id = videos.single().id
        assertNull(shelf.open("other"))
        assertNotNull(shelf.open(id)?.close())

        choices.remove(choices.memory.choices.single())

        assertNull(shelf.open(id))
        assertEquals(listOf(id.substringBefore('/')), shelf.shelf(Report(taken = setOf(id))).removed)
    }

    @Test
    fun `an old id opens nothing after the video was shared again`() {
        put("Films/a.mp4")
        choices.add(folderAt("Films").toString(), "Films", isFolder = true)
        val old = videos.single().id

        choices.shareAgain(old)

        assertNull(shelf.open(old))
        shelf.open(videos.single().id)!!.use { assertEquals("Films/a.mp4", it.text()) }
    }

    @Test
    fun `what cannot be read now is missing, but not removed`() {
        val beach = put("Beach.mp4")
        put("Films/a.mp4")
        choices.add(videoAt("Beach.mp4").toString(), "Beach", isFolder = false)
        choices.add(folderAt("Films").toString(), "Films", isFolder = true)
        val ids = videos.map { it.id }

        beach.delete()
        assertEquals(listOf("a"), videos.map { it.name })
        assertNull(shelf.open(ids.first()))

        files.isLocked = true
        assertEquals(emptyList<String>(), videos.map { it.name })
        assertNull(shelf.open(ids.last()))
        assertEquals(emptyList<String>(), shelf.shelf(Report(taken = ids.toSet())).removed)
    }

    @Test
    fun `the TV waits for what the user changes, and not for what it says itself`() {
        put("Beach.mp4")
        choices.add(videoAt("Beach.mp4").toString(), "Beach", isFolder = false)
        val seen = shelf.shelf(Report()).version

        choices.heard(Report(taken = setOf(videos.single().id)))
        assertEquals("no news", seen, shelf.awaitNews(seen, 1))

        thread {
            Thread.sleep(50)
            choices.remove(choices.memory.choices.single())
        }
        assertNotEquals(seen, shelf.awaitNews(seen, 10_000))
        assertNotEquals(seen, shelf.shelf(Report()).version)
    }

    @Test
    fun `the screen sees each choice with its videos, and which are missing`() {
        put("Films/a.mp4")
        choices.add(videoAt("Beach.mp4").toString(), "Beach", isFolder = false)
        choices.add(folderAt("Films").toString(), "Films", isFolder = true)

        shelf.look()

        assertEquals(listOf(null, listOf("a")), shelf.shown.map { (_, videos) -> videos?.map(SharedVideo::name) })
    }
}
