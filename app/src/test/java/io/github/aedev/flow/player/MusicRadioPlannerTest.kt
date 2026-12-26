package io.github.aedev.flow.player

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.model.MusicTrack
import org.junit.Test

/**
 * The seed a radio is built from is inferred from the queue, so the inference decides whether
 * "Start radio" works at all: the track it seeds from is normally the one already playing, which
 * every "did the user leave their queue" heuristic reads as the session it is meant to replace.
 */
class MusicRadioPlannerTest {
    @Test
    fun `a track from outside the queue opens a new session`() {
        val context =
            MusicRadioPlanner.resolveQueueContext(
                currentId = "new",
                queueIds = listOf("new"),
                previousIds = listOf("a", "b", "c"),
                explicitSeedId = null,
            )

        assertThat(context.reseed).isTrue()
        assertThat(context.explicit).isFalse()
        assertThat(context.knownIds).containsExactly("new")
    }

    @Test
    fun `a skip inside the queue keeps the session`() {
        val context =
            MusicRadioPlanner.resolveQueueContext(
                currentId = "b",
                queueIds = listOf("a", "b", "c"),
                previousIds = listOf("a", "b", "c"),
                explicitSeedId = null,
            )

        assertThat(context.reseed).isFalse()
    }

    @Test
    fun `the first queue of the process opens a session`() {
        val context =
            MusicRadioPlanner.resolveQueueContext(
                currentId = "a",
                queueIds = listOf("a", "b"),
                previousIds = null,
                explicitSeedId = null,
            )

        assertThat(context.reseed).isTrue()
        assertThat(context.explicit).isFalse()
    }

    @Test
    fun `a pruned rebuild does not shrink the known context`() {
        val context =
            MusicRadioPlanner.resolveQueueContext(
                currentId = "b",
                queueIds = listOf("b"),
                previousIds = listOf("a", "b", "c"),
                explicitSeedId = null,
            )

        assertThat(context.reseed).isFalse()
        assertThat(context.knownIds).containsExactly("a", "b", "c").inOrder()
    }

    @Test
    fun `an explicit radio reseeds from a track already in the queue`() {
        val context =
            MusicRadioPlanner.resolveQueueContext(
                currentId = "c",
                queueIds = listOf("c"),
                previousIds = listOf("a", "b", "c", "d"),
                explicitSeedId = "c",
            )

        assertThat(context.reseed).isTrue()
        assertThat(context.explicit).isTrue()
    }

    @Test
    fun `an explicit radio leaves the old queue behind instead of remembering it`() {
        val context =
            MusicRadioPlanner.resolveQueueContext(
                currentId = "c",
                queueIds = listOf("c"),
                previousIds = listOf("a", "b", "c", "d"),
                explicitSeedId = "c",
            )

        assertThat(context.knownIds).containsExactly("c")
    }

    @Test
    fun `an explicit radio reseeds when it is the only track playing`() {
        val context =
            MusicRadioPlanner.resolveQueueContext(
                currentId = "a",
                queueIds = listOf("a"),
                previousIds = listOf("a"),
                explicitSeedId = "a",
            )

        assertThat(context.reseed).isTrue()
        assertThat(context.explicit).isTrue()
    }

    @Test
    fun `a stale seed from another track does not hijack this queue change`() {
        val context =
            MusicRadioPlanner.resolveQueueContext(
                currentId = "b",
                queueIds = listOf("a", "b", "c"),
                previousIds = listOf("a", "b", "c"),
                explicitSeedId = "z",
            )

        assertThat(context.reseed).isFalse()
        assertThat(context.explicit).isFalse()
    }

    // Distinct by default so the pool tests exercise pooling, not the per-artist cap.
    private fun track(
        id: String,
        artist: String = id,
    ) = MusicTrack(videoId = id, title = id, artist = artist, thumbnailUrl = "", duration = 100)

