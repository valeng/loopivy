package io.github.valeng.loopivy

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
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

private const val EDGE_PIXELS = 4

/**
 * For a TV with a remote. Without touch, Android itself finds a new place for the focus when the button that had it is
 * gone. Tests start as if someone had touched the screen, and then that does not happen.
 */
internal fun createTvRule(): ComposeTestRule {
    InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    return createEmptyComposeRule()
}

/** What the user does with the remote, and what is on the screen. */
internal fun string(@StringRes id: Int, vararg arguments: Any): String =
    ApplicationProvider.getApplicationContext<Application>().getString(id, *arguments)

internal fun ComposeTestRule.text(@StringRes id: Int, vararg arguments: Any): SemanticsNodeInteraction =
    onNodeWithText(string(id, *arguments))

internal fun ComposeTestRule.hasText(@StringRes id: Int, vararg arguments: Any): Boolean =
    onAllNodesWithText(string(id, *arguments)).fetchSemanticsNodes().isNotEmpty()

/** Whether the button is white, which is how the user sees where the remote is. Having the focus is not enough. */
internal fun ActivityScenario<MainActivity>.shows(button: SemanticsNodeInteraction): Boolean {
    val bounds = button.assertIsFocused().fetchSemanticsNode().boundsInWindow
    var edge = 0
    onActivity {
        val screen = it.window.decorView
        val picture = Bitmap.createBitmap(screen.width, screen.height, Bitmap.Config.ARGB_8888)
        screen.draw(Canvas(picture))
        edge = picture.getPixel(bounds.left.toInt() + EDGE_PIXELS, bounds.center.y.toInt())
    }
    return edge == Color.WHITE
}

/** Puts the focus on the button and presses OK. */
internal fun ComposeTestRule.press(@StringRes id: Int) {
    text(id).requestFocus()
    text(id).assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
}

internal fun ComposeTestRule.waitForText(@StringRes id: Int, vararg arguments: Any) =
    waitUntil(timeoutMillis = 5_000) { hasText(id, *arguments) }
