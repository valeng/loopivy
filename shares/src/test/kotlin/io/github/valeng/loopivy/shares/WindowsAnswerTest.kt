package io.github.valeng.loopivy.shares

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal const val WINDOWS_ID = "urn:uuid:e5e61fb5-d685-5b50-9ba7-acb6e6962ef3"

/** The body of an answer from wsdd 0.7.1, which speaks to Windows in its own language. */
internal fun windowsMatch(door: String?, types: String = "wsdp:Device pub:Computer") =
    """<?xml version="1.0" encoding="utf-8"?>""" + "<soap:Envelope><soap:Header>" +
        "<wsa:To>http://schemas.xmlsoap.org/ws/2004/08/addressing/role/anonymous</wsa:To>" +
        "<wsa:ReplyTo><wsa:Address>urn:uuid:other</wsa:Address></wsa:ReplyTo></soap:Header>" +
        "<soap:Body><wsd:ProbeMatches><wsd:ProbeMatch>" +
        "<wsa:EndpointReference><wsa:Address>$WINDOWS_ID</wsa:Address></wsa:EndpointReference>" +
        "<wsd:Types>$types</wsd:Types>" + door?.let { "<wsd:XAddrs>$it</wsd:XAddrs>" }.orEmpty() +
        "<wsd:MetadataVersion>1</wsd:MetadataVersion></wsd:ProbeMatch></wsd:ProbeMatches></soap:Body></soap:Envelope>"

/** What Windows says about itself. Everybody on the network can send such an answer. */
class WindowsAnswerTest {
    private fun doorIn(address: String) = windowsIn(windowsMatch(address))?.door?.let { "${it.port} ${it.path}" }

    @Test
    fun `reads who answers, and where it tells its name`() {
        val computer = windowsIn(windowsMatch("http://192.168.77.6:5357/e5e61fb5/"))!!

        assertEquals(WINDOWS_ID, computer.id)
        assertEquals(5357, computer.door?.port)
        assertEquals("/e5e61fb5/", computer.door?.path)
    }

    @Test
    fun `it can leave out where`() {
        assertEquals(WINDOWS_ID, windowsIn(windowsMatch(door = null))?.id)
        assertNull(windowsIn(windowsMatch(door = null))?.door)
    }

    @Test
    fun `takes the first door that it can use`() {
        val all = "https://192.168.77.6:5358/s http://[fe80::1]:5357/a http://192.168.77.6:5357/b"
        assertEquals("5357 /a", doorIn(all))
        for (bad in listOf("http://192.168.77.6:99999/a", "http://192.168.77.6:0/a", "ftp://a:1/b", "", "http://a:/")) {
            assertNull(bad, doorIn(bad))
        }
    }

    @Test
    fun `other names for the same things make no difference`() {
        val answer = windowsMatch("http://a:5357/b", "x:Device y:Computer")
            .replace("wsd:", "").replace("wsa:", "ns1:").replace("<Types>", """<Types xmlns:y="urn:pub"> """)

        assertEquals(WINDOWS_ID, windowsIn(answer)?.id)
    }

    @Test
    fun `a printer and nonsense are no computer`() {
        assertNull(windowsIn(windowsMatch("http://a:5357/b", "wsdp:Device wprt:PrintDeviceType")))
        for (answer in listOf("", "<", "<Types>pub:Computer</Types>", "\u0000\u0001")) assertNull(windowsIn(answer))
    }

    @Test
    fun `reads the name of a computer, at home and at work`() {
        val names = mapOf(
            "DESKTOP-ABC/Workgroup:HOME" to "DESKTOP-ABC",
            "LAPTOP\\Domain:CORP" to "LAPTOP",
            " NAS " to "NAS",
        )
        for ((said, name) in names) {
            assertEquals(name, computerNameIn("<Host><pub:Computer>$said</pub:Computer></Host>"))
        }
        assertNull(computerNameIn("<pub:Computer>/Workgroup:HOME</pub:Computer>"))
        assertNull(computerNameIn("HTTP/1.1 404 Not Found"))
    }

    /** wsdd drops a question that it has seen, so each has a number of its own. */
    @Test
    fun `asks for devices, for one computer and for its name`() {
        val all = windowsQuestion()
        assertTrue(all, "<wsd:Types>wsdp:Device</wsd:Types>" in all)
        assertFalse(all == windowsQuestion())
        assertTrue("<wsa:Address>$WINDOWS_ID</wsa:Address>" in doorQuestion(WINDOWS_ID))
        assertTrue("<wsa:To>$WINDOWS_ID</wsa:To>" in nameQuestion(WINDOWS_ID))
    }
}
