package io.github.valeng.loopivy.core

import java.io.ByteArrayInputStream
import java.io.File
import java.util.GregorianCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Clips whose video is not copied to the TV. */
class PlaceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var directory: File
    private lateinit var store: LibraryStore

    @Before
    fun openStore() {
        directory = File(folder.root, "library")
        store = open()
    }

    @Test
    fun `a clip on a drive is remembered, and nothing is copied`() {
        val lake = store.link("Lake", 700, LAKE)

        assertEquals(listOf(lake), open().library.clips)
        assertEquals(LAKE, lake.place)
        assertEquals("Lake", lake.name)
        assertEquals(700L, lake.sizeBytes)
        assertEquals(42L, lake.addedAtMillis)
        assertEquals(emptyList<String>(), File(directory, "clips").list()!!.toList())
    }

    @Test
    fun `the first clip plays at once, also from a drive`() {
        val lake = store.link("Lake", 700, LAKE)
        store.link("Forest", 800, FOREST)

        assertEquals(lake, store.library.chosenClip)
    }

    @Test
    fun `a video that is in the library already does not come twice`() {
        val lake = store.link("Lake", 700, LAKE)

        assertEquals(lake, store.link("Lake", 700, LAKE))
        assertEquals(listOf(lake), store.library.clips)
        val other = store.link("Lake", 700, LAKE.copy(drive = "5E6F-7A8B"))
        assertEquals(listOf(lake, other), store.library.clips)
    }

    @Test
    fun `a clip on the network remembers which device has its video`() {
        store.link("Lake", 700, Place.OnComputer("192.168.1.20", "Videos/Lake.mp4"))
        store.link("Forest", 800, Place.OnPhone("my phone", "holiday/7"))

        val (computer, phone) = open().library.clips.map { it.place as Place.OnNetwork }
        assertEquals(listOf("192.168.1.20", "my phone"), listOf(computer.host, phone.host))
        computer as Place.OnComputer
        assertEquals("192.168.1.20" to "Videos/Lake.mp4", computer.address to computer.path)
        phone as Place.OnPhone
        assertEquals("my phone" to "holiday/7", phone.phone to phone.video)
    }

    @Test
    fun `it takes no storage on the TV`() {
        add("Sea")
        store.link("Lake", 700, LAKE)

        assertEquals(3, store.storage().clipsBytes)
    }

    @Test
    fun `it is not lost when the list comes back from the copy`() {
        add("Sea")
        store.link("Lake", 700, LAKE)
        val before = store.library
        File(directory, "library.json").writeText("damaged")

        assertEquals(before, open().library)
    }

    @Test
    fun `it leaves the library like any other clip`() {
        val sea = add("Sea")
        val lake = store.link("Lake", 700, LAKE)
        store.delete(lake.id)

        assertEquals(listOf(sea), open().library.clips)
        assertTrue(store.fileOf(sea).exists())
    }

    @Test
    fun `what is away is left out of a playlist, and stays in it`() {
        val sea = add("Sea")
        val lake = store.link("Lake", 700, LAKE)
        store.edit(Playlist("evening", "Evening", emptyList())) { copy(clipIds = listOf(lake.id, sea.id)) }
        store.play("evening")

        val now = store.library.whileAway(setOf(lake.id))
        assertEquals(setOf(sea.id), now.wallpaperIds)
        assertEquals(listOf(lake.id, sea.id), store.library.playingPlaylist?.clipIds)
    }

    @Test
    fun `a schedule with everything away is left out`() {
        val sea = add("Sea")
        val lake = store.link("Lake", 700, LAKE)
        store.edit(Schedule("always")) { copy(wallpaperIds = listOf(lake.id)) }
        val noon = Moment(GregorianCalendar(2026, 0, 1, 12, 0))

        assertEquals(setOf(lake.id), store.library.at(noon).wallpaperIds)
        assertEquals(setOf(sea.id), store.library.whileAway(setOf(lake.id)).at(noon).wallpaperIds)
    }

    @Test
    fun `when the wallpaper is away, a clip on the TV plays`() {
        val lake = store.link("Lake", 700, LAKE)
        val forest = store.link("Forest", 800, FOREST)
        val sea = add("Sea")

        assertEquals("not the first one that is here", sea, store.library.whileAway(setOf(lake.id)).chosenClip)
        store.delete(sea.id)
        assertEquals("better than nothing", forest, store.library.whileAway(setOf(lake.id)).chosenClip)
        assertNull(store.library.whileAway(setOf(lake.id, forest.id)).chosenClip)
    }

    @Test
    fun `nothing plays instead while the wallpaper is here`() {
        val sea = add("Sea")
        val lake = store.link("Lake", 700, LAKE)
        assertEquals(sea, store.library.whileAway(setOf(lake.id)).chosenClip)
        assertEquals(store.library, store.library.whileAway(emptySet()))
    }

    /** Until 0.8, nothing was chosen any more after the wallpaper was deleted. */
    @Test
    fun `a clip plays also when an older version has left none chosen`() {
        val sea = add("Sea")
        val old = store.library.copy(chosenClipId = null)

        assertEquals(sea, old.whileAway(emptySet()).chosenClip)
        assertEquals(Library(), Library().whileAway(emptySet()))
    }

    private fun add(name: String) = store.import(ClipSource(name, 3, ByteArrayInputStream(ByteArray(3))), {}) {}

    private fun open() = LibraryStore.open(directory, { Long.MAX_VALUE }, { 42L })

    private companion object {
        val LAKE = Place.OnDrive("1A2B-3C4D", "Videos/Lake.mp4")
        val FOREST = Place.OnDrive("1A2B-3C4D", "Videos/Forest.mp4")
    }

    /** Projectivy keeps the address of the old one otherwise, and shows black (the owner's TV, 2026-12-31). */
    @Test
    fun `when the wallpaper is deleted another clip takes its place, rather one that is on the TV`() {
        val lake = store.link("Lake", 700, LAKE)
        val forest = store.link("Forest", 800, FOREST)
        val sea = add("Sea")
        assertEquals(lake, store.library.chosenClip)

        store.delete(lake.id)
        assertEquals(sea, open().library.chosenClip)
        store.delete(sea.id)
        assertEquals(forest, store.library.chosenClip)
        store.delete(forest.id)
        assertNull("nothing is left", store.library.chosenClip)
    }
}
