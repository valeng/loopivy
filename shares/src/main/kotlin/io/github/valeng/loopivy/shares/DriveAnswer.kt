package io.github.valeng.loopivy.shares

import io.github.valeng.loopivy.core.isNearby
import java.net.InetAddress

// The kinds of records in a DNS message, and its parts.
private const val ADDRESS = 1
private const val POINTER = 12
private const val SERVER = 33
private const val IPV4_SIZE = 4
private const val HEADER_SIZE = 12
private const val QUESTIONS_AT = 4
private const val RECORDS_AT = 6
private const val TARGET_AT = 6
private const val PORT_AT = 4

/** The kind and the class, which follow a name. */
private const val KIND_SIZE = 4
private const val LIFETIME_SIZE = 4

private const val BYTE = 0xff
private const val JUMP = 0xc0
private const val JUMP_TO = 0x3fff

/** More than any name has. */
private const val MOST_LABELS = 127

private val SHARED_FOLDERS = listOf("_smb", "_tcp", "local")

/** Someone who shares folders. [host] is a name like "nas.local", which not every TV can look up. */
internal class Announced(val name: String, val host: String?, val number: InetAddress)

/**
 * Asks who shares folders, over mDNS. Asked from any port but 5353, everyone answers straight back to it
 * (RFC 6762, section 6.7), so Android does not need the permission to hear what is for everyone.
 */
internal val DRIVES_QUESTION: ByteArray =
    byteArrayOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0) +
        SHARED_FOLDERS.fold(ByteArray(0)) { all, label -> all + label.length.toByte() + label.toByteArray() } +
        byteArrayOf(0, 0, POINTER.toByte(), 0, 1)

/** The network drives and Macs in an [answer] that came from [sender]. Nothing in it can be trusted. */
internal fun drivesIn(answer: ByteArray, sender: InetAddress): List<Announced> = try {
    val message = DnsMessage(answer)
    message.records.filter { it.kind == POINTER && it.name.isSameAs(SHARED_FOLDERS) }
        .mapNotNull { message.driveCalled(message.nameAt(it.dataAt), sender) }
} catch (_: IndexOutOfBoundsException) {
    emptyList()
}

/** Null when its folders are not at the usual port, which Loopivy does not open. */
private fun DnsMessage.driveCalled(name: List<String>, sender: InetAddress): Announced? {
    val server = records.find { it.kind == SERVER && it.name.isSameAs(name) }
    if (server != null && shortAt(server.dataAt + PORT_AT) != SMB_PORT) return null
    val host = server?.let { nameAt(it.dataAt + TARGET_AT) }
    val numbers = records.filter { it.kind == ADDRESS && host != null && it.name.isSameAs(host) }
        .map { InetAddress.getByAddress(bytesAt(it.dataAt, IPV4_SIZE)) }.filter(::isNearby)
    val number = sender.takeIf { it in numbers } ?: numbers.firstOrNull() ?: sender
    return Announced(name.first(), host?.joinToString("."), number)
}

private fun List<String>.isSameAs(other: List<String>) = map(String::lowercase) == other.map(String::lowercase)

private class DnsRecord(val name: List<String>, val kind: Int, val dataAt: Int)

/** Everything here throws an [IndexOutOfBoundsException] when the message makes no sense. */
private class DnsMessage(private val bytes: ByteArray) {
    private var next = HEADER_SIZE
    val records: List<DnsRecord>

    init {
        repeat(shortAt(QUESTIONS_AT)) { next = endOfName(next) + KIND_SIZE }
        val counts = listOf(RECORDS_AT, RECORDS_AT + 2, RECORDS_AT + 2 + 2)
        records = buildList { repeat(counts.sumOf(::shortAt)) { add(nextRecord()) } }
    }

    private fun nextRecord(): DnsRecord {
        val kindAt = endOfName(next)
        val sizeAt = kindAt + KIND_SIZE + LIFETIME_SIZE
        val record = DnsRecord(nameAt(next), shortAt(kindAt), dataAt = sizeAt + 2)
        next = record.dataAt + shortAt(sizeAt)
        return record
    }

    /** Its parts. A name can go on at an earlier place, and only there, so this comes to an end. */
    fun nameAt(start: Int): List<String> {
        val labels = mutableListOf<String>()
        var from = start
        var at = start
        while (byteAt(at) != 0) {
            if (byteAt(at) >= JUMP) {
                at = shortAt(at) and JUMP_TO
                insist(at < from)
                from = at
            } else {
                labels += String(bytesAt(at + 1, byteAt(at)), Charsets.UTF_8)
                at = endOfLabel(at)
                insist(labels.size <= MOST_LABELS)
            }
        }
        // Only the root of all names has none.
        insist(labels.isNotEmpty())
        return labels
    }

    /** The place after the name at [start], also when the name goes on elsewhere. */
    private fun endOfName(start: Int): Int {
        var at = start
        while (byteAt(at) in 1..<JUMP) at = endOfLabel(at)
        return if (byteAt(at) == 0) at + 1 else at + 2
    }

    private fun endOfLabel(at: Int) = at + 1 + byteAt(at)

    private fun byteAt(at: Int) = bytes[at].toInt() and BYTE

    fun shortAt(at: Int): Int = (byteAt(at) shl Byte.SIZE_BITS) or byteAt(at + 1)

    fun bytesAt(at: Int, size: Int): ByteArray {
        insist(at + size <= bytes.size)
        return bytes.copyOfRange(at, at + size)
    }

    private fun insist(makesSense: Boolean) {
        if (!makesSense) throw IndexOutOfBoundsException("Not a DNS message")
    }
}
