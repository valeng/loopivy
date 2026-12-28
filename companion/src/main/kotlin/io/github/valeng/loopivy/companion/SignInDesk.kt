package io.github.valeng.loopivy.companion

import org.json.JSONException
import org.json.JSONObject

/**
 * Takes the user name and the password for a computer from the phone. The page has no https, so it encrypts them with
 * the [key] from the QR code. The address is in there too, so that nobody can send them to another computer.
 */
internal class SignInDesk(private val key: () -> String?, private val computers: HomeComputers) {
    private var ticket: String? = null

    /** Goes into the next sign-in and works once, so that nobody can record that and send it again. */
    @Synchronized
    fun newTicket(): HttpResponse = HttpResponse(OK, body = newSecret(SECRET_LENGTH).also { ticket = it }.toByteArray())

    /** Only takes note of it: the computer is asked at the next look. Answers with an HTTP status. */
    @Synchronized
    fun take(sealed: String): Int = try {
        val signIn = JSONObject(key()?.let { openSealed(sealed, it) }.orEmpty())
        val isExpected = matches(ticket, signIn.getString("ticket"))
        if (isExpected) {
            ticket = null
            computers.signIn(signIn.getString("address"), signIn.getString("user"), signIn.getString("password"))
        }
        if (isExpected) OK else UNREADABLE
    } catch (_: JSONException) {
        UNREADABLE
    }
}
