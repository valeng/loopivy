package io.github.valeng.loopivy

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import io.github.valeng.loopivy.core.Clip
import io.github.valeng.loopivy.core.ClipSource
import io.github.valeng.loopivy.media.PictureSize
import io.github.valeng.loopivy.provider.PROJECTIVY_PACKAGE
import org.junit.Assert.assertEquals
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.util.DataSource

private const val EDGE_PIXELS = 4

/**
 * For a TV with a remote. Without touch, Android itself finds a new place for the focus when the button that had it is
 * gone. Tests start as if someone had touched the screen, and then that does not happen.
 *
 * The user has [answered] the question about new versions, which would otherwise be in front of the clips.
 */
internal fun createTvRule(answered: Boolean = true): ComposeTestRule {
    InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    if (answered) ApplicationProvider.getApplicationContext<LoopivyApp>().dailyLook.turn(on = false)
    return createEmptyComposeRule()
}

/** What the user does with the remote, and what is on the screen. */
internal fun string(@StringRes id: Int, vararg arguments: Any): String =
    ApplicationProvider.getApplicationContext<Application>().getString(id, *arguments)

/** What the question says before the wallpaper is deleted. */
internal fun aboutWallpaper(@StringRes detail: Int): String = string(R.string.delete_wallpaper) + " " + string(detail)

internal fun ComposeTestRule.text(@StringRes id: Int, vararg arguments: Any): SemanticsNodeInteraction =
    onNodeWithText(string(id, *arguments))

internal fun ComposeTestRule.hasText(@StringRes id: Int, vararg arguments: Any): Boolean =
    onAllNodesWithText(string(id, *arguments)).fetchSemanticsNodes().isNotEmpty()

/** Whether the button is white, which is how the user sees where the remote is. Having the focus is not enough. */
internal fun ActivityScenario<MainActivity>.shows(button: SemanticsNodeInteraction): Boolean {
    val bounds = button.assertIsFocused().fetchSemanticsNode().boundsInWindow
    return screen().getPixel(bounds.left.toInt() + EDGE_PIXELS, bounds.center.y.toInt()) == Color.WHITE
}

/** In the middle of the clip, where its picture is. */
internal fun ActivityScenario<MainActivity>.colorOf(tile: SemanticsNodeInteraction): Int {
    val middle = tile.fetchSemanticsNode().boundsInWindow.center
    return screen().getPixel(middle.x.toInt(), middle.y.toInt())
}

/** Gives Android a picture of this [color] for the video in [source]. */
internal fun addPicture(source: DataSource, color: Int) = PictureSize.SMALL.run {
    val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    picture.eraseColor(color)
    ShadowMediaMetadataRetriever.addScaledFrame(source, -1, width, height, picture)
}

/** Whether a picture of this [color] is next to the list of videos. */
internal fun ActivityScenario<MainActivity>.showsPicture(color: Int): Boolean =
    screen().run { getPixel(width * 7 / 8, height * 2 / 5) } == color

private fun ActivityScenario<MainActivity>.screen(): Bitmap {
    lateinit var picture: Bitmap
    onActivity {
        val screen = it.window.decorView
        picture = Bitmap.createBitmap(screen.width, screen.height, Bitmap.Config.ARGB_8888)
        screen.draw(Canvas(picture))
    }
    return picture
}

/** Puts the focus on the button and presses OK. */
internal fun ComposeTestRule.press(@StringRes id: Int) {
    text(id).requestFocus()
    text(id).assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
}

/** From the clips, whether there are any or not. */
internal fun ComposeTestRule.addFromPhone() {
    if (hasText(R.string.library_add_clip)) press(R.string.library_add_clip)
    press(R.string.library_add)
}

/** Small files that count as videos for a library that does not check them. */
internal fun Clips.addAll(vararg names: String) =
    names.forEach { add(ClipSource(it, 1, byteArrayOf(1).inputStream())) {} }

/** Buttons that lead nowhere, unless the test wants to know about them. */
internal fun libraryWays(
    toPlaylists: () -> Unit = {},
    toSchedules: () -> Unit = {},
    toManage: (Clip) -> Unit = {},
) = LibraryWays({}, {}, {}, toPlaylists, toSchedules, toManage, {}, {})

/** Opens the app with only this screen. */
internal fun ComposeTestRule.show(screen: @Composable () -> Unit): ActivityScenario<MainActivity> =
    ActivityScenario.launch(MainActivity::class.java).also { scenario ->
        scenario.onActivity { it.setContent { screen() } }
        waitForIdle()
    }

/** What the remote is on in the panel in front of the screen. The screen behind it keeps its own focus. */
internal fun ComposeTestRule.inDialog(): SemanticsNodeInteraction =
    onNode(isFocused() and hasAnyAncestor(isDialog())).assertIsDisplayed()

internal fun ComposeTestRule.pressInDialog(key: Key) {
    inDialog().performKeyInput { pressKey(key) }
    waitForIdle()
}

internal fun ComposeTestRule.waitForText(@StringRes id: Int, vararg arguments: Any) =
    waitUntil(timeoutMillis = 5_000) { hasText(id, *arguments) }

/** Presses [key] on whatever has the focus. */
internal fun ComposeTestRule.press(key: Key) {
    onNode(isFocused()).performKeyInput { pressKey(key) }
    waitForIdle()
}

internal fun ComposeTestRule.goBack(scenario: ActivityScenario<MainActivity>) {
    scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    waitForIdle()
}

internal fun ComposeTestRule.waitForPart(text: String) = waitUntil(8_000) {
    onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
}

internal fun ComposeTestRule.waitForFocusOn(name: String) = waitUntil(8_000) {
    onAllNodes(isFocused() and hasText(name)).fetchSemanticsNodes().isNotEmpty()
}

internal fun Application.installProjectivy() =
    shadowOf(packageManager).installPackage(PackageInfo().apply { packageName = PROJECTIVY_PACKAGE })

/** As the user does in the settings of the TV. */
internal fun Application.letReadNotifications(vararg packages: String) {
    val listeners = packages.joinToString(":") { "$it/$it.Listener" }
    Settings.Secure.putString(contentResolver, "enabled_notification_listeners", listeners)
}

/** Says no when Android asks for [permission], which has to be the last thing that was asked. */
internal fun ActivityScenario<MainActivity>.refuse(permission: String) {
    onActivity {
        val asked = shadowOf(it).lastRequestedPermission
        assertEquals(listOf(permission), asked?.requestedPermissions?.toList())
        val no = Intent()
            .putExtra(RequestMultiplePermissions.EXTRA_PERMISSIONS, asked.requestedPermissions)
            .putExtra(
                RequestMultiplePermissions.EXTRA_PERMISSION_GRANT_RESULTS,
                intArrayOf(PackageManager.PERMISSION_DENIED),
            )
        it.activityResultRegistry.dispatchResult(asked.requestCode, Activity.RESULT_OK, no)
    }
}
