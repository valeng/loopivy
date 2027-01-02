package io.github.valeng.loopivy

import android.media.MediaDataSource
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.companion.ClipSpot
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.DriveVideo
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.core.Playlist
import io.github.valeng.loopivy.core.edit
import io.github.valeng.loopivy.core.play
import io.github.valeng.loopivy.media.Change
import io.github.valeng.loopivy.media.ClipCannotPlayException
import io.github.valeng.loopivy.media.ClipProblem
import io.github.valeng.loopivy.shares.ShareException
import io.github.valeng.loopivy.shares.ShareProblem
import io.github.valeng.loopivy.shares.SharedFile
import io.github.valeng.loopivy.shares.SignIn
import io.github.valeng.loopivy.shares.TemporaryCopies
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLog

private const val MINUTE = 60_000L

/** Clips whose videos stay on a computer at home. */
@RunWith(AndroidJUnit4::class)
class FarVideosTest {
    @get:Rule
    val disk = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private val network = FakeNetwork(disk)
    private var time = 0L
    private var problem: IOException? = null
    private val given = mutableListOf<FarReader>()

    @Volatile
    private var changes = 0

    /** Without free storage there are no copies. */
    private var free = 0L
    private val copies by lazy { TemporaryCopies(File(app.cacheDir, "copies")) { free } }

    /** Android 6 and 7 cannot. */
    private var canStream = true

    /** What has to change in a video before this TV plays it. */
    private var changesFor: (MediaDataSource) -> List<Change> = { emptyList() }

    /** What a new start of Loopivy knows. */
    private fun start(): Clips {
        val source = FarSource(network.computers, ::check, Corrections { changesFor(it) })
        return clipsWith(app, FarVideos(source, copies, HandOver(::give).takeIf { canStream }) { time }) { changes++ }
    }

    private val clips by lazy(::start)

    /** As Android does it: for that, a computer that goes away is the end of the video. */
    private fun check(video: MediaDataSource) {
        try {
            video.readAt(0, ByteArray(100), 0, 100)
        } catch (e: ShareException) {
            Log.i("FarVideosTest", "Gone", e)
        }
        problem?.let { throw it }
    }

