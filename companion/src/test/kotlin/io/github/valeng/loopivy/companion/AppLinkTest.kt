package io.github.valeng.loopivy.companion

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.valeng.loopivy.phonelink.SealKey
import java.net.URL
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val OK = 200
private const val FORBIDDEN = 403
private const val UNREADABLE = 422

/** The page links the app on the phone with the TV. */
@RunWith(AndroidJUnit4::class)
internal class AppLinkTest : PhonePageFixture() {
    private val key = URL(page.urlWith("")).ref.substringAfter('.')
    private val session = connect()
    private val appKey = SealKey.random().letters

    @Test
    fun `the TV gets the key of the app, and knows which phone has it`() {
        assertEquals(OK, send(orderWith(ticket(), appKey)))

        assertEquals(listOf(appKey to "127.0.0.1"), app.links)
    }

    @Test
    fun `a recorded link does not work again, and neither does one that is not from the linked phone`() {
        val order = orderWith(ticket(), appKey)
        send(order)

        assertEquals(UNREADABLE, send(order))
        assertEquals(UNREADABLE, send(orderWith(ticket(), appKey), key = newKey()))
        assertEquals(FORBIDDEN, request("POST", "app", "guess", body = ByteArray(9)).status)
        assertEquals(1, app.links.size)
    }

    @Test
    fun `something that is no key is not taken`() {
        assertEquals(UNREADABLE, send(orderWith(ticket(), "short")))
        assertTrue(app.links.isEmpty())
    }

    @Test
    fun `the page hears whether the TV reaches the app`() {
        for (state in PhoneState.entries) {
            app.state = state
            assertEquals("\"${state.name.lowercase()}\"", request("GET", "app", session).text)
        }
        assertEquals(FORBIDDEN, request("GET", "app", "guess").status)
    }

    @Test
    fun `the page can open that app and no other`() {
        val html = request("GET", "").text

        assertTrue(html.contains("""data-app="${app.id}""""))
        assertEquals(OK, request("GET", "app.js").status)
    }

    private fun ticket() = request("GET", "sign-in", session).text

    private fun orderWith(ticket: String, key: String) = JSONObject().put("ticket", ticket).put("app", key).toString()

    private fun send(text: String, key: String = this.key) =
        request("POST", "app", session, body = sealOnPage(listOf(text), key).single().toByteArray()).status
}
