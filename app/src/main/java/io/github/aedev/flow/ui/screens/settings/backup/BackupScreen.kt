package io.github.aedev.flow.ui.screens.settings.backup

import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.backup.BackupOperation
import io.github.aedev.flow.data.backup.ExportKind
import io.github.aedev.flow.data.backup.ImportKind
import io.github.aedev.flow.data.local.LocalDataManager.AutoBackupFrequency
import io.github.aedev.flow.data.local.LocalDataManager.AutoBackupType
import io.github.aedev.flow.ui.components.settings.SettingsPage
import io.github.aedev.flow.ui.components.settings.SettingsTabs
import io.github.aedev.flow.ui.components.settings.notice
import io.github.aedev.flow.ui.components.shared.FlowConfirmDialog
import io.github.aedev.flow.ui.components.shared.FlowConnectedToggleGroup
import io.github.aedev.flow.ui.components.shared.FlowProgressBanner
import io.github.aedev.flow.ui.components.shared.FlowToggleOption
import io.github.aedev.flow.ui.components.shared.LocalDpadNavigation
import io.github.aedev.flow.ui.utils.rememberDocumentPickerAvailable
import io.github.aedev.flow.ui.utils.rememberPickerLauncher
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val HeaderSpacing = 8.dp

/**
 * Export, import and automatic backups on one page. Work runs in the backup coordinator, so it
 * keeps going when this page closes; progress and results show here whenever the page is open.
 */