    private fun give(video: SharedFile, onLost: (IOException) -> Unit): ParcelFileDescriptor {
        given += FarReader(video, onLost)
        return ParcelFileDescriptor.open(disk.newFile(), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    @Before
    fun setUp() = network.computers.remember(NAS, SignIn("anna", "secret"))

    @Test
    fun `a video on a computer becomes a clip and stays where it is`() {
        val lake = link("Films/Lake.mp4")

        assertEquals(Place.OnComputer(NAS, "Films/Lake.mp4"), lake.place)
        assertEquals("Lake", lake.name)
        assertEquals(0L, clips.storage.clipsBytes)
        assertEquals(ClipSpot.COMPUTER, clips.clips.single().spot)
        assertEquals("Lake", clips.next()?.name)
        assertNull("no file of the TV", clips.next()?.file)
        assertEquals("$NAS anna secret", network.visits.distinct().single())
    }

    @Test
    fun `Projectivy reads the video through Loopivy, and the connection stays open for the next one`() {
        val lake = link("Films/Lake.mp4")
        repeat(2) { assertNotNull(clips.open(lake.id)) }

        val bytes = File(disk.root, "Films/Lake.mp4").readBytes()
        assertEquals(bytes.size.toLong(), given.last().onGetSize())
        val part = ByteArray(100_000)
        assertEquals(part.size, given.last().onRead(5, part.size, part))
        assertArrayEquals(bytes.copyOfRange(5, 100_005), part)
        assertEquals("the end", 0, given.last().onRead(bytes.size.toLong(), 10, part))
        given.last().onRelease()
        assertEquals("one sign-in", 1, network.visits.size)
    }

    @Test
    fun `a computer that goes away while its clip plays makes room for a clip on the TV, and comes back`() {
        val lake = link("Films/Lake.mp4")
        add("Sea")
        clips.open(lake.id)
        changes = 0

        network.trouble = { _, _ -> ShareProblem.NO_ANSWER }
        network.beforePart = { throw ShareException(ShareProblem.NO_ANSWER) }
        val refusal = assertThrows(ErrnoException::class.java) { given.last().onRead(0, 10, ByteArray(10)) }
        assertEquals(OsConstants.EIO, refusal.errno)
        assertEquals("Projectivy hears about it", 1, changes)
        assertEquals("Sea", clips.next()?.name)
        assertEquals(setOf(lake.id), clips.elsewhere.away)
        assertEquals(ClipSpot.COMPUTER_AWAY, clips.clips.first().spot)
        assertEquals("the choice stays", lake, clips.library.chosenClip)

        network.trouble = { _, _ -> null }
        network.beforePart = {}
        time += MINUTE - 1
        assertEquals("not asked again so soon", "Sea", clips.next()?.name)
        time += 1
        clips.next()
        // Its start has to be in memory first.
        waitUntil { clips.next()?.name == "Lake" }
        assertEquals(emptySet<String>(), clips.elsewhere.away)
    }

    @Test
    fun `after a start, a clip on the TV plays until the computer has answered, and nothing waits for it`() {
        link("Films/Lake.mp4")
        add("Sea")
        val answer = CountDownLatch(1)
        network.trouble = { _, _ -> null.also { answer.await() } }
        changes = 0

        val again = start()
        assertEquals("Sea", again.next()?.name)
        assertEquals("Sea", again.next()?.name)
        answer.countDown()
        // Once for the answer, and once when the start of the video is in memory.
        waitUntil { changes == 2 }
        assertEquals("Lake", again.next()?.name)
    }

    @Test
    fun `a video that is gone is left out, and the others on that computer play`() {
        val lake = link("Films/Lake.mp4")
        val forest = link("Films/Forest.mp4")
        clips.change {
            edit(Playlist("evening", "Evening", emptyList())) { copy(clipIds = listOf(lake.id, forest.id)) }
            play("evening")
        }
        val video = File(disk.root, "Films/Lake.mp4")
        video.delete()
        assertNull(clips.open(lake.id))
        assertEquals(listOf("Forest", "Forest"), List(2) { clips.next()?.name })

        network.video("Films/Lake.mp4")
        time += MINUTE
        clips.next()
        assertEquals("its disk may sleep", false, clips.elsewhere.far!!.isDue(clips.library.farVideos))
        clips.askNetwork()
        assertEquals(emptySet<String>(), clips.elsewhere.away)
    }

    /** Windows locks an account after a few wrong tries. */
    @Test
    fun `a sign-in that is no longer right is tried once, until the user signs in again`() {
        val lake = link("Films/Lake.mp4")
        link("Films/Forest.mp4")
        network.trouble = { _, signIn -> ShareProblem.WRONG_SIGN_IN.takeIf { signIn?.password == "secret" } }
        var tries = 0
        val again = start()
        network.trouble = network.trouble.let { before -> { address, who -> before(address, who).also { tries++ } } }
        repeat(3) {
            time += MINUTE
            again.askNetwork()
        }
        assertEquals(1, tries)
        assertNull(again.open(lake.id))
        assertEquals(1, tries)

        network.computers.remember(NAS, SignIn("anna", "new"))
        again.askNetwork()
        assertEquals(emptySet<String>(), again.elsewhere.away)
    }

    @Test
    fun `a computer that the user has forgotten is not asked any more`() {
        link("Films/Lake.mp4")
        network.computers.forget(NAS)
        val visits = network.visits.size

        clips.askNetwork()
        assertEquals(1, clips.elsewhere.away.size)
        assertEquals(visits, network.visits.size)
    }

    @Test
    fun `a video that this TV cannot play as it is has to be copied`() {
        problem = ClipCannotPlayException(ClipProblem.Codec("AV1"))
        val refusal = assertThrows(IOException::class.java) { link("Films/Lake.mp4") }
        assertEquals(app.getString(R.string.computer_only_copy), clips.explain(refusal))

        problem = ClipCannotPlayException(ClipProblem.NoVideo)
        assertEquals(problem, assertThrows(IOException::class.java) { link("Films/Lake.mp4") })
        assertEquals(emptyList<Clip>(), clips.library.clips)
    }

    /** Android says then that the file has no video. */
    @Test
    fun `a computer that goes away during the check is not taken for a bad video`() {
        problem = ClipCannotPlayException(ClipProblem.NoVideo)
        network.beforePart = { throw ShareException(ShareProblem.NO_ANSWER) }

        val refusal = assertThrows(IOException::class.java) { link("Films/Lake.mp4") }
        assertEquals(app.getString(R.string.computer_cut_off), clips.explain(refusal))
        assertTrue(clips.library.clips.isEmpty())
    }

    @Test
    fun `Loopivy never changes or deletes a video on a computer`() {
        val lake = link("Films/Lake.mp4")
        val before = File(disk.root, "Films/Lake.mp4").readBytes()
        clips.repair()
        clips.delete(listOf(lake))

        assertArrayEquals(before, File(disk.root, "Films/Lake.mp4").readBytes())
        assertEquals(emptyList<Clip>(), clips.library.clips)
    }

    @Test
    fun `the first round leaves a copy on the TV, and then the computer may go away`() {
        free = 10_000_000
        val lake = link("Films/Lake.mp4")
        add("Sea")
        assertNotNull(clips.open(lake.id))
        waitUntil { clips.fileOf(lake) != null }
        network.trouble = { _, _ -> ShareProblem.NO_ANSWER }

        val video = File(disk.root, "Films/Lake.mp4").readBytes()
        val again = ParcelFileDescriptor.AutoCloseInputStream(clips.open(lake.id)!!)
        assertArrayEquals(video, again.use { it.readBytes() })
        assertEquals("the first round only", 1, given.size)
        val lines = ShadowLog.getLogsForTag("Loopivy").map { it.msg }.filter { it.startsWith("Projectivy opens") }
        assertEquals(listOf("Projectivy opens a video on the network", "Projectivy opens the copy of one"), lines)
        clips.askNetwork()
        assertEquals(emptySet<String>(), clips.elsewhere.away)
        assertEquals("also after a start", "Lake", start().next()?.name)
        time += MINUTE
        assertFalse("nothing to ask for", clips.elsewhere.far!!.isDue(clips.library.farVideos))
        assertEquals("no clip of the TV", 3L, clips.storage.clipsBytes)

        clips.delete(listOf(lake))
        assertEquals(0L, copies.sizeBytes)
    }

    @Test
    fun `a clip on the TV plays until the start of a video that is too large for a copy is in memory`() {
        val lake = link("Films/Lake.mp4")
        add("Sea")
        val go = CountDownLatch(1)
        network.beforePart = { go.await() }

        assertEquals("Sea", clips.next()?.name)
        assertEquals("the choice stays", lake, clips.library.chosenClip)
        assertEquals("nothing is away", emptySet<String>(), clips.elsewhere.away)
        go.countDown()
        waitUntil { clips.next()?.name == "Lake" }

        // It is in memory now, so the computer has nothing to do when Projectivy opens the video.
        network.beforePart = { throw ShareException(ShareProblem.NO_ANSWER) }
        repeat(2) { clips.open(lake.id) }
        assertEquals(1000, given.last().onRead(5, 1000, ByteArray(1000)))
        assertEquals(0L, copies.sizeBytes)
    }

    @Test
    fun `after a computer was away, its video waits again until its start is in memory`() {
        val lake = link("Films/Lake.mp4")
        add("Sea")
        waitUntil { clips.next()?.name == "Lake" }

        network.trouble = { _, _ -> ShareProblem.NO_ANSWER }
        clips.askNetwork()
        assertEquals(setOf(lake.id), clips.elsewhere.away)
        network.trouble = { _, _ -> null }
        val go = CountDownLatch(1)
        network.beforePart = { go.await() }
        clips.askNetwork()
        assertEquals("Sea", clips.next()?.name)
        go.countDown()
        waitUntil { clips.next()?.name == "Lake" }
    }

    @Test
    fun `a video that was changed on the computer is read again`() {
        free = 10_000_000
        val lake = link("Films/Lake.mp4")
        clips.open(lake.id)
        waitUntil { clips.fileOf(lake) != null }
        clips.askNetwork()
        assertNotNull(clips.fileOf(lake))

        File(disk.root, "Films/Lake.mp4").appendText("longer")
        clips.askNetwork()
        assertNull(clips.fileOf(lake))
        clips.open(lake.id)
        assertEquals(File(disk.root, "Films/Lake.mp4").length(), given.last().onGetSize())
    }

    @Test
    fun `Android 6 and 7 play it as soon as the whole copy is there`() {
        canStream = false
        free = 10_000_000
        val lake = link("Films/Lake.mp4")
        add("Sea")
        val go = CountDownLatch(1)
        network.beforePart = { go.await() }

        assertEquals("Sea", clips.next()?.name)
        waitUntil { clips.elsewhere.far!!.fetched == lake.place }
        assertEquals("Sea", clips.next()?.name)
        go.countDown()
        waitUntil { clips.elsewhere.away.isEmpty() }
        assertNull(clips.elsewhere.far!!.fetched)
        assertEquals("Lake", clips.next()?.name)
        assertNotNull(clips.open(lake.id))
        assertEquals(0, given.size)
    }

    @Test
    fun `Android 6 and 7 refuse a video that is too large for a copy`() {
        canStream = false
        val refusal = assertThrows(IOException::class.java) { link("Films/Lake.mp4") }

        assertEquals(app.getString(R.string.computer_too_large), clips.explain(refusal))
        assertTrue(clips.library.clips.isEmpty())
    }

    @Test
    fun `Projectivy gets a video that this TV would refuse with the few changes that it needs`() {
        val lake = link("Films/Lake.mp4")
        val changes = listOf(Change(10, byteArrayOf(1, 2, 3, 4)), Change(100_000, byteArrayOf(5, 6, 7, 8)))
        changesFor = { changes }
        clips.open(lake.id)
        val before = File(disk.root, "Films/Lake.mp4").readBytes()
        val after = before.copyOf()
        changes.forEach { it.bytes.copyInto(after, it.position.toInt()) }

        for (part in listOf(0..19, 11..12, 12..40, 0..11, 14..30, 0..9, 99_000..100_001, 100_003..199_999)) {
            // The buffer of the player can be larger than what it asks for, and stays as it is there.
            val buffer = ByteArray(part.count() + 1) { 99 }
            assertEquals(part.count(), given.last().onRead(part.first.toLong(), part.count(), buffer))
            assertArrayEquals("$part", after.sliceArray(part) + 99, buffer)
        }
        assertEquals("the end", 0, given.last().onRead(before.size.toLong(), 10, ByteArray(10)))
        assertArrayEquals("on the computer", before, File(disk.root, "Films/Lake.mp4").readBytes())
    }

    @Test
    fun `the copy on the TV has the changes too`() {
        free = 10_000_000
        changesFor = { listOf(Change(100, byteArrayOf(1, 2, 3, 4))) }
        val lake = link("Films/Lake.mp4")
        clips.open(lake.id)
        waitUntil { clips.fileOf(lake) != null }

        val copy = clips.fileOf(lake)!!.readBytes()
        assertArrayEquals(byteArrayOf(0, 1, 2, 3, 4, 0), copy.sliceArray(99..104))
        clips.askNetwork()
        assertNotNull("still the copy of that video", clips.fileOf(lake))
    }

    @Test
    fun `a video is looked at once, until it is another one on the computer`() {
        val lookedAt = mutableListOf<Long>()
        changesFor = { video -> emptyList<Change>().also { lookedAt += video.size } }
        val lake = link("Films/Lake.mp4")
        repeat(3) { clips.open(lake.id) }
        val video = File(disk.root, "Films/Lake.mp4")
        val sizes = listOf(video.length())
        assertEquals(sizes, lookedAt)

        video.appendText("longer")
        video.setLastModified(video.lastModified() + MINUTE)
        clips.askNetwork()
        repeat(3) { clips.open(lake.id) }
        assertEquals(sizes + video.length(), lookedAt)
    }

    @Test
    fun `a computer that goes away during that look says nothing about the video`() {
        changesFor = { video ->
            check(video)
            listOf(Change(10, byteArrayOf(1, 2, 3, 4)))
        }
        val lake = link("Films/Lake.mp4")
        network.beforePart = { throw ShareException(ShareProblem.NO_ANSWER) }
        assertNull(clips.open(lake.id))
        assertNull(clips.next())
        assertEquals(setOf(lake.id), clips.elsewhere.away)

        network.beforePart = {}
        clips.askNetwork()
        clips.open(lake.id)
        val part = ByteArray(4)
        given.last().onRead(10, 4, part)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), part)
    }

    private fun link(path: String): Clip {
        network.video(path)
        return clips.link(DriveVideo(File(path), File(disk.root, path).length()), NAS)
    }

    private fun add(name: String) = clips.add(ClipSource(name, 3, byteArrayOf(1, 2, 3).inputStream())) {}

    private fun waitUntil(isTrue: () -> Boolean) {
        repeat(100) { if (isTrue()) return else Thread.sleep(50) }
        throw AssertionError("It did not happen")
    }
}
