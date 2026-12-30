package io.github.valeng.loopivy.phonelink

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64

private const val CIPHER = "AES/GCM/NoPadding"

/** Enough for AES. A longer one makes a QR code finer, and harder to scan from the sofa. */
private const val KEY_BYTES = 16

/** What GCM uses, in bytes and in bits. */
internal const val START_BYTES: Int = 12
private const val SEAL_BITS = 128

/** How much longer something gets when it is sealed. */
internal const val SEAL_BYTES: Int = START_BYTES + SEAL_BITS / Byte.SIZE_BITS

private val keyLetters = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
private val random = SecureRandom()

/** A key that only one phone and one TV know. [letters] can go into a link. */
public class SealKey private constructor(public val letters: String, bytes: ByteArray) {
    private val key = SecretKeySpec(bytes, "AES")

    /** Encrypts [bytes], so that nobody else can read or change them. They only open again with the same [about]. */
    public fun seal(bytes: ByteArray, about: ByteArray = ByteArray(0)): ByteArray {
        val start = ByteArray(START_BYTES).also(random::nextBytes)
        val sealed = start.copyOf(bytes.size + SEAL_BYTES)
        cipher(Cipher.ENCRYPT_MODE, start, about).doFinal(bytes, 0, bytes.size, sealed, START_BYTES)
        return sealed
    }

    /** Null when [sealed] came from another key, was changed on the way or was about something else. */
    public fun open(sealed: ByteArray, about: ByteArray = ByteArray(0)): ByteArray? {
        if (sealed.size < SEAL_BYTES) return null
        return try {
            cipher(Cipher.DECRYPT_MODE, sealed.copyOf(START_BYTES), about)
                .doFinal(sealed, START_BYTES, sealed.size - START_BYTES)
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    private fun cipher(mode: Int, start: ByteArray, about: ByteArray) = Cipher.getInstance(CIPHER).apply {
        init(mode, key, GCMParameterSpec(SEAL_BITS, start))
        updateAAD(about)
    }

    public companion object {
        public fun random(): SealKey {
            val bytes = ByteArray(KEY_BYTES).also(random::nextBytes)
            return SealKey(keyLetters.encode(bytes), bytes)
        }

        /** Null when [letters] are no key. */
        public fun of(letters: String): SealKey? = try {
            keyLetters.decode(letters).takeIf { it.size == KEY_BYTES }?.let { SealKey(letters, it) }
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
