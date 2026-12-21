package io.github.aedev.flow.ui.components.musicplayer.lyrics

import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.lyrics.WordTimestamp
import org.junit.Test

class KaraokeBraccatoTest {
    @Test
    fun `Braccato letters ride waves of at least 900 ms, longer for slow words`() {
        val quick = 1f / ripplePhase(1, 0, 100, 0f, 0.1f, 0f, BraccatoMotion)
        assertThat(quick).isWithin(1f).of(900f)
        val slow = 1f / ripplePhase(1, 0, 2_000, 0f, 1f, 0f, BraccatoMotion)
        assertThat(slow).isWithin(1f).of(2_400f)
        assertThat(1f / ripplePhase(1, 0, 100, 0f, 0.1f, 0f, CadenceMotion)).isLessThan(quick)
    }

    @Test
    fun `Braccato waves rise evenly and settle slightly raised`() {
        assertThat(rippleLiftAt(BraccatoMotion.crest, BraccatoMotion)).isWithin(1e-4f).of(1f)
        assertThat(rippleLiftAt(BraccatoMotion.crest / 2f, BraccatoMotion)).isWithin(1e-3f).of(0.5f)
        assertThat(rippleLiftAt(1f, BraccatoMotion)).isEqualTo(BraccatoMotion.settle)
    }

    @Test
    fun `only letters of words held past a second and a half pop`() {
        assertThat(letterPopScale(0.4f, 1_600, BraccatoMotion)).isWithin(1e-4f).of(1.11f)
        assertThat(letterPopScale(0.4f, 1_400, BraccatoMotion)).isEqualTo(1f)
        assertThat(letterPopScale(0f, 1_600, BraccatoMotion)).isEqualTo(1f)
        assertThat(letterPopScale(1f, 1_600, BraccatoMotion)).isEqualTo(1f)
        assertThat(letterPopScale(0.4f, 3_000, CadenceMotion)).isEqualTo(1f)
        assertThat(letterPopScale(0.7f, 1_600, BraccatoMotion)).isIn(Range.open(1f, 1.11f))
    }

    @Test
    fun `a word sways out quickly and is back within a second`() {
        val shifts = (0..1_100).map { wobbleShiftEm(it.toFloat()) }
        assertThat(shifts.max()).isWithin(1e-3f).of(0.05f)
        assertThat(shifts.indexOf(shifts.max())).isLessThan(200)
        assertThat(wobbleShiftEm(1_000f)).isEqualTo(0f)
        assertThat(wobbleStretch(0f)).isEqualTo(1f)
        assertThat((0..1_000).maxOf { wobbleStretch(it.toFloat()) }).isWithin(1e-3f).of(1.025f)
    }

    @Test
    fun `a long word's glow is widest as it starts and shrinks away a little after it`() {
        assertThat(shrinkingGlowShare(0f, 2_000)).isEqualTo(1f)
        assertThat(shrinkingGlowShare(1_000f, 2_000)).isLessThan(shrinkingGlowShare(500f, 2_000))
        assertThat(shrinkingGlowShare(2_399f, 2_000)).isAtLeast(0f)
        assertThat(shrinkingGlowShare(2_400f, 2_000)).isEqualTo(-1f)
        assertThat(shrinkingGlowShare(0f, 1_500)).isEqualTo(-1f)
    }

    @Test
    fun `a Braccato line lets its effects play out for at most a second past its fade`() {
        val words = listOf(WordTimestamp("so", 0, 400), WordTimestamp("long", 400, 3_000))
        assertThat(effectsTailMs(words, 3_000, BraccatoMotion)).isEqualTo(400)
        assertThat(effectsTailMs(words, 1_000, BraccatoMotion)).isEqualTo(1_000)
        assertThat(effectsTailMs(words, 9_000, BraccatoMotion)).isEqualTo(0)
        assertThat(effectsTailMs(words, 1_000, CadenceMotion)).isEqualTo(0)
        assertThat(effectsTailMs(words, Long.MIN_VALUE, BraccatoMotion)).isEqualTo(0)
    }

    @Test
    fun `syllables written together wobble as one word, spaced words on their own`() {
        val texts = listOf("beau", "ti", "ful", "day")
        val ranges = listOf(0..3, 4..5, 6..8, 10..12)
        val words = listOf(KaraokeWord(0, 300), KaraokeWord(300, 600), KaraokeWord(600, 900), KaraokeWord(1_000, 1_400))
        val cells = words.indices.map { KaraokeCell(0, it, it, it * 50f, it * 50f + 40f, false, 0f, 1f, null) }
        markWobbleGroups(texts, ranges, words, cells)
        assertThat(words.take(3).map { it.wobbleStartMs }).containsExactly(0L, 0L, 0L)
        assertThat(words[3].wobbleStartMs).isEqualTo(1_000L)
        assertThat(cells.take(3).map { it.groupCx }.toSet()).containsExactly(70f)
        assertThat(cells[3].groupCx).isEqualTo(170f)
    }

    @Test
    fun `a run of syllables longer than twenty letters does not wobble`() {
        val texts = listOf("supercalifragi", "listicexpi")
        val words = listOf(KaraokeWord(0, 500), KaraokeWord(500, 900))
        val cells = words.indices.map { KaraokeCell(0, it, it, 0f, 10f, false, 0f, 1f, null) }
        markWobbleGroups(texts, listOf(0..14, 15..24), words, cells)
        assertThat(words.map { it.wobbleStartMs }).containsExactly(Long.MIN_VALUE, Long.MIN_VALUE)
    }
}
