package io.github.valeng.loopivy.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DriveFolderTest {
    @get:Rule
    val drive = TemporaryFolder()

    @Test
    fun `shows the folders and the videos, each by name`() {
        folders("Trips", "loops")
        files("sea.mp4", "Beach.MP4", "clouds.mkv")

        val shown = driveFolderOf(drive.root)!!

        assertEquals(listOf("loops", "Trips"), shown.folders.map(File::getName))
        assertEquals(listOf("Beach.MP4", "clouds.mkv", "sea.mp4"), shown.videos.map { it.file.name })
    }

    @Test
    fun `a video comes with its size, and with the name that its clip gets`() {
        File(drive.root, "Sea at night.mp4").writeBytes(ByteArray(3))

        val video = driveFolderOf(drive.root)!!.videos.single()

        assertEquals(3, video.sizeBytes)
        assertEquals("Sea at night", video.name)
    }

    @Test
    fun `shows every kind of video that Loopivy takes, and no other files`() {
        val videos = listOf("a.mp4", "b.m4v", "c.mov", "d.3gp", "e.mkv", "f.webm", "g.ts")
        files(*videos.toTypedArray(), "photo.jpg", "notes.txt", "mp4", "film.mp4.part")

        assertEquals(videos, driveFolderOf(drive.root)!!.videos.map { it.file.name })
    }

    @Test
    fun `leaves out what computers, cameras and TVs keep for themselves`() {
        folders("System Volume Information", "\$RECYCLE.BIN", ".Trashes", "LOST.DIR", "Android", "Clips")
        files("._sea.mp4", "sea.mp4")

        val shown = driveFolderOf(drive.root)!!

        assertEquals(listOf("Clips"), shown.folders.map(File::getName))
        assertEquals(listOf("sea.mp4"), shown.videos.map { it.file.name })
    }

    /** Android makes about a dozen of these on every drive as soon as it is plugged in. */
    @Test
    fun `leaves out the folders that Android makes, unless there is something in them`() {
        folders("Alarms", "Movies", "DCIM", "Pictures", "Podcasts", "Loops", "Movies/.thumbnails", "DCIM/Camera")
        files("Pictures/sea.mp4", "Podcasts/news.mp3")

        assertEquals(listOf("DCIM", "Loops", "Pictures"), driveFolderOf(drive.root)!!.folders.map(File::getName))
    }

    @Test
    fun `a folder that looks like a video is a folder`() {
        folders("holiday.mp4")

        val shown = driveFolderOf(drive.root)!!

        assertEquals(listOf("holiday.mp4"), shown.folders.map(File::getName))
        assertEquals(emptyList<DriveVideo>(), shown.videos)
    }

    @Test
    fun `there is nothing to show of a folder that is gone`() {
        assertNull(driveFolderOf(File(drive.root, "gone")))
    }

    @Test
    fun `shows a folder on another computer by the same rules`() {
        val computer = mapOf(
            File("Films") to
                listOf(entry("sea.mp4", 7), entry("a.txt", 1), folder("Movies"), folder("Trips"), folder("DCIM")),
            File("Films/Movies") to emptyList(),
            File("Films/DCIM") to listOf(entry("DCIM/me.mp4", 1)),
        )

        val shown = driveFolderOf(File("Films"), computer::get)!!

        assertEquals(listOf(File("Films/DCIM"), File("Films/Trips")), shown.folders)
        assertEquals(listOf(DriveVideo(File("Films/sea.mp4"), 7)), shown.videos)
        assertNull(driveFolderOf(File("Gone"), computer::get))
    }

    private fun entry(path: String, sizeBytes: Long) = FolderEntry(File("Films", path), isFolder = false, sizeBytes)

    private fun folder(path: String) = FolderEntry(File("Films", path), isFolder = true, sizeBytes = 0)

    private fun folders(vararg names: String) = names.forEach { File(drive.root, it).mkdir() }

    private fun files(vararg names: String) = names.forEach { File(drive.root, it).createNewFile() }
}
