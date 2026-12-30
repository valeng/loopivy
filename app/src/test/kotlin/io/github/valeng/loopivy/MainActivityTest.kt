package io.github.valeng.loopivy

import android.app.Application
import android.graphics.Color
import androidx.activity.compose.setContent
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.choose
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.util.DataSource

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class MainActivityTest {
    @get:Rule
    val compose = createTvRule()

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
            app.installProjectivy()
            scenario.moveToState(Lifecycle.State.RESUMED)

            compose.onNodeWithText(app.getString(R.string.setup_install_projectivy)).assertDoesNotExist()
            compose.onNodeWithText(app.getString(R.string.setup_choose_loopivy)).assertIsDisplayed()
        }
    }

    @Test
    fun `the first start leads from the setup to the clips, and the next start goes straight there`() {
        app.installProjectivy()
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
        app.installProjectivy()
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
    fun `the storage screen opens from the clips, and both ways lead back`() {
        app.installProjectivy()
        val sea = ClipSource("Sea", 1, byteArrayOf(1).inputStream())
        LibraryStore.open(File(app.filesDir, "library")).import(sea, {}, {})
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.press(R.string.setup_done)
            openStorage()
            compose.press(R.string.storage_leave)
            compose.text(R.string.library_title).assertIsDisplayed()

            openStorage()
            compose.text(R.string.storage_choose).assertIsDisplayed()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.text(R.string.library_title).assertIsDisplayed()
        }
    }

    /** The button that opened the screen goes away with its focus, and Android then gives that to anything it finds. */
    @Test
    fun `in the storage screen the remote goes from a chosen clip to the button that deletes it`() {
        app.installProjectivy()
        val sea = ClipSource("Sea", 1, byteArrayOf(1).inputStream())
        LibraryStore.open(File(app.filesDir, "library")).import(sea, {}, {})
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.press(R.string.setup_done)
            openStorage()
            compose.onNode(isFocused()).assertTextContains("Sea")
                .performKeyInput { pressKey(Key.DirectionCenter) }
                .performKeyInput { pressKey(Key.DirectionRight) }
            compose.onNodeWithText(app.resources.getQuantityString(R.plurals.storage_delete, 1, 1)).assertIsFocused()
        }
    }

    /** Android gives the focus away by itself at the start. When it went to a row above, the clips scrolled there. */
    @Test
    fun `starts with the wallpaper in sight, also in the last row, and down leads to the buttons`() {
        openWithWallpaperInLastRow().use { scenario ->
            assertLastRowIsReady()

            // Android has ended Loopivy, with the remote on a clip further up before it went to the buttons.
            repeat(2) { compose.press(Key.DirectionUp) }
            compose.text(R.string.library_add_clip).requestFocus()
            scenario.recreate()
            assertLastRowIsReady()
        }
    }

    @Test
    fun `comes back from another screen with the wallpaper in sight, also in the last row`() {
        openWithWallpaperInLastRow().use { scenario ->
            for ((place, button) in mapOf(1 to R.string.playlists_title, 5 to R.string.library_setup)) {
                openScreen(place, button)
                compose.text(R.string.library_add_clip).assertDoesNotExist()
                compose.goBack(scenario)
                assertLastRowIsReady()
            }
        }
    }

    /** Making them takes a TV a while. A picture that is made again has another colour here. */
    @Test
    fun `the pictures of the clips are still there after another screen`() {
        app.installProjectivy()
        val store = LibraryStore.open(File(app.filesDir, "library"))
        val sea = store.import(ClipSource("Sea", 1, byteArrayOf(1).inputStream()), {}, {})
        val video = DataSource.toDataSource(store.fileOf(sea).path)
        addPicture(video, Color.GREEN)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.press(R.string.setup_done)
            val tile = compose.onNodeWithContentDescription("Sea")
            compose.waitUntil(5_000) { scenario.colorOf(tile) == Color.GREEN }

            addPicture(video, Color.RED)
            for ((place, button) in mapOf(1 to R.string.playlists_title, 5 to R.string.library_setup)) {
                openScreen(place, button)
                compose.goBack(scenario)
                assertEquals(app.getString(button), Color.GREEN, scenario.colorOf(tile))
            }
        }
    }

    private fun openWithWallpaperInLastRow(): ActivityScenario<MainActivity> {
        app.installProjectivy()
        val store = LibraryStore.open(File(app.filesDir, "library"))
        val clips = (1..14).map { store.import(ClipSource("Clip $it", 1, byteArrayOf(1).inputStream()), {}, {}) }
        store.choose(clips[11].id)
        ActivityScenario.launch(MainActivity::class.java).use { compose.press(R.string.setup_done) }
        return ActivityScenario.launch(MainActivity::class.java)
    }

    /** Also there and back again with the remote. */
    private fun assertLastRowIsReady() {
        val wallpaper = compose.onNodeWithContentDescription("Clip 12").assertIsFocused().getUnclippedBoundsInRoot()
        val buttons = compose.text(R.string.library_add_clip).getUnclippedBoundsInRoot()
        assertTrue("$wallpaper is above $buttons", wallpaper.bottom < buttons.top)
        compose.press(Key.DirectionDown)
        compose.text(R.string.library_add_clip).assertIsFocused()
        compose.press(Key.DirectionUp)
        compose.onNodeWithContentDescription("Clip 12").assertIsFocused()
    }

    @Test
    fun `opening Loopivy repairs the clips that are already here`() {
        val store = LibraryStore.open(File(app.filesDir, "library"))
        val sea = store.import(ClipSource("Sea", 1, byteArrayOf(1).inputStream()), {}, {})
        val repaired = CopyOnWriteArrayList<File>()
        val updates = (app as LoopivyApp).updates
        val clips = Clips(app, store, repair = { repaired += it; false }, onChange = {})
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity {
                it.setContent { LoopivyScreens(emptyList(), setupSeen = true, {}, { clips }, {}, updates) }
            }

            compose.waitUntil { repaired.isNotEmpty() }
            assertEquals(listOf(store.fileOf(sea)), repaired)
        }
    }

    @Test
    fun `a library that cannot be read is explained and left alone`() {
        for ((text, content, button) in listOf(
            Triple(R.string.library_newer, """{"formatVersion":99}""", R.string.library_update),
            Triple(R.string.library_damaged, "nonsense", R.string.close),
        )) {
            app.installProjectivy()
            val file = File(app.filesDir, "library/library.json").apply { parentFile!!.mkdirs() }
            file.writeText(content)
            ActivityScenario.launch(MainActivity::class.java).use {
                if (compose.hasText(R.string.setup_done)) compose.press(R.string.setup_done)
                compose.text(text).assertIsDisplayed()
                compose.text(button).assertIsFocused()
                compose.text(R.string.close).assertIsDisplayed()
            }
            assertEquals(content, file.readText())
        }
    }

    private fun openStorage() = openScreen(4, R.string.storage_title)

    /** With the arrows, because a jump into the row of buttons lands on the first one. */
    private fun openScreen(place: Int, @StringRes button: Int) {
        compose.text(R.string.library_add_clip).requestFocus()
        repeat(place) { compose.press(Key.DirectionRight) }
        compose.text(button).assertIsFocused()
        compose.press(Key.DirectionCenter)
    }
}
