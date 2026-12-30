package io.github.valeng.loopivy

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Environment
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.storage.StorageManager
import android.system.ErrnoException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.DriveFullException
import io.github.valeng.loopivy.core.DriveVideo
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.core.Playlist
import io.github.valeng.loopivy.core.edit
import io.github.valeng.loopivy.core.link as addLink
import io.github.valeng.loopivy.core.play
import io.github.valeng.loopivy.media.Change
import io.github.valeng.loopivy.media.ClipCannotPlayException
import io.github.valeng.loopivy.media.ClipProblem
import io.github.valeng.loopivy.media.Cut
import io.github.valeng.loopivy.media.Shrink
import io.github.valeng.loopivy.shares.SharedFile
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.StorageVolumeBuilder

/** Clips whose videos stay on a USB drive. */
@RunWith(AndroidJUnit4::class)
class ElsewhereTest {
    @get:Rule
    val disk = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private val stick by lazy { disk.newFolder("1234-ABCD") }
    private var drives = Drives(emptyList())
    private var problem: IOException? = null
    private var changes = 0
    private val repaired = mutableListOf<File>()

    /** What has to change in a video before this TV plays it. */
    private var needed = emptyList<Change>()
    private val given = mutableListOf<FarReader>()
    private var versions = emptyList<Shrink>()
    private val checked = mutableListOf<String>()

    /** Android makes Loopivy's folder on every drive that it may write on. */
    private var writable = true
    private val ownFolders = OwnFolders(OWN) {
        drives.readable.filter { writable }.map { File(it.root, OWN).apply { mkdirs() } }
    }
    private val clips by lazy {
        Clips(
            app,
            LibraryStore.open(File(app.filesDir, "library")),
            verify = { checked += it.name },
            withoutDolby = { null },
            repair = { repaired.add(it) },
            findPlayable = { versions },
            elsewhere = Elsewhere({ drives }, ownFolders, handOver = ::give, corrections = Corrections { needed }) {
                problem?.let { throw it }
            },
            onChange = { changes++ },
        )
    }

    @Test
    fun `a video on a drive becomes a clip and stays where it is`() {
        val lake = link("Trips/Lake.mp4")

        assertEquals(Place.OnDrive("1234-ABCD", "Trips/Lake.mp4"), lake.place)
        assertEquals("Lake", lake.name)
        assertEquals(File(stick, "Trips/Lake.mp4"), clips.fileOf(lake))
        assertEquals(0L, clips.storage.clipsBytes)
        assertEquals(1, changes)
    }

    @Test
    fun `Projectivy gets it without a file of the TV, and may open it`() {
        val lake = link("Lake.mp4")
        val playing = clips.next()!!

        assertEquals(lake.id, playing.id)
        assertEquals("Lake", playing.name)
        assertNull(playing.file)
        assertEquals("video", read(clips.open(lake.id)))
        assertNull(clips.open("unknown"))
        assertNull("that one has another address", clips.open(add("Sea").id))
    }

    @Test
    fun `a drive that goes is noticed, a clip on the TV steps in, and the drive takes over again`() {
        val lake = link("Lake.mp4")
        add("Sea")
        clips.look()
        changes = 0

        drives = Drives(emptyList())
        clips.look()
        assertEquals("Projectivy hears about it", 1, changes)
        assertEquals(setOf(lake.id), clips.elsewhere.away)
        assertEquals("Sea", clips.next()?.name)
        assertEquals("the choice stays", lake, clips.library.chosenClip)
        assertNull(clips.fileOf(lake))
        clips.look()
        assertEquals("once is enough", 1, changes)

        plugIn()
        clips.look()
        assertEquals(2, changes)
        assertEquals("Lake", clips.next()?.name)
    }

    @Test
    fun `without a look before, the answer to Projectivy is right too`() {
        link("Lake.mp4")
        add("Sea")
        drives = Drives(emptyList())

        assertEquals("Sea", clips.next()?.name)
    }

