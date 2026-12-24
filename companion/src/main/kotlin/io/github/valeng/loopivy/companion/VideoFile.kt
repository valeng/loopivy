package io.github.valeng.loopivy.companion

import java.io.File
import java.io.FileInputStream
import java.io.OutputStream

private const val PARTIAL_CONTENT = 206
private const val RANGE_NOT_SATISFIABLE = 416
private const val MATROSKA_START = 0x1A
private const val TS_START = 0x47

/** `bytes=100-199`, `bytes=100-` for the rest, or `bytes=-100` for the last 100. */
private val RANGE = Regex("bytes=(\\d*)-(\\d*)")

/** The video, or the part in [range] that the browser asks for. Without parts, a browser cannot jump in a video. */
internal fun videoResponse(file: File, range: String?): HttpResponse {
    val size = file.length()
    val part = partOf(range.orEmpty(), size)
    return when {
        part == null -> videoResponse(OK, file, 0 until size, emptyList())
        part.isEmpty() -> videoResponse(RANGE_NOT_SATISFIABLE, file, part, listOf("Content-Range: bytes */$size"))
        else -> {
            val where = "Content-Range: bytes ${part.first}-${part.last}/$size"
            videoResponse(PARTIAL_CONTENT, file, part, listOf(where))
        }
    }
}

private fun videoResponse(status: Int, file: File, part: LongRange, headers: List<String>) = HttpResponse(
    status,
    typeOf(file),
    if (part.isEmpty()) 0 else part.last - part.first + 1,
    headers + "Accept-Ranges: bytes",
) { send(file, part, it) }

/** Null for the whole file, also when the range makes no sense. Empty when it lies after the end. */
private fun partOf(range: String, size: Long): LongRange? {
    val (first, last) = RANGE.matchEntire(range)?.destructured ?: return null
    val from = first.toLongOrNull()
    val to = last.toLongOrNull()
    return when {
        from == null -> to?.takeIf { first.isEmpty() }?.let { maxOf(0, size - it) until size }
        last.isEmpty() -> from until size
        to == null || to < from -> null
        else -> from..minOf(to, size - 1)
    }
}

private fun send(file: File, part: LongRange, output: OutputStream) = FileInputStream(file).use { video ->
    video.channel.position(maxOf(0, part.first))
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var remaining = part.last - part.first + 1
    while (remaining > 0) {
        val count = video.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
        if (count == -1) break
        output.write(buffer, 0, count)
        remaining -= count
    }
}

/** From the first byte, as the names of the files say nothing. Only these kinds are let in. */
private fun typeOf(file: File): String = when (file.inputStream().use { it.read() }) {
    MATROSKA_START -> "video/webm"
    TS_START -> "video/mp2t"
    else -> "video/mp4"
}
