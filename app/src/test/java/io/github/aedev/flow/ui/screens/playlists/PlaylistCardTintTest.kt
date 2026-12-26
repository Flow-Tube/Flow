package io.github.aedev.flow.ui.screens.playlists

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.aedev.flow.data.playlist.PlaylistCardColour
import io.github.aedev.flow.ui.components.shared.artworkTintOf
import io.github.aedev.flow.ui.theme.contrastRatio
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.hypot
import android.graphics.Color as AndroidColor

/** Plain JVM: android.graphics.Color's channel helpers are stubbed to their real bit arithmetic for ColorUtils. */
class PlaylistCardTintTest {
    private val schemes = mapOf("light" to lightColorScheme(), "dark" to darkColorScheme())

    private val covers =
        mapOf(
            "red" to Color(0xFFE53935),
            "orange" to Color(0xFFFF6A00),
            "yellow" to Color(0xFFFFF200),
            "green" to Color(0xFF00C853),
            "blue" to Color(0xFF2962FF),
            "purple" to Color(0xFF8E24AA),
            "grey" to Color(0xFF7A7A7A),
            "near black" to Color(0xFF050505),
            "near white" to Color(0xFFF7F7F2),
        )

    @Before
    fun stubAndroidColor() {
        mockkStatic(AndroidColor::class)
        every { AndroidColor.alpha(any()) } answers { firstArg<Int>() ushr 24 }
        every { AndroidColor.red(any()) } answers { firstArg<Int>() shr 16 and 0xFF }
        every { AndroidColor.green(any()) } answers { firstArg<Int>() shr 8 and 0xFF }
        every { AndroidColor.blue(any()) } answers { firstArg<Int>() and 0xFF }
        every { AndroidColor.rgb(any<Int>(), any<Int>(), any<Int>()) } answers {
            argb(0xFF, firstArg(), secondArg(), thirdArg())
        }
        every { AndroidColor.argb(any<Int>(), any<Int>(), any<Int>(), any<Int>()) } answers {
            argb(firstArg(), secondArg(), thirdArg(), arg(3))
        }
    }

    @After
    fun unstub() {
        unmockkStatic(AndroidColor::class)
    }

    private fun argb(
        a: Int,
        r: Int,
        g: Int,
        b: Int,
    ): Int = (a shl 24) or (r shl 16) or (g shl 8) or b

    private fun lab(color: Color): DoubleArray = DoubleArray(3).also { ColorUtils.colorToLAB(color.toArgb(), it) }

    private fun chroma(color: Color): Double = lab(color).let { hypot(it[1], it[2]) }

    private fun hue(color: Color): Double = lab(color).let { Math.toDegrees(atan2(it[2], it[1])) }

    @Test
    fun `theme cards and covers with no colour keep the theme surface`() {
        val scheme = darkColorScheme()

        assertThat(playlistCardTint(Color(0xFFE53935), PlaylistCardColour.THEME, scheme)).isNull()
        assertThat(playlistCardTint(null, PlaylistCardColour.ARTWORK, scheme)).isNull()
        assertThat(playlistCardTint(null, PlaylistCardColour.SOFT, scheme)).isNull()
    }

    @Test
    fun `artwork cards are today's tint`() {
        schemes.values.forEach { scheme ->
            covers.values.forEach { seed ->
                assertThat(playlistCardTint(seed, PlaylistCardColour.ARTWORK, scheme)).isEqualTo(artworkTintOf(seed, scheme))
            }
        }
    }

    @Test
    fun `soft cards hold the cover's hue at capped colourfulness`() {
        schemes.forEach { (schemeName, scheme) ->
            covers.forEach { (name, seed) ->
                val soft = playlistCardTint(seed, PlaylistCardColour.SOFT, scheme)!!
                val artwork = artworkTintOf(seed, scheme)
                assertWithMessage("$schemeName $name container chroma")
                    .that(chroma(soft.container))
                    .isAtMost(SOFT_CARD_MAX_CHROMA + 1.0)
                assertWithMessage("$schemeName $name softer than artwork")
                    .that(chroma(soft.container))
                    .isAtMost(chroma(artwork.container) + 1.0)
                if (chroma(seed) > SOFT_CARD_MAX_CHROMA * 2) {
                    val drift = Math.abs(hue(soft.container) - hue(seed)).let { minOf(it, 360 - it) }
                    assertWithMessage("$schemeName $name hue drift").that(drift).isAtMost(12.0)
                }
            }
        }
    }

    @Test
    fun `text on soft cards stays readable in light and dark`() {
        schemes.forEach { (schemeName, scheme) ->
            covers.forEach { (name, seed) ->
                val soft = playlistCardTint(seed, PlaylistCardColour.SOFT, scheme)!!
                assertWithMessage("$schemeName $name text")
                    .that(contrastRatio(soft.onContainer, soft.container))
                    .isAtLeast(4.5f)
                assertWithMessage("$schemeName $name play button")
                    .that(contrastRatio(soft.onContainer, soft.raised))
                    .isAtLeast(3f)
            }
        }
    }
}
