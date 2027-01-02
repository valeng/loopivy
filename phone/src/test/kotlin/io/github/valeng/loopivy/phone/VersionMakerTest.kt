package io.github.valeng.loopivy.phone

import android.app.Application
import android.media.MediaDataSource
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.media.Cut
import io.github.valeng.loopivy.media.Target
import io.github.valeng.loopivy.phonelink.Refusal
import io.github.valeng.loopivy.phonelink.Report
import io.github.valeng.loopivy.phonelink.SealKey
import io.github.valeng.loopivy.phonelink.Shelf
import io.github.valeng.loopivy.phonelink.ShelfFile
import io.github.valeng.loopivy.phonelink.Wish
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

private val WISH = Wish(1920, 1080, pixelsPerBit = 10, keepsOneIn = 2)
private const val RESERVE = 500_000_000L

private fun CountDownLatch.awaitSoon() = assertTrue("in time", await(10, TimeUnit.SECONDS))

/** The phone makes what the TV would play. Only the encoder is a fake, which has tests of its own in `media`. */
@RunWith(AndroidJUnit4::class)
class VersionMakerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var files: TestFiles
    private lateinit var choices: Choices
    private lateinit var shelf: LoopShelf
    private lateinit var versions: Versions
    private var free = Long.MAX_VALUE / 2

    /** What the encoder was asked for: the bytes of the video, and the target. */
    private val asked = CopyOnWriteArrayList<Pair<String, Target>>()

    @Volatile
    private var onBegin: () -> Unit = {}

    /** As when a memory card comes out in between. */
    private var breaksOff = false

    /** What it does before it is done. */
    private var work: (onProgress: (Long) -> Unit) -> Unit = {}
    private var result = checkNotNull(javaClass.getResource("/h264-120-fps.mp4")).readBytes()

    @Before
    fun open() {
        files = filesIn(folder.newFolder("phone"))
        choices = Choices(File(folder.root, "sharing.json"))
        choices.link(SealKey.random())
        start()
    }

    /** Also what a restart of the app does. */
    private fun start() {
        choices = Choices(File(folder.root, "sharing.json"))
        versions = Versions(File(folder.root, "versions"), choices) { free }
        val videos = PhoneVideos(ApplicationProvider.getApplicationContext<Application>().contentResolver)
        lateinit var maker: VersionMaker
        shelf = LoopShelf(choices, videos, "OnePlus 13", versions) { maker.wake() }
        maker = VersionMaker(choices, videos, shelf, versions, ::begin)
    }

    private fun begin(video: MediaDataSource, target: Target): Cut {
        val bytes = ByteArray(video.size.toInt())
        video.readAt(0, bytes, 0, bytes.size)
        if (breaksOff) {
            // Java closes a file whose reader is interrupted.
            Thread.currentThread().interrupt()
            assertThrows(IOException::class.java) { video.readAt(0, bytes, 0, 1) }
            Thread.interrupted()
        }
        onBegin()
        asked += bytes.decodeToString() to target
        return object : Cut {
            override val sizeBytes = 1_000L

            override fun writeTo(output: FileOutputStream, onProgress: (Long) -> Unit) {
                work(onProgress)
                output.write(result)
            }
        }
    }

    private fun put(path: String, text: String = path) = File(files.root, path).apply {
        parentFile!!.mkdirs()
        writeText(text)
        setLastModified(1_000_000)
    }

    private fun shareBeach(): String {
        put("Beach.mp4", "waves")
        choices.add(videoAt("Beach.mp4").toString(), "Beach", isFolder = false)
        return ask().videos.single().id
    }

    private fun ask(report: Report = Report()): Shelf = shelf.shelf(report)

    private fun refused(id: String, instead: Wish? = WISH) = Report(refused = mapOf(id to Refusal("Too fast", instead)))

    private fun version(id: String) = choices.memory.versions[id]

    private fun until(what: String, isTrue: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!isTrue()) {
            assertTrue("in time: $what", System.nanoTime() < end)
            Thread.sleep(5)
        }
    }

    private fun untilMade(id: String) = until("$id is made") { version(id)?.file != null && versions.progress == null }

    private fun untilTried(times: Int) = until("$times tries") { asked.size == times && versions.progress == null }

    private fun ShelfFile.bytes() = use {
        ByteArray(sizeBytes.toInt()).also { assertEquals(it.size, read(0, it, 0, it.size)) }
    }

    private fun kept() = File(folder.root, "versions").list().orEmpty().toList()

    @Test
    fun `a video that the TV refuses gets the version that the TV wants, and the TV reads that one`() {
        val id = shareBeach()
        assertFalse(ask().isMaking)
        val first = ask(refused(id))
        assertTrue("the TV asks again soon", first.isMaking)
        assertEquals("until then the TV knows it as it is", 5L, first.videos.single().sizeBytes)
        untilMade(id)

        val (video, target) = asked.single()
        assertEquals("waves", video)
        assertEquals(
            listOf(1920, 1080, 10, 2),
            target.run { listOf(width, height, pixelsPerBit, keepsOneIn) },
        )
        val shelf = ask(refused(id))
        assertFalse(shelf.isMaking)
        val offered = shelf.videos.single()
        assertEquals(id to "Beach", offered.id to offered.name)
        assertEquals(result.size.toLong(), offered.sizeBytes)
        val opened = this.shelf.open(id)!!
        assertEquals(offered.sizeBytes to offered.changedAtMillis, opened.sizeBytes to opened.changedAtMillis)
        assertArrayEquals(result, opened.bytes())
        assertEquals("the original stays", "waves", File(files.root, "Beach.mp4").readText())
    }

    @Test
    fun `it is news for the TV when a version is ready`() {
        val id = shareBeach()
        val seen = ask(refused(id)).version
        assertNotEquals(seen, shelf.awaitNews(seen, 10_000))
        assertEquals(result.size.toLong(), ask(refused(id)).videos.single().sizeBytes)
    }

    @Test
    fun `the version is kept, also after a restart, and made only once`() {
        val id = shareBeach()
        ask(refused(id))
        untilMade(id)
        ask(Report(taken = setOf(id)))

        start()

        assertEquals("the user can still see why", "Too fast", version(id)?.reason)
        assertEquals(result.size.toLong(), ask(Report(taken = setOf(id))).videos.single().sizeBytes)
        assertArrayEquals(result, shelf.open(id)!!.bytes())
        Thread.sleep(50)
        assertEquals(1, asked.size)
    }

    @Test
    fun `nothing is made when the TV wants nothing instead, such as for HDR`() {
        val id = shareBeach()
        assertFalse(ask(refused(id, instead = null)).isMaking)
        Thread.sleep(50)
        assertEquals(0, asked.size)
    }

    @Test
    fun `several videos get their version one after the other`() {
        listOf("a", "b", "c").forEach { put("Films/$it.mp4", it) }
        choices.add(folderAt("Films").toString(), "Films", isFolder = true)
        val ids = ask().videos.map { it.id }
        ask(Report(refused = ids.associateWith { Refusal("Too fast", WISH) }))

        ids.forEach(::untilMade)

        assertEquals(listOf("a", "b", "c"), asked.map { it.first })
        assertEquals(3, kept().size)
    }

    @Test
    fun `the screen sees how far it is`() {
        val seen = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        work = { onProgress ->
            onProgress(420)
            seen.countDown()
            goOn.awaitSoon()
        }
        val id = shareBeach()
        ask(refused(id))
        seen.awaitSoon()
        assertEquals(Progress(id, 42), versions.progress)
        assertTrue("also during the last try", ask(refused(id)).isMaking)
        goOn.countDown()
        untilMade(id)
    }

    /** What the user does while the encoder works. Returns the id of the video. */
    private fun during(action: (id: String) -> Unit): String {
        val started = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        work = { onProgress ->
            started.countDown()
            goOn.awaitSoon()
            onProgress(500)
        }
        val id = shareBeach()
        ask(refused(id))
        started.awaitSoon()
        action(id)
        goOn.countDown()
        until("it has stopped") { versions.progress == null }
        work = {}
        return id
    }

    @Test
    fun `it stops when the user takes the video back, and leaves nothing`() {
        during { choices.remove(choices.memory.choices.single()) }
        assertEquals(emptyList<String>(), kept())
        assertTrue(choices.memory.versions.isEmpty())
    }

    @Test
    fun `it stops with the sharing, and starts over when that goes on`() {
        val id = during { choices.share(false) }
        assertEquals(emptyList<String>(), kept())
        assertEquals("that was no try", 0, version(id)!!.tries)

        choices.share(true)
        ask(refused(id))
        untilMade(id)
    }

    @Test
    fun `a version of a video that changed meanwhile does not count`() {
        val id = during { put("Beach.mp4", "higher waves") }
        assertEquals(emptyList<String>(), kept())
        ask(refused(id))
        untilMade(id)
        assertEquals("higher waves", asked.last().first)
    }

    @Test
    fun `it gives up after three tries, and the user can ask for more`() {
        work = { throw IOException("The decoder breaks down") }
        val id = shareBeach()
        for (times in 1..3) {
            assertTrue(ask(refused(id)).isMaking)
            untilTried(times)
        }
        assertFalse("the TV may leave the phone in peace", ask(refused(id)).isMaking)
        assertEquals(5L, ask(refused(id)).videos.single().sizeBytes)
        assertEquals(3, asked.size)
        assertEquals(emptyList<String>(), kept())

        work = {}
        choices.shareAgain(id)
        val again = ask().videos.single().id
        ask(refused(again))
        untilMade(again)
    }

    /** A video that brings the app down would do so at every start. */
    @Test
    fun `a try counts from its start, also when the app ends meanwhile`() {
        var tries = 0
        work = { tries = version(choices.memory.versions.keys.single())!!.tries }
        val id = shareBeach()
        ask(refused(id))
        untilMade(id)
        assertEquals(1, tries)
    }

    @Test
    fun `what is not a video at the end is not offered`() {
        result = "not a video".toByteArray()
        val id = shareBeach()
        ask(refused(id))
        untilTried(1)
        assertNull(version(id)!!.file)
        assertEquals(emptyList<String>(), kept())
    }

    /** Media3 takes a problem with reading for the end of the video. */
    @Test
    fun `a version of only the beginning is not offered`() {
        breaksOff = true
        val id = shareBeach()
        ask(refused(id))
        untilTried(1)
        assertNull(version(id)!!.file)
        assertEquals("the next one may work", 1, version(id)!!.tries)
    }

    @Test
    fun `a full phone keeps its last storage, and the version comes once there is room`() {
        free = RESERVE + 999
        val id = shareBeach()
        ask(refused(id))
        untilTried(1)
        assertEquals(mapOf(id to 1L), versions.missingBytes)
        assertEquals("that was no try", 0, version(id)!!.tries)
        // The phone looks each time whether there is room now, and must not say meanwhile that it makes one.
        val meanwhile = CopyOnWriteArrayList<Boolean>()
        onBegin = {
            onBegin = {}
            meanwhile += ask(refused(id)).isMaking
        }
        assertFalse("nothing comes soon", ask(refused(id)).isMaking)
        until("it has looked again") { meanwhile.isNotEmpty() && versions.progress == null }
        assertEquals(listOf(false), meanwhile)

        free++
        ask(refused(id))
        untilMade(id)
        assertTrue(versions.missingBytes.isEmpty())
    }

    private fun made(path: String = "Films/a.mp4"): String {
        put(path)
        choices.add(folderAt("Films").toString(), "Films", isFolder = true)
        val id = ask().videos.single().id
        ask(refused(id))
        untilMade(id)
        ask(Report(taken = setOf(id)))
        return id
    }

    @Test
    fun `the version leaves with the video that the user takes back`() {
        made()
        choices.remove(choices.memory.choices.single())
        shelf.look()
        assertEquals(emptyList<String>(), kept())
    }

    @Test
    fun `the version leaves when the user forgets the TV or links another one, but not when he links the same one`() {
        val id = made()
        choices.link(checkNotNull(SealKey.of(choices.memory.key!!)))
        shelf.look()
        assertEquals(1, kept().size)

        choices.link(SealKey.random())
        shelf.look()
        assertEquals(emptyList<String>(), kept())
        assertEquals("another TV may play it as it is", "Films/a.mp4", shelf.open(id)!!.bytes().decodeToString())
    }

    @Test
    fun `the version leaves when the user deletes the clip on the TV`() {
        val id = made()
        val shelf = ask(refused(id, instead = null))
        assertEquals(emptyList<String>(), kept())
        assertFalse(shelf.isMaking)
        // The TV has forgotten its reasons after a restart, and says again that it does not play the video as it is.
        assertFalse(ask(refused(id)).isMaking)
    }

    @Test
    fun `a folder that cannot be read for a moment costs no version`() {
        val id = made()
        files.isLocked = true
        assertEquals(emptyList<String>(), ask(Report(taken = setOf(id))).videos.map { it.id })
        assertEquals(1, kept().size)

        files.isLocked = false
        assertEquals(result.size.toLong(), ask(Report(taken = setOf(id))).videos.single().sizeBytes)
        Thread.sleep(50)
        assertEquals(1, asked.size)
    }

    /** The TV has the clip, and does not look at the video again. The video itself would be a black screen there. */
    @Test
    fun `when the video changes, the TV gets nothing until there is a version of it again`() {
        val id = made()
        val started = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        work = {
            started.countDown()
            goOn.awaitSoon()
        }
        put("Films/a.mp4", "another film")
        val shelf = ask(Report(taken = setOf(id)))
        assertEquals(emptyList<String>(), shelf.videos.map { it.id })
        assertTrue(shelf.isMaking)
        assertNull(this.shelf.open(id))
        assertEquals("only missing", emptyList<String>(), shelf.removed)
        started.awaitSoon()
        goOn.countDown()
        untilMade(id)

        assertEquals(result.size.toLong(), ask(Report(taken = setOf(id))).videos.single().sizeBytes)
        assertEquals("another film", asked.last().first)
        assertEquals(1, kept().size)
    }

    @Test
    fun `the version of a video that is not in the folder any more takes no storage`() {
        val id = made()
        File(files.root, "Films/a.mp4").delete()
        ask(Report(taken = setOf(id)))
        assertEquals(emptyList<String>(), kept())
    }

    @Test
    fun `what is left of a try that ended with the app goes`() {
        shareBeach()
        File(folder.root, "versions").mkdirs()
        File(folder.root, "versions/making.part").writeText("half")
        start()
        shelf.look()
        assertEquals(emptyList<String>(), kept())
    }
}
