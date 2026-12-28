package io.github.valeng.loopivy.core

/** The computer in what the user typed, such as "nas.local" in `\\NAS.local\Films`. Null when there is none. */
public fun computerAddressOf(typed: String): String? = typed.trim().replace('\\', '/').removePrefix("smb:")
    .trimStart('/').substringBefore('/').lowercase()
    .takeIf { it.isNotEmpty() && it.none(Char::isWhitespace) }