    @Test
    fun `a fresh pool never lists what is already queued`() {
        val pool =
            MusicRadioPlanner.seedPool(
                candidates = listOf(track("a"), track("b"), track("c")),
                currentId = "a",
                queueIds = setOf("b"),
            )

        assertThat(pool.map { it.videoId }).containsExactly("c")
    }

    @Test
    fun `a fresh pool keeps the order it was given`() {
        val pool =
            MusicRadioPlanner.seedPool(
                candidates = listOf(track("c"), track("a"), track("b")),
                currentId = null,
                queueIds = emptySet(),
            )

        assertThat(pool.map { it.videoId }).containsExactly("c", "a", "b").inOrder()
    }

    @Test
    fun `growing the pool appends and never reorders what is on screen`() {
        val existing = listOf(track("a"), track("b"))

        val grown = MusicRadioPlanner.growPool(existing, listOf(track("c"), track("a")), null, emptySet())

        assertThat(grown.map { it.videoId }).containsExactly("a", "b", "c").inOrder()
    }

    @Test
    fun `growing the pool with nothing new returns the same list`() {
        val existing = listOf(track("a"), track("b"))

        assertThat(MusicRadioPlanner.growPool(existing, listOf(track("a")), null, emptySet())).isSameInstanceAs(existing)
    }

    @Test
    fun `the pool does not grow without bound over a long session`() {
        val existing = List(MusicRadioPlanner.MAX_POOL_SIZE - 2) { track("old$it") }

        val grown = MusicRadioPlanner.growPool(existing, List(20) { track("new$it") }, null, emptySet())

        assertThat(grown).hasSize(MusicRadioPlanner.MAX_POOL_SIZE)
        assertThat(grown.map { it.videoId }.takeLast(2)).containsExactly("new0", "new1").inOrder()
    }

    @Test
    fun `a full pool is left alone`() {
        val existing = List(MusicRadioPlanner.MAX_POOL_SIZE) { track("old$it") }

        assertThat(MusicRadioPlanner.growPool(existing, listOf(track("new")), null, emptySet())).isSameInstanceAs(existing)
    }

    @Test
    fun `a full pool of songs already queued makes room for new ones`() {
        val existing = List(MusicRadioPlanner.MAX_POOL_SIZE) { track("old$it") }
        val queued = existing.mapTo(HashSet()) { it.videoId }

        val grown = MusicRadioPlanner.growPool(existing, listOf(track("new")), null, queued)

        assertThat(grown.map { it.videoId }).containsExactly("new")
    }

    @Test
    fun `growing drops pooled songs that reached the queue and keeps the rest in order`() {
        val existing = listOf(track("a"), track("b"), track("c"))

        val grown = MusicRadioPlanner.growPool(existing, listOf(track("d")), "b", setOf("a"))

        assertThat(grown.map { it.videoId }).containsExactly("c", "d").inOrder()
    }

    @Test
    fun `songs already queued do not count toward the pool's refill mark`() {
        val pool = listOf(track("a"), track("b"), track("c"))

        assertThat(MusicRadioPlanner.appendableCount(pool, setOf("a", "c"))).isEqualTo(1)
    }

    @Test
    fun `a stalled queue end retries three times, further apart each time`() {
        val waits = (0..3).map { MusicRadioPlanner.stallRetryDelayMs(it) }

        assertThat(waits).containsExactly(2_000L, 5_000L, 15_000L, null).inOrder()
    }

    @Test
    fun `the queue takes the head of the list the user is looking at`() {
        val pool = listOf(track("a"), track("b"), track("c"), track("d"))

        val batch = MusicRadioPlanner.nextBatch(pool, queueIds = emptySet(), limit = 2)

        assertThat(batch.map { it.videoId }).containsExactly("a", "b").inOrder()
    }

