package io.github.aedev.flow.ui.screens.update

import io.github.aedev.flow.data.update.InstallPhase
import io.github.aedev.flow.data.update.UpdateDownload
import io.github.aedev.flow.data.update.UpdateFailure

const val UPDATE_ROUTE = "update"

/** What the update page's action bar offers next. */
sealed interface UpdateStage {
    data object Available : UpdateStage

    data class Downloading(
        val progress: Float?,
    ) : UpdateStage

    data object Verifying : UpdateStage

    data object NeedsPermission : UpdateStage

    data object Ready : UpdateStage

    /** Android's confirmation is waiting; if it got lost behind another app, the page can show it again. */
    data object Confirming : UpdateStage

    /** Locks the page until Android reports back; [progress] is the installer session's, when known. */
    data class Installing(
        val progress: Float?,
    ) : UpdateStage

    /** [retriesInstall] is set when Android refused the downloaded file, so a retry installs it again instead of downloading it. */
    data class Failed(
        val reason: UpdateFailure,
        val retriesInstall: Boolean = false,
    ) : UpdateStage
}

/**
 * The stage for a download state. A finished download still needs Flow to be allowed to install
 * apps, an install in progress keeps the page locked, a waiting confirmation can be shown again,
 * and an install the system rejected keeps its reason and is offered again as a retry.
 */
internal fun updateStage(
    download: UpdateDownload,
    canInstall: Boolean,
    install: InstallPhase,
): UpdateStage =
    when (download) {
        UpdateDownload.Idle -> {
            UpdateStage.Available
        }

        is UpdateDownload.Running -> {
            UpdateStage.Downloading(download.progress)
        }

        UpdateDownload.Verifying -> {
            UpdateStage.Verifying
        }

        is UpdateDownload.Failed -> {
            UpdateStage.Failed(download.reason)
        }

        UpdateDownload.Ready -> {
            when {
                install is InstallPhase.Installing -> UpdateStage.Installing(install.progress)
                install == InstallPhase.Confirming -> UpdateStage.Confirming
                !canInstall -> UpdateStage.NeedsPermission
                install is InstallPhase.Failed -> UpdateStage.Failed(install.reason, retriesInstall = true)
                else -> UpdateStage.Ready
            }
        }
    }