@Composable
internal fun BackupScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
    tab: String?,
    viewModel: BackupViewModel = hiltViewModel(),
) {
    val operation by viewModel.operation.collectAsStateWithLifecycle()
    val frequency by viewModel.frequency.collectAsStateWithLifecycle()
    val type by viewModel.type.collectAsStateWithLifecycle()
    val severalProfiles by viewModel.severalProfiles.collectAsStateWithLifecycle()
    val folder by viewModel.folder.collectAsStateWithLifecycle()
    val lastRun by viewModel.lastRun.collectAsStateWithLifecycle()
    val importReport by viewModel.coordinator.importReport.collectAsStateWithLifecycle()
    var showingReport by rememberSaveable { mutableStateOf(false) }
    var selectedTab by rememberSaveable { mutableStateOf(tab ?: SettingsTabs.BACKUP_EXPORT) }
    var pendingExport by rememberSaveable { mutableStateOf<ExportKind?>(null) }
    var pendingImport by rememberSaveable { mutableStateOf<ImportKind?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val busy = stringResource(R.string.backup_busy)
    val showReport = stringResource(R.string.import_report_show)
    val start: (Boolean) -> Unit = { started -> if (!started) scope.launch { snackbarHostState.showSnackbar(busy) } }

    (operation as? BackupOperation.Confirming)?.let { confirming ->
        FlowConfirmDialog(
            title = stringResource(R.string.master_restore_confirm_title),
            text = confirming.message,
            confirmLabel = stringResource(R.string.master_restore_confirm),
            onConfirm = viewModel.coordinator::confirm,
            onDismiss = viewModel.coordinator::cancelConfirmation,
        )
    }

    LaunchedEffect(operation) {
        val (message, offersReport) =
            when (val current = operation) {
                is BackupOperation.Succeeded -> current.message to current.offersReport
                is BackupOperation.Failed -> current.message to false
                else -> return@LaunchedEffect
            }
        viewModel.dismiss()
        // Dismissing changes this effect's key, which would cancel a snackbar shown from here.
        scope.launch {
            if (!offersReport) {
                snackbarHostState.showSnackbar(message)
                return@launch
            }
            val result = snackbarHostState.showSnackbar(message, actionLabel = showReport, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) showingReport = true
        }
    }

    importReport?.takeIf { showingReport }?.let { report ->
        ImportReportSheet(report = report, onDismiss = { showingReport = false })
    }

    val onExported: (Uri?) -> Unit = { uri ->
        val kind = pendingExport
        pendingExport = null
        if (uri != null && kind != null) start(kind.start(viewModel.coordinator, uri))
    }
    val jsonExport = rememberPickerLauncher(ActivityResultContracts.CreateDocument("application/json"), onExported)
    val zipExport = rememberPickerLauncher(ActivityResultContracts.CreateDocument("application/zip"), onExported)
    val importPicker =
        rememberPickerLauncher(ActivityResultContracts.OpenDocument()) { uri ->
            val kind = pendingImport
            pendingImport = null
            if (uri != null && kind != null) start(kind.start(viewModel.coordinator, listOf(uri)))
        }
    val multiImportPicker =
        rememberPickerLauncher(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            val kind = pendingImport
            pendingImport = null
            if (uris.isNotEmpty() && kind != null) start(kind.start(viewModel.coordinator, uris))
        }
    val folderPicker =
        rememberPickerLauncher(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.let(viewModel::setFolder)
        }

    val canPick = rememberDocumentPickerAvailable(backupPickerAction(selectedTab))
    val onTv = LocalDpadNavigation.current
    val autoState =
        AutoBackupState(
            frequency = frequency,
            type = type,
            folderName = folder?.let { viewModel.folderName(it) },
            noFolderLabel = stringResource(R.string.auto_backup_no_folder),
            lastRun = lastRun.takeIf { it > 0 }?.let { stringResource(R.string.auto_backup_last_run, formatLastRun(it)) },
            running = operation is BackupOperation.Running,
            severalProfiles = severalProfiles,
            frequencyOptions =
                listOf(
                    FlowToggleOption(AutoBackupFrequency.NONE, stringResource(R.string.auto_backup_frequency_none)),
                    FlowToggleOption(AutoBackupFrequency.DAILY, stringResource(R.string.auto_backup_frequency_daily)),
                    FlowToggleOption(AutoBackupFrequency.WEEKLY, stringResource(R.string.auto_backup_frequency_weekly)),
                    FlowToggleOption(AutoBackupFrequency.MONTHLY, stringResource(R.string.auto_backup_frequency_monthly)),
                ),
            typeLabels =
                mapOf(
                    AutoBackupType.APP_DATA to stringResource(R.string.auto_backup_type_app_data),
                    AutoBackupType.BRAIN to stringResource(R.string.auto_backup_type_brain),
                    AutoBackupType.MASTER to stringResource(R.string.auto_backup_type_master),
                ),
        )

    SettingsPage(
        title = stringResource(R.string.settings_backup_title),
        onBack = onBack,
        highlight = highlight,
        snackbarHostState = snackbarHostState,
        header = {
            Column {
                FlowConnectedToggleGroup(
                    options =
                        listOf(
                            FlowToggleOption(
                                SettingsTabs.BACKUP_EXPORT,
                                stringResource(R.string.settings_backup_tab_export),
                                Icons.Outlined.FileUpload,
                            ),
                            FlowToggleOption(
                                SettingsTabs.BACKUP_IMPORT,
                                stringResource(R.string.settings_backup_tab_import),
                                Icons.Outlined.FileDownload,
                            ),
                            FlowToggleOption(
                                SettingsTabs.BACKUP_AUTO,
                                stringResource(R.string.settings_backup_tab_auto),
                                Icons.Outlined.Schedule,
                            ),
                        ),
                    selected = selectedTab,
                    onSelected = { selectedTab = it },
                    modifier = Modifier.padding(bottom = HeaderSpacing),
                )
                (operation as? BackupOperation.Running)?.let { running ->
                    FlowProgressBanner(
                        headline = running.headline,
                        current = running.current,
                        total = running.total,
                        note = stringResource(R.string.import_running_background),
                        modifier = Modifier.padding(bottom = HeaderSpacing),
                    )
                }
            }
        },
    ) {
        when {
            // A folder picked earlier keeps its automatic backups adjustable.
            !canPick && (selectedTab != SettingsTabs.BACKUP_AUTO || folder == null) -> {
                val text = if (onTv) R.string.backup_no_file_picker else R.string.backup_no_picker_app
                notice("backup.no_picker", text = { stringResource(text) }, icon = Icons.Outlined.Info)
            }

            selectedTab == SettingsTabs.BACKUP_IMPORT -> {
                importPage { kind ->
                    pendingImport = kind
                    if (kind.takesSeveralFiles) multiImportPicker.launch(kind.mimeTypes) else importPicker.launch(kind.mimeTypes)
                }
            }

            selectedTab == SettingsTabs.BACKUP_AUTO -> {
                autoBackupPage(
                    state = autoState,
                    onFrequency = viewModel::setFrequency,
                    onType = viewModel::setType,
                    onPickFolder = { folderPicker.launch(folder?.let(Uri::parse)) },
                    onBackUpNow = viewModel::backUpNow,
                )
            }

            else -> {
                exportPage { kind ->
                    pendingExport = kind
                    if (kind.mimeType == "application/zip") zipExport.launch(kind.fileName()) else jsonExport.launch(kind.fileName())
                }
            }
        }
    }
}

/** The picker a tab of this page cannot work without; the tabs of one device can differ in it (#3054). */
internal fun backupPickerAction(tab: String): String =
    when (tab) {
        SettingsTabs.BACKUP_IMPORT -> Intent.ACTION_OPEN_DOCUMENT
        SettingsTabs.BACKUP_AUTO -> Intent.ACTION_OPEN_DOCUMENT_TREE
        else -> Intent.ACTION_CREATE_DOCUMENT
    }

private fun formatLastRun(epochMillis: Long): String =
    DateTimeFormatter
        .ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(epochMillis))
