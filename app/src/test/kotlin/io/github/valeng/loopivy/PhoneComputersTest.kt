package io.github.valeng.loopivy

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.companion.ComputerException
import io.github.valeng.loopivy.companion.ComputerProblem
import io.github.valeng.loopivy.shares.FoundComputer
import io.github.valeng.loopivy.shares.ShareProblem
import io.github.valeng.loopivy.shares.SignIn
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhoneComputersTest {
    @get:Rule
    val disk = TemporaryFolder()

    private val network = FakeNetwork(disk)
    private val phone = PhoneComputers(network.computers) { _, _ -> error("Nobody plays it here") }

    @Before
    fun setUp() {
        network.video("Films/Alps.mp4")
        network.video("Family/Birthday.mp4")
        network.computers.remember(NAS, SignIn("anna", "secret"))
    }

    @Test
    fun `opens the folders of a computer with the sign-in that the TV remembers, and signs in once`() {
        assertEquals(mapOf(NAS to NAS), phone.listed)
        assertEquals(listOf("Family", "Films"), phone.look(NAS, File("")).content.folders.map(File::getName))
        val family = phone.look(NAS, File("Family"))
        assertEquals(File("Family"), family.folder)
        assertEquals("Birthday", family.content.videos.single().name)
        assertEquals(200_012, phone.open(NAS, File("Family/Birthday.mp4")).use { it.readBytes() }.size)

        assertEquals(listOf("$NAS anna secret"), network.visits)
    }

    @Test
    fun `finds others on the home network, without opening them`() {
        network.neighbours = { listOf(FoundComputer("LAPTOP", "10.0.0.2", "10.0.0.2")) }
        phone.find()

        assertEquals(mapOf(NAS to NAS, "10.0.0.2" to "LAPTOP"), phone.listed)
        assertEquals(emptyList<String>(), network.visits)
    }

    @Test
    fun `a folder that is gone leads to what the computer shares`() {
        assertEquals(File(""), phone.look(NAS, File("Films/Gone")).folder)
    }

    @Test
    fun `says what is wrong in a way that the phone knows`() {
        val problems = mapOf(
            ShareProblem.NO_ANSWER to ComputerProblem.NO_ANSWER,
            ShareProblem.NOT_AT_HOME to ComputerProblem.NOT_AT_HOME,
            ShareProblem.SIGN_IN_NEEDED to ComputerProblem.SIGN_IN_NEEDED,
            ShareProblem.NOT_ALLOWED to ComputerProblem.NOT_ALLOWED,
        )
        for ((there, here) in problems) {
            network.trouble = { _, _ -> there }
            assertEquals(here, problemAt(NAS))
        }

        network.trouble = { _, _ -> null }
        assertEquals("it can be tried again", File("Films"), phone.look(NAS, File("Films")).folder)
    }

    /** Windows locks an account after a few wrong tries, and every press on the phone would be one. */
    @Test
    fun `a sign-in that failed is not tried again`() {
        var tries = 0
        network.trouble = { _, _ -> ShareProblem.WRONG_SIGN_IN.also { tries++ } }

        repeat(3) { assertEquals(ComputerProblem.WRONG_SIGN_IN, problemAt(NAS)) }
        assertEquals(1, tries)
    }

    @Test
    fun `a new computer opens as a guest first, then with the sign-in from the phone, and the TV remembers both`() {
        network.computers.forget(NAS)
        assertEquals(listOf("Family", "Films"), phone.look(NAS, File("")).content.folders.map(File::getName))
        assertEquals(mapOf(NAS to NAS), phone.listed)
        assertEquals(ComputerProblem.SIGN_IN_NEEDED, problemAt(NAS, "Family"))

        phone.signIn(NAS, "ben", "other")
        assertEquals(File("Family"), phone.look(NAS, File("Family")).folder)
        assertEquals(listOf(NAS, "$NAS ben other"), network.visits)
        assertEquals("ben other", remembered())
    }

    @Test
    fun `a wrong sign-in from the phone is tried once, and leaves the one that the TV remembers`() {
        network.trouble = { _, signIn -> ShareProblem.WRONG_SIGN_IN.takeIf { signIn?.password == "typo" } }
        phone.look(NAS, File(""))
        phone.signIn(NAS, "anna", "typo")

        assertEquals(ComputerProblem.WRONG_SIGN_IN, problemAt(NAS))
        assertEquals("back to the one that works", File("Family"), phone.look(NAS, File("Family")).folder)
        assertEquals(listOf("$NAS anna secret", "$NAS anna typo"), network.visits)
        assertEquals("anna secret", remembered())

        PhoneComputers(network.computers) { _, _ -> error("Nobody plays it here") }.run {
            signIn(NAS, "anna", "typo")
            assertThrows(ComputerException::class.java) { look(NAS, File("")) }
            assertEquals("also right after the page opened", File("Family"), look(NAS, File("Family")).folder)
        }
    }

    /** Two wrong ones in turn would lock the user out just as well. */
    @Test
    fun `after a wrong sign-in from the phone, a remembered one that failed is not tried again either`() {
        var tries = 0
        network.trouble = { _, _ -> ShareProblem.WRONG_SIGN_IN.also { tries++ } }
        problemAt(NAS)
        phone.signIn(NAS, "anna", "typo")

        repeat(3) { assertEquals(ComputerProblem.WRONG_SIGN_IN, problemAt(NAS)) }
        assertEquals("one each", 2, tries)
    }

    @Test
    fun `a sign-in from the phone stays while the computer does not answer`() {
        network.trouble = { _, _ -> ShareProblem.NO_ANSWER }
        phone.signIn(NAS, "ben", "other")
        assertEquals(ComputerProblem.NO_ANSWER, problemAt(NAS))

        network.trouble = { _, _ -> null }
        phone.look(NAS, File("Family"))
        assertEquals("ben other", remembered())
    }

    @Test
    fun `closes the computers that were opened`() {
        network.computers.remember("attic", signIn = null)
        phone.look(NAS, File(""))
        phone.close()

        val deadline = System.nanoTime() + 5_000_000_000
        while (network.closed == 0 && System.nanoTime() < deadline) Thread.sleep(5)
        assertEquals(1, network.closed)
    }

    private fun remembered() = network.computers.signInFor(NAS)?.run { "$user $password" }

    private fun problemAt(computer: String, folder: String = "") =
        assertThrows(ComputerException::class.java) { phone.look(computer, File(folder)) }.problem
}
