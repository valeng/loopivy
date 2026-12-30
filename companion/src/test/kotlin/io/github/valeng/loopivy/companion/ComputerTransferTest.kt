package io.github.valeng.loopivy.companion

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.core.DriveFolder
import io.github.valeng.loopivy.core.DriveVideo
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val NAS = "nas.local"
private const val ACCEPTED = 202
private const val SIGN_IN = 401
private const val FORBIDDEN = 403
private const val BUSY = 409
private const val UNREADABLE = 422

@RunWith(AndroidJUnit4::class)
internal class ComputerTransferTest : PhonePageFixture() {
    private val video = byteArrayOf(0, 0, 0, 24) + "ftypmp42".toByteArray() + ByteArray(300_000) { it.toByte() }
    private val trips = File("Films/Mökki & co")
    private val alps = File(trips, "Alps.mp4")

    init {
        computers.listed = mapOf("attic" to "attic", NAS to "Mökki")
        computers.folders[trips] = DriveFolder(listOf(File(trips, "Winter")), listOf(DriveVideo(alps, 300_012)))
        computers.videos[alps] = video
    }

    @Test
    fun `the phone sees the computers that the TV knows, and then the ones that it finds`() {
        computers.neighbours = mapOf("10.0.0.2" to "LAPTOP")
        val session = connect()
        val known = listOf("attic" to "attic", NAS to "Mökki")

        assertEquals("at once", known, computersIn(request("GET", "computers", session).text))
        assertEquals(known + ("10.0.0.2" to "LAPTOP"), computersIn(request("GET", "found", session).text))
        for (path in listOf("computers", "found")) {
            assertEquals(FORBIDDEN, request("GET", path, session = "guess").status)
        }
    }

    private fun computersIn(list: String) = JSONArray(list).run {
        List(length()) { getJSONObject(it).run { getString("address") to getString("name") } }
    }

    @Test
    fun `the phone opens a folder and sees what is in it`() {
        val folder = JSONObject(open("$NAS/Films/Mökki & co", connect()).text)

        assertEquals("$NAS/Films/Mökki & co", folder.getString("path"))
        assertEquals("""["Winter"]""", folder.getJSONArray("folders").toString())
        val video = folder.getJSONArray("videos").getJSONObject(0)
        assertEquals("Alps.mp4", video.getString("file"))
        assertEquals("Alps", video.getString("name"))
        assertEquals(300_012, video.getInt("bytes"))
        assertEquals(1, folder.getJSONArray("videos").length())
        assertEquals(FORBIDDEN, open(NAS, session = "guess").status)
    }

    /** Someone can delete the folder on the computer while the phone shows it. */
    @Test
    fun `the phone sees what the computer shares, also when a folder is gone`() {
        computers.folders[File("")] = DriveFolder(listOf(File("Films")), emptyList())
        val session = connect()

        for (place in listOf(NAS, "$NAS/Gone/Deeper")) {
            val folder = JSONObject(open(place, session).text)
            assertEquals(NAS, folder.getString("path"))
            assertEquals("""["Films"]""", folder.getJSONArray("folders").toString())
        }
    }

    @Test
    fun `a computer that cannot be read is explained, and the phone knows when a sign-in helps`() {
        val session = connect()
        val signInHelps = setOf(
            ComputerProblem.SIGN_IN_NEEDED,
            ComputerProblem.WRONG_SIGN_IN,
            ComputerProblem.NOT_ALLOWED,
        )
        for (problem in ComputerProblem.entries) {
            computers.problem = problem
            val answer = open(NAS, session)
            assertEquals("$problem", if (problem in signInHelps) SIGN_IN else UNREADABLE, answer.status)
            assertEquals(problem.name, answer.text)
        }
    }

    @Test
    fun `the phone can type the address of a new computer`() {
        val session = connect()

        val address = address("""\\Attic.local\Films""", session)
        assertEquals("attic.local", address.text)
        assertEquals("attic.local", JSONObject(open(address.text, session).text).getString("path"))
        assertEquals(listOf("attic.local"), computers.asked)

        val wrong = address("my computer", session)
        assertEquals(UNREADABLE, wrong.status)
        assertEquals("NO_ADDRESS", wrong.text)
        assertEquals(FORBIDDEN, address("attic.local", session = "guess").status)
    }

