package io.github.aedev.flow.ui.screens.settings.backup

import android.content.Intent
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.ui.components.settings.SettingsTabs
import org.junit.Test

class BackupPickerActionTest {
    @Test
    fun `each tab needs only its own picker`() {
        assertThat(backupPickerAction(SettingsTabs.BACKUP_EXPORT)).isEqualTo(Intent.ACTION_CREATE_DOCUMENT)
        assertThat(backupPickerAction(SettingsTabs.BACKUP_IMPORT)).isEqualTo(Intent.ACTION_OPEN_DOCUMENT)
        assertThat(backupPickerAction(SettingsTabs.BACKUP_AUTO)).isEqualTo(Intent.ACTION_OPEN_DOCUMENT_TREE)
    }
}
