package io.github.valeng.loopivy.core

import java.net.InetAddress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyTest {
    @Test
    fun `only the home network is nearby`() {
        val home = listOf(
            "192.168.1.2", "10.0.0.2", "172.16.0.2", "169.254.1.1", "127.0.0.1",
            "fe80::1", "fc00::1", "fd12:3456::1", "::1",
        )
        for (near in home) assertTrue(near, isNearby(address(near)))
        for (far in listOf("203.0.113.7", "172.32.0.1", "2001:db8::1", "fe00::1", "252.0.0.1")) {
            assertFalse(far, isNearby(address(far)))
        }
    }

    private fun address(text: String) = InetAddress.getByName(text)
}
