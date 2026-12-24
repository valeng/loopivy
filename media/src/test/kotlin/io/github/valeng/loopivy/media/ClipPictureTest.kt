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
    fun `a clip has a small picture and a large one`() {
        for ((size, color) in listOf(PictureSize.SMALL to Color.BLUE, PictureSize.LARGE to Color.GREEN)) {
            val frame = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
            frame.eraseColor(color)
            ShadowMediaMetadataRetriever.addScaledFrame(source, -1, size.width, size.height, frame)

            val picture = pictureOf(file, size)!!
            assertEquals(size.width to size.height, picture.width to picture.height)
            assertEquals(color, picture.getPixel(0, 0))
        }
    }

    @Test
    fun `a file that Android cannot read has none, so the list still opens`() {
        ShadowMediaMetadataRetriever.addException(source, RuntimeException("status = 0x80000000"))
        assertNull(pictureOf(file, PictureSize.SMALL))
    }
}
