package io.github.valeng.loopivy

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.companion.LinkException
import io.github.valeng.loopivy.companion.LinkProblem
import io.github.valeng.loopivy.companion.NotAVideoException
import io.github.valeng.loopivy.companion.TvClip
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.NotEnoughSpaceException
import io.github.valeng.loopivy.core.WrongSizeException
import io.github.valeng.loopivy.media.ClipCannotPlayException
import io.github.valeng.loopivy.media.ClipProblem
import io.github.valeng.loopivy.provider.CLIPS_PATH
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class ClipsTest {
    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private var changes = 0
    private var problem: IOException? = null
    private val clips = Clips(
        app,
        LibraryStore.open(File(app.filesDir, "library")),
        verify = { problem?.let { throw it } },
        onChange = { changes++ },
    )

    @Test
    fun `every change shows on the screen and is announced`() {
        add("Sea")
        add("Forest")
        assertEquals(listOf("Sea", "Forest"), clips.library.clips.map { it.name })
        assertEquals("Sea", clips.playing!!.name)
        val onPhone = listOf(TvClip("Sea", 3, isWallpaper = true), TvClip("Forest", 3, isWallpaper = false))
        assertEquals(onPhone, clips.clips)

        clips.choose(clips.library.clips.last())
        assertEquals("Forest", clips.playing!!.name)

        clips.delete(clips.library.clips.last())
        assertEquals(listOf("Sea"), clips.library.clips.map { it.name })
        assertNull(clips.playing)
        assertEquals(4, changes)
    }

    @Test
    fun `a clip that this TV cannot play is not added or announced`() {
        problem = ClipCannotPlayException(ClipProblem.Hdr)

        assertThrows(ClipCannotPlayException::class.java) { add("Sunset") }
        assertTrue(clips.library.clips.isEmpty())
        assertEquals(0, changes)
    }

    @Test
    fun `each problem says what to do`() {
        val hdr = app.getString(io.github.valeng.loopivy.media.R.string.clip_hdr)
        val noVideo = app.getString(io.github.valeng.loopivy.media.R.string.clip_no_video)

        assertEquals(hdr, clips.explain(ClipCannotPlayException(ClipProblem.Hdr)))
        assertEquals(noVideo, clips.explain(NotAVideoException()))
        assertEquals(string(R.string.transfer_cut_off), clips.explain(WrongSizeException(2, 1)))
        LinkProblem.entries.forEach {
            assertEquals(app.getString(it.text), clips.explain(LinkException(it)))
        }
        val space = clips.explain(NotEnoughSpaceException(200_000_000, 50_000_000))
        assertTrue(space, "200 MB" in space && "50 MB" in space)
    }

    @Test
    fun `Projectivy gets the chosen clip from the place it may read, and hears about a change`() {
        LibraryStore.open(File(app.filesDir, "library")).import(source("Sea"), {}, {})

        val playing = app.playingClip()!!
        assertEquals("Sea", playing.name)
        assertEquals(File(app.filesDir, CLIPS_PATH), playing.file.parentFile)
        assertTrue(playing.file.exists())

        app.clips.delete(app.clips.library.clips.single())
        assertNull(app.playingClip())
        assertEquals(1, shadowOf(app).broadcastIntents.size)
    }

    @Test
    fun `an unreadable library keeps Projectivy's wallpaper`() {
        File(app.filesDir, "library/library.json").writeText("nonsense")
        assertNull(app.playingClip())
    }

    private fun add(name: String) = clips.add(source(name)) {}

    private fun source(name: String) = ClipSource(name, 3, byteArrayOf(1, 2, 3).inputStream())
}
