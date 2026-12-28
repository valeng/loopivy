package io.github.valeng.loopivy

import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.Playlist
import io.github.valeng.loopivy.core.edit
import io.github.valeng.loopivy.core.play
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PlaylistsScreenTest {
    @get:Rule
    val compose = createTvRule()

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private val folder = File(app.filesDir, "library")
    private val clips = Clips(app, LibraryStore.open(folder), verify = {}, onChange = {})
    private lateinit var scenario: ActivityScenario<MainActivity>
    private var left = 0

    @After
    fun tearDown() = scenario.close()

    @Test
    fun `a playlist is made and becomes the wallpaper with the remote alone`() {
        open("Sea", "Forest", "Alps")
        compose.text(R.string.playlists_about).assertIsDisplayed()
        compose.press(Key.DirectionCenter)

        row("Sea").assertIsFocused().assertIsOff()
        compose.onNodeWithText("Playlist 1").assertIsDisplayed()
        pressOn("Alps")
        compose.waitUntil(5_000) { playlist()?.clipIds?.size == 1 }
        pressOn("Sea")
        compose.waitUntil(5_000) { playlist()?.clipIds?.size == 2 }
        assertEquals(listOf("Alps", "Sea"), namesIn(playlist()!!))
        row("Alps").assertIsOn().assertTextContains("1")
        row("Sea").assertIsOn().assertTextContains("2")

        compose.press(R.string.playlist_play)
        compose.waitUntil(5_000) { clips.library.playingPlaylist == playlist() }
        compose.waitForText(R.string.library_wallpaper)
        compose.text(R.string.playlist_play).assertDoesNotExist()
        compose.text(R.string.playlist_done).assertIsFocused()

        compose.press(Key.DirectionCenter)
        row("Playlist 1").assertIsFocused()
        compose.text(R.string.library_wallpaper).assertExists()
        compose.onNodeWithText("2 clips, in order", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `taking a clip out moves the ones after it up`() {
        open("Sea", "Forest", "Alps", made = { edit(it) { this } })
        compose.press(Key.DirectionCenter)
        pressOn("Sea")

        compose.waitUntil(5_000) { playlist()!!.clipIds.size == 2 }
        row("Sea").assertIsOff().assertIsFocused()
        row("Forest").assertTextContains("1")
        row("Alps").assertTextContains("2")
    }

    @Test
    fun `the order changes and back, and the focus stays on the button`() {
        open("Sea", "Forest", made = { edit(it) { this } })
        compose.press(Key.DirectionCenter)

        compose.press(R.string.playlist_to_random)
        compose.waitUntil(5_000) { playlist()!!.isRandom }
        compose.text(R.string.playlist_hint_random).assertIsDisplayed()
        compose.text(R.string.playlist_to_order).assertIsFocused()

        compose.press(Key.DirectionCenter)
        compose.waitUntil(5_000) { !playlist()!!.isRandom }
        compose.text(R.string.playlist_hint_order).assertIsDisplayed()
    }

    @Test
    fun `a playlist gets another name, but never an empty one`() {
        open("Sea", "Forest", made = { edit(it) { this } })
        compose.press(Key.DirectionCenter)

        rename("  Winter evening ")
        compose.waitUntil(5_000) { playlist()!!.name == "Winter evening" }
        compose.onNodeWithText("Winter evening").assertIsDisplayed()

        rename("   ")
        assertEquals("Winter evening", playlist()!!.name)
    }

    @Test
    fun `a playlist goes only after a yes, and its clips stay`() {
        open("Sea", "Forest", made = { edit(it) { this } })
        compose.press(Key.DirectionCenter)
        compose.press(R.string.playlist_delete)
        compose.text(R.string.playlist_delete_question, "Evening").assertIsDisplayed()
        compose.text(R.string.delete_keep).assertIsFocused()
        compose.press(R.string.delete_keep)
        assertEquals("Evening", playlist()?.name)

        compose.press(R.string.playlist_delete)
        compose.press(R.string.library_delete)
        compose.waitUntil(5_000) { playlist() == null }
        assertEquals(2, clips.library.clips.size)
        compose.waitForText(R.string.playlists_about)
        compose.text(R.string.playlists_new).assertIsFocused()
    }

    @Test
    fun `a new playlist without clips leaves nothing behind, and names are not used twice`() {
        open("Sea", made = { edit(it.copy(name = "Playlist 1")) { this } })
        compose.press(R.string.playlists_new)
        compose.onNodeWithText("Playlist 2").assertIsDisplayed()
        compose.text(R.string.playlist_play).assertDoesNotExist()
        compose.text(R.string.playlist_delete).assertDoesNotExist()

        compose.goBack(scenario)
        assertEquals(1, clips.library.playlists.size)
        row("Playlist 1").assertIsFocused()
        assertEquals("Back leads to the list first", 0, left)
    }

    @Test
    fun `coming back from the last of many playlists finds it again`() {
        open("Sea", made = { first -> (1..20).forEach { n -> edit(first.copy(id = "$n", name = "List $n")) { this } } })
        repeat(19) { compose.press(Key.DirectionDown) }
        row("List 20").assertIsFocused()
        compose.press(Key.DirectionCenter)
        compose.goBack(scenario)
        row("List 20").assertIsFocused()
    }

    @Test
    fun `a change that cannot be saved is reported`() {
        open("Sea", made = { edit(it) { this } })
        // A folder with something in it cannot be replaced by a file.
        val file = File(folder, "library.json")
        file.delete()
        File(file, "in the way").mkdirs()

        compose.press(Key.DirectionCenter)
        compose.press(R.string.playlist_play)
        compose.waitForText(R.string.library_save_failed)
        compose.text(R.string.playlist_done).assertIsDisplayed()
        assertEquals(null, clips.library.playingPlaylist)
    }

    @Test
    fun `every button is inside the overscan margin`() {
        open("Sea", "Forest", made = { edit(it) { this } })
        compose.press(Key.DirectionCenter)
        for (random in listOf(false, true)) {
            val done = compose.text(R.string.playlist_done).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$done, random: $random", done.bottom / 2 <= 513f)
            if (!random) compose.press(R.string.playlist_to_random)
            compose.waitForIdle()
        }
    }

    @Test
    fun `all clips that take turns are the wallpaper on the clips screen`() {
        add("Sea", "Forest")
        clips.change { edit(evening()) { this } }
        clips.change { play("evening") }
        show { LibraryScreen(clips, "1.2.3", LibraryWays({}, {}, {}, { left++ }, {}, {}, {})) }

        compose.text(R.string.library_takes_turns, "Evening").assertIsDisplayed()
        compose.press(Key.DirectionRight)
        compose.onNodeWithContentDescription("Forest").assertIsFocused()
        compose.text(R.string.library_takes_turns, "Evening").assertIsDisplayed()

        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight)
        compose.press(R.string.playlists_title)
        assertEquals("the way to the playlists", 1, left)
    }

    private fun rename(name: String) {
        compose.press(R.string.playlist_rename)
        compose.onNode(hasSetTextAction()).assertIsFocused().performTextReplacement(name)
        compose.press(R.string.playlist_rename_save)
        compose.waitForIdle()
    }

    private fun evening() = Playlist("evening", "Evening", clips.library.clips.map { it.id })

    private fun playlist() = clips.library.playlists.singleOrNull()

    private fun namesIn(playlist: Playlist) =
        playlist.clipIds.map { id -> clips.library.clips.single { it.id == id }.name }

    private fun row(name: String) = compose.onNode(hasText(name) and !hasSetTextAction())

    private fun pressOn(name: String) {
        row(name).requestFocus()
        row(name).assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
    }

    private fun add(vararg names: String) =
        names.forEach { clips.add(ClipSource(it, 1, byteArrayOf(1).inputStream())) {} }

    private fun open(vararg names: String, made: LibraryStore.(Playlist) -> Unit = {}) {
        add(*names)
        clips.change { made(evening()) }
        show { PlaylistsScreen(clips) { left++ } }
    }

    private fun show(screen: @Composable () -> Unit) {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { it.setContent { screen() } }
        compose.waitForIdle()
    }
}
