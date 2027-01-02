package io.github.valeng.loopivy

import android.media.MediaDataSource
import android.view.View.MeasureSpec
import android.view.ViewGroup.LayoutParams
import androidx.activity.ComponentDialog
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.core.link
import io.github.valeng.loopivy.media.PictureSize
import io.github.valeng.loopivy.media.Stream
import io.github.valeng.loopivy.phonelink.PhoneServer
import io.github.valeng.loopivy.phonelink.SealKey
import io.github.valeng.loopivy.phonelink.TestShelf
import io.github.valeng.loopivy.shares.TemporaryCopies
import java.io.File
import java.net.InetSocketAddress
import java.util.Collections
import java.util.concurrent.CountDownLatch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class LibraryScreenTest {
    @get:Rule
    val compose = createTvRule()

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private val folder = File(app.filesDir, "library")
    private var free = 300_000_000L
    private var drives = Drives(emptyList())
    private var far: FarVideos? = null
    private val clips by lazy {
        Clips(
            app,
            LibraryStore.open(folder, freeBytes = { free }),
            verify = {},
            elsewhere = Elsewhere({ drives }, OwnFolders(app), far) {},
            onChange = {},
        )
    }
    private var pictures = ClipPictures { clip, size -> clips.pictureOf(clip, size) }
    private lateinit var scenario: ActivityScenario<MainActivity>

    @After
    fun tearDown() = scenario.close()

    @Test
    fun `opens on the wallpaper, also when it is far down`() {
        val names = (1..30).map { "Clip $it" }
        open(names, wallpaper = "Clip 25")

        tile("Clip 25").assertIsDisplayed().assertIsFocused()
        compose.onNodeWithText("Clip 25").assertIsDisplayed()
        compose.text(R.string.library_wallpaper).assertIsDisplayed()
    }

    /** One can take a TV a second, and those on a phone come over the Wi-Fi. */
    @Test
    fun `the pictures in sight are made before the others`() {
        val made = Collections.synchronizedList(mutableListOf<String>())
        val screenIsThere = CountDownLatch(1)
        pictures = ClipPictures { clip, size ->
            if (size == PictureSize.SMALL) made += clip.name
            screenIsThere.await()
            null
        }
        open((1..30).map { "Clip $it" }, wallpaper = "Clip 25")
        screenIsThere.countDown()

        compose.waitUntil(5_000) { made.size == 30 }
        val inSight = (21..30).map { "Clip $it" }
        // One picture can be on its way before the clips are on the screen.
        assertEquals("$made", emptyList<String>(), inSight - made.take(inSight.size + 1).toSet())
    }

    /** Android ends Loopivy in the background when it needs the memory, and an update ends it too. */
    @Test
    fun `opens on the wallpaper also after Android has ended Loopivy`() {
        open((1..17).map { "Clip $it" })
        clips.choose(clips.library.clips.last())
        scenario.recreate()
        show()

        tile("Clip 17").assertIsFocused()
        assertTrue("it is in sight as a whole", placeOf("Clip 17").bottom < placeOfButtons())
        compose.press(Key.DirectionDown)
        compose.text(R.string.library_add_clip).assertIsFocused()
    }

    @Test
    fun `a clip on a drive says so, and a clip on the TV steps in while the drive is away`() {
        val stick = File(app.cacheDir, "1A2B-3C4D").apply { mkdirs() }
        File(stick, "Lake.mp4").writeText("video")
        drives = Drives(listOf(Drive("KINGSTON", stick)))
        clips.change { link("Lake", 5, Place.OnDrive(stick.name, "Lake.mp4")) }
        open(wallpaper = "Lake")
        compose.text(R.string.library_on_drive).assertIsDisplayed()
        compose.text(R.string.library_wallpaper).assertIsDisplayed()

        drives = Drives(emptyList())
        clips.look()
        compose.waitForText(R.string.library_away_wallpaper)
        compose.press(Key.DirectionRight)
        tile("Sea").assertIsFocused()
        compose.text(R.string.library_wallpaper).assertIsDisplayed()

        clips.choose(clips.library.clips.last())
        compose.press(Key.DirectionLeft)
        compose.text(R.string.library_away).assertIsDisplayed()
    }

    @Test
    fun `before a clip on a drive is deleted, the question says that its video stays there`() {
        clips.change { link("Lake", 5, Place.OnDrive("1A2B-3C4D", "Lake.mp4")) }
        open(wallpaper = "Sea")
        askToDelete("Lake")
        compose.text(R.string.delete_detail_drive).assertIsDisplayed()

        leaveQuestion()
        clips.choose(clips.library.clips.first())
        askToDelete("Lake")
        compose.onNodeWithText(aboutWallpaper(R.string.delete_detail_drive)).assertIsDisplayed()
    }

    @Test
    fun `a version that Loopivy made on a drive goes with its clip, and the question says so`() {
        val stick = File(app.cacheDir, "1A2B-3C4D").apply { mkdirs() }
        drives = Drives(listOf(Drive("KINGSTON", stick)))
        val own = "Android/data/${app.packageName}/files/1.mp4"
        clips.change { link("Lake", 5, Place.OnDrive(stick.name, own)) }
        open(wallpaper = "Sea")
        askToDelete("Lake")
        compose.text(R.string.delete_detail_own).assertIsDisplayed()

        leaveQuestion()
        drives = Drives(emptyList())
        clips.look()
        tile("Lake").requestFocus()
        compose.waitForText(R.string.library_away)
        askToDelete("Lake")
        compose.text(R.string.delete_detail_own_away).assertIsDisplayed()
    }

    @Test
    fun `a clip on a computer says which one, and that its video stays there`() {
        clips.change { link("Lake", 5, Place.OnComputer(NAS, "Films/Lake.mp4")) }
        open(wallpaper = "Lake")
        clips.look()
        compose.waitForText(R.string.library_computer_away_wallpaper, NAS)
        askToDelete("Lake")
        compose.onNodeWithText(aboutWallpaper(R.string.delete_detail_computer)).assertIsDisplayed()

        leaveQuestion()
        clips.choose(clips.library.clips.last())
        tile("Lake").requestFocus()
        compose.waitForText(R.string.library_computer_away, NAS)
        askToDelete("Lake")
        compose.text(R.string.delete_detail_computer).assertIsDisplayed()
    }

    @Test
    fun `a wallpaper that the Wi-Fi is too slow for says so`() {
        val key = SealKey.random()
        PhoneServer(key, TestShelf(mapOf("waves" to ByteArray(9)))) {}.use { server ->
            val at = InetSocketAddress("127.0.0.1", server.port)
            val phone = LoopPhone("the.phone.app", app.getSharedPreferences("loop-phone", 0), { at })
            phone.link(key, at.hostString)
            val needed = { video: MediaDataSource -> Stream(video.size, 70_000_000) }
            val source = FarSource(app.computers, {}, phone = phone, findStream = needed, measure = { 50_000_000 })
            val copies = TemporaryCopies(File(app.cacheDir, "copies")) { 0 }
            far = FarVideos(source, copies, { _, _ -> error("Nobody plays it here") })
            clips.change { link("Waves", 9, Place.OnPhone("phone-1", "waves")) }
            open(wallpaper = "Waves")
            clips.askNetwork()
            compose.waitForText(R.string.library_phone_slow)

            clips.choose(clips.library.clips.last())
            tile("Waves").requestFocus()
            compose.waitForText(R.string.library_hint)
        }
    }

    @Test
    fun `two rows of five clips are in sight, and the others come up with the remote`() {
        open((1..17).map { "Clip $it" })
        val top = placeOf("Clip 1").top
        val second = placeOf("Clip 6").top
        val buttons = compose.text(R.string.library_add_clip).getUnclippedBoundsInRoot().top
        assertEquals("five in a row", List(5) { top }, (1..5).map { placeOf("Clip $it").top })
        assertEquals(List(5) { second }, (6..10).map { placeOf("Clip $it").top })
        assertEquals(48f to 912f, placeOf("Clip 1").left.value to placeOf("Clip 5").right.value)
        assertTrue("a second row above the buttons", second > top && placeOf("Clip 10").bottom < buttons)

        compose.press(Key.DirectionRight)
        for (name in listOf("Clip 7", "Clip 12", "Clip 17")) {
            compose.press(Key.DirectionDown)
            tile(name).assertIsFocused()
            assertEquals(name, second.value, placeOf(name).top.value, 1f)
        }
        assertEquals("the row before it stays in sight", top.value, placeOf("Clip 12").top.value, 1f)

        for (name in listOf("Clip 12", "Clip 7", "Clip 2")) {
            compose.press(Key.DirectionUp)
            tile(name).assertIsFocused()
            assertEquals(name, top.value, placeOf(name).top.value, 1f)
        }
    }

    @Test
    fun `a row that is not full can be reached from every column, and then come the buttons`() {
        open((1..7).map { "Clip $it" }, wallpaper = "Clip 5")
        compose.press(Key.DirectionDown)
        tile("Clip 7").assertIsFocused()
        compose.press(Key.DirectionRight)
        tile("Clip 7").assertIsFocused()

        compose.press(Key.DirectionDown)
        compose.text(R.string.library_add_clip).assertIsFocused()
        compose.press(Key.DirectionUp)
        tile("Clip 7").assertIsFocused()
    }

    @Test
    fun `a single row leaves the rest of the screen to the picture`() {
        open((1..5).map { "Clip $it" })
        val buttons = compose.text(R.string.library_add_clip).getUnclippedBoundsInRoot().top
        assertTrue("${placeOf("Clip 1")}", placeOf("Clip 1").bottom > buttons - 40.dp)
    }

    @Test
    fun `clips whose names differ only at the end can be told apart, also before one is deleted`() {
        val part = "Big Buck Bunny 60fps 4K - Official Blender Foundation Short Film 0:59–1:10"
        open(listOf(part, "Sea"))
        compose.onNodeWithText(part).assertShowsAll()

        askToDelete(part)
        compose.text(R.string.delete_question, part).assertShowsAll()
    }

    private fun SemanticsNodeInteraction.assertShowsAll() {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { read -> assertTrue(read(layouts)) }
        assertFalse("cut off", layouts.single().hasVisualOverflow)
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
        compose.text(R.string.library_add_clip).assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        compose.text(R.string.playlists_title).assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        compose.text(R.string.schedules_title).assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        compose.text(R.string.manage_title).assertIsFocused()
        compose.onNodeWithText("City").assertIsDisplayed()

        compose.text(R.string.manage_title).performKeyInput { pressKey(Key.DirectionUp) }
        tile("City").assertIsFocused()
    }

    @Test
    fun `a clip goes only after a yes, and the focus stays on the screen`() {
        open()
        askToDelete("Forest")
        compose.text(R.string.delete_question, "Forest").assertIsDisplayed()
        compose.text(R.string.delete_keep).assertIsFocused()
        leaveQuestion()
        compose.text(R.string.delete_question, "Forest").assertDoesNotExist()
        assertEquals(2, clips.library.clips.size)

        askToDelete("Forest")
        sayYes()

        compose.waitUntil(5_000) { clips.library.clips.size == 1 }
        compose.text(R.string.storage_leave).assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        tile("Forest").assertDoesNotExist()
        tile("Sea").assertIsFocused()
    }

    /** The button under the clips could only be reached from the last row (the owner, 2026-12-31). */
    @Test
    fun `a clip in the middle rows can be deleted too`() {
        open((1..20).map { "Clip $it" })
        openManage("Clip 8")
        repeat(10) { compose.press(Key.DirectionUp) }
        compose.onNodeWithText("Clip 8").assertIsFocused()
        deleteFocused()
        compose.text(R.string.delete_question, "Clip 8").assertIsDisplayed()
        sayYes()

        compose.waitUntil(5_000) { clips.library.clips.none { it.name == "Clip 8" } }
        assertEquals(19, clips.library.clips.size)
    }

    @Test
    fun `adding a clip asks where it is, and Back leaves everything as it was`() {
        open()
        compose.press(R.string.library_add_clip)
        compose.text(R.string.library_add).assertIsFocused()
        compose.text(R.string.library_add_drive).assertIsDisplayed()

        scenario.onActivity {
            (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed()
        }
        compose.waitForIdle()
        compose.text(R.string.library_add_from).assertDoesNotExist()
        compose.text(R.string.library_add_clip).assertIsFocused()
    }

    @Test
    fun `deleting the wallpaper says so first`() {
        open()
        askToDelete("Sea")
        compose.onNodeWithText(aboutWallpaper(R.string.delete_detail)).assertIsDisplayed()
    }

    /** Android gives a window that wraps its content 440 dp on a TV. The tests leave that out, so it is done here. */
    @Test
    fun `the question is wide enough to read, also about a long name`() {
        val name = "RDT_20250526_104101_" + "a name that goes on and on ".repeat(8)
        open(listOf(name))
        askToDelete(name)
        compose.text(R.string.delete_keep).assertIsFocused()

        val dp = app.resources.displayMetrics.density
        val window = ShadowDialog.getLatestDialog().window!!
        val width = if (window.attributes.width == LayoutParams.WRAP_CONTENT) 440 else 960
        window.decorView.measure(atMost(width * dp), atMost(540 * dp))
        window.decorView.layout(0, 0, window.decorView.measuredWidth, window.decorView.measuredHeight)

        val detail = compose.onNodeWithText(aboutWallpaper(R.string.delete_detail)).fetchSemanticsNode().size
        assertTrue("the text is ${detail.width / dp} dp wide", detail.width > 400 * dp)
        assertTrue("the text is ${detail.height / dp} dp high", detail.height < 80 * dp)
    }

    @Test
    fun `after the last clip the screen says how to add one`() {
        open(listOf("Sea"))
        askToDelete("Sea")
        sayYes()

        compose.waitForText(R.string.storage_empty)
        compose.press(R.string.storage_leave)
        compose.waitForText(R.string.library_empty)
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

    @Test
    fun `says when the TV is almost full, also when that happens in another app`() {
        open()
        compose.onNodeWithText("almost full", substring = true).assertDoesNotExist()

        scenario.moveToState(Lifecycle.State.CREATED)
        free = 164_000_000
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForText(R.string.storage_almost_full, "164 MB")

        val version = compose.text(R.string.library_version, "1.2.3").getUnclippedBoundsInRoot()
        val warning = compose.text(R.string.storage_almost_full, "164 MB").getUnclippedBoundsInRoot()
        assertTrue("$warning is below $version", warning.top >= version.bottom)
        assertEquals(version.right.value, warning.right.value, 1f)
    }

    @Test
    fun `shows the name and the version of Loopivy, and the remote does not stop there`() {
        open()
        assertNameAndVersion()

        tile("Sea").performKeyInput { pressKey(Key.DirectionDown) }
        repeat(7) { compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionRight) } }
        compose.text(R.string.library_update).assertIsFocused()
    }

    @Test
    fun `every button is in one row, with all of its text, inside the overscan margin`() {
        open()
        val buttons = listOf(
            R.string.library_add_clip, R.string.playlists_title, R.string.schedules_title,
            R.string.manage_title, R.string.library_setup, R.string.library_update,
        ).map { compose.text(it).assertIsDisplayed() }

        val places = buttons.map { it.getUnclippedBoundsInRoot() }
        assertEquals("one row", 1, places.map { it.top }.distinct().size)
        assertEquals("one line of text in each", 1, places.map { it.height }.distinct().size)
        assertEquals("from left to right", places.sortedBy { it.left }, places)
        assertTrue("${places.last()}", places.last().right.value <= 912f)
    }

    /** Android has a setting for it, and the font of some TVs is wider. */
    @Test
    fun `with larger text, the row of buttons moves along with the remote`() {
        RuntimeEnvironment.setFontScale(1.5f)
        open()
        tile("Sea").performKeyInput { pressKey(Key.DirectionDown) }
        val oneLine = compose.text(R.string.library_add_clip).assertIsFocused().getUnclippedBoundsInRoot().height
        repeat(6) { compose.press(Key.DirectionRight) }

        val last = compose.text(R.string.library_update).assertIsFocused().getUnclippedBoundsInRoot()
        assertEquals(oneLine.value, last.height.value, 1f)
        assertEquals("next to the overscan margin", 912f, last.right.value, 4f)
    }

    @Test
    fun `shows the name and the version also without clips`() {
        open(names = emptyList())
        assertNameAndVersion()
    }

    private fun assertNameAndVersion() {
        compose.text(R.string.app_name).assertIsDisplayed()
        compose.text(R.string.library_title).assertIsDisplayed()
        val version = compose.text(R.string.library_version, "1.2.3").assertIsDisplayed()
        version.assertShowsAll()
        // In the top right corner, inside the overscan margin.
        val place = version.getUnclippedBoundsInRoot()
        assertEquals(912f, place.right.value, 1f)
        assertTrue("$place", place.top.value >= 27f && place.bottom.value <= 63f)
    }

    private fun open(names: List<String> = listOf("Sea", "Forest"), wallpaper: String? = names.firstOrNull()) {
        for (name in names) clips.add(ClipSource(name, 1, byteArrayOf(1).inputStream())) {}
        clips.library.clips.find { it.name == wallpaper }?.let(clips::choose)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        show()
    }

    private fun show() {
        scenario.onActivity {
            it.setContent { CompositionLocalProvider(LocalClipPictures provides pictures) { LibraryAndManage() } }
        }
        compose.waitForIdle()
    }

    /** The two screens together, as the user goes from one to the other. */
    @Composable
    private fun LibraryAndManage() {
        var managed by remember { mutableStateOf<Clip?>(null) }
        val clip = managed
        if (clip == null) {
            LibraryScreen(clips, "1.2.3", libraryWays(toManage = { managed = it }))
        } else {
            ManageScreen(clips, roomFor = null, start = clip.id) { managed = null }
        }
    }

    private fun placeOfButtons() = compose.text(R.string.library_add_clip).getUnclippedBoundsInRoot().top

    private fun atMost(size: Float) = MeasureSpec.makeMeasureSpec(size.toInt(), MeasureSpec.AT_MOST)

    private fun placeOf(name: String) = tile(name).getUnclippedBoundsInRoot()

    private fun tile(name: String) = compose.onNodeWithContentDescription(name)

    /** Only with the arrows and OK: what the remote was on is under it again in "Manage". */
    private fun askToDelete(name: String) {
        openManage(name)
        compose.onNodeWithText(name, substring = true).assertIsFocused()
        deleteFocused()
    }

    /** The way down goes over the clips below this one. */
    private fun openManage(name: String) {
        tile(name).requestFocus()
        repeat(4) { if (compose.hasText(R.string.library_add_clip) && !isOnButtons()) compose.press(Key.DirectionDown) }
        repeat(3) { compose.press(Key.DirectionRight) }
        compose.text(R.string.manage_title).assertIsFocused()
        compose.press(Key.DirectionCenter)
        compose.waitForText(R.string.storage_choose)
    }

    private fun deleteFocused() {
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
    }

    private fun isOnButtons() = compose.onAllNodes(isFocused() and hasText(string(R.string.library_add_clip)))
        .fetchSemanticsNodes().isNotEmpty()

    private fun sayYes() = compose.press(R.string.library_delete)

    /** From the question back to the clips. */
    private fun leaveQuestion() {
        compose.press(R.string.delete_keep)
        compose.press(R.string.storage_leave)
        compose.waitForText(R.string.library_add_clip)
    }
}
