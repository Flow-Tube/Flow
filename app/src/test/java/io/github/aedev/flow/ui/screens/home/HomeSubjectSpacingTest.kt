/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import org.junit.Test
import kotlin.random.Random

/** Same-subject cards arriving as a block (#2102): the page cap and the spacing pass. */
class HomeSubjectSpacingTest {
    private fun video(
        id: String,
        channel: String = "ch-$id",
    ) = Video(id, "Title $id", "Channel $channel", channel, "", 600, 1_000, uploadDate = "1 day ago")

    private fun longestRun(
        videos: List<Video>,
        subjectOf: (Video) -> String?,
    ): Int {
        var longest = 0
        var run = 0
        var last: String? = null
        videos.forEach { video ->
            val subject = subjectOf(video)
            run = if (subject != null && subject == last) run + 1 else 1
            last = subject
            if (subject != null) longest = maxOf(longest, run)
        }
        return longest
    }

    private val search = (1..20).map { video("s$it") }
    private val related = (1..10).map { video("r$it") }
    private val queryOf = { video: Video -> if (video.id.startsWith("s")) "one search" else null }

    private fun fill(
        subjects: PageSubjects?,
        vararg sources: Pair<List<Video>, FeedSource>,
    ): List<Video> {
        val page = mutableListOf<Video>()
        val channels = HashMap<String, Int>()
        val ids = HashSet<String>()
        sources.forEach { (candidates, source) ->
            addUniquePageVideos(candidates, page, channels, ids, HOME_LOAD_MORE_PAGE_SIZE, subjects = subjects?.Lane(source, queryOf))
        }
        return page
    }

    @Test
    fun `without the cap one search with twenty channels takes the whole page`() {
        val page = fill(null, search to FeedSource.DISCOVERY, related to FeedSource.RELATED)

        assertThat(page).hasSize(HOME_LOAD_MORE_PAGE_SIZE)
        assertThat(longestRun(page, queryOf)).isEqualTo(HOME_LOAD_MORE_PAGE_SIZE)
    }

    @Test
    fun `one search puts three cards on a page and the next source fills the rest`() {
        val page = fill(PageSubjects(), search to FeedSource.DISCOVERY, related to FeedSource.RELATED)

        assertThat(page).hasSize(HOME_LOAD_MORE_PAGE_SIZE)
        assertThat(page.count { queryOf(it) != null }).isEqualTo(PAGE_SUBJECT_CAP)
        assertThat(page.map { it.id }).containsExactly("s1", "s2", "s3", "r1", "r2", "r3", "r4", "r5").inOrder()
    }

    @Test
    fun `the cap counts one search across the sources that carry it`() {
        val subjects = PageSubjects()
        val page =
            fill(
                subjects,
                search.take(2) to FeedSource.DISCOVERY,
                search.drop(2) to FeedSource.DISCOVERY,
                related to FeedSource.RELATED,
            )

        assertThat(page.count { queryOf(it) != null }).isEqualTo(PAGE_SUBJECT_CAP)
    }

    @Test
    fun `cards a full search could not place wait in rank order with their lane`() {
        val subjects = PageSubjects()
        fill(subjects, search to FeedSource.DISCOVERY)

        assertThat(subjects.waiting().map { it.id }).containsExactlyElementsIn((4..20).map { "s$it" }).inOrder()
        assertThat(subjects.sourceOf("s4")).isEqualTo(FeedSource.DISCOVERY)
        assertThat(subjects.sourceOf("s1")).isNull()
    }

    @Test
    fun `waiting cards fill a page no other source can`() {
        val subjects = PageSubjects()
        val page = fill(subjects, search to FeedSource.DISCOVERY, related.take(2) to FeedSource.RELATED).toMutableList()
        val channels = page.associateTo(HashMap()) { it.channelId to 1 }
        val ids = page.mapTo(HashSet()) { it.id }

        addUniquePageVideos(subjects.waiting(), page, channels, ids, HOME_LOAD_MORE_PAGE_SIZE)

        assertThat(page).hasSize(HOME_LOAD_MORE_PAGE_SIZE)
        assertThat(page.map { it.id }).containsExactly("s1", "s2", "s3", "r1", "r2", "s4", "s5", "s6").inOrder()
    }

    @Test
    fun `cards already held for the page count toward its cap`() {
        val subjects = PageSubjects()
        repeat(2) { subjects.placed("one search") }

        val page = fill(subjects, search to FeedSource.DISCOVERY, related to FeedSource.RELATED)

        assertThat(page.count { queryOf(it) != null }).isEqualTo(1)
    }

    @Test
    fun `a card with no search or seed is never held back`() {
        val page = fill(PageSubjects(), related + (1..10).map { video("x$it") } to FeedSource.RELATED)

        assertThat(page.map { it.id }).containsExactlyElementsIn((1..8).map { "r$it" }).inOrder()
    }

