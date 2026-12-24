package io.github.valeng.loopivy

import android.app.Application
import android.content.pm.PackageInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class MainActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `asks for Projectivy first when it is missing, with the focus on the button`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText(app.getString(R.string.setup_install_projectivy)).assertIsDisplayed()
            compose.onNodeWithText(app.getString(R.string.setup_unofficial)).assertIsDisplayed()
            compose.onNodeWithText(app.getString(R.string.setup_done)).assertIsFocused()
        }
    }

    @Test
    fun `notices Projectivy when the user comes back after installing it`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.STARTED)
            installProjectivy()
            scenario.moveToState(Lifecycle.State.RESUMED)

            compose.onNodeWithText(app.getString(R.string.setup_install_projectivy)).assertDoesNotExist()
            compose.onNodeWithText(app.getString(R.string.setup_choose_loopivy)).assertIsDisplayed()
        }
    }

    @Test
    fun `the first start leads from the setup to the clips, and the next start goes straight there`() {
        installProjectivy()
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.press(R.string.setup_done)
            compose.text(R.string.library_empty).assertIsDisplayed()
            compose.text(R.string.library_add).assertIsFocused()
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.text(R.string.library_empty).assertIsDisplayed()
        }
    }

    @Test
    fun `without Projectivy the setup comes back`() {
        ActivityScenario.launch(MainActivity::class.java).use { compose.press(R.string.setup_done) }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.text(R.string.setup_install_projectivy).assertIsDisplayed()
        }
    }

    @Test
    fun `Back closes the setup on the first start, and later leads to the clips`() {
        installProjectivy()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            scenario.onActivity { assertTrue(it.isFinishing) }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.press(R.string.setup_done)
            compose.press(R.string.library_setup)
            compose.text(R.string.setup_title).assertIsDisplayed()

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.text(R.string.library_title).assertIsDisplayed()
            scenario.onActivity { assertFalse(it.isFinishing) }
        }
    }

    @Test
    fun `a library that cannot be read is explained and left alone`() {
        for ((text, content) in listOf(
            R.string.library_newer to """{"formatVersion":99}""",
            R.string.library_damaged to "nonsense",
        )) {
            installProjectivy()
            val file = File(app.filesDir, "library/library.json").apply { parentFile!!.mkdirs() }
            file.writeText(content)
            ActivityScenario.launch(MainActivity::class.java).use {
                if (compose.hasText(R.string.setup_done)) compose.press(R.string.setup_done)
                compose.text(text).assertIsDisplayed()
                compose.text(R.string.close).assertIsFocused()
            }
            assertEquals(content, file.readText())
        }
    }

    private fun installProjectivy() = shadowOf(app.packageManager)
        .installPackage(PackageInfo().apply { packageName = "com.spocky.projengmenu" })
}
