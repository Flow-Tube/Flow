package io.github.aedev.flow.data.update

import android.content.pm.PackageInstaller
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class InstallFailuresTest {
    @Test
    fun `installer statuses keep their reason`() {
        assertThat(installFailure(PackageInstaller.STATUS_FAILURE_CONFLICT)).isEqualTo(UpdateFailure.CONFLICT)
        assertThat(installFailure(PackageInstaller.STATUS_FAILURE_INCOMPATIBLE)).isEqualTo(UpdateFailure.INCOMPATIBLE)
        assertThat(installFailure(PackageInstaller.STATUS_FAILURE_STORAGE)).isEqualTo(UpdateFailure.STORAGE)
        assertThat(installFailure(PackageInstaller.STATUS_FAILURE_BLOCKED)).isEqualTo(UpdateFailure.BLOCKED)
    }

    @Test
    fun `other statuses read as a plain install failure`() {
        assertThat(installFailure(PackageInstaller.STATUS_FAILURE)).isEqualTo(UpdateFailure.INSTALL)
        assertThat(installFailure(PackageInstaller.STATUS_FAILURE_INVALID)).isEqualTo(UpdateFailure.INSTALL)
    }

    @Test
    fun `an update signed by an unrelated key is refused`() {
        assertThat(signedBySameKey(setOf("debug"), setOf("release"))).isFalse()
    }

    @Test
    fun `an update signed by the same or a rotated key passes`() {
        assertThat(signedBySameKey(setOf("release"), setOf("release"))).isTrue()
        assertThat(signedBySameKey(setOf("new", "release"), setOf("release"))).isTrue()
    }

    @Test
    fun `unreadable certificates leave the decision to Android`() {
        assertThat(signedBySameKey(emptySet(), setOf("release"))).isTrue()
        assertThat(signedBySameKey(setOf("release"), emptySet())).isTrue()
    }
}
