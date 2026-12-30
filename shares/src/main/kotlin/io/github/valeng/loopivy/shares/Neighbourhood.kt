package io.github.valeng.loopivy.shares

import io.github.valeng.loopivy.core.isNearby
import java.io.IOException
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

private const val MDNS_PORT = 5353
private const val WINDOWS_PORT = 3702

/** Everyone answers within half a second, and what is lost is asked for again. */
private const val LISTEN_MILLIS = 1_000

internal const val LARGEST_ANSWER: Int = 16_384

/** Whom to ask, how long to listen each time, how to look up a name, and who belongs here. */
internal class Neighbourhood(
    val drives: InetSocketAddress = InetSocketAddress("224.0.0.251", MDNS_PORT),
    val windows: InetSocketAddress = InetSocketAddress("239.255.255.250", WINDOWS_PORT),
    val listenMillis: Int = LISTEN_MILLIS,
    val lookUp: (String) -> Array<InetAddress> = InetAddress::getAllByName,
    val isHere: (InetAddress) -> Boolean = ::isNearby,
) {
    /** Asks everyone in [group] twice, and hands on what comes back from the home network. */
    fun ask(
        home: InetAddress,
        group: InetSocketAddress,
        question: () -> ByteArray,
        onProblem: (IOException) -> Unit,
        onAnswer: MulticastSocket.(DatagramPacket) -> Unit,
    ) = try {
        MulticastSocket(InetSocketAddress(home, 0)).use { socket ->
            socket.networkInterface =
                NetworkInterface.getByInetAddress(home) ?: throw SocketException("$home is gone")
            repeat(2) {
                socket.say(question(), group)
                socket.listen(listenMillis) { if (isHere(it.address)) socket.onAnswer(it) }
            }
        }
    } catch (e: IOException) {
        onProblem(e)
    }
}

internal fun MulticastSocket.say(text: ByteArray, group: InetSocketAddress) =
    send(DatagramPacket(text, text.size, group))

private fun MulticastSocket.listen(millis: Int, onPacket: (DatagramPacket) -> Unit) {
    val end = millisFromNow(millis)
    val packet = DatagramPacket(ByteArray(LARGEST_ANSWER), LARGEST_ANSWER)
    try {
        while (millisUntil(end) > 0) {
            soTimeout = millisUntil(end).coerceAtLeast(1)
            packet.length = LARGEST_ANSWER
            receive(packet)
            onPacket(packet)
        }
    } catch (_: SocketTimeoutException) {
        // Nobody has anything more to say.
    }
}

internal fun millisFromNow(millis: Int) = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis.toLong())

internal fun millisUntil(end: Long) = TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime()).toInt()
