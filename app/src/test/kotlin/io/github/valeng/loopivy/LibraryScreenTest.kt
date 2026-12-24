package io.github.valeng.loopivy

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.input.key.Key
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.LibraryStore
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class LibraryScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private val folder = File(app.filesDir, "library")
    private val clips = Clips(app, LibraryStore.open(folder), verify = {}, onChange = {})
    private lateinit var scenario: ActivityScenario<MainActivity>

    @After
    fun tearDown() = scenario.close()

    @Test
    fun `opens on the wallpaper, also when it is far down the row`() {
        val names = (1..30).map { "Clip $it" }
        open(names, wallpaper = "Clip 25")

        tile("Clip 25").assertIsDisplayed().assertIsFocused()
        compose.onNodeWithText("Clip 25").assertIsDisplayed()
        compose.text(R.string.library_wallpaper).assertIsDisplayed()
    }

    @Test
    fun `OK on a clip makes it the wallpaper`() {
        open()
        tile("Sea").assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        tile("Forest").assertIsFocused()
        compose.onNodeWithText("Forest").assertIsDisplayed()
        compose.text(R.string.library_hint).assertIsDisplayed()

        tile("Forest").performKeyInput { pressKey(Key.DirectionCenter) }

        compose.waitUntil(5_000) { clips.library.chosenClip?.name == "Forest" }
        compose.text(R.string.library_wallpaper).assertIsDisplayed()
        compose.text(R.string.library_hint).assertDoesNotExist()
    }

    @Test
    fun `the way down to the buttons and back up does not lose the clip`() {
        open(listOf("Sea", "Forest", "Dunes", "City", "Rain"), wallpaper = "City")
        tile("City").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        compose.text(R.string.library_add).assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        compose.text(R.string.library_delete).assertIsFocused()
        compose.onNodeWithText("City").assertIsDisplayed()

        compose.text(R.string.library_delete).performKeyInput { pressKey(Key.DirectionUp) }
        tile("City").assertIsFocused()
    }

    @Test
    fun `a clip goes only after a yes, and the focus stays on the screen`() {
        open()
        askToDelete("Forest")
        compose.text(R.string.delete_question, "Forest").assertIsDisplayed()
        compose.text(R.string.delete_keep).assertIsFocused()
        compose.press(R.string.delete_keep)
        compose.text(R.string.delete_question, "Forest").assertDoesNotExist()
        assertEquals(2, clips.library.clips.size)

        askToDelete("Forest")
        sayYes()

        compose.waitUntil(5_000) { clips.library.clips.size == 1 }
        tile("Forest").assertDoesNotExist()
        compose.onNodeWithText("Sea").assertIsDisplayed()
        compose.text(R.string.library_add).assertIsFocused()
    }

    @Test
    fun `deleting the wallpaper says so first`() {
        open()
        askToDelete("Sea")
        compose.text(R.string.delete_detail_playing).assertIsDisplayed()
    }

    @Test
    fun `after the last clip the screen says how to add one`() {
        open(listOf("Sea"))
        askToDelete("Sea")
        sayYes()

        compose.waitForText(R.string.library_empty)
        compose.text(R.string.library_delete).assertDoesNotExist()
        compose.text(R.string.library_add).assertIsFocused()
    }

    @Test
    fun `a change that cannot be saved is reported and undone`() {
        open()
        // A folder with something in it cannot be replaced by a file.
        val file = File(folder, "library.json")
        file.delete()
        File(file, "in the way").mkdirs()

        tile("Forest").requestFocus()
        tile("Forest").performKeyInput { pressKey(Key.DirectionCenter) }

        compose.waitForText(R.string.library_save_failed)
        assertEquals("Sea", clips.library.chosenClip?.name)
    }

    private fun open(names: List<String> = listOf("Sea", "Forest"), wallpaper: String = names.first()) {
        for (name in names) clips.add(ClipSource(name, 1, byteArrayOf(1).inputStream())) {}
        clips.choose(clips.library.clips.first { it.name == wallpaper })
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { it.setContent { LibraryScreen(clips, onAdd = {}, onSetup = {}) } }
        compose.waitForIdle()
    }

    private fun tile(name: String) = compose.onNodeWithContentDescription(name)

    /** With the arrows, because a jump into the row of buttons lands on the first one. */
    private fun askToDelete(name: String) {
        tile(name).requestFocus()
        tile(name).performKeyInput { pressKey(Key.DirectionDown) }
        compose.text(R.string.library_add).performKeyInput { pressKey(Key.DirectionRight) }
        compose.press(R.string.library_delete)
    }

    /** The button in the question. The one behind it has the same word. */
    private fun sayYes() {
        val yes = compose.onAllNodesWithText(string(R.string.library_delete)).onLast()
        yes.requestFocus()
        yes.performKeyInput { pressKey(Key.DirectionCenter) }
    }
}
