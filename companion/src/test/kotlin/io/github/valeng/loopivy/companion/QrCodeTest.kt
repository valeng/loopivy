package io.github.valeng.loopivy.companion

import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.Decoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCodeTest {
    @Test
    fun `a scanner reads the address back`() {
        val url = "http://192.168.100.100:65535/#ABCD2345"
        val code = QrCode(url)

        val seen = BitMatrix(code.size)
        for (y in 0 until code.size) for (x in 0 until code.size) if (code.isDark(x, y)) seen.set(x, y)
        assertEquals(url, Decoder().decode(seen).text)
    }

    @Test
    fun `the longest address stays coarse enough for the other side of the room`() {
        assertTrue(QrCode("http://192.168.100.100:65535/#ABCD2345").size <= 29)
    }
}
