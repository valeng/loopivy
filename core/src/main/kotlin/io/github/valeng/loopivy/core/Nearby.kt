package io.github.valeng.loopivy.core

import java.net.Inet6Address
import java.net.InetAddress

/** The first 7 bits say that an IPv6 address is only for homes and offices. Java knows only the older kind. */
private const val PRIVATE_MASK = 0xfe
private const val PRIVATE_START = 0xfc

/** Whether [address] is on the home network. No router on the internet passes such an address on. */
public fun isNearby(address: InetAddress): Boolean =
    address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress || address.isPrivateIpv6

private val InetAddress.isPrivateIpv6
    get() = this is Inet6Address && address.first().toInt() and PRIVATE_MASK == PRIVATE_START
