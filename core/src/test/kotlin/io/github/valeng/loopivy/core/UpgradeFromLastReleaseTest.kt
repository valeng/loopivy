package io.github.valeng.loopivy.core

import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * What a release left on a TV has to survive an update, also when the TV skipped the releases in between.
 *
 * [releasedFormats] has the format of every release. Add a new one in the release commit that ships it. Never edit the
 * sample of a format that has been released: TVs hold files like it.
 */
@RunWith(Parameterized::class)
class UpgradeFromLastReleaseTest(private val format: Int) {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var directory: File

    @Before
    fun leaveWhatTheLastReleaseLeft() {
        directory = folder.newFolder("library")
        val sample = checkNotNull(javaClass.getResource("/library/v$format.json")).readText()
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
        val store = LibraryStore.open(directory)
        val before = store.library.schedules
        store.edit(night) { this }

        val reopened = LibraryStore.open(directory)
        assertEquals("a new one is the upper one", listOf(night) + before, reopened.library.schedules)
        assertEquals("the choice from before", SEA, reopened.library.chosenClip?.id)
    }

    private fun LibraryStore.clips() = library.clips.map { it.id to it.name }

    private fun LibraryStore.videos() = library.clips.map { fileOf(it).readText() }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "format {0}")
        fun releasedFormats() = listOf(1, 5)

        private const val AURORA = "5f0c7f0e-6b0e-4a53-9a43-0d9b8d9f3c11"
        private const val SEA = "0d5b6f8a-0f5b-4c0e-8f6f-2f3a1b7c9d22"
    }
}