    @Test
    fun `another drive does not count, and drives without clips are no news`() {
        add("Sea")
        plugIn()
        changes = 0
        clips.look()
        assertEquals(0, changes)

        link("Lake.mp4")
        drives = Drives(listOf(Drive("KINGSTON", disk.newFolder("5678-EF01"))))
        assertEquals("Sea", clips.also { it.look() }.next()?.name)
    }

    @Test
    fun `a video that is gone from its drive is left out until it is back`() {
        val lake = link("Lake.mp4")
        add("Sea")
        assertEquals("Lake", clips.next()?.name)
        changes = 0

        val video = File(stick, "Lake.mp4")
        video.delete()
        assertNull(clips.open(lake.id))
        assertEquals("Projectivy has to ask again", 1, changes)
        assertEquals("Sea", clips.next()?.name)

        video.writeText("back")
        clips.look()
        assertEquals("Lake", clips.next()?.name)
    }

    @Test
    fun `a playlist goes on without the clips that are away`() {
        val lake = link("Lake.mp4")
        val sea = add("Sea")
        clips.change {
            edit(Playlist("evening", "Evening", emptyList())) { copy(clipIds = listOf(lake.id, sea.id)) }
            play("evening")
        }
        assertEquals(listOf("Lake", "Sea", "Lake"), List(3) { clips.next()?.name })

        drives = Drives(emptyList())
        assertEquals(listOf("Sea", "Sea"), List(2) { clips.next()?.name })
    }

    @Test
    fun `a video that this TV cannot play as it is has to be copied`() {
        problem = ClipCannotPlayException(ClipProblem.Codec("AV1"))
        val refusal = assertThrows(IOException::class.java) { link("Lake.mp4") }

        assertEquals(app.getString(R.string.drive_only_copy), clips.explain(refusal))
        assertEquals(emptyList<Clip>(), clips.library.clips)
        problem = ClipCannotPlayException(ClipProblem.NoVideo)
        assertEquals(problem, assertThrows(IOException::class.java) { link("Song.mp4") })
    }

    @Test
    fun `a video that this TV cannot play gets a version that plays from the drive`() {
        val refusal = refuse("Lake.mp4")
        assertFalse("nothing is written before the user asks for it", File(stick, "Android").exists())
        assertEquals(versions, refusal.rescue.versions)

        val lake = clips.rescue(refusal.rescue, versions.single()) {}
        val place = lake.place as Place.OnDrive
        assertEquals("Lake", lake.name)
        assertTrue(place.path, place.path.startsWith("$OWN/"))
        assertEquals("made", File(stick, place.path).readText())
        assertEquals("checked like a clip on the TV", 1, checked.size)
        assertEquals("video", File(stick, "Lake.mp4").readText())
    }

    @Test
    fun `Projectivy gets such a version through Loopivy, because Android keeps other apps out of that folder`() {
        val lake = clips.rescue(refuse("Lake.mp4").rescue, versions.single()) {}
        assertNotNull(clips.open(lake.id))

        val all = ByteArray(4)
        assertEquals(4, given.single().onRead(0, 4, all))
        assertEquals("made", all.decodeToString())

        val withoutHandOver = Elsewhere({ drives }, ownFolders) {}
        assertEquals("Android 6 and 7 cannot, and need not", "made", read(withoutHandOver.open(lake) {}))
    }

    @Test
    fun `a version that no FAT32 drive can hold is not offered`() {
        versions = listOf(version(sizeBytes = 4L shl 30))
        problem = ClipCannotPlayException(ClipProblem.Codec("AV1"))
        val refusal = assertThrows(IOException::class.java) { link("Lake.mp4") }
        assertEquals(app.getString(R.string.drive_only_copy), clips.explain(refusal))

        versions = listOf(version(sizeBytes = (4L shl 30) - 1))
        assertThrows(DriveRescueException::class.java) { link("Lake.mp4") }
    }

