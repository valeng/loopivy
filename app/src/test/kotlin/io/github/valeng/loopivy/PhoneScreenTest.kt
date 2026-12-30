package io.github.valeng.loopivy

import android.Manifest
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.companion.PhoneState
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.core.link
import io.github.valeng.loopivy.phonelink.SealKey
import io.github.valeng.loopivy.shares.TemporaryCopies
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.URL
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PhoneScreenTest {
    @get:Rule
    val compose = createTvRule()

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private var free = Long.MAX_VALUE
    private var hdr: String? = null
    private val store = LibraryStore.open(File(app.filesDir, "library"), freeBytes = { free })
    private val video = byteArrayOf(0, 0, 0, 24) + "ftypmp42".toByteArray() + ByteArray(200_000)
    private lateinit var scenario: ActivityScenario<MainActivity>
    private var address: InetAddress? = InetAddress.getLoopbackAddress()
    private var left = false

    @get:Rule
    val disk = TemporaryFolder()

    private val network = FakeNetwork(disk)
    private val far by lazy {
        val copies = TemporaryCopies(File(app.cacheDir, "copies"))
        FarVideos(FarSource(network.computers, {}), copies, { _, _ -> error("Nobody plays it here") })
    }
    private val clips by lazy {
        Clips(app, store, verify = {}, withoutDolby = { hdr }, elsewhere = Elsewhere(app, far), onChange = {})
    }

    @Before
    fun setUp() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun tearDown() = scenario.close()

    @Test
    fun `shows a code to scan or type, and stays awake`() {
        open()

        compose.onNodeWithContentDescription(string(R.string.phone_qr_description)).assertIsDisplayed()
        compose.onNodeWithText(url(), substring = true).assertIsDisplayed()
        compose.onNodeWithText(code().chunked(4).joinToString(" ")).assertIsDisplayed()
        compose.text(R.string.phone_show_clips).assertIsFocused()
        scenario.onActivity { assertTrue("the TV may sleep", it.window.decorView.anyKeepsScreenOn()) }
    }

    @Test
    fun `a clip from the phone ends up in the library and becomes the wallpaper`() {
        open()
        val session = connect()
        compose.waitForText(R.string.phone_connected)
        compose.text(R.string.phone_show_clips).assertIsFocused()

        startUpload(session).use { phone ->
            compose.waitUntil(5_000) { compose.hasText(R.string.phone_cancel) }
            compose.text(R.string.phone_show_clips).assertIsFocused()
            phone.getOutputStream().write(video, SENT, video.size - SENT)
            compose.waitForText(R.string.phone_added, "sea")
        }
        assertEquals("sea", clips.library.chosenClip?.name)

        compose.press(R.string.phone_show_clips)
        compose.waitForIdle()
        assertTrue(left)
    }

    @Test
    fun `says so when a clip plays without its Dolby Vision`() {
        hdr = "HLG"
        open()

        startUpload(connect()).use { phone ->
            phone.getOutputStream().write(video, SENT, video.size - SENT)
            val added = string(R.string.phone_added, "sea")
            val change = string(R.string.phone_without_dolby, "HLG")
            compose.waitUntil(5_000) { compose.onAllNodesWithText("$added $change").fetchSemanticsNodes().isNotEmpty() }
        }
    }

    @Test
    fun `cancelling keeps the focus and adds nothing`() {
        open()
        startUpload(connect()).use {
            compose.waitForText(R.string.phone_cancel)
            compose.press(R.string.phone_cancel)
            compose.waitForText(R.string.phone_cancelled, "sea")
        }
        compose.text(R.string.phone_show_clips).assertIsFocused()
        assertTrue(clips.library.clips.isEmpty())
    }

    @Test
    fun `the TV copies a video from a computer that it knows, and says so`() {
        network.video("Films/Alps.mp4")
        network.computers.remember(NAS, signIn = null)
        open()

        order(connect(), "$NAS/Films/Alps.mp4")
        compose.waitForText(R.string.phone_added, "Alps")
        assertEquals("Alps", clips.library.chosenClip?.name)
    }

    @Test
    fun `the phone lets a video play from a computer, without a copy`() {
        network.video("Films/Alps.mp4")
        network.computers.remember(NAS, signIn = null)
        open()

        order(connect(), "$NAS/Films/Alps.mp4", "play")
        compose.waitForText(R.string.computer_linked, "Alps")
        assertEquals(Place.OnComputer(NAS, "Films/Alps.mp4"), clips.library.chosenClip?.place)
        assertEquals(0L, clips.storage.clipsBytes)
    }

    @Test
    fun `a copy from a computer that breaks off is explained`() {
        network.video("Films/Broken.mp4")
        network.computers.remember(NAS, signIn = null)
        open()

        order(connect(), "$NAS/Films/Broken.mp4")
        compose.waitForText(R.string.phone_failed, "Broken", string(R.string.computer_cut_off))
    }

    @Test
    fun `leaving the screen ends a copy that waits for a computer`() {
        network.video("Films/Stuck.mp4")
        network.computers.remember(NAS, signIn = null)
        open()
        order(connect(), "$NAS/Films/Stuck.mp4")
        compose.waitForText(R.string.phone_cancel)

        scenario.moveToState(Lifecycle.State.CREATED)
        compose.waitUntil(5_000) { network.closed > 0 }
        assertTrue(clips.library.clips.isEmpty())
    }

    @Test
    fun `a clip that does not fit leads to the storage screen and back`() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        clips.add(ClipSource("Dunes", 1, byteArrayOf(1).inputStream())) {}
        scenario.onActivity { activity ->
            activity.setContent {
                LoopivyScreens(emptyList(), setupSeen = true, {}, { clips }, {}, app.updates) { address }
            }
        }
        compose.addFromPhone()
        free = 0
        startUpload(connect()).use { compose.waitForText(R.string.phone_make_room) }
        compose.text(R.string.phone_show_clips).assertIsFocused()

        compose.press(R.string.phone_make_room)
        compose.text(R.string.storage_did_not_fit, "sea").assertIsDisplayed()
        back()
        compose.text(R.string.phone_show_clips).assertIsFocused()

        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.text(R.string.library_title).assertIsDisplayed()
    }

    @Test
    fun `with no clips on the TV itself there is nothing to make room with`() {
        clips.change { link("Lake", 5, Place.OnDrive("1A2B-3C4D", "Lake.mp4")) }
        open()
        free = 0
        startUpload(connect()).use {
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("was not added", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
        }
        compose.text(R.string.phone_make_room).assertDoesNotExist()
    }

    @Test
    fun `Back asks before it stops a transfer`() {
        open()
        startUpload(connect()).use {
            compose.waitForText(R.string.phone_cancel)
            back()
            compose.text(R.string.phone_stop_question).assertIsDisplayed()
            compose.text(R.string.phone_stop_keep).assertIsFocused()
            compose.press(R.string.phone_stop_keep)
            assertTrue(compose.hasText(R.string.phone_cancel))
            assertFalse(left)

            back()
            compose.press(R.string.phone_stop_confirm)
            compose.waitForIdle()
            assertTrue(left)
        }
    }

    @Test
    fun `the question goes away when the clip has arrived`() {
        open()
        startUpload(connect()).use { phone ->
            compose.waitForText(R.string.phone_cancel)
            back()
            phone.getOutputStream().write(video, SENT, video.size - SENT)
            compose.waitForText(R.string.phone_added, "sea")
            compose.text(R.string.phone_stop_question).assertDoesNotExist()
        }
    }

    /** The manifest also names the remote. Android 17, which runs these tests, keeps the screen for that anyway. */
    @Test
    fun `Android does not restart the screen, and end the transfer, when the picture mode changes`() {
        scenario.onActivity {
            val kept = it.packageManager.getActivityInfo(it.componentName, 0).configChanges
            val pictureMode = ActivityInfo.CONFIG_SCREEN_SIZE or ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE or
                ActivityInfo.CONFIG_SCREEN_LAYOUT or ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_DENSITY
            assertEquals(pictureMode, kept and pictureMode)
        }
    }

    @Test
    fun `another phone can take over`() {
        open()
        connect()
        compose.waitForText(R.string.phone_another)
        compose.press(R.string.phone_another)

        compose.waitUntil(5_000) { compose.hasText(R.string.phone_step_scan) }
        connect()
        compose.waitForText(R.string.phone_connected)
    }

    @Test
    fun `the page is gone while the screen is not showing, and comes back with a new code`() {
        open()
        val url = url()
        val code = code()
        scenario.moveToState(Lifecycle.State.CREATED)
        assertThrows(IOException::class.java) { (URL(url).openConnection() as HttpURLConnection).responseCode }

        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForText(R.string.phone_step_scan)
        assertTrue(code != code())
    }

    @Test
    fun `a linked phone connects without a code the next time`() {
        open()
        assertFalse(compose.hasText(R.string.phone_linked_hint))
        val session = connect()
        compose.waitForText(R.string.phone_connected)

        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForText(R.string.phone_linked_hint)
        val phone = URL(url() + "clips").openConnection() as HttpURLConnection
        phone.setRequestProperty("X-Loopivy-Session", session)
        assertEquals("[]", phone.inputStream.use { String(it.readBytes()) })
        compose.waitForText(R.string.phone_connected)
    }

    @Test
    fun `the user can end the link with the phone app, and the focus stays`() {
        open()
        assertFalse(compose.hasText(R.string.phone_app_forget))
        app.loopPhone.link(SealKey.random(), "127.0.0.1")
        compose.waitForText(R.string.phone_app_forget)

        compose.press(R.string.phone_app_forget)
        compose.waitForText(R.string.phone_app_forget_question)
        compose.press(R.string.computer_forget_confirm)

        compose.waitUntil(5_000) { app.loopPhone.state == PhoneState.NONE }
        compose.waitUntil(5_000) { !compose.hasText(R.string.phone_app_forget) }
        compose.waitForIdle()
        compose.text(R.string.phone_show_clips).assertIsFocused()
    }

    @Test
    fun `without a home network it says so and can try again`() {
        address = null
        open()
        compose.text(R.string.phone_no_network).assertIsDisplayed()
        compose.text(R.string.phone_try_again).assertIsFocused()

        address = InetAddress.getLoopbackAddress()
        compose.press(R.string.phone_try_again)
        compose.waitForText(R.string.phone_step_scan)
    }

    @Test
    fun `asks for the home network when the page opens, and explains after a no`() {
        scenario.onActivity { activity ->
            activity.setContent {
                PhoneGate { PhoneScreen(clips, app.updates, network.computers, PhoneWays({}, {}, {})) { address } }
            }
        }
        compose.text(R.string.network_why).assertIsDisplayed()
        scenario.refuse(Manifest.permission.ACCESS_LOCAL_NETWORK)
        compose.text(R.string.network_blocked).assertIsDisplayed()
        compose.press(R.string.permission_open_settings)
        val settings = shadowOf(app).nextStartedActivity
        assertEquals(Uri.parse("package:${app.packageName}"), settings.data)

        scenario.moveToState(Lifecycle.State.STARTED)
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForText(R.string.phone_step_scan)
    }

    private fun open() = scenario.onActivity { activity ->
        activity.setContent {
            PhoneScreen(clips, app.updates, network.computers, PhoneWays({ left = true }, {}, {})) { address }
        }
    }

    private fun back() {
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun url() = compose.pageAddress()

    private fun code() = compose.codeToType()

    private var pageUrl = ""

    private fun connect(): String {
        pageUrl = url()
        return compose.connectPhone()
    }

    private fun order(session: String, place: String, way: String = "copy") {
        val phone = URL(pageUrl + way).openConnection() as HttpURLConnection
        phone.setRequestProperty("X-Loopivy-Session", session)
        phone.doOutput = true
        phone.outputStream.use { it.write(place.toByteArray()) }
        assertEquals(HttpURLConnection.HTTP_ACCEPTED, phone.responseCode)
    }

    private fun startUpload(session: String): Socket {
        val host = URL(pageUrl).authority
        val head = listOf(
            "POST /clips HTTP/1.1",
            "Host: $host",
            "X-Loopivy-Session: $session",
            "X-Loopivy-Name: sea.mp4",
            "Content-Length: ${video.size}",
            "",
            "",
        ).joinToString("\r\n")
        val phone = Socket(InetAddress.getLoopbackAddress(), URL(pageUrl).port)
        phone.getOutputStream().write(head.toByteArray() + video.copyOf(SENT))
        return phone
    }

    private companion object {
        const val SENT = 100_000
    }
}

private fun View.anyKeepsScreenOn(): Boolean = keepScreenOn ||
    this is ViewGroup && (0 until childCount).any { getChildAt(it).anyKeepsScreenOn() }
