package io.github.aedev.flow.ui.utils

import android.content.ActivityNotFoundException
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PickerLauncherTest {
    private var missing = 0

    @Test
    fun `a missing picker is reported instead of thrown (#3054)`() {
        PickerLauncher<String>(open = { throw ActivityNotFoundException() }, onNoPicker = { missing++ }).launch("x")

        assertThat(missing).isEqualTo(1)
    }

    @Test
    fun `a picker that opens gets its input`() {
        val opened = mutableListOf<String>()

        PickerLauncher<String>(open = { opened += it }, onNoPicker = { missing++ }).launch("backup.zip")

        assertThat(opened).containsExactly("backup.zip")
        assertThat(missing).isEqualTo(0)
    }
}