    @Test
    fun `the queue skips pool entries it already holds`() {
        val pool = listOf(track("a"), track("b"), track("c"))

        val batch = MusicRadioPlanner.nextBatch(pool, queueIds = setOf("a"), limit = 2)

        assertThat(batch.map { it.videoId }).containsExactly("b", "c").inOrder()
    }

    @Test
    fun `one artist cannot fill the station`() {
        val candidates = List(10) { track("x$it", artist = "Same") }

        val pool = MusicRadioPlanner.seedPool(candidates, currentId = null, queueIds = emptySet())

        assertThat(pool).hasSize(MusicRadioPlanner.MAX_TRACKS_PER_ARTIST)
    }

    @Test
    fun `capping keeps an artist's best-placed tracks and the order around them`() {
        val candidates =
            listOf(
                track("a1", "A"),
                track("b1", "B"),
                track("a2", "A"),
                track("a3", "A"),
                track("c1", "C"),
            )

        val pool = MusicRadioPlanner.seedPool(candidates, currentId = null, queueIds = emptySet())

        assertThat(pool.map { it.videoId }).containsExactly("a1", "b1", "a2", "c1").inOrder()
    }

    @Test
    fun `a top-up cannot sneak an artist past the cap`() {
        val existing = listOf(track("a1", "A"), track("a2", "A"), track("b1", "B"))

        val grown = MusicRadioPlanner.growPool(existing, listOf(track("a3", "A"), track("b2", "B")), null, emptySet())

        assertThat(grown.map { it.videoId }).containsExactly("a1", "a2", "b1", "b2").inOrder()
    }

    @Test
    fun `a varied page is kept whole`() {
        val candidates = List(6) { track("t$it", artist = "Artist $it") }

        val pool = MusicRadioPlanner.seedPool(candidates, currentId = null, queueIds = emptySet())

        assertThat(pool).hasSize(6)
    }

    @Test
    fun `artists are counted by identity, not by track`() {
        val counts = MusicRadioPlanner.artistCounts(listOf(track("a1", "A"), track("a2", "A"), track("b1", "B")))

        assertThat(counts.values).containsExactly(2, 1)
    }

    @Test
    fun `a station refills from the seed's nearest songs before anything else`() {
        val anchors = MusicRadioPlanner.radioAnchors("seed", listOf(track("n1"), track("n2"), track("seed"), track("local_x")))

        assertThat(anchors).containsExactly("seed", "n1", "n2").inOrder()
        assertThat(MusicRadioPlanner.nextAnchor(anchors, setOf("seed"))).isEqualTo("n1")
        assertThat(MusicRadioPlanner.nextAnchor(anchors, setOf("seed", "n1", "n2"))).isNull()
    }

    @Test
    fun `anchors stop at the cap`() {
        val page = (1..20).map { track("t$it") }

        assertThat(MusicRadioPlanner.radioAnchors("seed", page)).hasSize(MusicRadioPlanner.MAX_RADIO_ANCHORS)
    }

    @Test
    fun `similar songs take about one slot in four and skip what is known`() {
        val ranked = (1..7).map { track("r$it") }
        val similar = listOf(track("s1"), track("queued"), track("r2"), track("s1"), track("s2"))

        val blended = MusicRadioPlanner.blendSimilar(ranked, similar, knownIds = setOf("queued"))

        assertThat(blended.map { it.videoId })
            .containsExactly("r1", "r2", "r3", "s1", "r4", "r5", "r6", "s2", "r7")
            .inOrder()
    }

    @Test
    fun `similar songs left over, or with nothing ranked, go at the end`() {
        assertThat(MusicRadioPlanner.blendSimilar(emptyList(), listOf(track("s1"), track("s2")), emptySet()).map { it.videoId })
            .containsExactly("s1", "s2")
            .inOrder()
        assertThat(MusicRadioPlanner.blendSimilar(listOf(track("r1")), emptyList(), emptySet()).map { it.videoId })
            .containsExactly("r1")
    }
}
