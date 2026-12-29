package io.github.aedev.flow.auth.signing

/** Lowercase hex SHA-1 of [input] as UTF-8. */
internal expect fun sha1Hex(input: String): String
