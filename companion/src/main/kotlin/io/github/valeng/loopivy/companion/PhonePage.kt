package io.github.valeng.loopivy.companion

import android.content.res.Resources
import java.io.Closeable
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.URL

internal const val OK = 200
private const val FORBIDDEN = 403
private const val NOT_FOUND = 404

/**
 * [code] is null while a phone is connected. [knowsPhone] means that a phone was linked, now or earlier, and can come
 * back without a code.
 */
data class PhonePageState(val code: String?, val knowsPhone: Boolean, val transfer: Transfer?)

/**
 * The web page for adding clips, served from this TV to one phone on the home network. Open it only while its
 * screen shows, and close it with the screen: that ends every connection and cancels a running transfer.
 *
 * [onChange] is called from any thread.
 */
class PhonePage(
    resources: Resources,
    address: InetAddress,
    private val target: ClipTarget,
    memory: PhoneMemory,
    openLink: (String) -> HttpURLConnection = { URL(it).openConnection() as HttpURLConnection },
    private val onChange: (PhonePageState) -> Unit,
) : Closeable {
    private val page = WebPage(resources)
    private val pairing = Pairing(memory)
    private val receiver = ClipReceiver(resources, target, openLink) { announce() }
    private val server = LocalServer(address, ::answer)

    /** For typing. Without the code, the page asks for it. */
    val url: String = "http://${server.host}/"

    val state: PhonePageState get() = PhonePageState(pairing.code, pairing.knowsPhone, receiver.transfer)

    /** For the QR code. A browser never sends the part after # over the network. */
    fun urlWith(code: String): String = "$url#$code"

    init {
        server.start()
    }

    /** Lets another phone in, and the linked one out. */
    fun renewCode() {
        pairing.renew()
        announce()
    }

    fun cancelTransfer() = receiver.cancel()

    override fun close() {
        receiver.cancel()
        server.close()
    }

    private fun announce() = onChange(state)

    private fun answer(request: HttpRequest, socket: Socket): HttpResponse =
        // Another web site cannot reach this page by pointing its own name at the TV's address.
        if (request.headers["host"] != server.host) {
            HttpResponse(FORBIDDEN)
        } else {
            answerAnyone(request) ?: answerPhone(request, socket)
        }

    private fun answerAnyone(request: HttpRequest): HttpResponse? = when (request.route) {
        "GET /" -> page.html
        "GET /page.css" -> page.style
        "GET /page.js" -> page.script
        "POST /session" -> claim(request.headers["x-loopivy-code"].orEmpty())
        else -> null
    }

    private fun answerPhone(request: HttpRequest, socket: Socket): HttpResponse = when {
        !admits(request.headers["x-loopivy-session"].orEmpty()) -> HttpResponse(FORBIDDEN)
        request.route == "GET /clips" -> target.clips.toResponse()
        request.route == "GET /transfer" -> receiver.transfer.toResponse()
        request.route == "POST /clips" -> HttpResponse(receiver.receive(request, socket))
        request.route == "POST /link" -> HttpResponse(receiver.fetch(request))
        request.route == "DELETE /transfer" -> HttpResponse(OK).also { cancelTransfer() }
        else -> HttpResponse(NOT_FOUND)
    }

    private fun admits(session: String): Boolean {
        val wasWaiting = pairing.code != null
        val admitted = pairing.admits(session)
        if (admitted && wasWaiting) announce()
        return admitted
    }

    private fun claim(code: String): HttpResponse {
        val session = pairing.claim(code)
        announce()
        return if (session == null) HttpResponse(FORBIDDEN) else HttpResponse(OK, body = session.toByteArray())
    }
}
