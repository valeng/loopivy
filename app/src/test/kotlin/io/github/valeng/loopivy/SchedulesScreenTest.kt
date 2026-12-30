package io.github.valeng.loopivy

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.activity.ComponentDialog
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.Occasion
import io.github.valeng.loopivy.core.Playlist
import io.github.valeng.loopivy.core.Schedule
import io.github.valeng.loopivy.core.edit
import io.github.valeng.loopivy.core.play
import io.github.valeng.loopivy.core.toggleApp
import java.io.File
import java.util.Calendar
import java.util.GregorianCalendar
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowSettings

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SchedulesScreenTest {
    @get:Rule
    val compose = createTvRule()

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private val folder = File(app.filesDir, "library")

    /** A Tuesday evening. */
    private var now = GregorianCalendar(2026, Calendar.DECEMBER, 29, 20, 0)
    private val clips = Clips(app, LibraryStore.open(folder), verify = {}, now = { now }, onChange = {})
    private lateinit var scenario: ActivityScenario<MainActivity>
    private var left = 0

    @After
    fun tearDown() = scenario.close()

    @Test
    fun `a schedule is made with the remote alone`() {
        ShadowSettings.set24HourTimeFormat(true)
        open("Sea", "Forest")
        compose.text(R.string.schedules_about).assertIsDisplayed()
        compose.press(Key.DirectionCenter)

        compose.onNode(hasText(string(R.string.schedule_choose))).assertIsFocused()
        compose.press(Key.DirectionCenter)
        compose.inDialog().assertTextContains("Sea").assertIsOff()
        compose.pressInDialog(Key.DirectionDown)
        compose.pressInDialog(Key.DirectionCenter)
        waitFor { wallpaperIds == listOf(idOf("Forest")) }
        compose.inDialog().assertTextContains("Forest").assertTextContains("1").assertIsOn()
        compose.pressInDialog(Key.DirectionUp)
        compose.pressInDialog(Key.DirectionCenter)
        waitFor { wallpaperIds == listOf(idOf("Forest"), idOf("Sea")) }
        compose.inDialog().assertTextContains("Sea").assertTextContains("2")
        compose.pressInDialog(Key.DirectionRight)
        compose.inDialog().assertTextEquals(string(R.string.playlist_done))
        compose.pressInDialog(Key.DirectionCenter)
        button("Forest, Sea").assertIsFocused()

        compose.press(Key.DirectionDown)
        chooseTime(from = "00:00", to = "18:00", presses = 36)
        waitFor { startMinute == 18 * 60 }
        compose.press(Key.DirectionRight)
        chooseTime(from = "00:00", to = "23:30", presses = 47)
        waitFor { endMinute == 23 * 60 + 30 }

        pressOn("Fri")
        pressOn("Sat")
        waitFor { days == setOf(5, 6) }
        pressOn("Dec")
        pressOn("Jan")
        waitFor { months == setOf(12, 1) }
        compose.onNodeWithText("18:00–23:30 · Fri–Sat · Dec–Jan").assertIsDisplayed()

        compose.press(R.string.playlist_done)
        button("18:00–23:30 · Fri–Sat · Dec–Jan").assertIsFocused()
        compose.onNodeWithText("Forest, Sea", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `days and months are blue while they are chosen`() {
        open("Sea", made = { edit(evening().copy(days = setOf(2))) { this } })
        compose.press(Key.DirectionCenter)
        chip("Tue").assertIsOn()
        chip("Wed").assertIsOff()

        pressOn("Tue")
        waitFor { days.isEmpty() }
        chip("Tue").assertIsOff().assertIsFocused()
    }

    @Test
    fun `playlists can be chosen too, one can be taken out again, and Back closes the list`() {
        open("Sea", "Forest", made = {
            edit(Playlist("p", "All", clips.library.clips.map { it.id })) { this }
            edit(evening()) { this }
        })
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionCenter)
        compose.inDialog().assertTextContains("Sea").assertTextContains("1")
        compose.pressInDialog(Key.DirectionCenter)
        waitFor { wallpaperIds.isEmpty() }
        compose.inDialog().assertTextContains("Sea").assertIsOff()
        compose.pressInDialog(Key.DirectionUp)
        compose.inDialog().assertTextContains("All")
        compose.pressInDialog(Key.DirectionCenter)
        waitFor { wallpaperIds == listOf("p") }

        scenario.onActivity {
            (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed()
        }
        compose.waitForIdle()
        button("All").assertIsFocused()
    }

    @Test
    fun `a schedule can be for an idle TV, or for something that plays`() {
        open("Sea", made = { edit(evening().copy(startMinute = 0)) { this } })
        compose.press(Key.DirectionCenter)
        openOccasions(string(R.string.schedule_any_occasion))

        compose.inDialog().assertTextContains(string(R.string.schedule_any_occasion)).assertIsOn()
        compose.pressInDialog(Key.DirectionDown)
        compose.pressInDialog(Key.DirectionCenter)
        waitFor { occasion == Occasion.IDLE }
        compose.inDialog().assertTextContains(string(R.string.schedule_while_idle)).assertIsOn()
        compose.pressInDialog(Key.DirectionDown)
        compose.pressInDialog(Key.DirectionCenter)
        waitFor { occasion == Occasion.PLAYING }
        compose.pressInDialog(Key.DirectionRight)
        // The hint above the button must leave room for its text.
        compose.inDialog().assertTextEquals(string(R.string.playlist_done)).assertHeightIsAtLeast(44.dp)
        compose.pressInDialog(Key.DirectionCenter)

        button(string(R.string.schedule_while_playing)).assertIsFocused()
        compose.goBack(scenario)
        button(string(R.string.schedule_while_playing)).assertIsFocused()
        compose.text(R.string.schedule_on).assertDoesNotExist()
    }

    @Test
    fun `a schedule can be for some of the apps on the TV, which are listed by name`() {
        installApps("tv.games" to "Games", "tv.films" to "films")
        open("Sea", made = { edit(evening()) { this } })
        compose.press(Key.DirectionCenter)
        openOccasions(string(R.string.schedule_any_occasion))
        compose.waitUntil(5_000) { compose.onAllNodesWithText("films").fetchSemanticsNodes().isNotEmpty() }

        repeat(3) { compose.pressInDialog(Key.DirectionDown) }
        compose.inDialog().assertTextContains("films").assertIsOff()
        compose.pressInDialog(Key.DirectionCenter)
        waitFor { apps == setOf("tv.films") }
        compose.pressInDialog(Key.DirectionDown)
        compose.pressInDialog(Key.DirectionCenter)
        waitFor { apps == setOf("tv.films", "tv.games") && occasion == Occasion.APP }
        compose.pressInDialog(Key.DirectionRight)
        compose.pressInDialog(Key.DirectionCenter)
        button(string(R.string.schedule_on_app, "films, Games")).assertIsFocused()

        compose.press(Key.DirectionCenter)
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Games").fetchSemanticsNodes().isNotEmpty() }
        compose.inDialog().assertTextContains("films").assertIsOn()
    }

    @Test
    fun `an app that is gone can be taken out, and then the schedule is for any occasion`() {
        open("Sea", made = { edit(evening().toggleApp("tv.gone")) { this } })
        compose.onNodeWithText("Remote on tv.gone · ", substring = true).assertIsDisplayed()
        compose.press(Key.DirectionCenter)
        openOccasions(string(R.string.schedule_on_app, "tv.gone"))

        compose.inDialog().assertTextContains("tv.gone").assertIsOn()
        compose.pressInDialog(Key.DirectionCenter)
        waitFor { apps.isEmpty() && occasion == Occasion.ANY }
        compose.inDialog().assertIsDisplayed()
    }

    @Test
    fun `a time that is not on the half hour is in the list of times`() {
        ShadowSettings.set24HourTimeFormat(true)
        open("Sea", made = { edit(evening().copy(startMinute = 18 * 60 + 10)) { this } })
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionDown)
        chooseTime(from = "18:10", to = "18:30", presses = 1)
        waitFor { startMinute == 18 * 60 + 30 }
    }

    /** Android gives the focus away by itself in a new window. When it went to a row above, the list scrolled there. */
    @Test
    fun `the list of times opens with all of the chosen row in sight, also late in the day`() {
        ShadowSettings.set24HourTimeFormat(true)
        open("Sea", made = { edit(evening().copy(startMinute = 23 * 60 + 30)) { this } })
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)

        val row = compose.inDialog().assertTextEquals("23:30").fetchSemanticsNode()
        assertEquals("in sight", row.size.height.toFloat(), row.boundsInRoot.height, 1f)
    }

    @Test
    fun `the list says what is on now, and any schedule can be put first`() {
        open("Sea", "Forest", made = {
            edit(evening()) { this }
            edit(Schedule("winter", listOf(idOf("Forest")), months = setOf(12))) { this }
        })
        button("Dec").assertIsFocused()
        compose.onNode(hasText(string(R.string.schedule_on))).assertIsDisplayed()
        compose.onNode(hasText("Dec") and hasText(string(R.string.schedule_on))).assertIsDisplayed()
        compose.press(Key.DirectionCenter)
        compose.text(R.string.schedule_put_first).assertDoesNotExist()
        compose.goBack(scenario)

        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        compose.press(R.string.schedule_put_first)
        compose.waitUntil(5_000) { clips.library.schedules.first().id == "evening" }
        compose.waitForIdle()
        compose.text(R.string.playlist_done).assertIsFocused()
        compose.text(R.string.schedule_on).assertIsDisplayed()
    }

    @Test
    fun `a schedule goes only after a yes, and its clip stays`() {
        open("Sea", made = { edit(evening()) { this } })
        compose.press(Key.DirectionCenter)
        compose.press(R.string.schedule_delete)
        compose.text(R.string.delete_keep).assertIsFocused()
        compose.press(R.string.delete_keep)
        assertEquals(1, clips.library.schedules.size)

        compose.press(R.string.schedule_delete)
        compose.press(R.string.library_delete)
        compose.waitUntil(5_000) { clips.library.schedules.isEmpty() }
        assertEquals(1, clips.library.clips.size)
        compose.waitForText(R.string.schedules_about)
    }

    @Test
    fun `a new schedule without a change leaves nothing behind`() {
        open("Sea", made = { edit(evening()) { this } })
        compose.press(R.string.schedules_new)
        compose.text(R.string.schedule_choose).assertIsDisplayed()
        compose.text(R.string.schedule_delete).assertDoesNotExist()
        compose.goBack(scenario)
        assertEquals(1, clips.library.schedules.size)
        assertEquals(0, left)
    }

    @Test
    fun `a schedule whose clip was deleted says so`() {
        open("Sea", "Forest", made = {
            edit(evening()) { this }
            delete(idOf("Sea"))
        })
        compose.onNodeWithText(string(R.string.schedule_nothing), useUnmergedTree = true).assertIsDisplayed()
        compose.text(R.string.schedule_on).assertDoesNotExist()
        compose.press(Key.DirectionCenter)
        compose.text(R.string.schedule_choose).assertIsDisplayed()
    }

    @Test
    fun `everything is inside the overscan margin`() {
        open("Sea", made = {
            edit(evening()) { this }
            edit(Schedule("winter", listOf(idOf("Sea")), months = setOf(12))) { this }
        })
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        for (last in listOf(compose.text(R.string.playlist_done), chip("Dec"))) {
            val bounds = last.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$bounds", bounds.bottom / 2 <= 513f)
        }
    }

    @Test
    fun `the clips say what a schedule plays now, and what is the wallpaper without one`() {
        clips.addAll("Sea", "Forest", "Alps", "City")
        clips.change { edit(evening().copy(wallpaperIds = listOf(idOf("Forest"), idOf("City")))) { this } }
        scenario = compose.show { LibraryScreen(clips, "1.2.3", libraryWays(toSchedules = { left++ })) }

        compose.text(R.string.library_scheduled).assertIsDisplayed()
        compose.press(Key.DirectionLeft)
        compose.text(R.string.library_unscheduled).assertIsDisplayed()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionRight)
        compose.text(R.string.library_hint).assertIsDisplayed()

        compose.press(Key.DirectionCenter)
        compose.waitUntil(5_000) { clips.library.chosenClipId == idOf("Alps") }
        compose.waitForText(R.string.library_unscheduled)

        compose.press(Key.DirectionDown)
        compose.press(R.string.schedules_title)
        assertEquals("the way to the schedules", 1, left)
    }

    @Test
    fun `the playlists say it too`() {
        clips.addAll("Sea", "Forest")
        clips.change { edit(Playlist("day", "Day", listOf(idOf("Sea")))) { this } }
        clips.change { edit(Playlist("late", "Evening", listOf(idOf("Forest")))) { this } }
        clips.change { play("day") }
        clips.change { edit(evening().copy(wallpaperIds = listOf("late", idOf("Sea")))) { this } }
        scenario = compose.show { PlaylistsScreen(clips) {} }

        compose.onNode(hasText("Day") and hasText(string(R.string.library_unscheduled))).assertIsDisplayed()
        compose.onNode(hasText("Evening") and hasText(string(R.string.library_scheduled))).assertIsDisplayed()

        now = GregorianCalendar(2026, Calendar.DECEMBER, 29, 12, 0)
        compose.press(Key.DirectionCenter)
        compose.text(R.string.library_wallpaper).assertIsDisplayed()
    }

    private fun openOccasions(now: String) {
        button(now).requestFocus()
        button(now).assertIsFocused()
        compose.press(Key.DirectionCenter)
    }

    /** Pairs of a package name and what the user sees. */
    private fun installApps(vararg apps: Pair<String, String>) {
        for ((id, label) in apps) {
            val packages = shadowOf(app.packageManager)
            val screen = ComponentName(id, "$id.Main")
            packages.installPackage(
                PackageInfo().apply {
                    packageName = id
                    applicationInfo = ApplicationInfo().apply {
                        packageName = id
                        nonLocalizedLabel = label
                    }
                },
            )
            packages.addActivityIfNotPresent(screen)
            packages.addIntentFilterForActivity(
                screen,
                IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER) },
            )
        }
    }

    /** Opens the list of times, goes [presses] rows and chooses. */
    private fun chooseTime(from: String, to: String, presses: Int) {
        compose.press(Key.DirectionCenter)
        compose.inDialog().assertTextEquals(from)
        repeat(presses) { compose.pressInDialog(Key.DirectionDown) }
        compose.inDialog().assertTextEquals(to)
        compose.pressInDialog(Key.DirectionCenter)
    }

    private fun evening() = Schedule("evening", listOf(idOf("Sea")), startMinute = 18 * 60)

    private fun schedule() = clips.library.schedules.singleOrNull()

    private fun waitFor(isSo: Schedule.() -> Boolean) {
        compose.waitUntil(5_000) { schedule()?.isSo() == true }
        compose.waitForIdle()
    }

    private fun idOf(name: String) = clips.library.clips.single { it.name == name }.id

    private fun button(text: String) = compose.onNode(hasText(text) and hasClickAction())

    private fun chip(text: String) = compose.onNode(hasText(text) and isToggleable())

    private fun pressOn(name: String) {
        chip(name).requestFocus()
        chip(name).assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
    }

    private fun open(vararg names: String, made: LibraryStore.() -> Unit = {}) {
        clips.addAll(*names)
        clips.change { made() }
        scenario = compose.show { SchedulesScreen(clips) { left++ } }
    }
}
