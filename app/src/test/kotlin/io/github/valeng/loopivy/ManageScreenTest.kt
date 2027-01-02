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
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.core.link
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
private val LAKE = Place.OnDrive("1A2B-3C4D", "Lake.mp4")

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ManageScreenTest {
    @get:Rule
    val compose = createTvRule()

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private val folder = File(app.filesDir, "library")
    private val used get() = clips.library.storedClips.sumOf { it.sizeBytes }
    private val store = LibraryStore.open(folder, freeBytes = { 1_000L * MB - used }, totalBytes = { 5_000L * MB })
    private var drives = Drives(emptyList())
    private val clips: Clips = Clips(
        app,
        store,
        verify = {},
        onChange = {},
        elsewhere = Elsewhere({ drives }, OwnFolders(app)) {},
    )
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
        assertEquals(listOf("Forest", "Sea", "Rain"), fromTheTop("Rain", "Sea", "Forest"))
        row("Sea").assertTextContains(string(R.string.library_wallpaper))
    }

    @Test
    fun `clips whose videos are somewhere else are in the list too, and say where`() {
        clips.change { link("Lake", 900L * MB, LAKE) }
        clips.change { link("Trip", 5L * MB, Place.OnPhone("phone-1", "trip")) }
        open()

        compose.text(R.string.storage_clips, size(6)).assertIsDisplayed()
        row("Forest").assertIsFocused()
        row("Lake").assertTextContains(string(R.string.manage_on_drive))
        row("Trip").assertTextContains(string(R.string.manage_on_phone))
        tick("Lake")
        compose.onNodeWithText(plural(R.plurals.manage_frees_nothing, 1)).assertIsDisplayed()
        tick("Trip")
        compose.onNodeWithText(plural(R.plurals.manage_frees_nothing, 2)).assertIsDisplayed()
        tick("Trip")

        tick("Forest")
        compose.text(R.string.storage_frees, size(3)).assertIsDisplayed()
        askToDelete(2)
        compose.text(R.string.delete_several_mixed, size(3)).assertIsDisplayed()
        compose.press(R.string.delete_several_keep)

        tick("Forest")
        tick("Trip")
        askToDelete(2)
        compose.text(R.string.delete_several_elsewhere).assertIsDisplayed()
        compose.press(R.string.library_delete)
        compose.waitUntil(5_000) { clips.library.clips == clips.library.storedClips }
        assertEquals(3, clips.library.clips.size)
    }

    /** As in "Your clips": the chosen one waits for its drive, and another one plays (the owner's TV, 2026-12-31). */
    @Test
    fun `the clip that plays instead of one that is away is marked`() {
        clips.change { link("Lake", 900L * MB, LAKE) }
        open(listOf("Rain" to 1))
        clips.choose(clips.library.clips.first { it.name == "Lake" })
        clips.look()
        compose.waitUntil(5_000) { clips.elsewhere.away.isNotEmpty() }
        compose.waitForIdle()
        row("Rain").assertTextContains(string(R.string.library_wallpaper))
    }

    @Test
    fun `the order goes by place too, when there are several`() {
        clips.change { link("Alps", 1L * MB, Place.OnPhone("phone-1", "alps")) }
        clips.change { link("Lake", 900L * MB, LAKE) }
        open()
        row("Forest").press(Key.DirectionUp)
        compose.text(R.string.manage_by_name).assertIsFocused().press(Key.DirectionCenter)
        compose.text(R.string.manage_by_place).assertIsFocused().press(Key.DirectionCenter)
        assertEquals(listOf("Rain", "Sea", "Lake", "Alps"), fromTheTop("Alps", "Lake", "Rain", "Sea"))
        compose.text(R.string.manage_by_size).assertIsFocused()
    }

    @Test
    fun `all clips can be chosen with one press, and left again`() {
        open()
        row("Forest").press(Key.DirectionRight)
        compose.text(R.string.storage_leave).assertIsFocused().press(Key.DirectionUp)
        compose.text(R.string.manage_choose_all).assertIsFocused().press(Key.DirectionCenter)
        compose.onNodeWithText(plural(R.plurals.storage_chosen, 3)).assertIsDisplayed()
        compose.text(R.string.manage_choose_none).assertIsFocused().press(Key.DirectionCenter)
        compose.text(R.string.storage_choose).assertIsDisplayed()
        assertEquals(3, clips.library.clips.size)
    }

    @Test
    fun `it opens on the clip that the remote was on`() {
        open(start = "Rain")
        row("Rain").assertIsFocused()
    }

    /** What stays somewhere else makes no room. */
    @Test
    fun `when a clip did not fit, only what takes storage is in the list`() {
        clips.change { link("Lake", 900L * MB, LAKE) }
        open(roomFor = RoomFor("Film", 1_100L * MB))
        row("Lake").assertDoesNotExist()
        row("Forest").assertIsFocused()
    }

    @Test
    fun `the remote reaches the order, which goes by name and back by size`() {
        open(listOf("Sea" to 2, "rain" to 1, "Forest" to 3))
        row("Forest").press(Key.DirectionUp)
        compose.text(R.string.manage_by_name).assertIsFocused().press(Key.DirectionCenter)
        assertEquals(listOf("Forest", "rain", "Sea"), fromTheTop("Sea", "rain", "Forest"))

        compose.text(R.string.manage_by_size).assertIsFocused().press(Key.DirectionCenter)
        assertEquals(listOf("Forest", "Sea", "rain"), fromTheTop("Sea", "rain", "Forest"))
        compose.text(R.string.manage_by_name).assertIsFocused().press(Key.DirectionDown)
        compose.text(R.string.storage_leave).assertIsFocused()
    }

    @Test
    fun `another order shows from its start, and what is chosen stays chosen`() {
        open((10..30).map { "Clip $it" to 1 } + ("Zebra" to 2))
        row("Zebra").press(Key.DirectionCenter)
        repeat(15) { compose.press(Key.DirectionDown) }

        compose.press(R.string.manage_by_name)
        compose.press(Key.DirectionLeft)
        row("Clip 10").assertIsDisplayed().assertIsFocused().assertIsOff()
        compose.onNodeWithText(plural(R.plurals.storage_chosen, 1)).assertIsDisplayed()
        compose.press(R.string.manage_by_size)
        row("Zebra").assertIsDisplayed().assertIsOn()
    }

    /** From the clips screen it always opens on a clip (the owner's TV, 2027-01-02). */
    @Test
    fun `another order shows from its start, also when the screen opened on a clip further down`() {
        open((10..30).map { "Clip $it" to 1 } + ("Zebra" to 2), start = "Clip 30")
        row("Clip 30").assertIsFocused()

        compose.press(R.string.manage_by_name)
        row("Clip 10").assertIsDisplayed()
        compose.press(R.string.manage_by_size)
        row("Zebra").assertIsDisplayed()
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
        val texts = string(R.string.delete_several_wallpaper) + " " + string(R.string.delete_several_detail, size(5))
        compose.onNodeWithText(texts).assertIsDisplayed()
    }

    @Test
    fun `the question says when versions that Loopivy made on a drive go too, but not while the drive is away`() {
        val stick = File(app.cacheDir, "1A2B-3C4D").apply { mkdirs() }
        clips.change { link("Lake", 5, LAKE) }
        clips.change { link("Trip", 5, Place.OnDrive(stick.name, "Android/data/${app.packageName}/files/1.mp4")) }
        drives = Drives(listOf(Drive("KINGSTON", stick)))
        open(listOf("Sea" to 2))
        tick("Lake")
        tick("Trip")
        askToDelete(2)
        val elsewhere = string(R.string.delete_several_elsewhere)
        compose.onNodeWithText(elsewhere + " " + string(R.string.delete_several_own)).assertIsDisplayed()
        compose.press(R.string.delete_several_keep)

        drives = Drives(emptyList())
        clips.look()
        compose.waitUntil(5_000) { clips.elsewhere.away.size == 2 }
        askToDelete(2)
        compose.text(R.string.delete_several_elsewhere).assertIsDisplayed()
    }

    @Test
    fun `one clip gets the same question as on the clips screen, and an empty TV leaves a way out`() {
        open(listOf("Sea" to 2))
        compose.text(R.string.manage_by_name).assertDoesNotExist()
        row("Sea").press(Key.DirectionCenter)
        askToDelete(1)
        compose.text(R.string.delete_question, "Sea").assertIsDisplayed()
        compose.onNodeWithText(aboutWallpaper(R.string.delete_detail)).assertIsDisplayed()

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

        val buttons = listOf(R.string.manage_by_name, R.string.manage_choose_all, R.string.storage_leave).map(::string)
        for (button in buttons + plural(R.plurals.storage_delete, 1)) {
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
        compose.text(R.string.go_back).assertIsFocused()
    }

    @Test
    fun `it does not promise room that deleting every clip cannot make`() {
        open(roomFor = RoomFor("A film of two hours that is far too long", 1_100L * MB))
        compose.text(R.string.storage_did_not_fit, "A film of tw…ar too long").assertIsDisplayed()
        compose.text(R.string.storage_never_fits, size(106)).assertIsDisplayed()
    }

    private fun open(
        sizes: List<Pair<String, Int>> = listOf("Rain" to 1, "Forest" to 3, "Sea" to 2),
        roomFor: RoomFor? = null,
        start: String? = null,
    ) {
        for ((name, size) in sizes) {
            clips.add(ClipSource(name, size.toLong() * MB, ByteArray(size * MB).inputStream())) {}
        }
        clips.choose(clips.library.clips.last())
        val id = clips.library.clips.find { it.name == start }?.id
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { it.setContent { ManageScreen(clips, roomFor, id, onLeave = {}) } }
        compose.waitForIdle()
    }

    private fun fromTheTop(vararg names: String) = names.sortedBy { row(it).getBoundsInRoot().top }

    private fun row(name: String) = compose.onNodeWithText(name, substring = true)

    /** Or leaves it, when it was chosen. */
    private fun tick(name: String) {
        row(name).requestFocus()
        row(name).press(Key.DirectionCenter)
    }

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
