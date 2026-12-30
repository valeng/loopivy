package io.github.valeng.loopivy

import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.activity.compose.setContent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.companion.FakeWebsite
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.LibraryStore
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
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
class UpdateScreenTest {
    @get:Rule
    val compose = createTvRule()

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private val gitHub = FakeWebsite()
    private val updates = Updates(app, gitHub::open)
    private val apk = ByteArray(1_400_000) { it.toByte() }
    private val path = APK_PATH.replace("0.2.0", "9.0.0")
    private val clips = Clips(app, LibraryStore.open(File(app.filesDir, "library")), verify = {}, onChange = {})
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun setUp() {
        gitHub.publish("9.0.0", apk)
        app.answerAbout(File(app.cacheDir, "update.apk"), releaseInfo("9.0.0"))
        shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
        clips.add(ClipSource("Sea", 1, byteArrayOf(1).inputStream())) {}
    }

    @After
    fun tearDown() {
        scenario.close()
        gitHub.close()
    }

    @Test
    fun `the button is last in the row and leads to what is new`() {
        openClips()
        assertTrue(gitHub.requests.isEmpty())
        compose.text(R.string.library_add_clip).requestFocusByRemote()
        repeat(6) { pressOnFocus(Key.DirectionRight) }
        compose.text(R.string.library_update).assertIsDisplayed().assertIsFocused()

        pressOnFocus(Key.DirectionCenter)

        compose.waitForText(R.string.update_found, "9.0.0")
        compose.text(R.string.update_found_detail, updates.installedVersion, "1.4 MB").assertIsDisplayed()
        compose.text(R.string.update_install).assertIsFocused()
        compose.press(R.string.update_not_now)
        compose.text(R.string.library_title).assertIsDisplayed()
    }

    @Test
    fun `it says in short what is new`() {
        gitHub.publish("9.0.0", apk, notes = notesAbout("Playlists: clips take turns. Choose them.", "A fix."))
        openUpdate()
        compose.waitForText(R.string.update_found, "9.0.0")

        compose.text(R.string.update_news_point, "Playlists: clips take turns.").assertIsDisplayed()
        compose.text(R.string.update_news_point, "A fix.").assertIsDisplayed()
        compose.onAllNodesWithText("more", substring = true).assertCountEquals(0)
    }

    @Test
    fun `a long list of news leaves room for the buttons`() {
        val long = "This point goes on and on ${"and on ".repeat(40)}until its end."
        gitHub.publish("9.0.0", apk, notes = notesAbout(long, long, long, "The fourth.", "The fifth."))
        openUpdate()
        compose.waitForText(R.string.update_found, "9.0.0")

        val points = compose.onAllNodesWithText(string(R.string.update_news_point, long)).assertCountEquals(3)
        repeat(3) { points[it].assertIsDisplayed() }
        val more = app.resources.getQuantityString(R.plurals.update_news_more, 2, 2)
        compose.onNodeWithText(more).assertIsDisplayed()
        compose.text(R.string.update_install).assertIsFocused().assertIsDisplayed()
        val screen = compose.onNode(isRoot()).fetchSemanticsNode().boundsInRoot
        val button = compose.text(R.string.update_install).fetchSemanticsNode().boundsInRoot
        assertTrue("$button in $screen", button.bottom <= screen.bottom - 27 * 2)
    }

    @Test
    fun `without clips the button is there too`() {
        clips.delete(clips.library.clips)
        openClips()
        compose.press(R.string.library_update)
        compose.waitForText(R.string.update_found, "9.0.0")
    }

    @Test
    fun `the newest version says so`() {
        gitHub.publish("0.0.1", apk)
        openUpdate()
        if (app.resources.getBoolean(R.bool.update_offers_same_version)) {
            compose.waitForText(R.string.update_found, "0.0.1")
        } else {
            compose.waitForText(R.string.update_up_to_date, updates.installedVersion)
            compose.text(R.string.update_leave).assertIsFocused()
        }
    }

