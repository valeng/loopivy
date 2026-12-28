package io.github.valeng.loopivy.companion

import java.security.MessageDigest
import java.security.SecureRandom

/** No 0 and O, or 1, I and L: the code can also be typed. */
private const val CODE_LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
private const val CODE_LENGTH = 8

/** Too long to guess. */
internal const val SECRET_LENGTH = 32

/** Enough for typing mistakes, far too few for guessing. */
private const val MAX_WRONG_TRIES = 10

/** Outlives the page, so that the user links a phone once. */
interface PhoneMemory {
    /** Recognises the linked phone, without being its secret. Null when there is none. */
    var phone: String?

    /** The key of the linked phone. Null when there is none, or when the TV cannot keep it safely. Slow. */
    var key: String?
}

/**
 * Lets in one phone. The code on the TV works once and is swapped for a longer secret that only that phone's browser
 * knows. That secret keeps working, also the next time the page opens, until another phone takes over.
 */
internal class Pairing(private val memory: PhoneMemory) {
    private var wrongTries = 0

    /** Some TVs cannot keep the key. There it lasts until the page closes. */
    private var claimedKey: String? = null

    /** Null once a phone is connected. */
    var code: String? = newSecret(CODE_LENGTH)
        private set
        @Synchronized get

    /** Goes with the [code] in the QR code. A phone whose user typed the code does not have it. */
    var newKey: String = newKey()
        private set
        @Synchronized get

    /** Opens what the linked phone encrypts. Null when no phone can have it. Slow. */
    val key: String?
        @Synchronized get() = claimedKey ?: memory.key

    val knowsPhone: Boolean get() = memory.phone != null

    /** The secret for this phone, or null when the code is wrong or already used. */
    @Synchronized
    fun claim(attempt: String): String? {
        if (matches(code, attempt.filterNot(Char::isWhitespace).uppercase())) {
            code = null
            claimedKey = newKey
            memory.key = newKey
            return newSecret(SECRET_LENGTH).also { memory.phone = fingerprint(it) }
        }
        wrongTries++
        if (code != null && wrongTries >= MAX_WRONG_TRIES) changeCode()
        return null
    }

    /** Makes room for another phone. The one that was linked has to scan again. */
    @Synchronized
    fun renew() {
        memory.phone = null
        memory.key = null
        claimedKey = null
        changeCode()
    }

    /** Whether this is the linked phone. If so, it is here now and the code is not needed. */
    @Synchronized
    fun admits(secret: String): Boolean {
        val known = matches(memory.phone, fingerprint(secret))
        if (known) code = null
        return known
    }

    private fun changeCode() {
        wrongTries = 0
        code = newSecret(CODE_LENGTH)
        newKey = newKey()
    }
}

private val random = SecureRandom()

internal fun newSecret(length: Int): String =
    String(CharArray(length) { CODE_LETTERS[random.nextInt(CODE_LETTERS.length)] })

/** The secret is long and random, so a plain hash cannot be turned back. */
private fun fingerprint(secret: String): String = hashOf(secret.toByteArray())

internal fun hashOf(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/** Takes as long for a wrong first letter as for a wrong last one. */
internal fun matches(secret: String?, attempt: String) =
    secret != null && MessageDigest.isEqual(secret.toByteArray(), attempt.toByteArray())
