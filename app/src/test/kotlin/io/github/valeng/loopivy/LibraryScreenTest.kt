package io.github.valeng.loopivy

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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
import org.junit.Before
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

    @Before
    fun setUp() {
        for (name in listOf("Sea", "Forest")) clips.add(ClipSource(name, 1, byteArrayOf(1).inputStream())) {}
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { it.setContent { LibraryScreen(clips, onAdd = {}, onSetup = {}) } }
    }

    @After
    fun tearDown() = scenario.close()

    @Test
    fun `OK on a clip makes it the wallpaper`() {
        compose.text(R.string.library_add).assertIsFocused()

        compose.onNodeWithText("Forest").requestFocus()
        compose.onNodeWithText("Forest").performKeyInput { pressKey(Key.DirectionCenter) }

        compose.waitUntil(5_000) { clips.library.chosenClip?.name == "Forest" }
        compose.onNodeWithText(string(R.string.library_playing, "1 B"), substring = true).assertIsDisplayed()
    }

    @Test
    fun `a clip goes only after a yes, and the focus stays on the screen`() {
        askToDelete(row = 1)
        compose.text(R.string.delete_question, "Forest").assertIsDisplayed()
        compose.text(R.string.delete_keep).assertIsFocused()
        compose.press(R.string.delete_keep)
        compose.text(R.string.delete_question, "Forest").assertDoesNotExist()
        assertEquals(2, clips.library.clips.size)

        askToDelete(row = 1)
        // The last one is the answer; the others are in the list behind it.
        val yes = compose.onAllNodesWithText(string(R.string.library_delete)).let { it[2] }
        yes.requestFocus()
        yes.performKeyInput { pressKey(Key.DirectionCenter) }

        compose.waitUntil(5_000) { clips.library.clips.size == 1 }
        compose.onAllNodesWithText("Forest").assertCountEquals(0)
        compose.text(R.string.library_add).assertIsFocused()
    }

    @Test
    fun `deleting the wallpaper says so first`() {
        askToDelete(row = 0)
        compose.text(R.string.delete_detail_playing).assertIsDisplayed()
    }

    @Test
    fun `a change that cannot be saved is reported and undone`() {
        // A folder with something in it cannot be replaced by a file.
        val file = File(folder, "library.json")
        file.delete()
        File(file, "in the way").mkdirs()

        compose.onNodeWithText("Forest").requestFocus()
        compose.onNodeWithText("Forest").performKeyInput { pressKey(Key.DirectionCenter) }

        compose.waitForText(R.string.library_save_failed)
        assertEquals("Sea", clips.library.chosenClip?.name)
    }

    private fun askToDelete(row: Int) {
        val button = compose.onAllNodesWithText(string(R.string.library_delete))[row]
        button.requestFocus()
        button.performKeyInput { pressKey(Key.DirectionCenter) }
    }
}
