package io.github.valeng.loopivy.companion

import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder

/** The squares of a QR code, without the white margin that scanners need around it. */
class QrCode(text: String) {
    private val squares = Encoder.encode(text, ErrorCorrectionLevel.M).matrix

    val size: Int = squares.width

    fun isDark(x: Int, y: Int): Boolean = squares[x, y] == 1.toByte()
}
