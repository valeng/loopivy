package io.github.valeng.loopivy

import android.Manifest
import android.graphics.Color
import androidx.activity.compose.setContent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.core.Place
import io.github.valeng.loopivy.shares.FoundComputer
import io.github.valeng.loopivy.shares.ShareProblem
import io.github.valeng.loopivy.shares.SignIn
import io.github.valeng.loopivy.shares.TemporaryCopies
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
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
import org.robolectric.shadows.util.DataSource

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NetworkScreenTest {
    @get:Rule
    val compose = createTvRule()

    @get:Rule
    val disk = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<LoopivyApp>()
    private val store = LibraryStore.open(File(app.filesDir, "library"))
    private val network = FakeNetwork(disk)
    private val computers = network.computers
    private val copies = TemporaryCopies(File(app.cacheDir, "copies"))
    private val far = FarVideos(FarSource(computers, {}), copies, { _, _ -> error("Nobody plays it here") })
    private val clips = Clips(
        app,
        store,
        verify = {},
        withoutDolby = { null },
        findPlayable = { emptyList() },
        elsewhere = Elsewhere(app, far),
        onChange = {},
    )
    private val visits = network.visits
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        network.video("Films/Trips/Alps.mp4")
        network.video("Films/Trips/Sea.mp4")
        network.video("Family/Birthday.mp4")
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { activity ->
            activity.setContent {
                LoopivyScreens(emptyList(), setupSeen = true, {}, { clips }, {}, app.updates, computers = computers)
            }
        }
        compose.press(R.string.library_add_computer)
        compose.waitForText(R.string.computer_none)
    }

    @After
    fun tearDown() = scenario.close()

    @Test
    fun `a video from a computer becomes a clip, and the TV knows the computer from then on`() {
        openAddress("""\\NAS.local\Films""")
        compose.waitForFocusOn("Family")
        compose.onNodeWithText(NAS).assertIsDisplayed()
        compose.press(Key.DirectionDown)
        ok()
        compose.waitForFocusOn("Trips")
        ok()
        compose.waitForFocusOn("Alps")
        compose.onNodeWithText("$NAS › Films › Trips").assertIsDisplayed()
        ok()
        compose.waitForText(R.string.computer_copy_or_play)
        compose.text(R.string.drive_copy).assertIsFocused()
        compose.press(R.string.drive_copy)

        compose.waitForText(R.string.phone_added, "Alps")
        assertEquals(listOf("Alps"), clips.library.clips.map { it.name })
        ok()
        compose.waitForFocusOn("Alps")

        for (shown in listOf("Trips", "Films", NAS)) {
            back()
            compose.waitForFocusOn(shown)
        }
        back()
        compose.waitForText(R.string.library_title)
    }

    @Test
    fun `a video can play from the computer, without a copy`() {
        openTrips()
        ok()
        compose.press(R.string.computer_play)

        compose.waitForText(R.string.computer_linked, "Alps")
        assertEquals(Place.OnComputer(NAS, "Films/Trips/Alps.mp4"), clips.library.clips.single().place)
        assertEquals(0L, clips.storage.clipsBytes)
        ok()
        compose.waitForFocusOn("Alps")
        compose.text(R.string.computer_plays).assertIsDisplayed()
    }

    @Test
    fun `shows a picture of the video that the remote is on`() {
        addPicture(DataSource.toDataSource("MediaDataSource"), Color.GREEN)
        openTrips()

        compose.waitUntil(5_000) { scenario.showsPicture(Color.GREEN) }
        compose.text(R.string.computer_video_hint).assertIsDisplayed()
        back()
        compose.waitForFocusOn("Trips")
        assertFalse(scenario.showsPicture(Color.GREEN))
    }

    @Test
    fun `reads no more for a picture once the remote has moved on`() {
        val parts = CopyOnWriteArrayList<String>()
        val answer = CountDownLatch(1)
        network.beforePart = {
            parts += it.name
            if (it.name == "Alps.mp4") answer.await()
        }
        openTrips()
        compose.waitUntil(5_000) { parts.isNotEmpty() }
        compose.press(Key.DirectionDown)
        compose.waitForFocusOn("Sea")
        answer.countDown()

        compose.waitUntil(5_000) { "Sea.mp4" in parts }
        assertEquals(1, parts.count { it == "Alps.mp4" })
    }

    /** Windows locks an account after a few wrong tries, and every video in the list would be one. */
    @Test
    fun `a picture never signs in again after the computer has refused it`() {
        val tries = AtomicInteger()
        openTrips()
        network.trouble = { _, _ -> ShareProblem.WRONG_SIGN_IN.also { tries.incrementAndGet() } }

        for (video in listOf("Sea" to Key.DirectionDown, "Alps" to Key.DirectionUp, "Sea" to Key.DirectionDown)) {
            compose.press(video.second)
            compose.waitForFocusOn(video.first)
            compose.mainClock.advanceTimeBy(1_000)
            compose.waitForIdle()
            compose.waitUntil(5_000) { tries.get() > 0 }
        }
        assertEquals(1, tries.get())
    }

    @Test
    fun `an address that does not answer can be tried again and corrected`() {
        openAddress("nas")
        compose.waitForText(R.string.computer_no_answer, "nas")
        compose.text(R.string.computer_no_answer_hint).assertIsDisplayed()
        compose.text(R.string.phone_try_again).assertIsFocused()
        ok()
        compose.waitUntil(5_000) { compose.hasText(R.string.computer_no_answer, "nas") }
        assertTrue("nothing that failed is remembered", computers.known.isEmpty())

        back()
        compose.onNodeWithContentDescription(string(R.string.computer_address)).assertIsFocused()
            .performTextInput(".local")
        compose.press(R.string.computer_open)
        compose.waitForFocusOn("Family")
    }

    @Test
    fun `what is no address is not opened`() {
        openAddress("my computer")

        compose.text(R.string.computer_address_bad).assertIsDisplayed()
        back()
        compose.waitForFocusOn(string(R.string.computer_type))
        back()
        compose.waitForText(R.string.library_title)
        assertTrue(visits.isEmpty())
    }

    @Test
    fun `finds computers by itself, and nobody has to type an address`() {
        val answer = CountDownLatch(1)
        lookAgain { answer.await().let { listOf(attic, laptop) } }
        compose.waitForText(R.string.computer_looking)
        compose.text(R.string.computer_type).assertIsFocused()
        answer.countDown()

        compose.waitForFocusOn("LAPTOP")
        compose.press(Key.DirectionDown)
        compose.waitForFocusOn("NAS in the attic")
        compose.onNodeWithText(NAS, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.computer_forget)).assertDoesNotExist()
        ok()
        compose.waitForFocusOn("Family")
        assertEquals("only the one that was chosen", listOf(NAS), visits)

        back()
        compose.waitForFocusOn("NAS in the attic")
        compose.text(R.string.computer_forget).assertIsDisplayed()
    }

    @Test
    fun `computers that turn up later leave the remote where it is`() {
        computers.remember("attic", signIn = null)
        compose.waitForFocusOn("attic")
        compose.press(Key.DirectionDown)
        compose.waitForFocusOn(string(R.string.computer_other))

        network.neighbours = { (1..9).map { FoundComputer("PC $it", "10.0.0.$it", "10.0.0.$it") } }
        compose.mainClock.advanceTimeBy(31_000)
        compose.waitUntil(5_000) { computers.listed.size == 10 }
        compose.waitForIdle()
        compose.waitForFocusOn(string(R.string.computer_other))
        compose.text(R.string.computer_other).assertIsDisplayed()
    }

    @Test
    fun `a computer that was found and does not answer leads back to the list`() {
        lookAgain { listOf(attic, laptop) }
        compose.waitForFocusOn("LAPTOP")
        ok()
        compose.waitForText(R.string.computer_no_answer, laptop.address)

        back()
        compose.waitForFocusOn("LAPTOP")
    }

    @Test
    fun `an address outside the home network is explained`() {
        network.trouble = { _, _ -> ShareProblem.NOT_AT_HOME }
        openAddress("203.0.113.7")

        compose.waitForText(R.string.computer_not_at_home, "203.0.113.7")
        compose.text(R.string.go_back).assertIsFocused()
    }

    @Test
    fun `asks for a sign-in once it is needed, stays in the folder and remembers it`() {
        openAddress(NAS)
        compose.waitForFocusOn("Family")
        ok()
        compose.waitForText(R.string.computer_sign_in_needed, NAS)
        signIn("anna", "secret")

        compose.waitForFocusOn("Birthday")
        assertEquals("anna", computers.signInFor(NAS)?.user)
        back()
        compose.waitForFocusOn("Family")
        back()
        compose.waitForFocusOn(NAS)
        ok()
        compose.waitForFocusOn("Family")
        assertEquals(listOf(NAS, "$NAS anna secret", "$NAS anna secret"), visits)
    }

    @Test
    fun `a wrong password is asked for again, and not tried twice`() {
        var looks = 0
        network.beforeLook = { looks++ }
        network.trouble = { _, signIn ->
            when (signIn?.password) {
                "right" -> null
                null -> ShareProblem.SIGN_IN_NEEDED
                else -> ShareProblem.WRONG_SIGN_IN
            }
        }
        openAddress(NAS)
        compose.waitForText(R.string.computer_sign_in_needed, NAS)
        signIn("anna", "wrong")
        compose.waitForText(R.string.computer_sign_in_wrong, NAS)
        compose.onNodeWithContentDescription(string(R.string.computer_password)).assertIsFocused()
        assertTrue(computers.known.isEmpty())

        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        compose.mainClock.advanceTimeBy(100_000)
        compose.waitForIdle()
        assertEquals(2, looks)

        compose.onNodeWithContentDescription(string(R.string.computer_password)).performTextInput("right")
        compose.press(R.string.computer_sign_in)
        compose.waitForFocusOn("Family")
        assertEquals("$NAS anna right", visits.last())
    }

    @Test
    fun `a folder that this user may not open offers another sign-in`() {
        File(disk.root, "Locked").mkdir()
        openAddress(NAS)
        compose.waitForFocusOn("Family")
        repeat(2) { compose.press(Key.DirectionDown) }
        compose.waitForFocusOn("Locked")
        ok()
        compose.waitForText(R.string.computer_not_allowed)

        compose.press(R.string.computer_sign_in_other)
        compose.text(R.string.computer_sign_in_needed, NAS).assertIsDisplayed()
        back()
        compose.text(R.string.computer_not_allowed).assertIsDisplayed()
        back()
        compose.waitForFocusOn("Locked")
    }

    @Test
    fun `a slow computer shows that Loopivy waits, and Cancel leads back`() {
        val answer = CountDownLatch(1)
        network.beforeLook = { answer.await() }
        openAddress(NAS)
        compose.waitForText(R.string.computer_opening, NAS)
        compose.text(R.string.phone_cancel).assertIsFocused()
        ok()

        compose.onNodeWithContentDescription(string(R.string.computer_address)).assertIsFocused()
        answer.countDown()
    }

    @Test
    fun `Cancel ends a copy that waits for the computer`() {
        network.video("Films/Stuck.mp4")
        openAddress(NAS)
        compose.waitForFocusOn("Family")
        compose.press(Key.DirectionDown)
        ok()
        compose.waitForFocusOn("Trips")
        compose.press(Key.DirectionDown)
        ok()
        compose.press(R.string.drive_copy)
        compose.waitForText(R.string.phone_cancel)

        compose.press(R.string.phone_cancel)
        compose.waitForText(R.string.phone_cancelled, "Stuck")
        assertTrue(clips.library.clips.isEmpty())
    }

    @Test
    fun `forgets a computer after a question, and another one can be typed`() {
        computers.remember("attic", signIn = null)
        computers.remember(NAS, SignIn("anna", "secret"))
        compose.waitForFocusOn("attic")
        compose.press(Key.DirectionDown)
        compose.waitForFocusOn(NAS)
        compose.press(Key.DirectionRight)
        compose.text(R.string.computer_forget).assertIsFocused()
        ok()

        compose.text(R.string.computer_forget_question, NAS).assertIsDisplayed()
        compose.text(R.string.computer_forget_keep).assertIsFocused()
        compose.press(R.string.computer_forget_confirm)
        compose.waitForFocusOn("attic")
        assertEquals(listOf("attic"), computers.known)

        compose.press(Key.DirectionDown)
        compose.waitForFocusOn(string(R.string.computer_other))
        ok()
        compose.onNodeWithContentDescription(string(R.string.computer_address)).assertIsFocused()
        back()
        compose.waitForFocusOn("attic")
    }

    @Test
    fun `the arrows lead out of the fields and back`() {
        compose.press(R.string.computer_type)
        compose.press(Key.DirectionDown)
        compose.text(R.string.computer_open).assertIsFocused()
        compose.press(Key.DirectionUp)

        openAddress(NAS)
        compose.waitForFocusOn("Family")
        ok()
        compose.waitForText(R.string.computer_sign_in_needed, NAS)
        val password = compose.onNodeWithContentDescription(string(R.string.computer_password))
        compose.press(Key.DirectionRight)
        password.assertIsFocused().performTextInput("secret")
        compose.press(Key.DirectionDown)
        compose.press(R.string.computer_show_password)
        assertEquals("secret", shownIn(password))
        compose.press(R.string.computer_hide_password)
        assertEquals("\u2022".repeat(6), shownIn(password))
    }

    @Test
    fun `asks for the permission in words about shared folders`() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        back()
        compose.press(R.string.library_add_computer)
        compose.text(R.string.computer_why).assertIsDisplayed()

        scenario.refuse(Manifest.permission.ACCESS_LOCAL_NETWORK)
        compose.text(R.string.computer_blocked).assertIsDisplayed()
        assertTrue(visits.isEmpty())
    }

    /** What can be read on the screen. Compose itself still knows the password. */
    private fun shownIn(field: SemanticsNodeInteraction): String {
        val drawn = mutableListOf<TextLayoutResult>()
        assertTrue(field.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(drawn))
        return drawn.single().layoutInput.text.text
    }

    private val attic = FoundComputer("NAS in the attic", NAS, "192.168.1.5")
    private val laptop = FoundComputer("LAPTOP", "192.168.1.20", "192.168.1.20")

    /** From the start, with other computers on the network. */
    private fun lookAgain(neighbours: () -> List<FoundComputer>) {
        network.neighbours = neighbours
        back()
        compose.press(R.string.library_add_computer)
    }

    /** Opens the form first, unless it is there. */
    private fun openAddress(typed: String) {
        if (compose.hasText(R.string.computer_type)) compose.press(R.string.computer_type)
        val field = compose.onNodeWithContentDescription(string(R.string.computer_address)).assertIsFocused()
        field.performTextReplacement(typed)
        field.performImeAction()
        compose.waitForIdle()
    }

    private fun openTrips() {
        openAddress(NAS)
        compose.waitForFocusOn("Family")
        compose.press(Key.DirectionDown)
        ok()
        compose.waitForFocusOn("Trips")
        ok()
        compose.waitForFocusOn("Alps")
    }

    private fun signIn(user: String, password: String) {
        compose.onNodeWithContentDescription(string(R.string.computer_user)).assertIsFocused().run {
            performTextInput(user)
            performImeAction()
        }
        compose.onNodeWithContentDescription(string(R.string.computer_password)).assertIsFocused().run {
            performTextInput(password)
            performImeAction()
        }
        compose.waitForIdle()
    }

    private fun ok() = compose.press(Key.DirectionCenter)

    private fun back() = compose.goBack(scenario)
}
