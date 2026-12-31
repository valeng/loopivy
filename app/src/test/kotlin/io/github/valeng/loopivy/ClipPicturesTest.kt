package io.github.valeng.loopivy

import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.LibraryStore
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.util.DataSource

@RunWith(AndroidJUnit4::class)
class ClipPicturesTest {
    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private val store = LibraryStore.open(File(app.filesDir, "library"))
    private val clips = Clips(app, store, verify = {}, onChange = {})

    /** They stay for as long as Loopivy is open, so they would add up. */
    @Test
    fun `the picture of a deleted clip leaves the memory`() = runBlocking {
        clips.addAll("Sea", "Forest")
        val (sea, forest) = clips.library.clips
        for (clip in listOf(sea, forest)) {
            addPicture(DataSource.toDataSource(clips.fileOf(clip)!!.path), Color.GREEN)
        }
        val pictures = ClipPictures(clips::pictureOf)
        pictures.loadSmall(clips.library.clips)
        assertNotNull(pictures.small(sea))
        assertNotNull(pictures.small(forest))

        clips.delete(listOf(forest))
        pictures.loadSmall(clips.library.clips)
        assertNotNull(pictures.small(sea))
        assertNull(pictures.small(forest))
    }
}
