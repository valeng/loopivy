package io.github.valeng.loopivy

import android.media.MediaDataSource
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.companion.ClipSpot
import io.github.valeng.loopivy.companion.PhoneState
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.core.Playlist
import io.github.valeng.loopivy.core.edit
import io.github.valeng.loopivy.core.play
import io.github.valeng.loopivy.media.ClipCannotPlayException
import io.github.valeng.loopivy.media.ClipProblem
import io.github.valeng.loopivy.media.Stream
import io.github.valeng.loopivy.media.Target
import io.github.valeng.loopivy.phonelink.PhoneServer
import io.github.valeng.loopivy.phonelink.Report
import io.github.valeng.loopivy.phonelink.SealKey
import io.github.valeng.loopivy.phonelink.TestShelf
import io.github.valeng.loopivy.phonelink.Wish
import io.github.valeng.loopivy.shares.SharedFile
import io.github.valeng.loopivy.shares.TemporaryCopies
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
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
import org.junit.runner.RunWith

private const val MINUTE = 60_000L
private const val HOME = "127.0.0.1"
private const val MBIT = 1_000_000L

/** Clips whose videos stay on the phone, which is real here except for its videos. */
@RunWith(AndroidJUnit4::class)
class LoopPhoneTest {
    @get:Rule
    val disk = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private val key = SealKey.random()
    private val shelf = TestShelf(mapOf("waves" to ByteArray(1_200_000) { it.toByte() }, "f1/fire" to ByteArray(9)))
    private var server: PhoneServer? = null
    private var time = 0L

    /** What this TV cannot play, by its size. */
    private val problems = mutableMapOf<Long, IOException>()
    private var free = 0L
    private val copies by lazy { TemporaryCopies(File(app.cacheDir, "copies")) { free } }
    private val given = mutableListOf<FarReader>()

    /** What arrives from the phone in a second, and what its videos need, in bits. */
    @Volatile
    private var speed = 200 * MBIT
    private val measured = AtomicInteger()
    private var needed = 70 * MBIT

    /** What the phone could make, the best first. */
    private var versions = listOf(Target(1920, 1080, 10) to Stream(0, 0))

    private val memory = app.getSharedPreferences("loop-phone", 0)
    private fun newPhone() =
        LoopPhone("the.phone.app", memory, { server?.run { InetSocketAddress(HOME, port) } }) { time }
    private val phone = newPhone()

    private fun start(phone: LoopPhone = this.phone): Clips {
        val source = FarSource(
            FakeNetwork(disk).computers,
            ::check,
            Corrections { emptyList() },
            phone,
            findInstead = { _, arrives -> versions.find { (_, stream) -> arrives(stream) }?.first },
            findStream = { Stream(it.size, needed) },
            measure = { speed.also { measured.incrementAndGet() } },
        )
        return clipsWith(app, FarVideos(source, copies, ::give) { time })
    }

