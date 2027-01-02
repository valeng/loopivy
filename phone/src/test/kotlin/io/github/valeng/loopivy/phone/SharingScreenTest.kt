package io.github.valeng.loopivy.phone

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.phonelink.Refusal
import io.github.valeng.loopivy.phonelink.Report
import io.github.valeng.loopivy.phonelink.SealKey
import io.github.valeng.loopivy.phonelink.Wish
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class SharingScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<PhoneApp>()
    private val key = SealKey.random()
    private lateinit var files: TestFiles
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        files = filesIn(folder.newFolder("phone"))
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
    }

    @After
    fun tearDown() {
        scenario?.close()
    }

    private fun open(link: String? = null) {
        val intent = Intent(app, MainActivity::class.java)
        if (link != null) intent.setAction(Intent.ACTION_VIEW).setData(link.toUri())
        scenario = ActivityScenario.launch(intent)
    }

    private fun put(path: String) = File(files.root, path).apply {
        parentFile!!.mkdirs()
        writeText(path)
    }

    private fun share(uri: Uri, name: String, isFolder: Boolean = false): String {
        app.choices.add(uri.toString(), name, isFolder)
        app.shelf.look()
        return app.shelf.shown.last().videos!!.first().id
    }

    private fun text(id: Int, vararg values: Any) = app.getString(id, *values)

    private fun see(text: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    private fun press(id: Int) = compose.onNodeWithText(text(id)).performClick()

    private fun pressInQuestion(id: Int) =
        compose.onNode(hasText(text(id)) and hasAnyAncestor(isDialog())).performClick()

    /** Waits for what the app does away from the main thread. */
    private fun until(condition: () -> Boolean) = compose.waitUntil(5_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    @Test
    fun `before a TV is linked it shows the way, and shares nothing`() {
        open()

        see(text(R.string.link_title))
        see(text(R.string.link_step_press))
        see(text(R.string.shared_none))
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun `the clock of the phone is light on the dark screen, also in a light theme`() {
        open()

        scenario!!.onActivity {
            val bars = WindowCompat.getInsetsController(it.window, it.window.decorView)
            assertFalse(bars.isAppearanceLightStatusBars)
            assertFalse(bars.isAppearanceLightNavigationBars)
        }
    }

    @Test
    fun `the link from the page needs a yes`() {
        open("loopivy://link/${key.letters}")
        compose.onNodeWithText(text(R.string.link_question)).assertIsDisplayed()
        assertNull(app.choices.memory.key)

        press(R.string.link_yes)

        see(text(R.string.sharing_on))
        assertEquals(key.letters, app.choices.memory.key)
        assertEquals(SharingService::class.java.name, shadowOf(app).nextStartedService.component!!.className)
    }

    @Test
    fun `a no changes nothing, and a second TV replaces the first only after a warning`() {
        app.choices.link(key)
        open("loopivy://link/${SealKey.random().letters}")
        compose.onNodeWithText(text(R.string.link_replaces), substring = true).assertIsDisplayed()

        press(R.string.link_no)

        compose.onNodeWithText(text(R.string.link_question)).assertDoesNotExist()
        assertEquals(key.letters, app.choices.memory.key)
    }

    @Test
    fun `the TV that is linked already needs no question`() {
        app.choices.link(key)
        app.choices.share(false)
        open("loopivy://link/${key.letters}")

        compose.onNodeWithText(text(R.string.link_question)).assertDoesNotExist()
        see(text(R.string.sharing_on))
    }

    @Test
    fun `a broken link says so`() {
        open("loopivy://link/short")

        compose.onNodeWithText(text(R.string.link_question)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.link_broken)).assertIsDisplayed()
        pressInQuestion(R.string.ok)
        compose.onNodeWithText(text(R.string.link_broken)).assertDoesNotExist()
    }

    @Test
    fun `sharing stops and starts with one press`() {
        app.choices.link(key)
        open()
        shadowOf(app).nextStartedService

        press(R.string.sharing_stop)
        see(text(R.string.sharing_off))
        assertFalse(app.choices.memory.isOn)
        assertEquals(SharingService::class.java.name, shadowOf(app).nextStartedService.component!!.className)

        press(R.string.sharing_start)
        see(text(R.string.sharing_on))
        assertTrue(app.choices.memory.isOn)
    }

    @Test
    fun `it says whether the TV is there`() {
        app.choices.link(key)
        open()
        see(text(R.string.tv_away))

        app.askedAt = SystemClock.elapsedRealtime()

        see(text(R.string.tv_here))
        compose.onNodeWithText(text(R.string.tv_away_hint)).assertDoesNotExist()
    }

    @Test
    fun `each video says what became of it on the TV`() {
        listOf("Films/a.mp4", "Films/b.mp4", "Films/c.mp4").forEach(::put)
        app.choices.link(key)
        share(folderAt("Films"), "Films", isFolder = true)
        val (a, b) = app.shelf.shown.single().videos!!.map(SharedVideo::id)
        app.choices.heard(Report(taken = setOf(a), refused = mapOf(b to Refusal("Too large for this TV"))))
        open()

        see(app.resources.getQuantityString(R.plurals.folder_videos, 3, 3))
        see(text(R.string.video_on_tv))
        see("Too large for this TV")
        see(text(R.string.video_waiting))
    }

    @Test
    fun `a video that is gone from the TV can be shared again`() {
        put("Beach.mp4")
        app.choices.link(key)
        val id = share(videoAt("Beach.mp4"), "Beach")
        app.choices.heard(Report(refused = mapOf(id to Refusal("Deleted on the TV"))))
        open()

        val again = hasContentDescription(text(R.string.video_again_named, "Beach"))
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(again)
        compose.onNode(again).performClick()

        until { app.shelf.shown.single().videos!!.single().id != id }
        see(text(R.string.video_waiting))
        assertEquals(listOf(id), app.choices.memory.removed)
    }

    private fun refuse(id: String) =
        app.choices.heard(Report(refused = mapOf(id to Refusal("Too fast for this TV", Wish(1920, 1080, 10)))))

    private fun makeVersion() {
        app.versions.unfinished.writeBytes(ByteArray(45_000))
        app.versions.keep(app.shelf.shown.single().videos!!.single())
    }

    /** Whether the user can share it again. */
    private fun canShareAgain(): Boolean {
        val again = hasContentDescription(text(R.string.video_again_named, "Beach"))
        return compose.onAllNodes(again).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun `a video that the TV refuses says what this phone does about it`() {
        put("Beach.mp4")
        app.choices.link(key)
        val id = share(videoAt("Beach.mp4"), "Beach")
        refuse(id)
        open()
        see("Too fast for this TV")
        see(text(R.string.version_next))
        assertFalse(canShareAgain())

        app.versions.progress = Progress(id, 42)
        see(text(R.string.version_making, 42))
        assertFalse(canShareAgain())

        app.versions.progress = null
        makeVersion()
        see(text(R.string.video_waiting))
        see(text(R.string.version_made, "45 kB"))

        see(text(R.string.version_reason, "Too fast for this TV"))

        app.choices.heard(Report(taken = setOf(id)))
        see(text(R.string.video_on_tv))
        see(text(R.string.version_made, "45 kB"))
        see(text(R.string.version_reason, "Too fast for this TV"))

        // One that the TV does not take either has a newer reason.
        app.choices.heard(Report(refused = mapOf(id to Refusal("Too slow a Wi-Fi", Wish(1280, 720, 10)))))
        see("Too slow a Wi-Fi")
        compose.onNodeWithText(text(R.string.version_reason, "Too fast for this TV")).assertDoesNotExist()
    }

    @Test
    fun `a full phone says how much room a version needs`() {
        put("Beach.mp4")
        app.choices.link(key)
        val id = share(videoAt("Beach.mp4"), "Beach")
        refuse(id)
        app.versions.hasRoomFor(app.shelf.shown.single().videos!!.single(), Long.MAX_VALUE / 2)
        open()

        val missing = Formatter.formatShortFileSize(app, app.versions.missingBytes.getValue(id))
        see(text(R.string.version_no_space, missing))
        assertFalse(canShareAgain())
    }

    @Test
    fun `a version that this phone cannot make can be tried again`() {
        put("Beach.mp4")
        app.choices.link(key)
        val id = share(videoAt("Beach.mp4"), "Beach")
        refuse(id)
        app.versions.countTry(app.shelf.shown.single().videos!!.single(), 3)
        open()

        see("Too fast for this TV")
        see(text(R.string.version_failed))
        assertTrue(canShareAgain())
    }

    @Test
    fun `a clip that the user deleted on the TV says nothing about its version`() {
        put("Beach.mp4")
        app.choices.link(key)
        val id = share(videoAt("Beach.mp4"), "Beach")
        refuse(id)
        makeVersion()
        app.choices.heard(Report(refused = mapOf(id to Refusal("Deleted on the TV"))))
        open()

        see("Deleted on the TV")
        compose.onNodeWithText(text(R.string.version_failed)).assertDoesNotExist()
        assertTrue(canShareAgain())
    }

    @Test
    fun `taking back asks first`() {
        put("Beach.mp4")
        app.choices.link(key)
        val id = share(videoAt("Beach.mp4"), "Beach")
        app.choices.heard(Report(taken = setOf(id)))
        open()
        val takeBack = hasContentDescription(text(R.string.take_back_named, "Beach"))
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(takeBack)

        compose.onNode(takeBack).performClick()
        pressInQuestion(R.string.keep)
        assertEquals(1, app.choices.memory.choices.size)

        compose.onNode(takeBack).performClick()
        pressInQuestion(R.string.take_back)

        until { app.shelf.shown.isEmpty() }
        see(text(R.string.shared_none))
        assertEquals(listOf(id), app.choices.memory.removed)
    }

    @Test
    fun `what cannot be opened is still in the list, and can be taken back`() {
        app.choices.link(key)
        app.choices.add(videoAt("gone.mp4").toString(), "Beach", isFolder = false)
        app.choices.add(folderAt("gone").toString(), "Films", isFolder = true)
        files.isLocked = true
        open()

        until { app.shelf.shown.size == 2 }
        see(text(R.string.video_missing))
        see(text(R.string.folder_missing))
        compose.onNodeWithContentDescription(text(R.string.take_back_named, "Films")).assertExists()
    }

    @Test
    fun `chosen videos keep the names that they have on the phone`() {
        put("Beach.mp4")
        put("Hill.mp4")
        open()
        press(R.string.choose_videos)

        answer(Intent().apply { clipData = clipOf(videoAt("Beach.mp4"), videoAt("Hill.mp4")) })

        until { app.shelf.shown.size == 2 }
        assertEquals(listOf("Beach", "Hill"), app.choices.memory.choices.map(Choice::name))
        assertEquals(2, app.contentResolver.persistedUriPermissions.size)
    }

    @Test
    fun `a chosen folder keeps its whole name`() {
        put("Trip 1.5/a.mp4")
        open()
        press(R.string.choose_folder)

        answer(Intent().setData(folderAt("Trip 1.5")))

        until { app.shelf.shown.size == 1 }
        val choice = app.choices.memory.choices.single()
        assertEquals("Trip 1.5" to true, choice.name to choice.isFolder)
        assertEquals(1, app.contentResolver.persistedUriPermissions.size)
    }

    @Test
    fun `the user can forget the TV`() {
        put("Beach.mp4")
        app.choices.link(key)
        share(videoAt("Beach.mp4"), "Beach")
        open()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text(R.string.forget)))

        press(R.string.forget)
        compose.onNodeWithText(text(R.string.forget_question)).assertIsDisplayed()
        pressInQuestion(R.string.forget)

        see(text(R.string.link_title))
        assertNull(app.choices.memory.key)
        assertEquals(1, app.choices.memory.choices.size)
    }

    @Test
    fun `without the home network it says why, and asks`() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        app.choices.link(key)
        open()

        see(text(R.string.network_refused))
        press(R.string.network_allow)
        assertEquals(listOf(Manifest.permission.ACCESS_LOCAL_NETWORK), askedPermissions())
    }

    @Test
    fun `while sharing is on it asks to say so, and shows it after a yes`() {
        app.choices.link(key)
        open()
        assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), askedPermissions())
        shadowOf(app).clearStartedServices()

        answerPermission(PackageManager.PERMISSION_GRANTED)

        assertEquals(SharingService::class.java.name, shadowOf(app).nextStartedService.component!!.className)
        assertTrue(app.choices.memory.isOn)
    }

    @Test
    fun `after a no it shares all the same, and does not ask again`() {
        app.choices.link(key)
        open()
        answerPermission(PackageManager.PERMISSION_DENIED)
        see(text(R.string.sharing_on))
        assertTrue(app.choices.memory.isOn)

        // So Android marks an app that got a no.
        shadowOf(app.packageManager)
            .setShouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS, true)
        scenario!!.close()
        open()
        see(text(R.string.sharing_on))
        assertNull(askedPermissions())
    }

    @Test
    fun `it does not ask for a notification that it would not show`() {
        open()
        assertNull(askedPermissions())
        scenario!!.close()

        app.choices.link(key)
        app.choices.share(false)
        open()
        see(text(R.string.sharing_off))
        assertNull(askedPermissions())
    }

    @Test
    fun `the home network comes first, because Android asks one thing at a time`() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        app.choices.link(key)
        open()
        assertEquals(listOf(Manifest.permission.ACCESS_LOCAL_NETWORK), askedPermissions())

        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        answerPermission(PackageManager.PERMISSION_GRANTED)
        compose.waitForIdle()

        assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), askedPermissions())
    }

    @Test
    @Config(sdk = [32])
    fun `before Android 13 there is nothing to ask`() {
        app.choices.link(key)
        open()
        see(text(R.string.sharing_on))
        assertNull(askedPermissions())
    }

    private val notices get() = app.getSystemService(NotificationManager::class.java)

    /** What Android opens after a press on the button with this text. */
    private fun opened(button: Int): Intent {
        see(text(button))
        // Without what Android asked before.
        shadowOf(app).clearNextStartedActivities()
        press(button)
        return shadowOf(app).nextStartedActivity
    }

    @Test
    fun `the user can hide the notification, on the page that Android has for it`() {
        app.choices.link(key)
        open()
        see(text(R.string.notice_hide_hint))

        val page = opened(R.string.notice_hide)

        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, page.action)
        assertEquals(app.packageName, page.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertEquals("sharing", page.getStringExtra(Settings.EXTRA_CHANNEL_ID))
        assertTrue("sharing goes on", app.choices.memory.isOn)
    }

    @Test
    fun `when the user comes back from there, it says that the notification is hidden, and can show it again`() {
        app.choices.link(key)
        open()
        see(text(R.string.notice_hide))
        scenario!!.moveToState(Lifecycle.State.CREATED)
        notices.createNotificationChannel(
            NotificationChannel("sharing", "Sharing", NotificationManager.IMPORTANCE_NONE),
        )

        scenario!!.moveToState(Lifecycle.State.RESUMED)

        see(text(R.string.notice_show_hint))
        compose.onNodeWithText(text(R.string.notice_hide)).assertDoesNotExist()
        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, opened(R.string.notice_show).action)
    }

    /** Its own page has nothing to turn on then. */
    @Test
    fun `after a no to all notifications, the page of the app shows it again`() {
        shadowOf(notices).setNotificationsEnabled(false)
        app.choices.link(key)
        open()

        val page = opened(R.string.notice_show)

        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, page.action)
        assertEquals(app.packageName, page.getStringExtra(Settings.EXTRA_APP_PACKAGE))
    }

    @Test
    @Config(sdk = [25])
    fun `before Android 8 the settings of the app have to do`() {
        app.choices.link(key)
        open()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened(R.string.notice_hide).action)
    }

    @Test
    fun `while sharing is off there is no notification to hide`() {
        app.choices.link(key)
        app.choices.share(false)
        open()
        see(text(R.string.sharing_off))
        compose.onNodeWithText(text(R.string.notice_hide)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.notice_show)).assertDoesNotExist()
    }

    /** What the screen has asked Android for the last time. */
    private fun askedPermissions(): List<String>? {
        compose.waitForIdle()
        var asked: List<String>? = null
        scenario!!.onActivity { asked = shadowOf(it).lastRequestedPermission?.requestedPermissions?.toList() }
        return asked
    }

    private fun answerPermission(answer: Int) {
        compose.waitForIdle()
        scenario!!.onActivity {
            val asked = shadowOf(it).lastRequestedPermission
            val result = Intent()
                .putExtra(RequestMultiplePermissions.EXTRA_PERMISSIONS, asked.requestedPermissions)
                .putExtra(RequestMultiplePermissions.EXTRA_PERMISSION_GRANT_RESULTS, intArrayOf(answer))
            it.activityResultRegistry.dispatchResult(asked.requestCode, Activity.RESULT_OK, result)
        }
        compose.waitForIdle()
    }

    private fun answer(data: Intent) {
        scenario!!.onActivity {
            val asked = shadowOf(it).nextStartedActivityForResult
            shadowOf(it).receiveResult(asked.intent, Activity.RESULT_OK, data)
        }
    }
}
