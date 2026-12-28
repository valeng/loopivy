package io.github.valeng.loopivy.companion

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64

/** Enough for AES. A longer one makes the QR code finer, and harder to scan from the sofa. */
private const val KEY_BYTES = 16

/** What GCM uses, in bytes and in bits. */
private const val START_BYTES = 12
private const val SEAL_BITS = 128

private val keyLetters = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

internal fun newKey(): String = keyLetters.encode(ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes))

/**
 * What the phone page encrypted with [key] in `cipher_script.js`. Null when it was made with another key or changed on
 * the way.
 */
internal fun openSealed(sealed: String, key: String): String? = try {
    val bytes = Base64.decode(sealed)
    val start = GCMParameterSpec(SEAL_BITS, bytes.copyOf(START_BYTES))
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyLetters.decode(key), "AES"), start)
    cipher.doFinal(bytes.drop(START_BYTES).toByteArray()).decodeToString()
} catch (_: GeneralSecurityException) {
    null
} catch (_: IllegalArgumentException) {
    null
}
