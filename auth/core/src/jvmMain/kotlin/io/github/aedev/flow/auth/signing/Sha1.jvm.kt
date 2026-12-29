package io.github.aedev.flow.auth.signing

import java.security.MessageDigest

internal actual fun sha1Hex(input: String): String =
    MessageDigest
        .getInstance("SHA-1")
        .digest(input.encodeToByteArray())
        .joinToString("") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }
