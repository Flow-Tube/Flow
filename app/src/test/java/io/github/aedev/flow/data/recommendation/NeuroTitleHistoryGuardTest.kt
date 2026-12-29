package io.github.aedev.flow.data.recommendation

import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Title reading is on for everyone, so it meets viewers who cleared their history: what is left of it must not
 * replace interests learned from far more videos.
 */
class NeuroTitleHistoryGuardTest {
    private val storage: NeuroStorage = mockk(relaxed = true) { coEvery { keepCopyBeforeTitles(any()) } returns true }
    private val store = NeuroContentStore(mockk(relaxed = true), persisted = false)
    private val interests = NeuroTitleInterests(storage, store)
    private val relearned = UserBrain(globalVector = ContentVector(topics = mapOf("sourdough bread" to 0.7)))
    private var asked = 0

    private fun learnedFrom(videos: Int) =
        UserBrain(
            globalVector = ContentVector(topics = mapOf("old" to 0.9)),
            watchHistoryMap = (1..videos).associate { "learned$it" to 0.8f },
        )

    private val history =
        NeuroTitleRebuild.rows(
            List(60) { VideoHistoryEntry("v$it", 540_000L, 600_000L, it * 86_400_000L, "Sourdough bread, part $it", "") },
        )

    private fun after(
        before: UserBrain,
        stillThere: Int,
        times: Int = 1,
    ): UserBrain =
        runBlocking {
            var live = before
            repeat(times) {
                interests.sync(
                    wanted = true,
                    history = { history },
                    subjects = NeuroSubjects(NeuroTokenizer()),
                    live = { live },
                    learnAside = { _, _, _, _ -> relearned },
                    adopt = { _, next -> next(live)?.let { live = it } },
                    stillInHistory = {
                        asked++
                        assertEquals(before.watchHistoryMap.keys, it)
                        stillThere
                    },
                )
            }
            live
        }

    @Test
    fun `a cleared history leaves the interests alone and is asked about once`() {
        val before = learnedFrom(300)

        assertSame(before, after(before, stillThere = 149, times = 3))
        assertEquals(1, asked)
        assertEquals(0L, store.watchedReadAt)
        coVerify(exactly = 0) { storage.keepCopyBeforeTitles(any()) }
    }

    @Test
    fun `a history that still holds half of the learned videos is read again`() {
        assertEquals(relearned.globalVector, after(learnedFrom(300), stillThere = 150).globalVector)
    }

    @Test
    fun `an engine that learned from no video yet has nothing to lose`() {
        assertEquals(relearned.globalVector, after(learnedFrom(0), stillThere = 0).globalVector)
    }
}
