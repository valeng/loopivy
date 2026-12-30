package io.github.valeng.loopivy.phonelink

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

/** One device opens a handful. More would only be someone wearing this one out. */
private const val MAX_CONNECTIONS = 16

/**
 * Listens on [address] and lets [serve] talk to everyone who comes, each on its own thread, until it is closed. Null is
 * every address of this device. Takes another port when someone else has [port]. The connection closes after [serve].
 */
public class HomeServer(
    private val name: String,
    address: InetAddress?,
    port: Int,
    private val serve: (Socket) -> Unit,
) : Closeable {
    private val connections: MutableSet<Socket> = Collections.newSetFromMap(ConcurrentHashMap())
    private val server = listen(address, port)

    public val port: Int = server.localPort

    public fun start() {
        thread(name = name, isDaemon = true) { acceptUntilClosed() }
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
            // Nothing outside the home network gets an answer, even if a router forwards it here.
            if (connections.size > MAX_CONNECTIONS || server.isClosed || !isNearby(socket.inetAddress)) {
                forget(socket)
            } else {
                thread(name = "$name-visitor", isDaemon = true) { welcome(socket) }
            }
        }
    }

    private fun welcome(socket: Socket) = try {
        serve(socket)
    } catch (_: IOException) {
        // The other side hung up or does not speak this language, so nobody is left to answer.
    } finally {
        forget(socket)
    }

    private fun forget(socket: Socket) {
        connections -= socket
        socket.close()
    }
}

private fun listen(address: InetAddress?, port: Int): ServerSocket = try {
    bind(address, port)
} catch (_: IOException) {
    bind(address, 0)
}

private fun bind(address: InetAddress?, port: Int): ServerSocket {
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
