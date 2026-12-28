package io.github.valeng.loopivy

import android.app.Application
import android.os.Environment
import android.os.Process
import android.os.storage.StorageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.DriveFolder
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.StorageVolumeBuilder

@RunWith(AndroidJUnit4::class)
class DrivesTest {
    @get:Rule
    val disk = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `finds the drives that are plugged in, and not the TV's own storage`() {
        val stick = disk.newFolder("1234-ABCD")
        plugIn(disk.newFolder("emulated"), "Internal storage", removable = false)
        plugIn(stick, "KINGSTON")

        val drives = app.findDrives()

        assertEquals(listOf(Drive("KINGSTON", stick)), drives.readable)
        assertFalse(drives.hasUnreadable)
    }

    @Test
    fun `tells a drive in a format that the TV cannot read from no drive`() {
        assertEquals(Drives(emptyList(), hasUnreadable = false), app.findDrives())

        plugIn(disk.newFolder("ntfs"), "SanDisk", state = Environment.MEDIA_UNMOUNTABLE)
        assertEquals(Drives(emptyList(), hasUnreadable = true), app.findDrives())
    }

    @Test
    fun `a drive that is being checked or was taken out does not count`() {
        plugIn(disk.newFolder("a"), "A", state = Environment.MEDIA_CHECKING)
        plugIn(disk.newFolder("b"), "B", state = Environment.MEDIA_REMOVED)

        assertEquals(Drives(emptyList(), hasUnreadable = false), app.findDrives())
    }

    @Test
    fun `a single drive opens by itself, and several are a choice`() {
        val one = drive("one")
        val two = drive("two")

        assertEquals(DriveView.Inside(one.root, "one", up = null, EMPTY), viewOf(Drives(listOf(one)), null))
        assertEquals(DriveView.Choice(listOf(one, two)), viewOf(Drives(listOf(one, two)), null))
    }

    @Test
    fun `Up leads out of a folder, then to the other drives if there are any`() {
        val one = drive("one")
        val trips = File(one.root, "Trips").apply { mkdir() }

        val inTrips = viewOf(Drives(listOf(one)), trips) as DriveView.Inside
        assertEquals(trips, inTrips.folder)
        assertEquals(DrivePlace(folder = one.root, focused = trips), inTrips.up)

        val inOne = viewOf(Drives(listOf(one, drive("two"))), one.root) as DriveView.Inside
        assertEquals(DrivePlace(folder = null, focused = one.root), inOne.up)
    }

    @Test
    fun `the user sees the name of the drive and the way into it, not the number that Android gives it`() {
        val stick = Drive("KINGSTON", disk.newFolder("1234-ABCD"))
        val norway = File(stick.root, "Trips/Norway").apply { mkdirs() }

        assertEquals("KINGSTON", (viewOf(Drives(listOf(stick)), null) as DriveView.Inside).path)
        assertEquals("KINGSTON › Trips › Norway", (viewOf(Drives(listOf(stick)), norway) as DriveView.Inside).path)
    }

    @Test
    fun `a folder that is gone leads back to what is there`() {
        val one = drive("one")
        val gone = File(one.root, "gone")

        assertEquals(one.root, (viewOf(Drives(listOf(one)), gone) as DriveView.Inside).folder)
        assertEquals(DriveView.NoDrive, viewOf(Drives(emptyList()), gone))
        assertEquals(DriveView.Unreadable, viewOf(Drives(emptyList(), hasUnreadable = true), gone))
        assertTrue(viewOf(Drives(listOf(drive("two"), drive("three"))), gone) is DriveView.Choice)
    }

    private fun drive(name: String) = Drive(name, disk.newFolder(name))

    private fun plugIn(
        root: File,
        name: String,
        removable: Boolean = true,
        state: String = Environment.MEDIA_MOUNTED,
    ) {
        val volume = StorageVolumeBuilder(name, root, name, Process.myUserHandle(), state)
            .setIsRemovable(removable).setFsUuid(root.name).build()
        shadowOf(app.getSystemService(StorageManager::class.java)).addStorageVolume(volume)
    }

    private companion object {
        val EMPTY = DriveFolder(emptyList(), emptyList())
    }
}
