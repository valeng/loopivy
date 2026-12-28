package io.github.valeng.loopivy.companion

import android.content.res.Resources
import java.io.Closeable
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket

internal const val OK = 200
internal const val FORBIDDEN = 403
internal const val NOT_FOUND = 404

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
    private val youTube: YouTube,
    computers: HomeComputers,
    openLink: (String) -> HttpURLConnection = ::openWebsite,
    private val onChange: (PhonePageState) -> Unit,
) : Closeable {
    private val page = WebPage(resources, target)
    private val pairing = Pairing(memory)
    private val receiver = ClipReceiver(resources, target, youTube, computers, openLink) { announce() }
    private val trimDesk = TrimDesk(target)
    private val playlistDesk = PlaylistDesk(target.playlists)
    private val signInDesk = SignInDesk(pairing::key, computers)
    private val server = LocalServer(address, ::answer)

    /** For typing. Without the code, the page asks for it. */
    val url: String = "http://${server.host}/"

    val state: PhonePageState get() = PhonePageState(pairing.code, pairing.knowsPhone, receiver.transfer)

    /** For the QR code. A browser never sends the part after #. The page then sends the code, but not the key. */
    fun urlWith(code: String): String = "$url#$code.${pairing.newKey}"

    init {
        server.start()
    }

    /** Lets another phone in, and the linked one out. */
    fun renewCode() {
        pairing.renew()
        trimDesk.close()
        announce()
    }

    fun cancelTransfer() = receiver.cancel()

    override fun close() {
        receiver.cancel()
        server.close()
    }

    private fun announce() = onChange(state)

    private fun answer(request: HttpRequest, socket: Socket): HttpResponse = when {
        // Another web site cannot reach this page by pointing its own name at the TV's address.
        request.headers["host"] != server.host -> HttpResponse(FORBIDDEN)
        request.route == "POST /session" -> claim(request.headers["x-loopivy-code"].orEmpty())
        else -> page.answer(request.route) ?: trimDesk.play(request) ?: answerPhone(request, socket)
    }

    private fun answerPhone(request: HttpRequest, socket: Socket): HttpResponse = when {
        !admits(request.headers["x-loopivy-session"].orEmpty()) -> HttpResponse(FORBIDDEN)
        request.route.startsWith("GET ") -> show(request)
        else -> HttpResponse(change(request, socket))
    }

    private fun show(request: HttpRequest): HttpResponse =
        target.stateFor(request.route, playlistDesk) ?: when (request.route) {
            "GET /transfer" -> receiver.transfer.toResponse(target.roomBytes)
            "GET /trim" -> trimDesk.open(request.clip)
            "GET /sign-in" -> signInDesk.newTicket()
            "GET /picture" -> target.pictureOf(request.clip)?.let(::pictureResponse) ?: HttpResponse(NOT_FOUND)
            else -> receiver.show(request)
        }

    private val HttpRequest.clip get() = headers["x-loopivy-clip"].orEmpty()

    private fun change(request: HttpRequest, socket: Socket): Int = when (request.route) {
        "POST /clips" -> receiver.receive(request, socket)
        "POST /playlist" -> withText(request, playlistDesk::order)
        "POST /sign-in" -> withText(request, signInDesk::take)
        "POST /youtube" -> OK.also { youTube.agree() }
        "DELETE /transfer" -> OK.also { cancelTransfer() }
        else -> receiver.order(request)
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

/** What the page asks for every few seconds. Null for anything else. */
private fun ClipTarget.stateFor(route: String, playlistDesk: PlaylistDesk): HttpResponse? = when (route) {
    "GET /clips" -> clips.toResponse()
    "GET /storage" -> storage.toResponse()
    "GET /playlists" -> playlistDesk.list()
    else -> null
}

internal fun pictureResponse(jpeg: ByteArray) =
    HttpResponse(OK, "image/jpeg", jpeg.size.toLong(), emptyList()) { it.write(jpeg) }
