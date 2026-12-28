package io.github.valeng.loopivy.companion

import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

private const val MAX_HEAD_BYTES = 8 * 1024
/** `GET / HTTP/1.1` */
private const val REQUEST_LINE_WORDS = 3
private const val HEAD_END = "\r\n\r\n"

/** Only this TV's own page, pictures and videos: no outside addresses, no script inside the HTML, no frames. */
private const val CONTENT_POLICY =
    "default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; media-src 'self'; " +
        "img-src 'self' blob:; base-uri 'none'; form-action 'none'; frame-ancestors 'none'"

/** [headers] has lower-case names. [body] ends after the announced [length], or is empty without one. */
internal class HttpRequest(val route: String, val headers: Map<String, String>, input: InputStream) {
    val length: Long? = headers["content-length"]?.toLongOrNull()
    val body: InputStream = LimitedInputStream(input, length ?: 0)
}

/** The browser keeps the connection open for the answer, so reading past the body would wait forever. */
private class LimitedInputStream(input: InputStream, private var remaining: Long) : FilterInputStream(input) {
    override fun read(): Int = if (remaining > 0) super.read().also { if (it != -1) remaining-- } else -1

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (remaining <= 0) return -1
        val count = super.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
        if (count > 0) remaining -= count
        return count
    }

    /** Whoever reads the body may close it at its end, but the connection is still needed for the answer. */
    override fun close() = Unit
}

internal class BadRequestException(message: String) : IOException(message)

/** Just enough HTTP for one page in a normal browser. One request per connection. */
internal fun readRequest(input: InputStream): HttpRequest {
    val lines = readHead(input).split("\r\n")
    val requestLine = lines.first().split(' ')
    if (requestLine.size != REQUEST_LINE_WORDS) throw BadRequestException("Not an HTTP request")
    val headers = lines.drop(1).associate { line ->
        line.substringBefore(':').trim().lowercase() to line.substringAfter(':').trim()
    }
    val (method, target) = requestLine
    return HttpRequest("$method ${target.substringBefore('?')}", headers, input)
}

private fun readHead(input: InputStream): String {
    val head = ByteArrayOutputStream()
    var matched = 0
    while (matched < HEAD_END.length) {
        val next = input.read()
        if (next == -1 || head.size() == MAX_HEAD_BYTES) throw BadRequestException("Incomplete request")
        head.write(next)
        matched = when (next.toChar()) {
            HEAD_END[matched] -> matched + 1
            HEAD_END[0] -> 1
            else -> 0
        }
    }
    return head.toString("ISO-8859-1").removeSuffix(HEAD_END)
}

/** [write] sends exactly [length] bytes. */
internal class HttpResponse(
    private val status: Int,
    private val type: String,
    private val length: Long,
    private val headers: List<String>,
    private val write: (OutputStream) -> Unit,
) {
    constructor(status: Int, type: String = "text/plain", body: ByteArray = ByteArray(0)) :
        this(status, "$type; charset=utf-8", body.size.toLong(), emptyList(), { it.write(body) })

    fun writeTo(output: OutputStream) {
        val head = listOf(
            "HTTP/1.1 $status ",
            "Content-Type: $type",
            "Content-Length: $length",
            "Content-Security-Policy: $CONTENT_POLICY",
            "X-Content-Type-Options: nosniff",
            "Referrer-Policy: no-referrer",
            "Cache-Control: no-store",
            "Connection: close",
        ) + headers
        output.write(head.joinToString("\r\n", postfix = HEAD_END).toByteArray(Charsets.ISO_8859_1))
        write(output)
        output.flush()
    }
}
