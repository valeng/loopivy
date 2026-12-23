package io.github.valeng.loopivy.companion

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeNetworkTest {
    private val cable = "eth0" to address("192.168.1.10")
    private val wifi = "wlan0" to address("192.168.1.11")
    private val hotspot = "ap0" to address("192.168.43.1")

    @Test
    fun `prefers the cable, then Wi-Fi, then a hotspot`() {
        assertEquals(cable.second, bestAddress(listOf(hotspot, wifi, cable)))
        assertEquals(wifi.second, bestAddress(listOf(hotspot, wifi)))
        assertEquals(hotspot.second, bestAddress(listOf(hotspot)))
    }

    @Test
    fun `an address that a phone at home cannot open does not count`() {
        assertNull(bestAddress(emptyList()))
        assertNull(bestAddress(listOf("eth0" to address("203.0.113.7"), "wlan0" to address("fe80::1"))))
    }

    @Test
    fun `only the home network is nearby`() {
        for (near in listOf("192.168.1.2", "10.0.0.2", "172.16.0.2", "169.254.1.1", "127.0.0.1")) {
            assertTrue(near, isNearby(address(near)))
        }
        assertFalse(isNearby(address("203.0.113.7")))
    }

    private fun address(text: String) = InetAddress.getByName(text)
}