    @Test
    fun `without the permission it shows the way, and notices when it was given`() {
        shadowOf(app.packageManager).setCanRequestPackageInstalls(false)
        openUpdate()
        compose.waitForText(R.string.update_install)
        compose.press(R.string.update_install)

        for (text in listOf(
            R.string.update_not_allowed,
            R.string.update_allow_app,
            R.string.update_come_back,
            R.string.update_place_app,
        )) {
            compose.text(text).assertIsDisplayed()
        }
        compose.text(R.string.update_open_settings).assertIsFocused()
        compose.press(R.string.update_open_settings)
        assertEquals("android.settings.MANAGE_UNKNOWN_APP_SOURCES", shadowOf(app).nextStartedActivity.action)

        scenario.moveToState(Lifecycle.State.STARTED)
        shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.text(R.string.update_install).assertIsFocused()
    }

    @Test
    fun `the download shows how far it is and can be cancelled`() {
        startSlowDownload()
        compose.text(R.string.phone_percent, 50).assertIsDisplayed()
        compose.text(R.string.update_cancel).assertIsFocused()

        compose.press(R.string.update_cancel)
        compose.text(R.string.update_found, "9.0.0").assertIsDisplayed()
        compose.text(R.string.update_install).assertIsFocused()
    }

    @Test
    fun `Back asks before it ends a download`() {
        startSlowDownload()
        goBack()
        compose.text(R.string.phone_stop_question).assertIsDisplayed()
        compose.text(R.string.update_stop_keep).assertIsFocused()
        compose.press(R.string.update_stop_keep)
        assertTrue(updates.state is UpdateState.Downloading)

        goBack()
        compose.press(R.string.update_stop_confirm)
        compose.text(R.string.library_title).assertIsDisplayed()
        assertTrue(updates.state !is UpdateState.Downloading)
    }

    @Test
    fun `behind Android's question the way on and the way back are both there`() {
        openUpdate()
        compose.waitForText(R.string.update_install)
        compose.press(R.string.update_install)
        compose.waitForText(R.string.update_asking, "9.0.0")
        compose.text(R.string.update_ask_again).assertIsFocused()
        compose.text(R.string.update_not_now).assertIsDisplayed()

        val session = (updates.state as UpdateState.Installing).session
        val done = Intent().putExtra(PackageInstaller.EXTRA_SESSION_ID, session)
            .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS)
        scenario.onActivity { updates.onAnswer(done) }
        compose.text(R.string.update_installed, "9.0.0").assertIsDisplayed()
        compose.text(R.string.update_leave).assertIsFocused()
    }

    @Test
    fun `an error says what to do, and trying again starts over`() {
        gitHub.put(LATEST_PATH, byteArrayOf(), "HTTP/1.1 403 Too many requests")
        openUpdate()
        compose.waitForText(R.string.update_no_answer)
        compose.text(R.string.update_no_answer).assertIsDisplayed()

        gitHub.publish("9.0.0", apk)
        compose.press(R.string.update_try_again)
        compose.waitForText(R.string.update_found, "9.0.0")
    }

    @Test
    fun `after a restart nothing is asked from GitHub until the button is pressed`() {
        openUpdate()
        compose.waitForText(R.string.update_install)
        scenario.onActivity { updates.cancel() }
        val fresh = Updates(app, gitHub::open)
        val asked = gitHub.requests.size
        scenario.onActivity { it.setContent { UpdateScreen(fresh, {}, app.dailyLook) } }

        compose.text(R.string.update_idle).assertIsDisplayed()
        compose.text(R.string.update_check).assertIsFocused()
        assertEquals(asked, gitHub.requests.size)
        compose.press(R.string.update_check)
        compose.waitForText(R.string.update_found, "9.0.0")
    }

    private fun openClips() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity {
            it.setContent { LoopivyScreens(emptyList(), setupSeen = true, {}, { clips }, {}, updates) }
        }
    }

    private fun openUpdate() {
        openClips()
        compose.text(R.string.library_add_clip).requestFocusByRemote()
        compose.press(R.string.library_update)
    }

    /** Half of the file arrives, and then nothing more. */
    private fun startSlowDownload() {
        openUpdate()
        compose.waitForText(R.string.update_install)
        gitHub.put(path, apk.copyOf(700_000), "HTTP/1.1 200 OK\r\nContent-Length: ${apk.size}")
        gitHub.stalls = true
        compose.press(R.string.update_install)
        compose.waitForText(R.string.phone_percent, 50)
    }

    private fun goBack() = scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

    private fun pressOnFocus(key: Key) = compose.onNode(isFocused()).performKeyInput { pressKey(key) }

    private fun SemanticsNodeInteraction.requestFocusByRemote() {
        pressOnFocus(Key.DirectionDown)
        assertIsFocused()
    }
}