    @Test
    fun `the TV copies a video by itself`() {
        val session = connect()

        assertEquals(ACCEPTED, copy("$NAS/Films/Mökki & co/Alps.mp4", session).status)
        waitFor { page.state.transfer is Transfer.Added }
        assertEquals("Alps", library.receivedName)
        assertArrayEquals(video, library.received)
        assertEquals("added", transferSeenBy(session).getString("status"))
        assertTrue(states.any { (it.transfer as? Transfer.Receiving)?.percent in 1..99 })
        assertEquals(FORBIDDEN, copy("$NAS/$alps", session = "guess").status)
    }

    @Test
    fun `a video can play from the computer, and the TV does not fetch it`() {
        val session = connect()

        assertEquals(ACCEPTED, play("$NAS/$alps", session).status)
        waitFor { page.state.transfer == Transfer.Linked("Alps", ClipSpot.COMPUTER) }
        assertEquals(listOf("$NAS/$alps"), computers.played)
        assertNull(library.received)
        assertTrue("the user sees that the TV looks at it", states.any { it.transfer is Transfer.Checking })
        assertEquals("added", transferSeenBy(session).getString("status"))
        assertEquals(FORBIDDEN, play("$NAS/$alps", session = "guess").status)
    }

    @Test
    fun `a video that cannot play from the computer is explained`() {
        computers.refuse = IOException("Only a copy plays")
        val session = connect()

        for ((place, reason) in listOf("$NAS/$alps" to "IOException", "$NAS/$trips/Gone.mp4" to "GONE")) {
            play(place, session)
            waitFor { (page.state.transfer as? Transfer.Failed)?.reason == reason }
        }
        assertEquals(emptyList<String>(), computers.played)
    }

    @Test
    fun `what is no address is left alone`() {
        val session = connect()

        for (place in listOf("", "/Films", "my computer/Films", """\\nas\Films""", "NAS/Films")) {
            assertEquals(place, UNREADABLE, open(place, session).status)
            assertEquals(place, ACCEPTED, copy(place, session).status)
            waitFor { page.state.transfer is Transfer.Failed }
        }
        assertTrue(computers.asked.isEmpty())
    }

    @Test
    fun `only what the folder shows as a video is copied`() {
        computers.videos[File(trips, "notes.txt")] = video
        val session = connect()

        for (place in listOf("$NAS/$trips/notes.txt", "$NAS/$trips/Gone.mp4", NAS, "")) {
            copy(place, session)
            waitFor { page.state.transfer is Transfer.Failed }
            assertNull(library.received)
            assertEquals("GONE", (page.state.transfer as Transfer.Failed).reason)
        }
    }

    @Test
    fun `a file that is no video is refused before it is copied`() {
        computers.videos[alps] = "just a text".toByteArray()

        copy("$NAS/$alps", connect())
        waitFor { page.state.transfer is Transfer.Failed }
        assertEquals("NotAVideoException", (page.state.transfer as Transfer.Failed).reason)
    }

    @Test
    fun `Cancel on the phone ends a copy that waits for the computer, and only one runs at a time`() {
        val stopped = CountDownLatch(1)
        computers.onStop = { stopped.countDown() }
        computers.beforeOpen = {
            stopped.await()
            throw IOException("Closed")
        }
        val session = connect()
        copy("$NAS/$alps", session)
        waitFor { NAS in computers.asked }

        assertEquals("Alps", page.state.transfer?.name)
        assertEquals(BUSY, copy("$NAS/$alps", session).status)
        request("DELETE", "transfer", session)
        waitFor { page.state.transfer is Transfer.Cancelled }
        assertNull(library.received)
    }

    private fun open(place: String, session: String) =
        request("GET", "folder", session, mapOf("X-Loopivy-Place" to Uri.encode(place)))

    private fun address(typed: String, session: String) =
        request("GET", "address", session, mapOf("X-Loopivy-Address" to Uri.encode(typed)))

    private fun copy(place: String, session: String) = request("POST", "copy", session, body = place.toByteArray())

    private fun play(place: String, session: String) = request("POST", "play", session, body = place.toByteArray())
}
