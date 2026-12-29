package io.github.aedev.flow.auth.account

import java.security.MessageDigest

/** A SHA-256 hex digest of [key], so an account's files and marks never hold its key in the clear. */
internal fun accountDigest(key: String): String =
    MessageDigest.getInstance("SHA-256").digest(key.encodeToByteArray()).joinToString("") { "%02x".format(it) }
