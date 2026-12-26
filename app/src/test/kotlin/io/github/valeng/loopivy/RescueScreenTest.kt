package io.github.valeng.loopivy

import android.Manifest
import androidx.activity.compose.setContent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.media.ClipCannotPlayException
import io.github.valeng.loopivy.media.ClipProblem
import io.github.valeng.loopivy.media.RemakeException
import io.github.valeng.loopivy.media.Shrink
import java.io.File
import java.net.InetAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A video from the phone that this TV refuses, and the version that it does play. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class RescueScreenTest {
    @get:Rule
    val compose = createTvRule()

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private val folder = File(app.filesDir, "library")
    private val making = FakeCut()
    private var plays = true
    private var versions = listOf(Shrink(1920, 1080, making, keepsOneIn = 2))
    private val clips = Clips(
        app,
        LibraryStore.open(folder),
        verify = { if (!plays) throw ClipCannotPlayException(ClipProblem.FrameRate(3840, 2160, 120)) },
        findPlayable = { versions },
        onChange = {},
    )
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        clips.add(ClipSource("Dunes", 1, byteArrayOf(1).inputStream())) {}
        val address = InetAddress.getLoopbackAddress()
        scenario.onActivity { activity ->
            activity.setContent {
                LoopivyScreens(emptyList(), setupSeen = true, {}, { clips }, {}, app.updates) { address }
            }
        }
        compose.press(R.string.library_add)
        compose.connectPhone()
    }

    @After
    fun tearDown() {
        making.steps.release(STEPS)
        scenario.close()
    }

    @Test
    fun `the version that plays joins the clips, and the video itself goes`() {
        refuse("Beach")
        compose.text(R.string.phone_show_clips).assertIsFocused()
        press(Key.DirectionRight)
        compose.text(R.string.rescue_open).assertIsFocused()
        press(Key.DirectionCenter)

        compose.text(R.string.rescue_detail, 1920, 1080).assertIsDisplayed()
        compose.text(R.string.rescue_fewer, 2).assertIsDisplayed()
        compose.text(R.string.shrink_start).assertIsFocused()
        press(Key.DirectionCenter)
        making.steps.release(STEPS / 2)
        compose.waitForText(R.string.phone_percent, 50)
        making.steps.release(STEPS)

        compose.waitForText(R.string.phone_added, "Beach")
        assertEquals(listOf("Dunes", "Beach"), clips.library.clips.map { it.name })
        assertNothingWaits()
        compose.text(R.string.phone_show_clips).assertIsFocused()
        press(Key.DirectionCenter)
        compose.text(R.string.library_title).assertIsDisplayed()
    }

    @Test
    fun `4K is a second choice, with what it costs, and the remote starts on the first`() {
        val full = FakeCut(sizeBytes = 8_000_000)
        versions = versions + Shrink(3840, 2160, full, keepsOneIn = 4)
        refuse("Beach")
        compose.press(R.string.rescue_open)

        compose.text(R.string.rescue_detail_two).assertIsDisplayed()
        compose.text(R.string.rescue_fewer_each, 2, 4).assertIsDisplayed()
        compose.onNodeWithText("2.0 MB or 8.0 MB at most").assertIsDisplayed()
        compose.text(R.string.making_picture, 1920, 1080).assertIsFocused()
        val bounds = compose.text(R.string.rescue_no).assertIsDisplayed().getBoundsInRoot()
        assertTrue("$bounds", bounds.bottom <= 513.dp && bounds.right <= 912.dp)

        press(Key.DirectionRight)
        compose.text(R.string.making_picture, 3840, 2160).assertIsFocused()
        press(Key.DirectionCenter)
        full.steps.release(1)
        compose.waitForText(R.string.phone_percent, 10)
        assertTrue("the remote is on Cancel", scenario.shows(compose.text(R.string.shrink_cancel)))
        full.steps.release(STEPS)
        compose.waitForText(R.string.phone_added, "Beach")
        assertTrue("the remote is on the first button", scenario.shows(compose.text(R.string.phone_show_clips)))
        assertTrue("the 1080p version was not made", !making.ended && full.ended)
    }

    @Test
    fun `it says when only 4K is too fast`() {
        versions = listOf(Shrink(1920, 1080, making), Shrink(3840, 2160, making, keepsOneIn = 2))
        refuse("Beach")
        compose.press(R.string.rescue_open)
        compose.text(R.string.rescue_fewer_full, 2).assertIsDisplayed()
        val bounds = compose.text(R.string.rescue_no).assertIsDisplayed().getBoundsInRoot()
        assertTrue("$bounds", bounds.bottom <= 513.dp)
    }

    @Test
    fun `it stays inside the overscan margin, also when several wait`() {
        refuse("Beach")
        refuse("A clip with a long name from the holiday by the sea, filmed from the boat")
        compose.onNodeWithText(waiting(2, "Beach")).assertIsDisplayed()
        val right = compose.text(R.string.phone_another).assertIsDisplayed().getBoundsInRoot().right
        assertTrue("$right", right <= 912.dp)

        compose.press(R.string.rescue_open)
        for (id in listOf(R.string.shrink_start, R.string.rescue_no)) {
            val bounds = compose.text(id).assertIsDisplayed().getBoundsInRoot()
            assertTrue("$bounds", bounds.bottom <= 513.dp && bounds.right <= 912.dp)
        }
    }

    @Test
    fun `a no lets the video go, and the next one can be answered`() {
        refuse("Beach")
        refuse("Rain")
        compose.press(R.string.rescue_open)
        compose.press(R.string.rescue_no)

        compose.waitUntil(5_000) { waitingNames() == listOf("Rain") }
        // The page starts anew, and the phone may be asleep.
        compose.onNodeWithText(waiting(1, "Rain")).assertIsDisplayed()
        val bounds = compose.text(R.string.rescue_open).assertIsDisplayed().getBoundsInRoot()
        assertTrue("$bounds", bounds.bottom <= 513.dp && bounds.right <= 912.dp)
        assertEquals(1, clips.library.clips.size)
    }

    @Test
    fun `Back asks before it stops the work, and the video still waits`() {
        refuse("Beach")
        compose.press(R.string.rescue_open)
        compose.press(R.string.shrink_start)
        making.steps.release(1)
        compose.waitForText(R.string.phone_percent, 10)

        back()
        compose.waitForText(R.string.shrink_stop_question)
        compose.press(R.string.shrink_stop_confirm)
        compose.waitForText(R.string.phone_step_scan)
        making.steps.release(STEPS)
        compose.waitUntil(5_000) { making.ended }
        compose.onNodeWithText(waiting(1, "Beach")).assertIsDisplayed()
        assertEquals(1, clips.library.clips.size)
    }

    @Test
    fun `a TV that cannot do it says so, and adds nothing`() {
        making.problem = RemakeException("DECODER")
        refuse("Beach")
        compose.press(R.string.rescue_open)
        compose.press(R.string.shrink_start)
        making.steps.release(STEPS)

        compose.waitForText(R.string.rescue_failed, "DECODER")
        compose.text(R.string.rescue_back).assertIsFocused()
        press(Key.DirectionCenter)
        compose.waitForText(R.string.phone_step_scan)
        assertEquals("another try is possible", listOf("Beach"), waitingNames())
        assertEquals(1, clips.library.clips.size)
    }

    @Test
    fun `nothing waits any more after leaving the screen`() {
        refuse("Beach")
        compose.press(R.string.phone_show_clips)
        compose.waitUntil(5_000) { waitingNames().isEmpty() }
        assertNothingWaits()
    }

    @Test
    fun `nothing waits any more when the TV shows something else, also during the offer`() {
        refuse("Beach")
        compose.press(R.string.rescue_open)
        scenario.moveToState(Lifecycle.State.CREATED)
        compose.waitUntil(5_000) { waitingNames().isEmpty() }
        assertNothingWaits()

        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForText(R.string.phone_title)
    }

    private fun refuse(name: String) {
        plays = false
        assertThrows(RescueException::class.java) {
            clips.add(ClipSource(name, 3, ByteArray(3).inputStream())) {}
        }
        plays = true
        compose.waitForIdle()
    }

    private fun waitingNames() = clips.rescues.waiting.map { it.video.name }

    private fun assertNothingWaits() =
        compose.waitUntil(5_000) { File(folder, "incoming").list()!!.isEmpty() }

    private fun waiting(count: Int, first: String) =
        app.resources.getQuantityString(R.plurals.rescue_waiting, count, count, first)

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
    }

    private fun back() = scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
}
