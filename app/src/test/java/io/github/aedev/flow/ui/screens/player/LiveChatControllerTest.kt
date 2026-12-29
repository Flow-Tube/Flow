package io.github.aedev.flow.ui.screens.player

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.LiveChatMessage
import io.github.aedev.flow.data.repository.LiveChatRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Pins the visibility gate on [LiveChatController]: the availability probe always runs (the chat
 * affordance is hidden until it answers), the poll loop only runs while a panel is showing it, and
 * closing that panel keeps the transcript so reopening costs no wait.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveChatControllerTest {
    private val testDispatcher = StandardTestDispatcher()
    private val repository: LiveChatRepository = mockk(relaxed = true)
    private val controllerScope = CoroutineScope(testDispatcher)
    private var pollCount = 0
    private var nowMs = 0L

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        coEvery { repository.initialContinuation(any()) } returns SEED
        coEvery { repository.poll(any()) } answers { page(listOf(message("m1"), message("m2"))) }
    }

    @After
    fun tearDown() {
        controllerScope.cancel()
        Dispatchers.resetMain()
        unmockkAll()
    }

    /**
     * The drip loop never ends on its own, so every test hands its scope back before [runTest]
     * drains the scheduler — an endless virtual-time loop would otherwise hang the runner.
     */
    private fun liveChatTest(body: suspend TestScope.(LiveChatController) -> Unit) =
        runTest(testDispatcher) {
            val controller =
                LiveChatController(
                    repository = repository,
                    scope = controllerScope,
                    dispatcher = testDispatcher,
                    clock = { nowMs },
                )
            try {
                body(controller)
            } finally {
                controllerScope.cancel()
            }
        }

    @Test
    fun `a hidden panel probes availability but never polls`() =
        liveChatTest { controller ->

            controller.start("v1")
            advanceTimeBy(POLL_WINDOW_MS)
            runCurrent()

            coVerify(exactly = 1) { repository.initialContinuation("v1") }
            coVerify(exactly = 0) { repository.poll(any()) }
            assertThat(controller.isAvailable.value).isTrue()
            assertThat(controller.isLoading.value).isFalse()
            assertThat(controller.messages.value).isEmpty()
        }

    @Test
    fun `an unavailable chat resolves without polling`() =
        liveChatTest { controller ->
            coEvery { repository.initialContinuation("v1") } returns null

            controller.setSurface(LiveChatSurface(panelVisible = true, inFront = true))
            controller.start("v1")
            advanceTimeBy(POLL_WINDOW_MS)
            runCurrent()

            assertThat(controller.isAvailable.value).isFalse()
            assertThat(controller.isLoading.value).isFalse()
            coVerify(exactly = 0) { repository.poll(any()) }
        }

    @Test
    fun `showing the panel starts the drip`() =
        liveChatTest { controller ->

            controller.start("v1")
            advanceTimeBy(POLL_WINDOW_MS)
            runCurrent()
            controller.setSurface(LiveChatSurface(panelVisible = true, inFront = true))
            advanceTimeBy(POLL_WINDOW_MS)
            runCurrent()

            assertThat(controller.messages.value.map { it.id }).containsExactly("m1", "m2").inOrder()
        }

    @Test
    fun `hiding the panel stops the polling and keeps the transcript`() =
        liveChatTest { controller ->

            controller.setSurface(LiveChatSurface(panelVisible = true, inFront = true))
            controller.start("v1")
            advanceTimeBy(POLL_WINDOW_MS)
            runCurrent()
            val bufferedMessages = controller.messages.value
            assertThat(bufferedMessages).isNotEmpty()

            controller.setSurface(LiveChatSurface(panelVisible = false, inFront = true))
            val pollsBeforeHiding = pollCount
            advanceTimeBy(POLL_WINDOW_MS * 4)
            runCurrent()

            assertThat(pollCount).isEqualTo(pollsBeforeHiding)
            assertThat(controller.messages.value).isEqualTo(bufferedMessages)
        }

    @Test
    fun `reopening the panel resumes polling on the messages already buffered`() =
        liveChatTest { controller ->

            controller.setSurface(LiveChatSurface(panelVisible = true, inFront = true))
            controller.start("v1")
            advanceTimeBy(POLL_WINDOW_MS)
            runCurrent()
            controller.setSurface(LiveChatSurface(panelVisible = false, inFront = true))
            runCurrent()

            val buffered = controller.messages.value
            val pollsWhileHidden = pollCount

            coEvery { repository.poll(any()) } answers { page(listOf(message("m3"))) }
            controller.setSurface(LiveChatSurface(panelVisible = true, inFront = true))
            advanceTimeBy(POLL_WINDOW_MS)
            runCurrent()

            assertThat(pollCount).isGreaterThan(pollsWhileHidden)
            assertThat(controller.messages.value).containsAtLeastElementsIn(buffered).inOrder()
            assertThat(controller.messages.value.map { it.id }).contains("m3")
        }

    @Test
    fun `a new video clears the transcript`() =
        liveChatTest { controller ->

            controller.setSurface(LiveChatSurface(panelVisible = true, inFront = true))
            controller.start("v1")
            advanceTimeBy(POLL_WINDOW_MS)
            runCurrent()
            assertThat(controller.messages.value).isNotEmpty()

            controller.start("v2")

            assertThat(controller.messages.value).isEmpty()
            assertThat(controller.isLoading.value).isTrue()
            assertThat(controller.isAvailable.value).isFalse()
        }

    @Test
    fun `with live chat off nothing is requested, not even availability (#1042)`() =
        liveChatTest { controller ->
            controller.setEnabled(false)
            controller.setSurface(LiveChatSurface(panelVisible = true, inFront = true))
            controller.start("v1")
            advanceTimeBy(POLL_WINDOW_MS)
            runCurrent()

            coVerify(exactly = 0) { repository.initialContinuation(any()) }
            coVerify(exactly = 0) { repository.poll(any()) }
            assertThat(controller.isAvailable.value).isFalse()
            assertThat(controller.isLoading.value).isFalse()
        }

    @Test
    fun `turning live chat off mid-stream stops the polling and clears the chat`() =
        liveChatTest { controller ->
            controller.setSurface(LiveChatSurface(panelVisible = true, inFront = true))
            controller.start("v1")
            advanceTimeBy(POLL_WINDOW_MS)
            runCurrent()
            assertThat(controller.messages.value).isNotEmpty()

            controller.setEnabled(false)
            val pollsBeforeOff = pollCount
            advanceTimeBy(POLL_WINDOW_MS * 4)
            runCurrent()

            assertThat(pollCount).isEqualTo(pollsBeforeOff)
            assertThat(controller.messages.value).isEmpty()
            assertThat(controller.isAvailable.value).isFalse()
        }

    @Test
    fun `turning live chat back on picks up the stream already playing`() =
        liveChatTest { controller ->
            controller.setEnabled(false)
            controller.start("v1")
            runCurrent()

            controller.setEnabled(true)
            advanceTimeBy(POLL_WINDOW_MS)
            runCurrent()

            coVerify(exactly = 1) { repository.initialContinuation("v1") }
            assertThat(controller.isAvailable.value).isTrue()
        }

    private fun TestScope.open(controller: LiveChatController) {
        controller.setSurface(LiveChatSurface(panelVisible = true, inFront = true))
        runCurrent()
    }

    private fun TestScope.close(controller: LiveChatController) {
        controller.setSurface(LiveChatSurface(panelVisible = false, inFront = true))
        runCurrent()
    }

    private fun LiveChatController.shownIds() = messages.value.map { it.id }

    @Test
    fun `the first page is shown whole, and later ones drip in`() =
        liveChatTest { controller ->
            val first = List(40) { message("a$it") }
            coEvery { repository.poll(SEED) } answers { page(first, next = "t1") }
            coEvery { repository.poll("t1") } answers { page(List(4) { message("b$it") }, next = "t2") }
            controller.start("v1")
            open(controller)

            assertThat(controller.messages.value).isEqualTo(first)

            advanceTimeBy(PAGE_TIMEOUT_MS)
            runCurrent()
            assertThat(controller.shownIds().takeLast(2)).containsExactly("a39", "b0").inOrder()
        }

    @Test
    fun `reopening soon continues from the last token and shows what was missed at once`() =
        liveChatTest { controller ->
            coEvery { repository.poll(SEED) } answers { page(listOf(message("a")), next = "t1") }
            controller.start("v1")
            open(controller)
            close(controller)

            nowMs = 170_000L
            coEvery { repository.poll("t1") } answers { page(List(30) { message("b$it") }, next = "t2") }
            open(controller)

            assertThat(controller.shownIds()).isEqualTo(listOf("a") + List(30) { "b$it" })
            coVerify(exactly = 1) { repository.poll(SEED) }
        }

    @Test
    fun `reopening after the token went stale starts over and leaves no hidden gap`() =
        liveChatTest { controller ->
            coEvery { repository.poll(SEED) } answers { page(listOf(message("a")), next = "t1") }
            controller.start("v1")
            open(controller)
            close(controller)

            nowMs = 300_000L
            coEvery { repository.poll(SEED) } answers { page(listOf(message("x"), message("y")), next = "t9") }
            open(controller)

            assertThat(controller.shownIds()).containsExactly("x", "y").inOrder()
            coVerify(exactly = 0) { repository.poll("t1") }
        }

    @Test
    fun `starting over keeps the transcript when it still joins up`() =
        liveChatTest { controller ->
            coEvery { repository.poll(SEED) } answers { page(listOf(message("a"), message("b")), next = "t1") }
            controller.start("v1")
            open(controller)
            close(controller)

            nowMs = 300_000L
            coEvery { repository.poll(SEED) } answers { page(listOf(message("b"), message("c")), next = "t9") }
            open(controller)

            assertThat(controller.shownIds()).containsExactly("a", "b", "c").inOrder()
        }

    @Test
    fun `a refused token falls back to a fresh start`() =
        liveChatTest { controller ->
            coEvery { repository.poll(SEED) } answers { page(listOf(message("a")), next = "t1") }
            coEvery { repository.poll("t1") } returns null
            controller.start("v1")
            open(controller)
            close(controller)

            coEvery { repository.poll(SEED) } answers { page(listOf(message("a"), message("b")), next = "t9") }
            open(controller)

            assertThat(controller.shownIds()).containsExactly("a", "b").inOrder()
        }

    @Test
    fun `closing in the middle of a batch loses none of it`() =
        liveChatTest { controller ->
            coEvery { repository.poll(SEED) } answers { page(listOf(message("a")), next = "t1") }
            coEvery { repository.poll("t1") } answers { page(List(4) { message("b$it") }, next = "t2") }
            coEvery { repository.poll("t2") } answers { page(emptyList(), next = "t3") }
            controller.start("v1")
            open(controller)
            advanceTimeBy(PAGE_TIMEOUT_MS)
            runCurrent()
            assertThat(controller.shownIds()).containsExactly("a", "b0").inOrder()

            close(controller)
            open(controller)

            assertThat(controller.shownIds()).containsExactly("a", "b0", "b1", "b2", "b3").inOrder()
        }

    @Test
    fun `background loading waits until the chat was opened once`() =
        liveChatTest { controller ->
            controller.setBackgroundLoading(true)
            close(controller)
            controller.start("v1")
            advanceTimeBy(POLL_WINDOW_MS)
            runCurrent()
            assertThat(pollCount).isEqualTo(0)

            open(controller)
            close(controller)
            val pollsAtClose = pollCount
            coEvery { repository.poll(any()) } answers { page(listOf(message("m3"), message("m4"))) }
            advanceTimeBy(POLL_WINDOW_MS)
            runCurrent()

            assertThat(pollCount).isGreaterThan(pollsAtClose)
            assertThat(controller.shownIds()).containsAtLeast("m3", "m4").inOrder()
        }

    @Test
    fun `background loading stops when the app leaves the screen or the video pauses`() =
        liveChatTest { controller ->
            controller.setBackgroundLoading(true)
            controller.start("v1")
            open(controller)

            controller.setSurface(LiveChatSurface(panelVisible = false, inFront = false))
            runCurrent()
            val pollsAway = pollCount
            advanceTimeBy(POLL_WINDOW_MS * 4)
            runCurrent()
            assertThat(pollCount).isEqualTo(pollsAway)

            close(controller)
            assertThat(pollCount).isGreaterThan(pollsAway)
            controller.setBackgroundLoading(false)
            runCurrent()
            val pollsPaused = pollCount
            advanceTimeBy(POLL_WINDOW_MS * 4)
            runCurrent()
            assertThat(pollCount).isEqualTo(pollsPaused)
        }

    @Test
    fun `a chat opened on one stream does not load behind the next`() =
        liveChatTest { controller ->
            controller.setBackgroundLoading(true)
            controller.start("v1")
            open(controller)
            close(controller)

            controller.start("v2")
            runCurrent()
            val pollsAtSwitch = pollCount
            advanceTimeBy(POLL_WINDOW_MS * 4)
            runCurrent()

            assertThat(pollCount).isEqualTo(pollsAtSwitch)
        }

    private fun page(
        messages: List<LiveChatMessage>,
        next: String = SEED,
    ): LiveChatRepository.LiveChatPage {
        pollCount++
        return LiveChatRepository.LiveChatPage(
            messages = messages,
            nextContinuation = next,
            timeoutMs = PAGE_TIMEOUT_MS,
        )
    }

    private companion object {
        const val SEED = "seed"
        const val PAGE_TIMEOUT_MS = 1_000L
        const val POLL_WINDOW_MS = 2_000L

        fun message(id: String) =
            LiveChatMessage(
                id = id,
                author = "author",
                authorPhotoUrl = null,
                message = "hello $id",
                timestamp = null,
            )
    }
}
