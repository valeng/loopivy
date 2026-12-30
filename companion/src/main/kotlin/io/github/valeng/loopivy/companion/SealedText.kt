package io.github.valeng.loopivy.companion

import io.github.valeng.loopivy.phonelink.SealKey
import kotlin.io.encoding.Base64

internal fun newKey(): String = SealKey.random().letters

/**
 * What the phone page encrypted with [key] in `cipher_script.js`. Null when it was made with another key or changed on
 * the way.
 */
internal fun openSealed(sealed: String, key: String): String? = try {
    SealKey.of(key)?.open(Base64.decode(sealed))?.decodeToString()
} catch (_: IllegalArgumentException) {
    null
}
