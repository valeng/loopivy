package io.github.valeng.loopivy

import android.app.Application
import android.content.pm.PackageInfo
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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
            shadowOf(app.packageManager)
                .installPackage(PackageInfo().apply { packageName = "com.spocky.projengmenu" })
            scenario.moveToState(Lifecycle.State.RESUMED)

            compose.onNodeWithText(app.getString(R.string.setup_install_projectivy)).assertDoesNotExist()
            compose.onNodeWithText(app.getString(R.string.setup_choose_loopivy)).assertIsDisplayed()
        }
    }

    @Test
    fun `OK on the remote closes the setup screen`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onNodeWithText(app.getString(R.string.setup_done))
                .performKeyInput { pressKey(Key.DirectionCenter) }

            scenario.onActivity { assertTrue(it.isFinishing) }
        }
    }
}
