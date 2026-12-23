package io.github.valeng.loopivy.companion

import java.security.MessageDigest
import java.security.SecureRandom

/** No 0 and O, or 1, I and L: the code can also be typed. */
private const val CODE_LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
private const val CODE_LENGTH = 8
private const val SESSION_LENGTH = 32

/** Enough for typing mistakes, far too few for guessing. */
private const val MAX_WRONG_TRIES = 10

/**
 * Lets in one phone at a time. The code on the TV works once and is swapped for a longer secret that only that
 * phone's browser knows.
 */
internal class Pairing {
    private val random = SecureRandom()
    private var wrongTries = 0
    private var session: String? = null

    /** Null once a phone has used it. */
    var code: String? = newSecret(CODE_LENGTH)
        private set
        @Synchronized get

    /** The secret for this phone, or null when the code is wrong or already used. */
    @Synchronized
    fun claim(attempt: String): String? {
        if (matches(code, attempt.filterNot(Char::isWhitespace).uppercase())) {
            code = null
            session = newSecret(SESSION_LENGTH)
            return session
        }
        wrongTries++
        if (code != null && wrongTries >= MAX_WRONG_TRIES) renew()
        return null
    }

    /** A fresh code. The phone that was connected has to scan again. */
    @Synchronized
    fun renew() {
        wrongTries = 0
        session = null
        code = newSecret(CODE_LENGTH)
    }

    @Synchronized
    fun accepts(secret: String): Boolean = matches(session, secret)

    private fun newSecret(length: Int) =
        String(CharArray(length) { CODE_LETTERS[random.nextInt(CODE_LETTERS.length)] })
}

/** Takes as long for a wrong first letter as for a wrong last one. */
private fun matches(secret: String?, attempt: String) =
    secret != null && MessageDigest.isEqual(secret.toByteArray(), attempt.toByteArray())
