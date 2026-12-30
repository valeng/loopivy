package io.github.valeng.loopivy.shares

import java.io.Closeable
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

internal val HERE: InetAddress = InetAddress.getByName("127.0.0.1")

/** Others on the home network, on this machine. */
internal class Neighbours : Closeable {
    private val open = CopyOnWriteArrayList<DatagramSocket>()

    override fun close() = open.forEach(DatagramSocket::close)

    /** Everyone who hears the question, as one device. */
    fun group(answers: (question: ByteArray) -> List<ByteArray>): InetSocketAddress {
        val socket = DatagramSocket(0, HERE).also(open::add)
        thread(isDaemon = true) {
            val packet = DatagramPacket(ByteArray(9_000), 9_000)
            try {
                while (true) {
                    packet.length = 9_000
                    socket.receive(packet)
                    for (answer in answers(packet.data.copyOf(packet.length))) {
                        socket.send(DatagramPacket(answer, answer.size, packet.socketAddress))
                    }
                }
            } catch (_: SocketException) {
                // The test is over.
            }
        }
        return InetSocketAddress(HERE, socket.localPort)
    }
}

/** What a device says over mDNS, with its name spelled out each time. */
internal fun announcement(kind: String, name: String, host: String, port: Int): ByteArray {
    val service = labels(kind, "_tcp", "local")
    val target = labels(host, "local")
    val instance = labels(name, kind, "_tcp", "local")
    return bytes(0, 0, 0x84, 0, 0, 0, 0, 3, 0, 0, 0, 0) +
        record(service, type = 12, instance) +
        record(instance, type = 33, bytes(0, 0, 0, 0, port shr 8, port) + target) +
        record(target, type = 1, HERE.address)
}

private fun record(name: ByteArray, type: Int, data: ByteArray) =
    name + bytes(0, type, 0, 1, 0, 0, 0, 10, 0, data.size) + data

private fun labels(vararg names: String) =
    names.fold(ByteArray(0)) { all, name -> all + name.length.toByte() + name.toByteArray() } + 0

private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
