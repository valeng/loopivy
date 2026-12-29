package io.github.valeng.loopivy.core

import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * What the last release left on a TV has to survive an update.
 *
 * [LAST_RELEASED_FORMAT] is the format of the newest release, and of 0.1.0 before that is out. Raise it in the release
 * commit that ships a new format. Never edit the sample of a format that has been released: TVs hold files like it.
 */
class UpgradeFromLastReleaseTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var directory: File

    @Before
    fun leaveWhatTheLastReleaseLeft() {
        directory = folder.newFolder("library")
        val sample = checkNotNull(javaClass.getResource("/library/v$LAST_RELEASED_FORMAT.json")).readText()
        File(directory, "library.json").writeText(sample)
        File(directory, "clips").mkdirs()
        listOf(AURORA, SEA).forEach { File(directory, "clips/$it").writeText("video of $it") }
    }

    @Test
    fun `an update keeps every clip, its video and the choice`() {
        val store = LibraryStore.open(directory)

        assertEquals(listOf(AURORA to "Revontulet yöllä.mp4", SEA to "Sea \"loop\""), store.clips())
        assertEquals(SEA, store.library.chosenClip?.id)
        assertEquals(listOf("video of $AURORA", "video of $SEA"), store.videos())
    }

    @Test
    fun `clips can be added, chosen and deleted after an update`() {
        val store = LibraryStore.open(directory, freeBytes = { Long.MAX_VALUE })
        val new = store.import(ClipSource("New", 3, ByteArrayInputStream("new".toByteArray())), {}) {}
        store.choose(AURORA)
        store.delete(SEA)

        val reopened = LibraryStore.open(directory)
        assertEquals(listOf(AURORA to "Revontulet yöllä.mp4", new.id to "New"), reopened.clips())
        assertEquals(AURORA, reopened.library.chosenClip?.id)
        assertEquals(listOf("video of $AURORA", "new"), reopened.videos())
    }

    @Test
    fun `clips from before the update can go into a playlist`() {
        val evening = Playlist("evening", "Evening", listOf(SEA, AURORA))
        LibraryStore.open(directory).run {
            edit(evening) { this }
            play(evening.id)
        }

        val reopened = LibraryStore.open(directory)
        assertEquals(evening, reopened.library.playingPlaylist)
        assertEquals("the choice from before", SEA, reopened.library.chosenClip?.id)
        assertEquals(listOf("video of $AURORA", "video of $SEA"), reopened.videos())
    }

    @Test
    fun `clips from before the update can get a schedule`() {
        val night = Schedule("night", listOf(AURORA), startMinute = 22 * 60, endMinute = 6 * 60)
        LibraryStore.open(directory).edit(night) { this }

        val reopened = LibraryStore.open(directory)
        assertEquals(listOf(night), reopened.library.schedules)
        assertEquals("the choice from before", SEA, reopened.library.chosenClip?.id)
    }

    private fun LibraryStore.clips() = library.clips.map { it.id to it.name }

    private fun LibraryStore.videos() = library.clips.map { fileOf(it).readText() }

    private companion object {
        const val LAST_RELEASED_FORMAT = 1
        const val AURORA = "5f0c7f0e-6b0e-4a53-9a43-0d9b8d9f3c11"
        const val SEA = "0d5b6f8a-0f5b-4c0e-8f6f-2f3a1b7c9d22"
    }
}
