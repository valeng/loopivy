package io.github.valeng.loopivy.shares

import java.util.UUID

private const val PORTS = 0xffff

private const val ADDRESSING = "http://schemas.xmlsoap.org/ws/2004/08/addressing"
private const val DISCOVERY = "http://schemas.xmlsoap.org/ws/2005/04/discovery"
private const val EVERYONE = "urn:schemas-xmlsoap-org:ws:2005:04:discovery"

/** `https` needs a certificate that we trust, and Windows has `http` as well. */
private val DOOR = Regex("""http://[^/\s]+:(\d{1,5})(/[!-~]*)""")

/** Where a computer tells its name, on the web server that Windows runs for this. */
internal class Door(val port: Int, val path: String)

/** A computer that speaks the language of Windows, WS-Discovery. It can leave out its [door]. */
internal class WindowsComputer(val id: String, val door: Door?)

/** Asks for all devices. wsdd, which many network drives use, only understands it in exactly these words. */
internal fun windowsQuestion(): String =
    message(EVERYONE, "$DISCOVERY/Probe", "<wsd:Probe><wsd:Types>wsdp:Device</wsd:Types></wsd:Probe>")

/** Asks everyone where the computer called [id] tells its name. */
internal fun doorQuestion(id: String): String = message(
    EVERYONE,
    "$DISCOVERY/Resolve",
    "<wsd:Resolve><wsa:EndpointReference><wsa:Address>$id</wsa:Address></wsa:EndpointReference></wsd:Resolve>",
)

/** Asks the computer called [id] for its name. */
internal fun nameQuestion(id: String): String =
    message(id, "http://schemas.xmlsoap.org/ws/2004/09/transfer/Get", body = "")

/** Each has its own number, because a computer does not answer the same one twice. */
private fun message(to: String, action: String, body: String) =
    """<?xml version="1.0" encoding="utf-8"?><soap:Envelope""" +
        """ xmlns:soap="http://www.w3.org/2003/05/soap-envelope" xmlns:wsa="$ADDRESSING" xmlns:wsd="$DISCOVERY"""" +
        """ xmlns:wsdp="http://schemas.xmlsoap.org/ws/2006/02/devprof"><soap:Header><wsa:To>$to</wsa:To>""" +
        "<wsa:Action>$action</wsa:Action><wsa:MessageID>urn:uuid:${UUID.randomUUID()}</wsa:MessageID>" +
        "<wsa:ReplyTo><wsa:Address>$ADDRESSING/role/anonymous</wsa:Address></wsa:ReplyTo>" +
        "</soap:Header><soap:Body>$body</soap:Body></soap:Envelope>"

/** Null when a printer or something else than a computer answers. Nothing in [answer] can be trusted. */
internal fun windowsIn(answer: String): WindowsComputer? {
    val kinds = answer.inside("Types").orEmpty().split(Regex("\\s+")).map { it.substringAfter(':') }
    val id = answer.substringAfter("EndpointReference", "").inside("Address")
    return if (id == null || "Computer" !in kinds) null else WindowsComputer(id, doorIn(answer.inside("XAddrs")))
}

private fun doorIn(addresses: String?) = DOOR.findAll(addresses.orEmpty())
    .map { Door(it.groupValues[1].toInt(), it.groupValues[2]) }.firstOrNull { it.port in 1..PORTS }

/** "DESKTOP-ABC" in "DESKTOP-ABC/Workgroup:HOME" at home, or in "DESKTOP-ABC\Domain:CORP" at work. */
internal fun computerNameIn(answer: String): String? =
    answer.inside("Computer")?.substringBefore('/')?.substringBefore('\\')?.trim()?.ifEmpty { null }

/** The text in the first [element], whatever its namespace is called. These messages are too simple for a parser. */
private fun String.inside(element: String): String? =
    Regex("<(?:[\\w.-]+:)?$element(?:\\s[^>]*)?>([^<]*)</").find(this)?.groupValues?.get(1)?.trim()
