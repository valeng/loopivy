package io.github.valeng.loopivy

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.valeng.loopivy.companion.FakeWebsite
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.provider.PROJECTIVY_PACKAGE
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class DailyLookScreenTest {
    @get:Rule
    val compose = createTvRule(answered = false)

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private val gitHub = FakeWebsite()
    private val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun setUp() {
        gitHub.publish("9.0.0", byteArrayOf(1))
        app.openSite = gitHub::open
        app.installProjectivy()
        app.letReadNotifications(PROJECTIVY_PACKAGE)
    }

    @After
    fun tearDown() {
        scenario.close()
        gitHub.close()
    }

    @Test
    fun `after the setup it asks once, and a no leads to the clips`() {
        start()
        compose.press(R.string.setup_done)
        compose.text(R.string.daily_question).assertIsDisplayed()
        compose.text(R.string.daily_question_detail).assertIsDisplayed()
        compose.text(R.string.daily_yes).assertIsFocused()
        assertFalse(compose.hasText(R.string.daily_unread))

        compose.press(R.string.daily_no)
        compose.text(R.string.library_empty).assertIsDisplayed()
        assertEquals(false, app.dailyLook.isOn)
        assertTrue(gitHub.requests.isEmpty())

        scenario.close()
        start()
        compose.text(R.string.library_empty).assertIsDisplayed()
    }

    @Test
    fun `after a yes Android asks too, and any answer of it leads to the clips`() {
        notifications.setNotificationsEnabled(false)
        openQuestion()
        compose.press(R.string.daily_yes)
        compose.text(R.string.daily_question).assertIsDisplayed()
        assertNull(app.dailyLook.isOn)

        scenario.refuse(Manifest.permission.POST_NOTIFICATIONS)
        compose.text(R.string.library_empty).assertIsDisplayed()
        assertEquals(true, app.dailyLook.isOn)

        compose.press(R.string.library_update)
        compose.waitForText(R.string.update_found, "9.0.0")
        compose.text(R.string.daily_blocked).assertIsDisplayed()

        scenario.moveToState(Lifecycle.State.STARTED)
        notifications.setNotificationsEnabled(true)
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.text(R.string.daily_on_detail).assertIsDisplayed()
    }

    @Test
    fun `when Projectivy may not read notifications, the question and the switch say how to allow it`() {
        app.letReadNotifications()
        openQuestion()
        compose.text(R.string.daily_unread).assertIsDisplayed()
        compose.text(R.string.daily_yes).assertIsDisplayed().assertIsFocused()
        compose.press(R.string.daily_yes)
        compose.press(R.string.library_update)
        compose.waitForText(R.string.update_install)
        compose.text(R.string.daily_unread).assertIsDisplayed()

        scenario.moveToState(Lifecycle.State.STARTED)
        app.letReadNotifications(PROJECTIVY_PACKAGE)
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.text(R.string.daily_on_detail).assertIsDisplayed()
    }

    @Test
    @Config(sdk = [32])
    fun `before Android 13 there is nothing more to ask`() {
        openQuestion()
        compose.press(R.string.daily_yes)
        compose.text(R.string.library_empty).assertIsDisplayed()
        assertEquals(true, app.dailyLook.isOn)
        scenario.onActivity { assertNull(shadowOf(it).lastRequestedPermission) }
    }

    @Test
    fun `under the update is a switch, below the other buttons`() {
        openQuestion()
        compose.press(R.string.daily_no)
        compose.press(R.string.library_update)
        compose.waitForText(R.string.update_install)
        compose.text(R.string.update_install).assertIsFocused()
        compose.text(R.string.daily_off_detail).assertIsDisplayed()

        compose.press(Key.DirectionDown)
        compose.text(R.string.daily_off).assertIsFocused()
        compose.press(Key.DirectionCenter)
        compose.text(R.string.daily_on).assertIsFocused()
        compose.text(R.string.daily_on_detail).assertIsDisplayed()
        assertEquals(true, app.dailyLook.isOn)

        compose.press(Key.DirectionCenter)
        compose.text(R.string.daily_off).assertIsFocused()
        assertEquals(false, app.dailyLook.isOn)
        compose.press(Key.DirectionUp)
        compose.text(R.string.update_install).assertIsFocused()
    }

    @Test
    fun `the corner names the version that waits, with and without clips`() {
        app.dailyLook.turn(on = true)
        runBlocking { app.dailyLook.look() }
        start()
        compose.press(R.string.setup_done)
        val version = app.updates.installedVersion
        compose.text(R.string.library_version_waiting, version, "9.0.0").assertIsDisplayed()

        val clips = Clips(app, LibraryStore.open(File(app.filesDir, "library")), verify = {}, onChange = {})
        clips.addAll("Sea")
        scenario.onActivity { it.setContent { LoopivyScreens(emptyList(), true, {}, { clips }, {}, app.updates) } }
        compose.text(R.string.library_add_clip).assertIsDisplayed()
        compose.text(R.string.library_version_waiting, version, "9.0.0").assertIsDisplayed()
        assertFalse(compose.hasText(R.string.library_version, version))
    }

    @Test
    fun `the notification opens the update, also when Loopivy is open already`() {
        app.dailyLook.turn(on = true)
        start()
        compose.press(R.string.setup_done)
        scenario.close()

        scenario = ActivityScenario.launch(updateIntent(app))
        compose.waitForText(R.string.update_found, "9.0.0")
        compose.press(R.string.update_not_now)
        compose.text(R.string.library_empty).assertIsDisplayed()

        scenario.recreate()
        compose.text(R.string.library_empty).assertIsDisplayed()
        press(updateIntent(app))
        compose.waitForText(R.string.update_found, "9.0.0")
        compose.press(R.string.update_not_now)

        press(Intent(app, MainActivity::class.java))
        compose.text(R.string.library_empty).assertIsDisplayed()
    }

    private fun press(intent: Intent) {
        scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, intent) }
        compose.waitForIdle()
    }

    private fun openQuestion() {
        start()
        compose.press(R.string.setup_done)
    }

    private fun start() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }
}
