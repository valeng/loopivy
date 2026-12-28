package io.github.valeng.loopivy.shares

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val HEADER = "0000 8400 0000 0004 0000 0000"
private const val SERVICE = "045f736d62 045f746370 056c6f63616c 00"

/** What network drives and Macs say about themselves. Everybody on the network can send such an answer. */
class DriveAnswerTest {
    private val sender = InetAddress.getByName("192.168.77.5")

    /** From Avahi 0.8, which most network drives have. The name of the drive has a dot. */
    private val fromAvahi = (
        "000084000001000400000000045f736d62045f746370056c6f63616c00000c0001c00c000c00010000000a00100d4dc3b66b6b6920" +
            "4e41532e2032c00cc02d001000010000000a000100c02d002100010000000a000c0000000001bd036e6173c016c05c0001" +
            "00010000000a0004c0a84d05"
        ).hexToByteArray()

    private fun readAll(answer: ByteArray) =
        drivesIn(answer, sender).map { "${it.name}, ${it.host}, ${it.number.hostAddress}" }

    @Test
    fun `reads the name and both addresses of a drive`() {
        assertEquals(listOf("Mökki NAS. 2, nas.local, 192.168.77.5"), readAll(fromAvahi))
    }

    @Test
    fun `nothing in an answer can break it, wherever it ends or whatever is in it`() {
        for (length in fromAvahi.indices) drivesIn(fromAvahi.copyOf(length), sender)
        for (place in fromAvahi.indices) {
            for (value in listOf(0, 0x3f, 0x7f, 0xc0, 0xff)) {
                drivesIn(fromAvahi.copyOf().also { it[place] = value.toByte() }, sender)
            }
        }
    }

    @Test
    fun `a name that points to itself or in a circle ends`() {
        val toItself = "$HEADER c00c 000c0001 0000000a 0002 c00c"
        val inCircle = "$HEADER 0161 c00c 000c0001 0000000a 0002 c00e"
        for (answer in listOf(toItself, inCircle)) assertTrue(readAll(answer.toBytes()).isEmpty())
    }

    @Test
    fun `without its address, the one that the answer comes from counts`() {
        val onlyName = "0000 8400 0000 0001 0000 0000 $SERVICE 000c0001 0000000a 0006 034e4153 c00c"

        assertEquals(listOf("NAS, null, 192.168.77.5"), readAll(onlyName.toBytes()))
    }

    @Test
    fun `an address on the internet does not count`() {
        val elsewhere = fromAvahi.copyOf().also { byteArrayOf(8, 8, 8, 8).copyInto(it, it.size - 4) }

        assertEquals(listOf("Mökki NAS. 2, nas.local, 192.168.77.5"), readAll(elsewhere))
    }

    /** Another computer can speak for one that sleeps. */
    @Test
    fun `an address of its own counts more than the one that the answer comes from`() {
        val other = fromAvahi.copyOf().also { it[it.lastIndex] = 9 }

        assertEquals(listOf("Mökki NAS. 2, nas.local, 192.168.77.9"), readAll(other))
    }

    @Test
    fun `other services, and folders that are not at the usual door, do not count`() {
        val printer = fromAvahi.copyOf().also { "_ipp".toByteArray().copyInto(it, destinationOffset = 13) }
        val otherDoor = fromAvahi.copyOf().also { it[it.size - 24] = 0 }

        assertTrue(readAll(printer).isEmpty())
        assertTrue(readAll(otherDoor).isEmpty())
    }

    @Test
    fun `capitals make no difference`() {
        val capitals = fromAvahi.copyOf().also { "_SMB".toByteArray().copyInto(it, destinationOffset = 13) }

        assertEquals(1, readAll(capitals).size)
    }

    private fun String.toBytes() = replace(" ", "").hexToByteArray()
}
