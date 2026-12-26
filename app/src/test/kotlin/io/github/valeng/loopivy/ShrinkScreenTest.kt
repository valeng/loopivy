package io.github.valeng.loopivy

import android.text.format.Formatter
import androidx.activity.compose.setContent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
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
import io.github.valeng.loopivy.media.Cut
import io.github.valeng.loopivy.media.RemakeException
import io.github.valeng.loopivy.media.Shrink
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Semaphore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import io.github.valeng.loopivy.media.R as MediaText

private const val MB = 1_000_000
private const val STEPS = 10

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ShrinkScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private var free = 1_000L * MB
    private val store = LibraryStore.open(File(app.filesDir, "library"), { free }, totalBytes = { 5_000L * MB })
    private val making = FakeCut()
    private val clips: Clips = Clips(
        app,
        store,
        verify = {},
        findShrink = { file -> Shrink(1920, 1080, making).takeIf { file.length() > 4L * MB } },
        onChange = {},
    )
    private lateinit var scenario: ActivityScenario<MainActivity>

    @After
    fun tearDown() {
        making.steps.release(STEPS)
        scenario.close()
    }

    @Test
    fun `one big clip can be made smaller, and the sizes before and after show`() {
        open()
        row("Beach").assertIsFocused().press(Key.DirectionCenter)
        compose.waitForText(R.string.shrink_open)
        row("Beach").press(Key.DirectionRight)
        focusedAfter(Key.DirectionDown, R.string.shrink_open).press(Key.DirectionCenter)

        compose.text(R.string.shrink_before, size(8)).assertIsDisplayed()
        compose.text(R.string.shrink_at_most, size(2)).assertIsDisplayed()
        compose.text(R.string.shrink_detail, 1920, 1080).assertIsDisplayed()
        compose.text(R.string.shrink_start).assertIsFocused()
        assertEquals("nothing happens before Start", 2, clips.library.clips.size)
    }

    @Test
    fun `it can also make room, and every button stays inside the overscan margin`() {
        open(RoomFor("A clip with a long name from the holiday", 1_006L * MB))
        row("Beach").press(Key.DirectionCenter)
        compose.waitForText(R.string.shrink_open)
        val bounds = compose.text(R.string.storage_keep).assertIsDisplayed().getBoundsInRoot()
        assertTrue("$bounds", bounds.bottom <= 513.dp)
    }

    @Test
    fun `it is not offered when no clip can make enough room`() {
        open(RoomFor("Film", 2_000L * MB))
        row("Beach").press(Key.DirectionCenter)
        compose.waitForIdle()
        assertFalse(compose.hasText(R.string.shrink_open))
    }

    @Test
    fun `it is not offered for a small clip, or for several`() {
        open()
        row("Beach").press(Key.DirectionCenter)
        compose.waitForText(R.string.shrink_open)
        row("Beach").press(Key.DirectionDown)
        row("Rain").press(Key.DirectionCenter)
        compose.waitForIdle()
        assertFalse(compose.hasText(R.string.shrink_open))

        row("Rain").press(Key.DirectionUp)
        row("Beach").press(Key.DirectionCenter)
        compose.waitForIdle()
        assertFalse(compose.hasText(R.string.shrink_open))
    }

    @Test
    fun `everything stays inside the overscan margin`() {
        start()
        making.steps.release(STEPS)
        compose.waitForText(R.string.shrink_done)
        for (id in listOf(R.string.shrink_done, R.string.shrink_done_detail, R.string.shrink_replace)) {
            val bounds = compose.text(id).assertIsDisplayed().getBoundsInRoot()
            assertTrue("$bounds", bounds.right <= 912.dp && bounds.bottom <= 513.dp)
        }
    }

    @Test
    fun `both versions stay until the user says so`() {
        start()
        making.steps.release(STEPS / 2)
        compose.waitForText(R.string.phone_percent, 50)
        compose.text(R.string.shrink_cancel).assertIsFocused()
        making.steps.release(STEPS)

        compose.waitForText(R.string.shrink_done)
        compose.text(R.string.shrink_keep_both).assertIsFocused()
        compose.onNodeWithText(size(1)).assertIsDisplayed()
        assertEquals(listOf("Beach", "Rain", "Beach (small)"), names())
        back()
        compose.waitForText(R.string.storage_title)
        assertEquals(3, clips.library.clips.size)
    }

    @Test
    fun `the small one takes the place of the large one, also as the wallpaper`() {
        start()
        making.steps.release(STEPS)
        compose.waitForText(R.string.shrink_done)
        compose.press(R.string.shrink_replace)

        compose.waitUntil(5_000) { names() == listOf("Beach", "Rain") }
        assertEquals(1L * MB, clips.library.chosenClip?.sizeBytes)
        compose.waitForText(R.string.storage_title)
        row("Rain").assertIsDisplayed()
    }

    @Test
    fun `cancel adds nothing and leads back to the offer`() {
        start()
        making.steps.release(1)
        compose.waitForText(R.string.phone_percent, 10)
        compose.press(R.string.shrink_cancel)
        making.steps.release(STEPS)

        compose.waitForText(R.string.shrink_start)
        assertEquals(listOf("Beach", "Rain"), names())
        assertEquals(0, File(app.filesDir, "library/incoming").list()!!.size)
    }

    @Test
    fun `Back asks first, and leaving stops the work`() {
        start()
        making.steps.release(1)
        compose.waitForText(R.string.phone_percent, 10)
        back()
        compose.waitForText(R.string.shrink_stop_question)
        compose.text(R.string.shrink_stop_keep).assertIsFocused().press(Key.DirectionCenter)
        assertTrue(compose.hasText(R.string.shrink_running))

        back()
        compose.waitForText(R.string.shrink_stop_question)
        compose.press(R.string.shrink_stop_confirm)
        compose.waitForText(R.string.storage_title)
        making.steps.release(STEPS)
        compose.waitUntil(5_000) { making.ended }
        assertEquals(listOf("Beach", "Rain"), names())
    }

    @Test
    fun `the work stops when the TV shows something else`() {
        start()
        making.steps.release(1)
        compose.waitForText(R.string.phone_percent, 10)
        scenario.moveToState(Lifecycle.State.CREATED)
        making.steps.release(STEPS)
        compose.waitUntil(5_000) { making.ended }
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForText(R.string.shrink_start)
        assertEquals(listOf("Beach", "Rain"), names())
    }

    @Test
    fun `a TV that cannot do it says so, and the clip stays`() {
        making.problem = RemakeException("DECODER")
        start()
        making.steps.release(STEPS)
        val reason = string(MediaText.string.clip_cannot_shrink, "DECODER")
        compose.waitUntil(5_000) { compose.onNodeWithText(reason).isDisplayed() }
        compose.text(R.string.shrink_back).assertIsFocused().press(Key.DirectionCenter)
        compose.waitForText(R.string.storage_title)
        assertEquals(listOf("Beach", "Rain"), names())
    }

    @Test
    fun `without room for both it says how much is missing`() {
        start(freeAtStart = 50L * MB)
        val needed = Formatter.formatShortFileSize(app, 2L * MB + 100 * 1024 * 1024)
        compose.waitForText(R.string.transfer_no_space, needed, size(50))
        compose.text(R.string.shrink_back).assertIsFocused()
    }

    private fun open(roomFor: RoomFor? = null) {
        for ((name, size) in listOf("Beach" to 8, "Rain" to 1)) {
            clips.add(ClipSource(name, size.toLong() * MB, ByteArray(size * MB).inputStream())) {}
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { it.setContent { StorageScreen(clips, roomFor, onLeave = {}) } }
        compose.waitForIdle()
    }

    private fun start(freeAtStart: Long = free) {
        open()
        row("Beach").press(Key.DirectionCenter)
        compose.waitForText(R.string.shrink_open)
        row("Beach").press(Key.DirectionRight)
        focusedAfter(Key.DirectionDown, R.string.shrink_open).press(Key.DirectionCenter)
        free = freeAtStart
        compose.press(R.string.shrink_start)
    }

    private fun names() = clips.library.clips.map { it.name }

    private fun back() = scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

    private fun row(name: String) = compose.onNodeWithText(name, substring = true)

    private fun focusedAfter(key: Key, id: Int): SemanticsNodeInteraction {
        compose.onNodeWithText(app.resources.getQuantityString(R.plurals.storage_delete, 1, 1)).press(key)
        return compose.text(id).assertIsFocused()
    }

    private fun SemanticsNodeInteraction.press(key: Key) = performKeyInput { pressKey(key) }

    private fun SemanticsNodeInteraction.isDisplayed() = try {
        assertIsDisplayed()
        true
    } catch (_: AssertionError) {
        false
    }

    private fun size(megabytes: Int) = Formatter.formatShortFileSize(app, megabytes.toLong() * MB)
}

/** Goes one step for each permit in [steps], and makes 1 MB. */
private class FakeCut : Cut {
    val steps = Semaphore(0)
    var problem: RemakeException? = null

    @Volatile
    var ended = false

    override val sizeBytes = 2L * MB

    override fun writeTo(output: FileOutputStream, onProgress: (Long) -> Unit) = try {
        for (step in 1..STEPS) {
            steps.acquire()
            problem?.let { throw it }
            onProgress(sizeBytes * step / STEPS)
        }
        output.write(ByteArray(MB))
    } finally {
        ended = true
    }
}