    @Test
    fun `a drive that Loopivy may not write on, or that is gone, adds nothing`() {
        val refusal = refuse("Lake.mp4")
        writable = false
        assertThrows(IOException::class.java) { clips.rescue(refusal.rescue, versions.single()) {} }
        drives = Drives(emptyList())
        assertThrows(IOException::class.java) { clips.rescue(refusal.rescue, versions.single()) {} }

        assertEquals(emptyList<Clip>(), clips.library.clips)
        assertEquals(listOf("Lake.mp4"), stick.list()!!.toList())
    }

    @Test
    fun `a drive without enough room says so in words about the drive`() {
        val problem = clips.explain(DriveFullException(2_000_000, 1_000_000))

        assertEquals(app.getString(R.string.drive_no_space, "2.0 MB", "1.0 MB"), problem)
    }

    @Test
    fun `a version that Loopivy made goes with its clip, and the video that it was made from stays`() {
        val lake = clips.rescue(refuse("Lake.mp4").rescue, versions.single()) {}
        val made = clips.fileOf(lake)!!
        assertTrue(made.exists())

        clips.delete(listOf(lake))
        assertFalse(made.exists())
        assertTrue(File(stick, "Lake.mp4").exists())
    }

    @Test
    fun `without its drive only the clip goes`() {
        val lake = clips.rescue(refuse("Lake.mp4").rescue, versions.single()) {}
        val made = clips.fileOf(lake)!!
        drives = Drives(emptyList())

        clips.delete(listOf(lake))
        assertEquals(emptyList<Clip>(), clips.library.clips)
        assertTrue(made.exists())
    }

    @Test
    fun `Android knows Loopivy's own folder on a drive`() {
        val root = app.getExternalFilesDir(null)!!.path.substringBefore("/Android/")

        assertEquals(app.getExternalFilesDir(null), OwnFolders(app).on(File(root)).folder)
        assertThrows(IOException::class.java) { OwnFolders(app).on(stick) }
    }

    @Test
    fun `Projectivy gets a video that this TV would refuse with the few changes that it needs`() {
        needed = listOf(Change(1, byteArrayOf(1, 2)))
        val lake = link("Lake.mp4")
        assertNotNull(clips.open(lake.id))

        val part = ByteArray(5)
        assertEquals(5, given.single().onRead(0, 5, part))
        assertArrayEquals(byteArrayOf('v'.code.toByte(), 1, 2, 'e'.code.toByte(), 'o'.code.toByte()), part)
        assertEquals("video", File(stick, "Lake.mp4").readText())
    }

    @Test
    fun `a video that needs nothing does not go through Loopivy`() {
        val lake = link("Lake.mp4")

        assertEquals("video", read(clips.open(lake.id)))
        assertEquals(0, given.size)
    }

    @Test
    fun `a drive that goes while such a video plays makes room for a clip on the TV`() {
        needed = listOf(Change(1, byteArrayOf(1, 2)))
        val lake = link("Lake.mp4")
        add("Sea")
        clips.open(lake.id)
        changes = 0

        // What is left of a file when its drive is gone gives an error too.
        given.single().onRelease()
        val video = File(stick, "Lake.mp4")
        assertTrue(video.delete())
        assertThrows(ErrnoException::class.java) { given.single().onRead(0, 5, ByteArray(5)) }
        assertEquals("Projectivy hears about it", 1, changes)
        assertEquals("Sea", clips.next()?.name)

        video.writeText("video")
        clips.look()
        assertEquals("Lake", clips.next()?.name)
    }

    @Test
    fun `a drive that is gone gives no clip`() {
        val video = video("Lake.mp4")
        drives = Drives(emptyList())

        assertThrows(IOException::class.java) { clips.link(video) }
        assertEquals(emptyList<Clip>(), clips.library.clips)
    }

    @Test
    fun `Loopivy never repairs or deletes a video on a drive`() {
        val lake = link("Lake.mp4")
        val sea = add("Sea")
        clips.repair()
        assertEquals(listOf(clips.fileOf(sea)), repaired)

        clips.delete(listOf(lake))
        assertTrue(File(stick, "Lake.mp4").exists())
        assertEquals(listOf(sea), clips.library.clips)
    }

