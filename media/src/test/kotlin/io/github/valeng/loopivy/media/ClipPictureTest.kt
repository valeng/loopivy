package io.github.valeng.loopivy.media

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.util.DataSource

@RunWith(AndroidJUnit4::class)
class ClipPictureTest {
    private val file = File("/clips/sea")
    private val source = DataSource.toDataSource(file.path)

    @Test
    fun `a clip has a small picture`() {
        val frame = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        ShadowMediaMetadataRetriever.addScaledFrame(
            source,
            -1,
            320,
            180,
            frame,
        )

        val picture = pictureOf(file)!!
        assertEquals(320 to 180, picture.width to picture.height)
        assertEquals(Color.BLUE, picture.getPixel(0, 0))
    }

    @Test
    fun `a file that Android cannot read has none, so the list still opens`() {
        ShadowMediaMetadataRetriever.addException(source, RuntimeException("status = 0x80000000"))
        assertNull(pictureOf(file))
    }
}
