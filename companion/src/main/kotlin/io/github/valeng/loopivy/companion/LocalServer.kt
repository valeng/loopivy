package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.core.isNearby
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/** Easy to type. Any free port is used when another app has this one. */
private const val PREFERRED_PORT = 8787

/** A phone that falls silent for this long is gone. */
private const val SILENCE_MILLIS = 30_000

/** A browser opens a handful. More would only be someone wearing the TV out. */
private const val MAX_CONNECTIONS = 16

/** Listens on [address] and answers each request on its own thread, until it is closed. */
internal class LocalServer(address: InetAddress, private val answer: (HttpRequest, Socket) -> HttpResponse) :
    Closeable {
    private val connections: MutableSet<Socket> = Collections.newSetFromMap(ConcurrentHashMap())
    private val server = listen(address)

    /** The address as a browser names it. */
    val host: String = "${address.hostAddress}:${server.localPort}"

    fun start() {
        thread(name = "phone-page", isDaemon = true) { acceptUntilClosed() }
    }

    override fun close() {
        server.close()
        connections.forEach(Socket::close)
    }

    private fun acceptUntilClosed() {
        while (true) {
            val socket = try {
                server.accept()
            } catch (_: IOException) {
                return // Closed.
            }
            connections += socket
            if (connections.size > MAX_CONNECTIONS || server.isClosed) {
                forget(socket)
            } else {
                thread(name = "phone-page-request", isDaemon = true) { serve(socket) }
            }
        }
    }

    private fun serve(socket: Socket) {
        try {
            socket.soTimeout = SILENCE_MILLIS
            // Nothing outside the home network gets an answer, even if a router forwards it here.
            if (!isNearby(socket.inetAddress)) return
            answer(readRequest(socket.getInputStream().buffered()), socket).writeTo(socket.getOutputStream())
        } catch (_: IOException) {
            // The phone hung up or did not speak HTTP, so nobody is left to answer.
        } finally {
            forget(socket)
        }
    }

    private fun forget(socket: Socket) {
        connections -= socket
        socket.close()
    }
}

private fun listen(address: InetAddress): ServerSocket = try {
    bind(address, PREFERRED_PORT)
} catch (_: IOException) {
    bind(address, 0)
}

private fun bind(address: InetAddress, port: Int): ServerSocket {
    val server = ServerSocket()
    try {
        server.reuseAddress = true
        server.bind(InetSocketAddress(address, port))
    } catch (e: IOException) {
        server.close()
        throw e
    }
    return server
}