    private fun give(video: SharedFile, onLost: (IOException) -> Unit): ParcelFileDescriptor {
        given += FarReader(video, onLost)
        return ParcelFileDescriptor.open(disk.newFile(), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private val clips by lazy(::start)

    private fun check(video: MediaDataSource) {
        video.readAt(0, ByteArray(9), 0, 9)
        problems[video.size]?.let { throw it }
    }

    private fun share() {
        server = PhoneServer(key, shelf) {}
    }

    private fun leave() {
        server?.close()
        server = null
    }

    private fun linked() {
        share()
        phone.link(key, HOME)
        clips.askNetwork()
    }

    @After
    fun close() = leave()

    private fun names() = clips.library.clips.map(Clip::name)

    @Test
    fun `what the user chooses on the phone appears by itself`() {
        assertEquals(PhoneState.NONE, phone.state)
        linked()

        assertEquals(PhoneState.HERE, phone.state)
        assertEquals(listOf("Video f1/fire", "Video waves"), names())
        assertEquals(Place.OnPhone("phone-1", "waves"), clips.library.clips.last().place)
        assertEquals(0L, clips.storage.clipsBytes)
        assertEquals(ClipSpot.PHONE, clips.clips.last().spot)
        assertEquals("the phone hears it at once", setOf("f1/fire", "waves"), shelf.reports.last().taken)

        shelf.videos["rain"] = ByteArray(9)
        clips.askNetwork()
        assertEquals(listOf("Video f1/fire", "Video waves", "Video rain"), names())
    }

    @Test
    fun `a large folder arrives whole`() {
        repeat(45) { shelf.videos["f2/$it"] = ByteArray(9) }
        linked()
        assertEquals(47, clips.library.clips.size)
    }

    @Test
    fun `Projectivy reads the video from the phone`() {
        linked()
        assertNotNull(clips.open(clips.library.clips.last().id))
        val part = ByteArray(1000)
        assertEquals(1000, given.single().onRead(250_000, 1000, part))
        assertArrayEquals(shelf.videos.getValue("waves").copyOfRange(250_000, 251_000), part)
        given.single().onRelease()
    }

    @Test
    fun `what the user takes back on the phone leaves, alone or with its folder`() {
        linked()
        shelf.videos -= "waves"
        shelf.removed += "waves"
        clips.askNetwork()
        assertEquals(listOf("Video f1/fire"), names())

        shelf.videos.clear()
        shelf.removed += "f1"
        clips.askNetwork()
        assertEquals(emptyList<String>(), names())
    }

    @Test
    fun `a video that is only missing stays in the clips, and is away`() {
        linked()
        add("Sea")
        val waves = shelf.videos.remove("waves")!!
        clips.askNetwork()
        assertEquals(listOf("Video f1/fire", "Video waves", "Sea"), names())
        assertEquals(ClipSpot.PHONE_AWAY, clips.clips[1].spot)

        shelf.videos["waves"] = waves
        clips.askNetwork()
        assertEquals(ClipSpot.PHONE, clips.clips[1].spot)
    }

    @Test
    fun `one that the user deletes on the TV stays away, until it is chosen again`() {
        linked()
        clips.delete(listOf(clips.library.clips.first()))
        clips.askNetwork()
        assertEquals(listOf("Video waves"), names())
        val refusal = shelf.reports.last().refused.getValue("f1/fire")
        assertEquals(app.getString(R.string.phone_loop_deleted), refusal.reason)

        val fire = shelf.videos.remove("f1/fire")!!
        shelf.removed += "f1/fire"
        clips.askNetwork()
        assertTrue("nothing to say any more", shelf.reports.last().refused.isEmpty())
        shelf.removed.clear()
        shelf.videos["f1/fire"] = fire
        clips.askNetwork()
        assertEquals(listOf("Video waves", "Video f1/fire"), names())
    }

    @Test
    fun `the phone hears what this TV cannot play, and what it would play instead`() {
        problems[9] = ClipCannotPlayException(ClipProblem.Size(7680, 4320))
        linked()
        assertEquals(listOf("Video waves"), names())
        val refusal = shelf.reports.last().refused.getValue("f1/fire")
        assertTrue(refusal.reason, "7680" in refusal.reason)
        assertEquals(Wish(1920, 1080, pixelsPerBit = 10), refusal.instead)
        val opened = shelf.opened.count { it == "f1/fire" }
        clips.askNetwork()
        assertEquals("not looked at again", opened, shelf.opened.count { it == "f1/fire" })

        shelf.videos["f1/fire"] = ByteArray(10)
        clips.askNetwork()
        assertEquals(listOf("Video waves", "Video f1/fire"), names())
        assertTrue(shelf.reports.last().refused.isEmpty())
    }

    private fun reason(id: String) = shelf.reports.last().refused.getValue(id).reason

    /** With half as much again to spare. */
    @Test
    fun `a video too large for a copy is taken only when the Wi-Fi is fast enough for it`() {
        speed = 104 * MBIT
        versions = emptyList()
        linked()
        assertEquals(emptyList<String>(), names())
        assertTrue(reason("waves"), "104 Mbit/s" in reason("waves") && "105" in reason("waves"))
        assertTrue("what to do", "Share again" in reason("waves"))
        assertEquals("for both of them", 1, measured.get())

        speed = 105 * MBIT
        time += MINUTE
        shelf.date++
        clips.askNetwork()
        assertEquals(setOf("Video f1/fire", "Video waves"), names().toSet())
        assertTrue(shelf.reports.last().refused.isEmpty())
    }

    @Test
    fun `a video that has room for a copy is taken on any Wi-Fi`() {
        free = 10_000_000
        speed = 1
        linked()
        assertEquals(2, names().size)
        assertEquals("nobody asked", 0, measured.get())
    }

    @Test
    fun `the phone makes the best version that arrives in time`() {
        val full = Target(3840, 2160, 10) to Stream(300_000_000, 50 * MBIT)
        versions = listOf(full, Target(1920, 1080, 10) to Stream(75_000_000, 12 * MBIT))
        speed = 74 * MBIT
        problems[9] = ClipCannotPlayException(ClipProblem.Size(7680, 4320))
        linked()
        val wishes = shelf.reports.last().refused.mapValues { it.value.instead?.width }
        // The Wi-Fi is too slow for one of them, and the other has too large a picture.
        assertEquals(mapOf("waves" to 1920, "f1/fire" to 1920), wishes)
        assertFalse("the phone helps already", "Share again" in reason("waves"))
    }

    @Test
    fun `with enough Wi-Fi or room for a copy, the phone may make 4K`() {
        versions = listOf(Target(3840, 2160, 10) to Stream(300_000_000, 50 * MBIT))
        speed = 75 * MBIT
        linked()
        assertEquals(3840, shelf.reports.last().refused.getValue("waves").instead?.width)

        speed = 1
        free = 1_200_000_000
        needed = 1
        problems[9] = ClipCannotPlayException(ClipProblem.Size(7680, 4320))
        shelf.date++
        time += MINUTE
        clips.askNetwork()
        assertEquals(3840, shelf.reports.last().refused.getValue("f1/fire").instead?.width)
    }

    @Test
    fun `while the Wi-Fi is too slow for the wallpaper, a clip on the TV plays, and it is measured now and then`() {
        linked()
        add("Sea")
        clips.choose(clips.library.clips.first { it.name == "Video waves" })
        waitUntil { clips.next()?.name == "Video waves" }
        leave()
        waitUntil {
            clips.askNetwork()
            clips.next()?.name == "Sea" && !clips.elsewhere.isFollowing.get()
        }

        // Back, but in another room.
        speed = 50 * MBIT
        time += MINUTE
        share()
        clips.askNetwork()
        val far = checkNotNull(clips.elsewhere.far)
        waitUntil { far.road.slow.isNotEmpty() && !clips.elsewhere.isFetching.get() }
        val count = measured.get()
        repeat(3) { assertEquals("Sea", clips.next()?.name) }
        assertEquals("nothing is away", emptySet<String>(), clips.elsewhere.away)

        speed = 200 * MBIT
        time += 5 * MINUTE - 1
        assertEquals("Sea", clips.next()?.name)
        assertEquals("the phone is left in peace", count, measured.get())
        time += 1
        waitUntil { clips.next()?.name == "Video waves" }
        assertEquals(emptyMap<Place, Long>(), far.road.slow)
    }

    @Test
    fun `with nothing else to play, the video comes on a slow Wi-Fi too`() {
        linked()
        val wallpaper = checkNotNull(clips.library.chosenClip).id
        waitUntil { wallpaper !in clips.elsewhere.waiting && !clips.elsewhere.isFetching.get() }
        leave()
        waitUntil { clips.askNetwork().let { clips.elsewhere.away.size == 2 && !clips.elsewhere.isFollowing.get() } }
        speed = 1
        time += MINUTE
        share()
        clips.askNetwork()
        waitUntil { clips.elsewhere.far?.road?.slow?.isNotEmpty() == true }
        assertNotNull(clips.next())
    }

    @Test
    fun `one that the phone cannot open does not keep the others away`() {
        shelf.isGone = true
        linked()
        assertEquals(emptyList<String>(), names())
        assertEquals(setOf("waves", "f1/fire"), shelf.reports.last().refused.keys)
        shelf.isGone = false
        shelf.date++
        clips.askNetwork()
        assertEquals(2, names().size)
    }

    @Test
    fun `without the phone a clip on the TV plays, and when it is back so do its videos`() {
        linked()
        add("Sea")
        waitUntil { clips.next()?.name == "Video f1/fire" }
        leave()
        // Another thread may be asking already, and have found the phone just before it left.
        waitUntil {
            clips.askNetwork()
            clips.next()?.name == "Sea" && !clips.elsewhere.isFollowing.get()
        }
        assertEquals(PhoneState.AWAY, phone.state)
        assertEquals("nothing is lost", 3, names().size)

        share()
        time += MINUTE - 1
        assertEquals("not asked again so soon", "Sea", clips.next()?.name)
        time += 1
        clips.next()
        waitUntil { clips.next()?.name == "Video f1/fire" }
        assertEquals(emptySet<String>(), clips.elsewhere.away)
    }

    @Test
    fun `a phone that leaves while its video plays makes room for a clip on the TV`() {
        linked()
        add("Sea")
        clips.choose(clips.library.clips[1])
        // What the TV has in memory already plays on without the phone, so the second part must still be missing.
        val left = CountDownLatch(1)
        shelf.beforePart = { position -> if (position > 0) left.await() }
        clips.open(clips.library.clips[1].id)
        given.single().onRead(0, 10, ByteArray(10))
        leave()
        assertThrows(ErrnoException::class.java) { given.single().onRead(1_150_000, 10, ByteArray(10)) }
        assertEquals("Sea", clips.next()?.name)
        left.countDown()
    }

    @Test
    fun `the first round leaves a copy, and then the phone may leave`() {
        free = 10_000_000
        linked()
        val (fire, waves) = clips.library.clips
        clips.open(waves.id)
        waitUntil { clips.fileOf(waves) != null && clips.fileOf(fire) != null }
        given.single().onRelease()
        leave()
        clips.askNetwork()
        assertEquals(emptySet<String>(), clips.elsewhere.away)
        assertNotNull(clips.open(waves.id))
    }

    /** Straight from the phone, a video in 4K froze up to 7 times a second (the owner's TV, 2026-12-31). */
    @Test
    fun `a clip on the TV plays until the copy of the new wallpaper is complete`() {
        free = 10_000_000
        add("Sea")
        linked()
        val slow = CountDownLatch(1)
        shelf.beforePart = { slow.await() }
        val waves = clips.library.clips.last()
        clips.choose(waves)

        repeat(3) { assertEquals("Sea", clips.next()?.name) }
        assertEquals("the choice stays", waves, clips.library.chosenClip)
        assertTrue(waves.id in clips.elsewhere.waiting)
        waitUntil { clips.elsewhere.far?.fetched == waves.place }

        slow.countDown()
        waitUntil { clips.next()?.name == "Video waves" }
        assertNotNull("from the copy", clips.fileOf(waves))
        assertTrue("nothing came straight from the phone", given.isEmpty())
    }

    @Test
    fun `all clips of a playlist get their copy`() {
        free = 10_000_000
        linked()
        val ids = clips.library.clips.map(Clip::id)
        clips.change {
            edit(Playlist("evening", "Evening", emptyList())) { copy(clipIds = ids) }
            play("evening")
        }
        clips.next()
        waitUntil { ids.all { id -> clips.fileOf(id) != null } }
        waitUntil { clips.elsewhere.waiting.isEmpty() }
        assertEquals(setOf("Video f1/fire", "Video waves"), List(2) { clips.next()?.name }.toSet())
    }

    @Test
    fun `what the user takes back leaves at once, also when nobody asks`() {
        linked()
        clips.next()
        waitUntil { shelf.isFollowed }

        shelf.removed += "waves"
        shelf.videos.remove("waves")
        shelf.version++

        waitUntil { names() == listOf("Video f1/fire") }
        waitUntil { shelf.isFollowed }
        assertEquals(PhoneState.HERE, phone.state)
    }

    @Test
    fun `when the user stops sharing, a clip on the TV plays at once`() {
        add("Sea")
        linked()
        clips.choose(clips.library.clips.last())
        waitUntil { clips.next()?.name == "Video waves" }
        waitUntil { shelf.isFollowed }

        leave()

        waitUntil { phone.state == PhoneState.AWAY }
        waitUntil { clips.next()?.name == "Sea" }
    }

    @Test
    fun `a phone that is here is asked for news now and then`() {
        assertFalse("none is linked", phone.isDue)
        linked()
        time += 5 * MINUTE - 1
        assertFalse(phone.isDue)
        time += 1
        assertTrue(phone.isDue)
    }

    @Test
    fun `a phone that makes a version is asked again soon, but one that cannot is left in peace`() {
        problems[9] = ClipCannotPlayException(ClipProblem.Size(7680, 4320))
        linked()
        time += 20_000
        assertFalse("it makes nothing", phone.isDue)

        shelf.isMaking = true
        clips.askNetwork()
        time += 19_999
        assertFalse(phone.isDue)
        time += 1
        assertTrue(phone.isDue)
    }

    @Test
    fun `while the user looks, only the phone is asked, and the computers stay as they were`() {
        val network = FakeNetwork(disk).apply { video("Films/Lake.mp4") }
        val source = FarSource(network.computers, {}, Corrections { emptyList() }, phone)
        val far = FarVideos(source, copies, { _, _ -> error("Nothing plays") })
        linked()
        val lake = Place.OnComputer(NAS, "Films/Lake.mp4").also { network.computers.remember(NAS, null) }
        val waves = Place.OnPhone("phone-1", "waves")
        far.ask(listOf(lake, waves))
        val visits = network.visits.size
        leave()
        phone.look(Report())
        far.ask(listOf(lake, waves)) { it is Place.OnPhone }
        assertEquals(listOf(true, false), listOf(lake, waves).map(far::isHere))
        assertEquals(visits, network.visits.size)
    }

    @Test
    fun `the TV knows the phone again after a start`() {
        linked()
        val later = start(newPhone())
        later.askNetwork()
        assertEquals(2, later.library.clips.size)
        assertTrue(later.elsewhere.away.isEmpty())
    }

    @Test
    fun `a phone with another key gets nothing and gives nothing`() {
        share()
        phone.link(SealKey.random(), HOME)
        clips.askNetwork()
        assertEquals(PhoneState.AWAY, phone.state)
        assertTrue(names().isEmpty() && shelf.reports.isEmpty())
    }

    @Test
    fun `linking the same app a second time does not bring back what was deleted here`() {
        linked()
        clips.delete(clips.library.clips.filter { it.name == "Video waves" })

        phone.link(key, HOME)
        clips.askNetwork()

        assertEquals(PhoneState.HERE, phone.state)
        assertEquals(listOf("Video f1/fire"), names())
    }

    @Test
    fun `an answer of the phone that was linked before does not count any more`() {
        share()
        phone.link(key, HOME)
        shelf.onShelf = { phone.link(SealKey.random(), HOME) }

        assertNull(phone.look(Report()))

        assertEquals(PhoneState.AWAY, phone.state)
        assertFalse(memory.contains("phone"))
    }

    @Test
    fun `a forgotten phone is not asked any more`() {
        linked()
        phone.forget()
        val asked = shelf.reports.size
        clips.askNetwork()
        assertEquals(asked, shelf.reports.size)
        assertEquals(PhoneState.NONE, phone.state)
        assertNull(memory.all["key"])
        assertEquals("its clips wait for the user", 2, clips.elsewhere.away.size)
    }

    private fun add(name: String) = clips.add(ClipSource(name, 3, byteArrayOf(1, 2, 3).inputStream())) {}

    private fun waitUntil(isTrue: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!isTrue() && System.nanoTime() < end) Thread.sleep(10)
        assertTrue(isTrue())
    }
}
