package io.github.valeng.loopivy

import android.app.Activity
import android.app.Application
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val ORANGE = 0xFFFFA726.toInt()

/** The released app and the debug app can be on the same TV, and look the same otherwise. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class DebugMarkTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `an orange mark is at the top of every screen of the debug app`() {
        shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = "com.spocky.projengmenu" })
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.text(R.string.setup_title).assertIsDisplayed()
            scenario.onActivity { assertEquals(ORANGE, it.colorAtTheTop()) }

            compose.press(R.string.setup_done)
            compose.text(R.string.library_title).assertIsDisplayed()
            scenario.onActivity { assertEquals(ORANGE, it.colorAtTheTop()) }
        }
    }

    /** In the middle, above the word itself. */
    private fun Activity.colorAtTheTop(): Int {
        val window = window.decorView
        val picture = Bitmap.createBitmap(window.width, window.height, Bitmap.Config.ARGB_8888)
        window.draw(Canvas(picture))
        return picture.getPixel(window.width / 2, window.height / 40)
    }
}
