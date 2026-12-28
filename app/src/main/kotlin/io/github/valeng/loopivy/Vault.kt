package io.github.valeng.loopivy

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val KEYSTORE = "AndroidKeyStore"
private const val KEY_NAME = "shared-folders"
private const val KEY_BITS = 256
private const val CIPHER = "AES/GCM/NoPadding"

/** What GCM uses, in bytes and in bits. */
private const val START_BYTES = 12
private const val SEAL_BITS = 128

/** Encrypts small secrets with a key that Android keeps for Loopivy. It cannot be copied off the TV. Slow. */
class Vault(private val key: () -> SecretKey = ::keyOfThisTv) {
    /** Null when this TV cannot keep a key. Some cheap boxes are broken there. */
    fun lock(secret: String): String? = orNull {
        // Android picks another start each time, and wants to do that itself.
        val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.ENCRYPT_MODE, key()) }
        Base64.encodeToString(cipher.iv + cipher.doFinal(secret.toByteArray()), Base64.NO_WRAP)
    }

    /** Null when [locked] did not come from here, or the key is gone. */
    fun unlock(locked: String): String? = orNull {
        val bytes = Base64.decode(locked, Base64.NO_WRAP)
        if (bytes.size <= START_BYTES) return null
        val start = GCMParameterSpec(SEAL_BITS, bytes, 0, START_BYTES)
        val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.DECRYPT_MODE, key(), start) }
        cipher.doFinal(bytes, START_BYTES, bytes.size - START_BYTES).decodeToString()
    }
}

private inline fun orNull(action: () -> String): String? = try {
    action()
} catch (_: GeneralSecurityException) {
    null
} catch (_: ProviderException) {
    null
} catch (_: IOException) {
    null
}

private fun keyOfThisTv(): SecretKey {
    val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    return store.getKey(KEY_NAME, null) as? SecretKey ?: newKey()
}

private fun newKey(): SecretKey {
    val purposes = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    val about = KeyGenParameterSpec.Builder(KEY_NAME, purposes)
        .setKeySize(KEY_BITS)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .build()
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(about) }.generateKey()
}
