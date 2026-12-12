package io.github.aedev.flow.data.update

import android.content.pm.PackageInstaller

/** The reason to show for an installer session [status] other than success or a cancel. */
fun installFailure(status: Int): UpdateFailure =
    when (status) {
        PackageInstaller.STATUS_FAILURE_CONFLICT -> UpdateFailure.CONFLICT
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> UpdateFailure.INCOMPATIBLE
        PackageInstaller.STATUS_FAILURE_STORAGE -> UpdateFailure.STORAGE
        PackageInstaller.STATUS_FAILURE_BLOCKED -> UpdateFailure.BLOCKED
        else -> UpdateFailure.INSTALL
    }

/**
 * Whether a downloaded APK can replace the installed app, judged by the SHA-256 digests of their
 * signing certificates, rotated ones included. Android refuses an update signed by an unrelated key,
 * and says only that it failed. An empty set means the certificates could not be read, so the check
 * leaves the decision to Android instead of blocking a good update.
 */
fun signedBySameKey(
    downloaded: Set<String>,
    installed: Set<String>,
): Boolean = downloaded.isEmpty() || installed.isEmpty() || downloaded.any { it in installed }