    @Test
    fun `Android tells Loopivy about drives, also when no screen is open`() {
        plugInForAndroid()
        app.clips.change { addLink("Lake", 3, Place.OnDrive(stick.name, "Lake.mp4")) }
        video("Lake.mp4")
        val before = shadowOf(app).broadcastIntents.size

        val drive = Uri.fromFile(stick)
        // Robolectric reads the manifest without the kind of address, so what the manifest says is checked below.
        val filter = IntentFilter(Intent.ACTION_MEDIA_MOUNTED).apply { addDataScheme("file") }
        app.registerReceiver(DriveNews(), filter, Context.RECEIVER_NOT_EXPORTED)
        app.sendBroadcast(Intent(Intent.ACTION_MEDIA_MOUNTED, drive))
        shadowOf(Looper.getMainLooper()).idle()
        waitUntil { shadowOf(app).broadcastIntents.size == before + 2 }
        DriveNews().onReceive(app, Intent("something.else", drive))
        assertEquals("only news about drives", before + 2, shadowOf(app).broadcastIntents.size)
        val receivers = app.packageManager.queryBroadcastReceivers(Intent(Intent.ACTION_MEDIA_EJECT, drive), 0)
        val receiver = receivers.single().activityInfo
        assertFalse("only Android may send it", receiver.exported)
        for (action in listOf(Intent.ACTION_MEDIA_UNMOUNTED, Intent.ACTION_MEDIA_BAD_REMOVAL)) {
            assertEquals(1, app.packageManager.queryBroadcastReceivers(Intent(action, drive), 0).size)
        }
        assertEquals("Lake", app.nextClip()?.name)
        assertEquals("video", read(app.videoElsewhere(app.clips.library.clips.single().id)))
    }

    private fun give(video: SharedFile, onLost: (IOException) -> Unit): ParcelFileDescriptor {
        given += FarReader(video, onLost)
        return ParcelFileDescriptor.open(disk.newFile(), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun read(video: ParcelFileDescriptor?) =
        ParcelFileDescriptor.AutoCloseInputStream(video!!).use { it.readBytes().decodeToString() }

    private fun waitUntil(isTrue: () -> Boolean) {
        repeat(100) { if (isTrue()) return else Thread.sleep(50) }
        throw AssertionError("It did not happen")
    }

    private fun version(sizeBytes: Long = 4) = Shrink(1920, 1080, object : Cut {
        override val sizeBytes = sizeBytes

        override fun writeTo(output: FileOutputStream, onProgress: (Long) -> Unit) = output.write("made".toByteArray())
    })

    /** This TV cannot play the video as it is, but there is a version that plays. */
    private fun refuse(path: String): DriveRescueException {
        versions = listOf(version())
        problem = ClipCannotPlayException(ClipProblem.Codec("AV1"))
        return assertThrows(DriveRescueException::class.java) { link(path) }
    }

    private fun link(path: String): Clip {
        plugIn()
        return clips.link(video(path))
    }

    private fun video(path: String): DriveVideo {
        val file = File(stick, path).apply { parentFile!!.mkdirs() }
        file.writeText("video")
        return DriveVideo(file, file.length())
    }

    private fun add(name: String): Clip {
        clips.add(ClipSource(name, 3, byteArrayOf(1, 2, 3).inputStream())) {}
        return clips.library.clips.last()
    }

    private fun plugIn() {
        drives = Drives(listOf(Drive("KINGSTON", stick)))
    }

    private fun plugInForAndroid() {
        val volume = StorageVolumeBuilder("a", stick, "A", Process.myUserHandle(), Environment.MEDIA_MOUNTED)
            .setIsRemovable(true).setFsUuid(stick.name).build()
        shadowOf(app.getSystemService(StorageManager::class.java)).addStorageVolume(volume)
    }

    private companion object {
        const val OWN = "Android/data/loopivy/files"
    }
}
