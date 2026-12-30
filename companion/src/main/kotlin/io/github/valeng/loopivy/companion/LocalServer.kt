package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.phonelink.HomeServer
import java.io.Closeable
import java.net.InetAddress
import java.net.Socket

/** Easy to type. Any free port is used when another app has this one. */
private const val PREFERRED_PORT = 8787

/** A phone that falls silent for this long is gone. */
private const val SILENCE_MILLIS = 30_000

/** Listens on [address] and answers each request, until it is closed. */
internal class LocalServer(address: InetAddress, private val answer: (HttpRequest, Socket) -> HttpResponse) :
    Closeable {
    private val server = HomeServer("phone-page", address, PREFERRED_PORT, ::serve)

    /** The address as a browser names it. */
    val host: String = "${address.hostAddress}:${server.port}"

    fun start() = server.start()

    override fun close() = server.close()

    private fun serve(socket: Socket) {
        socket.soTimeout = SILENCE_MILLIS
        answer(readRequest(socket.getInputStream().buffered()), socket).writeTo(socket.getOutputStream())
    }
}
