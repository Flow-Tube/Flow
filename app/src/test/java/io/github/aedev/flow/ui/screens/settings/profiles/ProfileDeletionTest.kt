package io.github.aedev.flow.ui.screens.settings.profiles

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProfileDeletionTest {
    @Test
    fun `only a saved profile that is neither main nor running can be deleted from its page`() {
        assertThat(profileDeletion(profileId = null, runningId = "d", defaultId = "d")).isEqualTo(ProfileDeletion.NEW)
        assertThat(profileDeletion(profileId = "study", runningId = "d", defaultId = "d")).isEqualTo(ProfileDeletion.ALLOWED)
        assertThat(profileDeletion(profileId = "study", runningId = "study", defaultId = "d")).isEqualTo(ProfileDeletion.RUNNING)
        assertThat(profileDeletion(profileId = "d", runningId = "study", defaultId = "d")).isEqualTo(ProfileDeletion.MAIN)
        assertThat(profileDeletion(profileId = "d", runningId = "d", defaultId = "d")).isEqualTo(ProfileDeletion.MAIN)
    }
}
