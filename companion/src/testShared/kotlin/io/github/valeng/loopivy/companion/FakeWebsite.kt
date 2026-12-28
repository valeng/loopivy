package io.github.valeng.loopivy.companion

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** Every website on the internet, by the path of the link. Tests have no certificate, so it is reached over http. */
class FakeWebsite : Closeable {
    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    private val sockets = CopyOnWriteArrayList<Socket>()
    private val pages = ConcurrentHashMap<String, Pair<String, ByteArray>>()
    val requests = CopyOnWriteArrayList<String>()

    /** Answers do not end after the last byte, as when a website stalls. */
    @Volatile var stalls = false

    @Volatile var beforeOpening: () -> Unit = {}

    init {
        thread(isDaemon = true) { serveUntilClosed() }
    }

    fun put(path: String, body: ByteArray, head: String = "HTTP/1.1 200 OK\r\nContent-Length: ${body.size}") {
        pages[path] = head to body
    }

    /** Without a size, as GitHub sometimes answers. [end] is what comes after the only piece. */
    fun putWithoutSize(path: String, body: ByteArray, end: String = "\r\n0\r\n\r\n") {
        val piece = "%x\r\n".format(body.size).toByteArray() + body + end.toByteArray()
        put(path, piece, "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked")
    }

    fun open(address: String): HttpURLConnection {
        beforeOpening()
        val local = URL("http", "127.0.0.1", server.localPort, URL(address).file)
        return AndroidConnection(local.openConnection() as HttpURLConnection, ::hangUp)
    }

    override fun close() {
        server.close()
        hangUp()
    }

    private fun hangUp() = sockets.forEach(Socket::close)

    private fun serveUntilClosed() {
        while (true) {
            try {
                serve(server.accept())
            } catch (_: IOException) {
                if (server.isClosed) return
            }
        }
    }

    private fun serve(socket: Socket) {
        sockets += socket
        val lines = generateSequence(socket.getInputStream().bufferedReader()::readLine).takeWhile(String::isNotEmpty)
        val request = lines.toList()
        requests += request.joinToString("\n")
        val (head, body) = pages[request.first().split(' ')[1]] ?: ("HTTP/1.1 404 Gone" to byteArrayOf())
        val lastLines = listOf("Connection: close", "", "")
        socket.getOutputStream().write((listOf(head) + lastLines).joinToString("\r\n").toByteArray() + body)
        if (!stalls) socket.close()
    }
}

/** Desktop Java lets [disconnect] wait until a running read is over. Android ends the read. */
private class AndroidConnection(private val real: HttpURLConnection, private val hangUp: () -> Unit) :
    HttpURLConnection(real.url) {
    override fun connect() = real.connect()
    override fun disconnect() = hangUp()
    override fun usingProxy() = false
    override fun getResponseCode() = real.responseCode
    override fun getHeaderField(name: String): String? = real.getHeaderField(name)
    override fun getInputStream(): InputStream = real.inputStream
    override fun setRequestProperty(key: String, value: String) = real.setRequestProperty(key, value)
    override fun setInstanceFollowRedirects(follow: Boolean) = real.setInstanceFollowRedirects(follow)
}
