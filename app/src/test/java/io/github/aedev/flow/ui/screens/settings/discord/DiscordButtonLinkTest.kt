package io.github.aedev.flow.ui.screens.settings.discord

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscordButtonLinkTest {
    @Test
    fun `an empty link, an https link and the playing item's link can be saved`() {
        assertTrue(isValidButtonLink(""))
        assertTrue(isValidButtonLink(" https://example.com "))
        assertTrue(isValidButtonLink("{url}"))
    }

    @Test
    fun `a plain http link or loose text cannot be saved`() {
        assertFalse(isValidButtonLink("http://example.com"))
        assertFalse(isValidButtonLink("example.com"))
    }
}
