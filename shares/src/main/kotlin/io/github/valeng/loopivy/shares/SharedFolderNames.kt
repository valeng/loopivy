package io.github.valeng.loopivy.shares

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ImpersonationLevel
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.NamedPipe
import com.hierynomus.smbj.share.PipeShare
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

// A server tells what it shares through a remote procedure call: MS-SRVS over DCE/RPC, all in little endian.

/** Asks for the service "srvsvc" 3.0 in the form NDR 2.0, in parts of at most 4,280 bytes. */
private val HELLO = """
    05000b03 10000000 48000000 01000000 b810b810 00000000 01000000 00000100
    c84f324b 7016d301 12785a47 bf6ee188 03000000 045d888a eb1cc911 9fe80800 2b104860 02000000
""".bytes()

/** Calls NetrShareEnum for the names and kinds (level 1) of everything at once. */
private val LIST = """
    05000003 10000000 38000000 02000000 20000000 00000f00
    00000000 01000000 01000000 00000200 00000000 00000000 ffffffff 00000000
""".bytes()

private const val KIND_AT = 2
private const val FLAGS_AT = 3
private const val HEADER_BYTES = 24
private const val HELLO_ACCEPTED: Byte = 12
private const val ANSWER: Byte = 2
private const val LAST_PART = 2
private const val MAX_PART_BYTES = 4_280

/** Room for thousands of folders. */
private const val MAX_ANSWER_BYTES = 1_000_000

private const val INT_BYTES = 4

/** The level, twice, and where the list starts. */
private const val INTS_BEFORE_COUNT = 3
private const val FOLDER_BYTES = 12
private const val DISK_KIND = 0
private const val KIND_BITS = 0xFFFF

/** Without printers, and without the folders that the server hides. */
internal fun sharedFolderNames(session: Session): List<String> {
    val share = session.connectShare("IPC$") as? PipeShare ?: throw IOException("The server has no IPC$")
    val pipe = share.open(
        "srvsvc",
        SMB2ImpersonationLevel.Impersonation,
        setOf(AccessMask.GENERIC_READ, AccessMask.GENERIC_WRITE),
        null,
        SMB2ShareAccess.ALL,
        SMB2CreateDisposition.FILE_OPEN,
        null,
    )
    return pipe.use {
        if (it.transact(HELLO).getOrNull(KIND_AT) != HELLO_ACCEPTED) throw IOException("The server does not list")
        folderNamesIn(answerTo(LIST, it))
    }
}

/** A long answer comes in parts, each with its own header. */
private fun answerTo(request: ByteArray, pipe: NamedPipe): ByteArray {
    val answer = ByteArrayOutputStream()
    var part = pipe.transact(request)
    while (true) {
        if (part.size < HEADER_BYTES || part[KIND_AT] != ANSWER || answer.size() > MAX_ANSWER_BYTES) {
            throw IOException("Not a list of shared folders")
        }
        answer.write(part, HEADER_BYTES, part.size - HEADER_BYTES)
        if (part[FLAGS_AT].toInt() and LAST_PART != 0) return answer.toByteArray()
        val next = ByteArray(MAX_PART_BYTES)
        part = next.copyOf(pipe.read(next).coerceAtLeast(0))
    }
}

/** First come the kinds of all folders, and then for each its name and a comment. */
internal fun folderNamesIn(answer: ByteArray): List<String> {
    val reader = AnswerReader(answer)
    reader.skipInts(INTS_BEFORE_COUNT)
    val count = reader.int()
    reader.skipInts(if (count == 0) 1 else 2)
    if (count !in 0..answer.size / FOLDER_BYTES) throw IOException("Not a number of folders: $count")
    val kinds = List(count) {
        reader.skipInts(1)
        reader.int().also { reader.skipInts(1) }
    }
    return kinds.map { kind -> reader.text().takeIf { kind and KIND_BITS == DISK_KIND }.also { reader.text() } }
        .filterNotNull().filterNot { it.endsWith('$') }
}

private class AnswerReader(answer: ByteArray) {
    private val buffer = ByteBuffer.wrap(answer).order(ByteOrder.LITTLE_ENDIAN)
    private var at = 0

    fun int(): Int = buffer.getInt(advance(INT_BYTES))

    fun skipInts(count: Int) {
        advance(count * INT_BYTES)
    }

    /** Ends with a zero, and then with space up to the next whole number. */
    fun text(): String {
        // The room for it, and where it starts in there.
        skipInts(2)
        val length = int()
        if (length !in 0..buffer.capacity()) throw IOException("Not the length of a name: $length")
        val start = advance((length * Char.SIZE_BYTES + INT_BYTES - 1) / INT_BYTES * INT_BYTES)
        return String(CharArray(length) { buffer.getChar(start + it * Char.SIZE_BYTES) }).trimEnd('\u0000')
    }

    /** Returns where the next [bytes] start. */
    private fun advance(bytes: Int): Int {
        if (at + bytes > buffer.capacity()) throw IOException("The list of shared folders ends too early")
        return at.also { at += bytes }
    }
}

private fun String.bytes() = filterNot(Char::isWhitespace).hexToByteArray()
