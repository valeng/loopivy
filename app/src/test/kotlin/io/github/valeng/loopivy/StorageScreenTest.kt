package io.github.valeng.loopivy

import android.text.format.Formatter
import androidx.activity.compose.setContent
import androidx.annotation.PluralsRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.LibraryStore
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val MB = 1_000_000

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StorageScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private val folder = File(app.filesDir, "library")
    private val used get() = clips.library.clips.sumOf { it.sizeBytes }
    private val store = LibraryStore.open(folder, freeBytes = { 1_000L * MB - used }, totalBytes = { 5_000L * MB })
    private val clips: Clips = Clips(app, store, verify = {}, onChange = {})
    private lateinit var scenario: ActivityScenario<MainActivity>

    @After
    fun tearDown() = scenario.close()

    @Test
    fun `shows what everything takes, with the biggest clip first and under the remote`() {
        open()

        compose.text(R.string.storage_clips, size(6)).assertIsDisplayed()
        compose.text(R.string.storage_other, size(4_000)).assertIsDisplayed()
        compose.text(R.string.storage_free, size(994)).assertIsDisplayed()
        row("Forest").assertIsFocused().assertTextContains(size(3))
        val fromTheTop = listOf("Rain", "Sea", "Forest").sortedBy { row(it).getBoundsInRoot().top }
        assertEquals(listOf("Forest", "Sea", "Rain"), fromTheTop)
        row("Sea").assertTextContains(string(R.string.library_wallpaper))
    }

    @Test
    fun `the chosen clips go together, only after a yes, and the focus stays on the screen`() {
        open()
        row("Forest").press(Key.DirectionCenter).assertIsOn().press(Key.DirectionDown)
        row("Sea").assertIsFocused().assertIsOff().press(Key.DirectionDown)
        row("Rain").assertIsFocused().press(Key.DirectionCenter).assertIsOn()
        compose.onNodeWithText(plural(R.plurals.storage_chosen, 2)).assertIsDisplayed()
        compose.text(R.string.storage_frees, size(4)).assertIsDisplayed()

        askToDelete(2)
        compose.onNodeWithText(plural(R.plurals.delete_several_question, 2)).assertIsDisplayed()
        compose.text(R.string.delete_several_detail, size(4)).assertIsDisplayed()
        compose.press(R.string.delete_several_keep)
        assertEquals(3, clips.library.clips.size)
        row("Forest").assertIsOn()

        askToDelete(2)
        compose.press(R.string.library_delete)
        compose.waitUntil(5_000) { clips.library.clips.map { it.name } == listOf("Sea") }
        compose.waitForText(R.string.storage_free, size(998))
        compose.text(R.string.storage_choose).assertIsDisplayed()
        compose.text(R.string.storage_leave).assertIsFocused().press(Key.DirectionLeft)
        row("Sea").assertIsFocused().assertIsOff()
    }

    @Test
    fun `a clip can be left out again, and then there is nothing to delete`() {
        open()
        row("Forest").press(Key.DirectionCenter).press(Key.DirectionCenter).assertIsOff()

        compose.text(R.string.storage_choose).assertIsDisplayed()
        compose.onNodeWithText(plural(R.plurals.storage_delete, 1)).assertDoesNotExist()
        row("Forest").press(Key.DirectionRight)
        compose.text(R.string.storage_leave).assertIsFocused()
    }

    @Test
    fun `the question says when the wallpaper is among them`() {
        open()
        row("Forest").press(Key.DirectionCenter).press(Key.DirectionDown)
        row("Sea").press(Key.DirectionCenter)
        askToDelete(2)
        compose.text(R.string.delete_several_detail_playing, size(5)).assertIsDisplayed()
    }

    @Test
    fun `one clip gets the same question as on the clips screen, and an empty TV leaves a way out`() {
        open(listOf("Sea" to 2))
        row("Sea").press(Key.DirectionCenter)
        askToDelete(1)
        compose.text(R.string.delete_question, "Sea").assertIsDisplayed()
        compose.text(R.string.delete_detail_playing).assertIsDisplayed()

        compose.press(R.string.library_delete)
        compose.waitForText(R.string.storage_empty)
        compose.text(R.string.storage_leave).assertIsFocused()
    }

    @Test
    fun `clips that cannot be deleted are still there, and the screen says so`() {
        open()
        // A folder with something in it cannot be replaced by a file.
        val file = File(folder, "library.json")
        file.delete()
        File(file, "in the way").mkdirs()

        row("Forest").press(Key.DirectionCenter)
        askToDelete(1)
        compose.press(R.string.library_delete)

        compose.waitForText(R.string.library_save_failed)
        row("Forest").assertIsOn()
    }

    @Test
    fun `everything to press stays inside the overscan margin, also with many clips and long names`() {
        open((1..20).map { "Clip $it that has a very long name, longer than fits on one line" to 1 })
        row("Clip 1 ").press(Key.DirectionCenter).press(Key.DirectionRight)

        for (button in listOf(plural(R.plurals.storage_delete, 1), string(R.string.storage_leave))) {
            val bounds = compose.onNodeWithText(button).assertIsDisplayed().getBoundsInRoot()
            assertTrue("$button ends at ${bounds.right}", bounds.right <= 912.dp)
        }
        compose.onNodeWithText(plural(R.plurals.storage_delete, 1)).assertIsFocused()
    }

    @Test
    fun `when a clip did not fit it says how much is missing, and when enough is chosen`() {
        // 994 MB are free.
        open(roomFor = RoomFor("Waterfall", 996L * MB))
        compose.text(R.string.storage_did_not_fit, "Waterfall").assertIsDisplayed()
        compose.text(R.string.storage_needs, size(2)).assertIsDisplayed()
        compose.text(R.string.storage_keep).assertIsDisplayed()

        row("Rain").requestFocus()
        row("Rain").press(Key.DirectionCenter)
        compose.text(R.string.storage_not_enough, size(1)).assertIsDisplayed()
        row("Rain").press(Key.DirectionCenter).press(Key.DirectionUp)
        row("Sea").press(Key.DirectionCenter)
        compose.text(R.string.storage_enough, size(2)).assertIsDisplayed()

        askToDelete(1)
        compose.press(R.string.library_delete)
        compose.waitForText(R.string.storage_room_now)
        compose.text(R.string.storage_send_again, "Waterfall").assertIsDisplayed()
        compose.text(R.string.library_add).assertIsFocused()
    }

    @Test
    fun `it does not promise room that deleting every clip cannot make`() {
        open(roomFor = RoomFor("A film of two hours that is far too long", 1_100L * MB))
        compose.text(R.string.storage_did_not_fit, "A film of two hours tha…").assertIsDisplayed()
        compose.text(R.string.storage_never_fits, size(106)).assertIsDisplayed()
    }

    private fun open(
        sizes: List<Pair<String, Int>> = listOf("Rain" to 1, "Forest" to 3, "Sea" to 2),
        roomFor: RoomFor? = null,
    ) {
        for ((name, size) in sizes) {
            clips.add(ClipSource(name, size.toLong() * MB, ByteArray(size * MB).inputStream())) {}
        }
        clips.choose(clips.library.clips.last())
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { it.setContent { StorageScreen(clips, roomFor, onLeave = {}) } }
        compose.waitForIdle()
    }

    private fun row(name: String) = compose.onNodeWithText(name, substring = true)

    private fun SemanticsNodeInteraction.press(key: Key) = performKeyInput { pressKey(key) }

    /** From the row that the remote is on. */
    private fun askToDelete(count: Int) {
        val button = compose.onNodeWithText(plural(R.plurals.storage_delete, count))
        compose.onNode(isFocused()).press(Key.DirectionRight)
        button.assertIsFocused().press(Key.DirectionCenter)
    }

    private fun size(megabytes: Int) = Formatter.formatShortFileSize(app, megabytes.toLong() * MB)

    private fun plural(@PluralsRes id: Int, count: Int) = app.resources.getQuantityString(id, count, count)
}