    private val topicOf = { video: Video -> setOf("topic:" + video.id.first()) }

    @Test
    fun `a subject takes two places in a row while another waits`() {
        val block = (1..6).map { video("a$it") } + (1..4).map { video("b$it") }

        val spaced = spaceBySubject(block, topicOf)

        assertThat(spaced.map { it.id }).containsExactly("a1", "a2", "b1", "a3", "a4", "b2", "a5", "a6", "b3", "b4").inOrder()
    }

    @Test
    fun `nothing is dropped and each subject keeps its own order`() {
        val block = (1..9).map { video("a$it") } + (1..3).map { video("b$it") } + (1..5).map { video("c$it") }

        val spaced = spaceBySubject(block, topicOf)

        assertThat(spaced.map { it.id }).containsExactlyElementsIn(block.map { it.id })
        listOf("a", "b", "c").forEach { subject ->
            assertThat(spaced.filter { it.id.startsWith(subject) }).isEqualTo(block.filter { it.id.startsWith(subject) })
        }
    }

    @Test
    fun `a feed with one subject keeps its order`() {
        val block = (1..10).map { video("a$it") }

        assertThat(spaceBySubject(block, topicOf)).isEqualTo(block)
    }

    @Test
    fun `the page continues the run the screen ended on`() {
        val page = listOf(video("a3"), video("a4"), video("b1"))

        val spaced = spaceBySubject(page, topicOf, recentSubjects = listOf(setOf("topic:a"), setOf("topic:a")))

        assertThat(spaced.map { it.id }).containsExactly("b1", "a3", "a4").inOrder()
    }

    @Test
    fun `one card of the subject on screen may still lead the page`() {
        val page = listOf(video("a2"), video("a3"), video("b1"))

        val spaced = spaceBySubject(page, topicOf, recentSubjects = listOf(setOf("topic:b"), setOf("topic:a")))

        assertThat(spaced.map { it.id }).containsExactly("a2", "b1", "a3").inOrder()
    }

    @Test
    fun `a card shares a subject through any of its keys`() {
        val keys =
            mapOf(
                "v1" to setOf("search:windows update", "topic:windows"),
                "v2" to setOf("search:windows update", "topic:microsoft"),
                "v3" to setOf("search:windows update", "topic:patch"),
                "v4" to setOf("topic:synth"),
            )
        val page = keys.keys.map { video(it) }

        val spaced = spaceBySubject(page, { keys.getValue(it.id) })

        assertThat(spaced.map { it.id }).containsExactly("v1", "v2", "v4", "v3").inOrder()
    }

    @Test
    fun `a place only looks twelve cards ahead for another subject`() {
        val block = (1..15).map { video("a$it") } + video("b1")

        val spaced = spaceBySubject(block, topicOf)

        assertThat(spaced.take(5).map { it.id }).containsExactly("a1", "a2", "a3", "a4", "b1").inOrder()
    }

    @Test
    fun `pinned uploads at the top are left where they are`() {
        val page = listOf(video("a1"), video("a2"), video("a3"), video("b1"), video("a4"))

        val spaced = spaceBySubject(page, topicOf, exemptTop = 3)

        assertThat(spaced.map { it.id }).containsExactly("a1", "a2", "a3", "b1", "a4").inOrder()
    }

    @Test
    fun `a channel still waits its gap when the subject rule would let it through`() {
        val page = listOf(video("a1", "one"), video("b1", "one"), video("a2", "two"), video("b2", "three"))

        val spaced = spaceBySubject(page, topicOf, gap = 2)

        assertThat(spaced.map { it.id }).containsExactly("a1", "a2", "b2", "b1").inOrder()
    }

    @Test
    fun `with no subject known the order is the channel spacing alone`() {
        val random = Random(2102)
        repeat(200) {
            val size = random.nextInt(2, 40)
            val page = (1..size).map { video("v$it", "c${random.nextInt(6)}") }
            val gap = random.nextInt(1, 11)
            val tail = (1..random.nextInt(0, 6)).map { "c${random.nextInt(6)}" }

            val spaced = spaceBySubject(page, { emptySet() }, gap = gap, recentChannels = tail)

            assertThat(spaced).isEqualTo(spaceByChannel(page, gap = gap, seedRecent = tail))
        }
    }

    @Test
    fun `the same search or seed is one subject and so is the strongest topic`() {
        assertThat(
            subjectKeys(HomeCardOrigin.search("windows update"), "windows"),
        ).containsExactly("search:windows update", "topic:windows")
        assertThat(subjectKeys(HomeCardOrigin.related("A watched video"), null)).containsExactly("seed:A watched video")
        assertThat(subjectKeys(HomeCardOrigin.search(null), "")).isEmpty()
        assertThat(subjectKeys(HomeCardOrigin.subscription, "synth")).containsExactly("topic:synth")
        assertThat(subjectKeys(null, null)).isEmpty()
    }
}
