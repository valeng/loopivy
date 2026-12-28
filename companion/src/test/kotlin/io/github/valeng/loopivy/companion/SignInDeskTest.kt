package io.github.valeng.loopivy.companion

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.net.URL
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val OK = 200
private const val FORBIDDEN = 403
private const val UNREADABLE = 422

/** The phone sends the user name and the password for a computer, encrypted by the page itself. */
@RunWith(AndroidJUnit4::class)
internal class SignInDeskTest : PhonePageFixture() {
    private val key = URL(page.urlWith("")).ref.substringAfter('.')
    private val session = connect()

    @Test
    fun `the TV takes the sign-in that the phone typed`() {
        assertEquals(OK, send(signInWith(ticket())))
        assertEquals(listOf("nas.local änna p ä\"s🌊 "), computers.signIns)
    }

    /** Anyone on the Wi-Fi can record what the phone sends. */
    @Test
    fun `a recorded sign-in does not work again`() {
        val signIn = signInWith(ticket())
        send(signIn)

        assertEquals(UNREADABLE, send(signIn))
        assertNotEquals(ticket(), ticket())
        assertEquals(UNREADABLE, send(signIn))
        assertEquals(1, computers.signIns.size)
    }

    @Test
    fun `without a ticket from the TV, or with an old one, nothing is taken`() {
        assertEquals(UNREADABLE, send(signInWith("")))
        val old = ticket()
        ticket()
        assertEquals(UNREADABLE, send(signInWith(old)))
        assertTrue(computers.signIns.isEmpty())
    }

    @Test
    fun `what is not encrypted with the key of this phone is not taken`() {
        val signIn = signInWith(ticket())
        assertEquals(UNREADABLE, send(signIn, key = newKey()))
        assertEquals(UNREADABLE, post(signIn))
        ticket()
        assertEquals(UNREADABLE, send("""{"ticket":"${ticket()}"}"""))
        assertEquals(UNREADABLE, send("no JSON"))
        assertTrue(computers.signIns.isEmpty())
    }

    @Test
    fun `another phone gets no ticket and cannot sign in`() {
        val signIn = signInWith(ticket())
        assertEquals(FORBIDDEN, request("GET", "sign-in", session = "guess").status)
        assertEquals(FORBIDDEN, request("POST", "sign-in", "guess", body = signIn.toByteArray()).status)
        page.renewCode()
        assertEquals(FORBIDDEN, send(signIn))
        assertTrue(computers.signIns.isEmpty())
    }

    private fun ticket() = request("GET", "sign-in", session).text

    private fun signInWith(ticket: String) = JSONObject()
        .put("ticket", ticket).put("address", "nas.local").put("user", "änna").put("password", "p ä\"s🌊 ").toString()

    private fun send(text: String, key: String = this.key) = post(sealOnPage(listOf(text), key).single())

    private fun post(body: String) = request("POST", "sign-in", session, body = body.toByteArray()).status
}
