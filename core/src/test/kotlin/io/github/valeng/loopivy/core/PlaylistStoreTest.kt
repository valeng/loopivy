package io.github.valeng.loopivy.core

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlaylistStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var store: LibraryStore
    private lateinit var sea: Clip
    private lateinit var forest: Clip
    private lateinit var alps: Clip
    private val evening get() = Playlist("evening", "Evening", listOf(forest.id, alps.id))

    @Before
    fun addClips() {
        store = open()
        sea = add("Sea")
        forest = add("Forest")
        alps = add("Alps")
    }

    @Test
    fun `playlists are remembered, in the order they were made`() {
        val morning = Playlist("morning", "Morning", listOf(sea.id), isRandom = true)
        store.save(evening)
        store.save(morning)

        assertEquals(listOf(evening, morning), open().library.playlists)
        assertEquals("a new playlist does not play by itself", setOf(sea.id), store.library.wallpaperIds)
    }

    @Test
    fun `a changed playlist stays in its place and goes on playing`() {
        store.save(evening)
        store.save(evening.copy(id = "other"))
        store.play(evening.id)

        val changed = evening.copy(name = "Late", clipIds = listOf(alps.id, sea.id), isRandom = true)
        store.save(changed)
        assertEquals(listOf(changed, evening.copy(id = "other")), store.library.playlists)
        assertEquals(changed, open().library.playingPlaylist)
    }

    @Test
    fun `a playlist holds only clips that are here, each of them once`() {
        store.save(evening.copy(clipIds = listOf(alps.id, "gone", sea.id, alps.id)))
        assertEquals(listOf(alps.id, sea.id), store.library.playlists.single().clipIds)
    }

    @Test
    fun `either a playlist plays or one clip`() {
        store.save(evening)

        store.play(evening.id)
        assertEquals(evening, open().library.playingPlaylist)
        assertEquals(setOf(forest.id, alps.id), open().library.wallpaperIds)

        store.choose(sea.id)
        assertNull(open().library.playingPlaylist)
        assertEquals(setOf(sea.id), open().library.wallpaperIds)
    }

    @Test
    fun `only a playlist in the library can play`() {
        assertThrows(IllegalArgumentException::class.java) { store.play("unknown") }
        assertThrows(IllegalArgumentException::class.java) { store.play(sea.id) }
    }

    @Test
    fun `without its playlist the clip from before is the wallpaper again`() {
        store.save(evening)
        store.play(evening.id)

        store.deletePlaylist(evening.id)
        assertEquals(Library(listOf(sea, forest, alps), sea.id), open().library)
    }

    @Test
    fun `deleting a playlist leaves the one that plays alone`() {
        store.save(evening)
        store.save(evening.copy(id = "other"))
        store.play(evening.id)

        store.deletePlaylist("other")
        assertEquals(evening, store.library.playingPlaylist)
    }

    @Test
    fun `a playlist without clips does not play, and starts again with its first clip`() {
        store.save(evening)
        store.play(evening.id)

        store.save(evening.copy(clipIds = emptyList()))
        assertNull(store.library.playingPlaylist)
        assertEquals(setOf(sea.id), store.library.wallpaperIds)

        store.save(evening)
        assertEquals(evening, store.library.playingPlaylist)
    }

    @Test
    fun `a deleted clip leaves its playlists, and nothing else changes in them`() {
        store.save(evening)
        store.save(Playlist("all", "All", listOf(sea.id, alps.id, forest.id)))
        store.play(evening.id)

        store.delete(forest.id)
        val playlists = listOf(evening.copy(clipIds = listOf(alps.id)), Playlist("all", "All", listOf(sea.id, alps.id)))
        assertEquals(Library(listOf(sea, alps), sea.id, playlists, evening.id), open().library)
    }

    @Test
    fun `the wallpaper is only lost with the last clip that could be it`() {
        fun loses(vararg clips: Clip) = store.library.losesWallpaperWithout(clips.map(Clip::id).toSet())
        assertEquals("one clip is chosen", listOf(true, false), listOf(loses(sea), loses(forest, alps)))

        store.save(evening)
        store.play(evening.id)
        assertEquals("another one takes over", listOf(false, false), listOf(loses(forest), loses(forest, alps)))
        assertEquals("nothing is left", true, loses(sea, forest, alps))

        store.delete(sea.id, forest.id, alps.id)
        assertEquals("there was none", false, loses(sea))
    }

    @Test
    fun `a clip that takes the place of another also does so in the playlists`() {
        store.save(evening)
        store.save(Playlist("both", "Both", listOf(forest.id, sea.id, alps.id)))
        store.play(evening.id)

        store.replace(forest.id, alps.id)
        assertEquals(listOf(listOf(alps.id), listOf(alps.id, sea.id)), open().library.playlists.map(Playlist::clipIds))
        assertEquals("evening", open().library.playingPlaylist?.id)
    }

    @Test
    fun `an import changes nothing about the playlists`() {
        store.save(evening)
        store.play(evening.id)

        val new = add("New")
        assertEquals(Library(listOf(sea, forest, alps, new), sea.id, listOf(evening), evening.id), open().library)
    }

    @Test
    fun `when the library file cannot be written the playlists stay as they were`() {
        store.save(evening)
        val before = store.library
        val file = File(folder.root, "library.json")
        file.delete()
        File(file, "in the way").mkdirs()

        assertThrows(IOException::class.java) { store.play(evening.id) }
        assertThrows(IOException::class.java) { store.deletePlaylist(evening.id) }
        assertEquals(before, store.library)
    }

    @Test
    fun `a change starts from what is stored, and a new playlist from what is given`() {
        val new = Playlist("new", "New", emptyList())
        repeat(2) { store.edit(new) { copy(clipIds = clipIds + if (clipIds.isEmpty()) sea.id else alps.id) } }
        assertEquals(new.copy(clipIds = listOf(sea.id, alps.id)), open().library.playlists.single())
    }

    private fun LibraryStore.save(playlist: Playlist) = edit(playlist) { playlist }

    private fun open() = LibraryStore.open(folder.root, { Long.MAX_VALUE }, { 0L })

    private fun add(name: String) = store.import(ClipSource(name, 1, ByteArrayInputStream(byteArrayOf(1))), {}) {}
}
