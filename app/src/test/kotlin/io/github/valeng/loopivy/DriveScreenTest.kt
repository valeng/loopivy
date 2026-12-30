package io.github.valeng.loopivy

import android.Manifest
import android.graphics.Color
import androidx.activity.compose.setContent
import androidx.annotation.StringRes
import androidx.activity.ComponentDialog
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.media.ClipCannotPlayException
import io.github.valeng.loopivy.media.ClipProblem
import io.github.valeng.loopivy.media.Shrink
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.util.DataSource

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class DriveScreenTest {
    @get:Rule
    val compose = createTvRule()

    @get:Rule
    val stick = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private var free = Long.MAX_VALUE
    private var verify: (File) -> Unit = {}
    private var versions = emptyList<Shrink>()
    private val store = LibraryStore.open(File(app.filesDir, "library"), freeBytes = { free })
    private var asIs: (File) -> Unit = {}
    private var drives = Drives(emptyList())
    private val ownFolder by lazy { File(stick.root, "Android/data/loopivy/files") }
    private val ownFolders = OwnFolders("Android/data/loopivy/files") { listOf(ownFolder.apply { mkdirs() }) }
    private val elsewhere = Elsewhere({ drives }, ownFolders) { asIs(it) }
    private val clips =
        Clips(app, store, { verify(it) }, { null }, findPlayable = { versions }, elsewhere = elsewhere, onChange = {})
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_VIDEO)
        video("Beach.mp4")
        video("Trips/Alps.mp4")
        video("Trips/Sea.mp4")
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun tearDown() = scenario.close()

    @Test
    fun `says what to do without a drive, and notices one by itself`() {
        open()
        compose.waitForText(R.string.drive_none)
        compose.text(R.string.phone_show_clips).assertIsFocused()

        plugIn()
        waitForPart("Beach")
        compose.onNodeWithText("Trips").assertIsDisplayed()
        waitForFocusOn("Trips")
    }

    @Test
    fun `says so when the TV cannot read the drive`() {
        drives = Drives(emptyList(), hasUnreadable = true)
        open()

        compose.waitForText(R.string.drive_unreadable)
        compose.text(R.string.phone_show_clips).assertIsFocused()
    }

    @Test
    fun `OK opens a folder, and Back leads out of it and then to the clips`() {
        plugIn()
        open()
        waitForFocusOn("Trips")
        ok()
        waitForFocusOn("Alps")

        back()
        waitForFocusOn("Trips")
        back()
        compose.waitForText(R.string.library_title)
    }

    @Test
    fun `a video from the drive becomes a clip, and the drive stays as it was`() {
        plugIn()
        open()
        openTrips()
        press(Key.DirectionDown)
        waitForFocusOn("Sea")
        copy()

        compose.waitForText(R.string.phone_added, "Sea")
        assertEquals(listOf("Sea"), clips.library.clips.map { it.name })
        assertEquals("Sea", clips.library.chosenClip?.name)
        assertTrue(File(stick.root, "Trips/Sea.mp4").exists())

        compose.text(R.string.drive_another).assertIsFocused()
        ok()
        waitForFocusOn("Sea")
        compose.text(R.string.drive_already).assertIsDisplayed()
    }

    @Test
    fun `a video can play from the drive, without a copy`() {
        plugIn()
        open()
        openTrips()
        play()

        compose.waitForText(R.string.drive_linked, "Alps")
        val alps = clips.library.clips.single()
        assertEquals(Place.OnDrive(stick.root.name, "Trips/Alps.mp4"), alps.place)
        assertEquals(0L, clips.storage.clipsBytes)

        compose.text(R.string.drive_another).assertIsFocused()
        ok()
        waitForFocusOn("Alps")
        compose.text(R.string.drive_plays).assertIsDisplayed()
    }

    @Test
    fun `Back out of the question adds nothing`() {
        plugIn()
        open()
        openTrips()
        ok()
        compose.waitForText(R.string.drive_copy_or_play)
        ShadowDialog.getLatestDialog().run { (this as ComponentDialog).onBackPressedDispatcher.onBackPressed() }

        waitForFocusOn("Alps")
        assertEquals(0, clips.library.clips.size)
    }

    @Test
    fun `a video that cannot play as it is says to copy it`() {
        asIs = { throw ClipCannotPlayException(ClipProblem.Codec("AV1")) }
        plugIn()
        open()
        openTrips()
        play()

        waitForPart(string(R.string.drive_only_copy))
        assertEquals(0, clips.library.clips.size)
    }

    @Test
    fun `a video that cannot play as it is gets a version on the drive, and then the drive shows again`() {
        val making = FakeCut()
        offerVersions(making)
        compose.text(R.string.drive_another).assertIsFocused()
        press(Key.DirectionRight)
        compose.text(R.string.drive_make).assertIsFocused()
        ok()

        compose.text(R.string.drive_make_detail).assertIsDisplayed()
        compose.text(R.string.shrink_start).assertIsFocused()
        ok()
        making.steps.release(STEPS)
        compose.waitForText(R.string.drive_linked, "Alps")
        assertEquals(ownFolder, clips.fileOf(clips.library.clips.single())?.parentFile)
        assertEquals("nothing on the TV", 0L, clips.storage.clipsBytes)
        compose.press(R.string.go_back)
        waitForFocusOn("Alps")
    }

    @Test
    fun `a no to that version leads back to the drive, and nothing was written there`() {
        offerVersions()
        compose.press(R.string.drive_make)
        compose.press(R.string.rescue_no)

        waitForFocusOn("Alps")
        assertFalse(ownFolder.exists())
        play()
        compose.waitForText(R.string.drive_make)
    }

    @Test
    fun `such a video can still be copied to the TV`() {
        offerVersions()
        compose.press(R.string.drive_copy)

        compose.waitForText(R.string.phone_added, "Alps")
        compose.text(R.string.drive_make).assertDoesNotExist()
        assertEquals(listOf(null), clips.library.clips.map { it.place })
    }

    @Test
    fun `a drive that is pulled out while the version is made is explained in words about the drive`() {
        offerVersions()
        compose.press(R.string.drive_make)
        drives = Drives(emptyList())
        compose.press(R.string.shrink_start)

        compose.waitForText(R.string.drive_not_saved)
        assertEquals(0, clips.library.clips.size)
    }

    @Test
    fun `the offer and its buttons stay inside the overscan margin`() {
        versions = listOf(Shrink(1920, 1080, FakeCut(), 2), Shrink(3840, 2160, FakeCut(), 4))
        offerVersions()
        for (id in listOf(R.string.drive_make, R.string.drive_copy)) assertInside(id)

        compose.press(R.string.drive_make)
        compose.text(R.string.rescue_fewer_each, 2, 4).assertIsDisplayed()
        assertInside(R.string.rescue_no)
    }

    @Test
    fun `shows a picture of the video that the remote is on`() {
        addPicture(DataSource.toDataSource(File(stick.root, "Trips/Alps.mp4").path), Color.GREEN)
        plugIn()
        open()
        openTrips()

        compose.waitUntil(5_000) { scenario.showsPicture(Color.GREEN) }
    }

    @Test
    fun `Cancel stops a copy and adds nothing`() {
        val halfway = CountDownLatch(1)
        val source = File(stick.root, "Beach.mp4")
        plugIn()
        open { file ->
            object : FilterInputStream(file.inputStream()) {
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (available() < source.length() / 2) halfway.await(5, TimeUnit.SECONDS)
                    return super.read(b, off, len)
                }
            }
        }
        waitForFocusOn("Trips")
        press(Key.DirectionDown)
        waitForFocusOn("Beach")
        copy()
        compose.waitForText(R.string.phone_cancel)

        back()
        compose.waitForText(R.string.phone_stop_question)
        compose.press(R.string.phone_stop_keep)
        compose.press(R.string.phone_cancel)
        halfway.countDown()
        compose.waitForText(R.string.phone_cancelled, "Beach")
        assertTrue(clips.library.clips.isEmpty())
    }

    @Test
    fun `a file that only looks like a video is refused, and another can be chosen`() {
        File(stick.root, "Aaa.mp4").writeText("not a video, but long enough to look at. ".repeat(10))
        stick.root.resolve("Trips").deleteRecursively()
        plugIn()
        open()
        waitForFocusOn("Aaa")
        copy()

        waitForPart("was not added")
        assertTrue(clips.library.clips.isEmpty())
        compose.press(R.string.drive_another)
        waitForFocusOn("Aaa")
    }

    @Test
    fun `a drive that is pulled out during the copy is explained in words about the drive`() {
        plugIn()
        open { throw IOException("I/O error") }
        openTrips()
        copy()

        waitForPart(string(R.string.drive_cut_off))
    }

    @Test
    fun `a video that does not fit leads to the storage screen and back to its folder`() {
        clips.add(ClipSource("Dunes", 1, byteArrayOf(1).inputStream())) {}
        plugIn()
        open()
        openTrips()
        free = 0
        copy()
        compose.waitForText(R.string.phone_make_room)

        compose.press(R.string.phone_make_room)
        compose.text(R.string.storage_did_not_fit, "Alps").assertIsDisplayed()
        back()
        waitForFocusOn("Alps")
    }

    @Test
    fun `a video that this TV cannot play says why`() {
        verify = { throw ClipCannotPlayException(ClipProblem.NoVideo) }
        plugIn()
        open()
        openTrips()
        copy()

        waitForPart("was not added")
        assertTrue(clips.library.clips.isEmpty())
        assertEquals("nothing is left behind", 0, File(app.filesDir, "library/incoming").list()!!.size)
    }

    @Test
    fun `leaving Loopivy ends the copy`() {
        val go = CountDownLatch(1)
        plugIn()
        open { file ->
            go.await(5, TimeUnit.SECONDS)
            file.inputStream()
        }
        openTrips()
        copy()
        compose.waitForText(R.string.phone_cancel)

        scenario.moveToState(Lifecycle.State.CREATED)
        go.countDown()
        scenario.moveToState(Lifecycle.State.RESUMED)
        waitForFocusOn("Alps")
        assertTrue(clips.library.clips.isEmpty())
    }

    @Test
    fun `a video that needs another version is made to play here, and then the drive shows again`() {
        val making = FakeCut()
        versions = listOf(Shrink(1920, 1080, making))
        verify = { if (it.length() > 100_000) throw ClipCannotPlayException(ClipProblem.FrameRate(3840, 2160, 120)) }
        plugIn()
        open()
        openTrips()
        copy()
        compose.waitForText(R.string.rescue_open)
        verify = {}

        compose.press(R.string.rescue_open)
        compose.press(R.string.shrink_start)
        making.steps.release(STEPS)
        compose.waitForText(R.string.go_back)
        assertEquals(listOf("Alps"), clips.library.clips.map { it.name })
        compose.press(R.string.go_back)
        waitForFocusOn("Alps")
    }

    @Test
    fun `a refused video waits only until another one is chosen`() {
        versions = listOf(Shrink(1920, 1080, FakeCut()))
        verify = { throw ClipCannotPlayException(ClipProblem.FrameRate(3840, 2160, 120)) }
        plugIn()
        open()
        openTrips()
        copy()
        compose.waitForText(R.string.rescue_open)

        compose.press(R.string.drive_another)
        waitForFocusOn("Alps")
        compose.waitUntil(5_000) { File(app.filesDir, "library/incoming").list()!!.isEmpty() }
    }

    @Test
    fun `asks for the permission first, and says how to get it after a no`() {
        shadowOf(app).denyPermissions(Manifest.permission.READ_MEDIA_VIDEO)
        open()
        compose.text(R.string.drive_why).assertIsDisplayed()

        scenario.refuse(Manifest.permission.READ_MEDIA_VIDEO)
        compose.text(R.string.drive_blocked).assertIsDisplayed()
        compose.text(R.string.permission_open_settings).assertIsFocused()

        scenario.moveToState(Lifecycle.State.STARTED)
        shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_VIDEO)
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForText(R.string.drive_none)
    }

    /** Android then says no to the permission that was asked for, and yes to another one. */
    @Test
    fun `says so when the user allows only some videos`() {
        shadowOf(app).denyPermissions(Manifest.permission.READ_MEDIA_VIDEO)
        open()
        compose.text(R.string.drive_why).assertIsDisplayed()
        shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)

        scenario.refuse(Manifest.permission.READ_MEDIA_VIDEO)
        compose.text(R.string.drive_some).assertIsDisplayed()
        compose.text(R.string.permission_open_settings).assertIsFocused()
    }

    private fun open(read: (File) -> InputStream = File::inputStream) = scenario.onActivity { activity ->
        val source = DriveSource({ drives }, read)
        activity.setContent {
            LoopivyScreens(emptyList(), setupSeen = true, {}, { clips }, {}, app.updates, driveSource = source)
        }
    }.also {
        if (clips.library.clips.isEmpty()) {
            compose.press(R.string.library_add_drive)
        } else {
            compose.press(R.string.library_add_clip)
            compose.text(R.string.library_add).assertIsFocused()
            compose.press(R.string.library_add_drive)
        }
    }

    private fun openTrips() {
        waitForFocusOn("Trips")
        ok()
        waitForFocusOn("Alps")
    }

    private fun plugIn() {
        drives = Drives(listOf(Drive("KINGSTON", stick.root)))
    }

    /** As large as a real one would be in parts, so that progress shows. */
    private fun video(path: String) = File(stick.root, path).run {
        parentFile!!.mkdirs()
        writeBytes(byteArrayOf(0, 0, 0, 24) + "ftypmp42".toByteArray() + ByteArray(200_000))
    }

    /** Of the video that the remote is on. */
    private fun copy() {
        ok()
        compose.waitForText(R.string.drive_copy)
        compose.pressInDialog(Key.DirectionCenter)
    }

    private fun play() {
        ok()
        compose.waitForText(R.string.drive_copy)
        compose.pressInDialog(Key.DirectionRight)
        compose.pressInDialog(Key.DirectionCenter)
    }

    /** This TV cannot play the video as it is, but it can make a version that plays. */
    private fun offerVersions(making: FakeCut = FakeCut()) {
        if (versions.isEmpty()) versions = listOf(Shrink(1920, 1080, making))
        asIs = { throw ClipCannotPlayException(ClipProblem.FrameRate(3840, 2160, 120)) }
        plugIn()
        open()
        openTrips()
        play()
        compose.waitForText(R.string.drive_make)
    }

    private fun assertInside(@StringRes id: Int) {
        val bounds = compose.text(id).assertIsDisplayed().getBoundsInRoot()
        assertTrue("$bounds", bounds.bottom <= 513.dp && bounds.right <= 912.dp)
    }

    private fun ok() = compose.press(Key.DirectionCenter)

    private fun press(key: Key) = compose.press(key)

    private fun back() = compose.goBack(scenario)

    private fun waitForPart(text: String) = compose.waitForPart(text)

    private fun waitForFocusOn(name: String) = compose.waitForFocusOn(name)
}
