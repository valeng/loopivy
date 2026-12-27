package io.github.valeng.loopivy

import android.Manifest
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.companion.FakeWebsite
import io.github.valeng.loopivy.core.LibraryStore
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val LINK = "https://youtu.be/aqz-KE-bpKQ"

/** A YouTube link from the phone, as the TV shows it. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class YouTubeScreenTest {
    @get:Rule
    val compose = createTvRule()

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private val gitHub = FakeWebsite()
    private val updates = Updates(app, gitHub::open, { null }, { Long.MAX_VALUE })
    private val clips = Clips(app, LibraryStore.open(File(app.filesDir, "library")), verify = {}, onChange = {})
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
        gitHub.publish(updates.installedVersion, ByteArray(10), ByteArray(17_000_000))
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity {
            it.setContent {
                LoopivyScreens(emptyList(), setupSeen = true, {}, { clips }, {}, updates) {
                    InetAddress.getLoopbackAddress()
                }
            }
        }
        compose.press(R.string.library_add)
    }

    @After
    fun tearDown() {
        scenario.close()
        gitHub.close()
    }

    @Test
    fun `the first link leads to the offer on the TV, while the phone stays connected`() {
        val page = compose.pageAddress()
        val session = compose.connectPhone()
        assertEquals(428, post(page, "link", session))
        compose.text(R.string.phone_connected).assertIsDisplayed()
        assertEquals(200, post(page, "youtube", session))

        assertEquals(424, post(page, "link", session))
        compose.waitForText(R.string.part_found)
        compose.text(R.string.part_title).assertIsDisplayed()
        compose.text(R.string.part_found_detail, "17 MB").assertIsDisplayed()
        compose.text(R.string.update_install).assertIsFocused()
        assertEquals("the page is still open", 424, post(page, "link", session))

        compose.press(R.string.update_not_now)
        compose.text(R.string.phone_connected).assertIsDisplayed()
        compose.text(R.string.phone_show_clips).assertIsFocused()
        assertFalse(updates.offersPart)
    }

    @Test
    fun `Back from the offer leads to the phone's screen`() {
        val page = compose.pageAddress()
        val session = compose.connectPhone()
        post(page, "youtube", session)
        post(page, "link", session)
        compose.waitForText(R.string.part_found)

        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.text(R.string.phone_connected).assertIsDisplayed()
    }

    private fun post(page: String, path: String, session: String): Int {
        val connection = URL(page + path).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.setRequestProperty("X-Loopivy-Session", session)
        connection.doOutput = true
        connection.outputStream.use { it.write(LINK.toByteArray()) }
        return connection.responseCode
    }
}
