package io.github.valeng.loopivy.companion

import org.json.JSONException
import org.json.JSONObject

/**
 * Takes secrets from the phone. The page has no https, so it encrypts them with the [key] from the QR code. Each comes
 * with a ticket that works once, so that nobody can record a secret and send it again.
 */
internal class SealedPost(private val key: () -> String?) {
    private var ticket: String? = null

    /** For the next secret. */
    @Synchronized
    fun newTicket(): HttpResponse = HttpResponse(OK, body = newSecret(SECRET_LENGTH).also { ticket = it }.toByteArray())

    /** Gives what is in [sealed] to [use], and answers with an HTTP status. */
    @Synchronized
    fun take(sealed: String, use: (JSONObject) -> Unit): Int = try {
        val secret = JSONObject(key()?.let { openSealed(sealed, it) }.orEmpty())
        val isExpected = matches(ticket, secret.getString("ticket"))
        if (isExpected) {
            ticket = null
            use(secret)
        }
        if (isExpected) OK else UNREADABLE
    } catch (_: JSONException) {
        UNREADABLE
    }
}
