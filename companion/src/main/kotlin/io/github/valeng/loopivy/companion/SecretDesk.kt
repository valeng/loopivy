package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.phonelink.SealKey
import java.net.Socket
import org.json.JSONException
import org.json.JSONObject

/** Takes what the phone page encrypts with [key]: the sign-in for a computer, and the key of the [app] on the phone. */
internal class SecretDesk(key: () -> String?, private val computers: HomeComputers, private val app: StreamingPhone) {
    private val post = SealedPost(key)

    /** Null for anything else, as with [order]. */
    fun show(route: String): HttpResponse? = when (route) {
        "GET /sign-in" -> post.newTicket()
        // Whether the TV reaches the app now.
        "GET /app" -> jsonResponse(JSONObject.quote(app.state.name.lowercase()))
        else -> null
    }

    /** Answers with an HTTP status. */
    fun order(request: HttpRequest, socket: Socket): Int? = when (request.route) {
        "POST /sign-in" -> withText(request) { post.take(it, ::signIn) }
        "POST /app" -> withText(request) { sealed -> post.take(sealed) { link(it, socket) } }
        else -> null
    }

    /** The address is with the password, so that nobody can send it to another computer. The next look uses it. */
    private fun signIn(secret: JSONObject) =
        computers.signIn(secret.getString("address"), secret.getString("user"), secret.getString("password"))

    /** The page has made the key, and hands it to the app without the network. The app is where the page is. */
    private fun link(secret: JSONObject, socket: Socket) {
        val key = SealKey.of(secret.getString("app")) ?: throw JSONException("Not a key")
        app.link(key, checkNotNull(socket.inetAddress.hostAddress))
    }
}
