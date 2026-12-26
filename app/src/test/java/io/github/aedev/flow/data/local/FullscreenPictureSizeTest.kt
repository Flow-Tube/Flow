package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FullscreenPictureSizeTest {
    @Test
    fun `the old zoom switch counts until a size is picked`() {
        assertThat(resolveFullscreenPictureSize(stored = null, zoomToFill = true)).isEqualTo(FullscreenPictureSize.ZOOM)
        assertThat(resolveFullscreenPictureSize(stored = null, zoomToFill = false)).isEqualTo(FullscreenPictureSize.FIT)
        assertThat(resolveFullscreenPictureSize(stored = "FIT", zoomToFill = true)).isEqualTo(FullscreenPictureSize.FIT)
        assertThat(resolveFullscreenPictureSize(stored = "unknown", zoomToFill = false)).isEqualTo(FullscreenPictureSize.FIT)
    }

    @Test
    fun `only last used follows the size picked last`() {
        assertThat(fullscreenStartSize(FullscreenPictureSize.LAST_USED, "FILL")).isEqualTo(FullscreenPictureSize.FILL)
        assertThat(fullscreenStartSize(FullscreenPictureSize.ZOOM, "FILL")).isEqualTo(FullscreenPictureSize.ZOOM)
    }

    @Test
    fun `last used fits until a size was picked`() {
        assertThat(fullscreenStartSize(FullscreenPictureSize.LAST_USED, null)).isEqualTo(FullscreenPictureSize.FIT)
        assertThat(fullscreenStartSize(FullscreenPictureSize.LAST_USED, "LAST_USED")).isEqualTo(FullscreenPictureSize.FIT)
    }
}
