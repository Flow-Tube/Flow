package io.github.aedev.flow.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortsNavigationTest {
    @Test
    fun shortsOpenInShortsPlayerOnlyWhenEnabled() {
        assertTrue(opensInShortsPlayer(isShort = true, disableShortsPlayer = false))
        assertFalse(opensInShortsPlayer(isShort = true, disableShortsPlayer = true))
        assertFalse(opensInShortsPlayer(isShort = false, disableShortsPlayer = false))
        assertFalse(opensInShortsPlayer(isShort = false, disableShortsPlayer = true))
    }
}
