package io.github.valeng.loopivy.companion

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/** The address of this TV that a phone on the same network can open, or null without a home network. */
fun homeNetworkAddress(): InetAddress? = bestAddress(
    NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        .filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
        .flatMap { network -> network.inetAddresses.toList().map { network.name to it } },
)

/** A cable first, then Wi-Fi, then anything else, such as a hotspot that the TV box itself runs. */
internal fun bestAddress(addresses: List<Pair<String, InetAddress>>): InetAddress? = addresses
    .filter { (_, address) -> address is Inet4Address && address.isSiteLocalAddress }
    .minByOrNull { (network, _) ->
        when {
            network.startsWith("eth") -> 0
            network.startsWith("wlan") -> 1
            else -> 2
        }
    }?.second

/** Nothing outside the home network gets an answer, even if a router forwards it here. */
internal fun isNearby(address: InetAddress): Boolean =
    address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress
