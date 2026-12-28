package io.github.valeng.loopivy

import android.Manifest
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
import io.github.valeng.loopivy.core.FolderEntry
import io.github.valeng.loopivy.core.LibraryStore
import io.github.valeng.loopivy.shares.ShareException
import io.github.valeng.loopivy.shares.ShareProblem
import io.github.valeng.loopivy.shares.SharedFolders
import io.github.valeng.loopivy.shares.SignIn
import java.io.File
import java.io.InputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val NAS = "nas.local"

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
    private val clips = Clips(app, store, {}, { null }, findPlayable = { emptyList() }, onChange = {})

    /** Who came, as "address user password". */
    private val visits = CopyOnWriteArrayList<String>()
    private val computers = Computers(app.getSharedPreferences("test", 0), Vault { testKey(1) }) { address, signIn ->
        visits += listOfNotNull(address, signIn?.user, signIn?.password).joinToString(" ")
        FakeComputer(address, signIn)
    }

    /** What is wrong at an address. */
    private var trouble: (String, SignIn?) -> ShareProblem? = { address, _ ->
        ShareProblem.NO_ANSWER.takeIf { address != NAS }
    }
    private var beforeLook: () -> Unit = {}
    private lateinit var scenario: ActivityScenario<MainActivity>

    /** Shares the folders in [disk]. */
    private inner class FakeComputer(private val address: String, private val signIn: SignIn?) : SharedFolders {
        private val closed = CountDownLatch(1)

        override fun entriesIn(folder: File): List<FolderEntry> {
            beforeLook()
            val problem = trouble(address, signIn) ?: when {
                folder.path == "Family" && signIn == null -> ShareProblem.SIGN_IN_NEEDED
                folder.path == "Locked" -> ShareProblem.NOT_ALLOWED
                else -> null
            }
            if (problem != null) throw ShareException(problem)
            val files = File(disk.root, folder.path).listFiles() ?: throw ShareException(ShareProblem.GONE)
            return files.map { FolderEntry(it.relativeTo(disk.root), it.isDirectory, it.length()) }
        }

        override fun open(file: File): InputStream {
            if (file.name != "Stuck.mp4") return File(disk.root, file.path).inputStream()
            closed.await()
            throw ShareException(ShareProblem.NO_ANSWER)
        }

        override fun close() = closed.countDown()
    }

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        video("Films/Trips/Alps.mp4")
        video("Films/Trips/Sea.mp4")
        video("Family/Birthday.mp4")
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { activity ->
            activity.setContent {
                LoopivyScreens(emptyList(), setupSeen = true, {}, { clips }, {}, app.updates, computers = computers)
            }
        }
        compose.press(R.string.library_add_computer)
        compose.waitForIdle()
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
        compose.waitForText(R.string.library_title)
        assertTrue(visits.isEmpty())
    }

    @Test
    fun `an address outside the home network is explained`() {
        trouble = { _, _ -> ShareProblem.NOT_AT_HOME }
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
        beforeLook = { looks++ }
        trouble = { _, signIn ->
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
        beforeLook = { answer.await() }
        openAddress(NAS)
        compose.waitForText(R.string.computer_opening, NAS)
        compose.text(R.string.phone_cancel).assertIsFocused()
        ok()

        compose.onNodeWithContentDescription(string(R.string.computer_address)).assertIsFocused()
        answer.countDown()
    }

    @Test
    fun `Cancel ends a copy that waits for the computer`() {
        video("Films/Stuck.mp4")
        openAddress(NAS)
        compose.waitForFocusOn("Family")
        compose.press(Key.DirectionDown)
        ok()
        compose.waitForFocusOn("Trips")
        compose.press(Key.DirectionDown)
        ok()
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

    private fun openAddress(typed: String) {
        val field = compose.onNodeWithContentDescription(string(R.string.computer_address)).assertIsFocused()
        field.performTextReplacement(typed)
        field.performImeAction()
        compose.waitForIdle()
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

    private fun video(path: String) = File(disk.root, path).run {
        parentFile!!.mkdirs()
        writeBytes(byteArrayOf(0, 0, 0, 24) + "ftypmp42".toByteArray() + ByteArray(200_000))
    }

    private fun ok() = compose.press(Key.DirectionCenter)

    private fun back() = compose.goBack(scenario)
}
