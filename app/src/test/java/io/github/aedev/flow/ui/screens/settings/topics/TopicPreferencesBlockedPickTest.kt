package io.github.aedev.flow.ui.screens.settings.topics

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.recommendation.TopicPreferencesRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/** A blocked topic was picked without a word and then did nothing: the pick is asked about first, and the block is never lifted by it. */
@OptIn(ExperimentalCoroutinesApi::class)
class TopicPreferencesBlockedPickTest {
    private val testDispatcher = StandardTestDispatcher()
    private val picked = LinkedHashSet<String>()
    private val repository: TopicPreferencesRepository =
        mockk(relaxed = true) {
            coEvery { preferredTopics() } answers { picked.toSet() }
            coEvery { blockedTopics() } returns setOf("pottery")
            coEvery { isBlocked(any()) } answers { firstArg<String>().lowercase().startsWith("pottery") }
            coEvery { addPreferred(any()) } answers { picked += firstArg<String>() }
            coEvery { removePreferred(any()) } answers { picked -= firstArg<String>() }
        }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    private fun viewModel() = TopicPreferencesViewModel(repository).also { testDispatcher.scheduler.advanceUntilIdle() }

    private fun TopicPreferencesViewModel.settled(act: TopicPreferencesViewModel.() -> Unit) {
        act()
        testDispatcher.scheduler.advanceUntilIdle()
    }

    @Test
    fun `tapping a blocked topic asks and picks nothing yet`() =
        runTest {
            val viewModel = viewModel()

            viewModel.settled { toggleInterest("Pottery") }

            assertThat(viewModel.blockedPick.value).isEqualTo("Pottery")
            assertThat(viewModel.interests.value).isEmpty()
            coVerify(exactly = 0) { repository.addPreferred(any()) }
        }

    @Test
    fun `a typed topic that is blocked asks too`() =
        runTest {
            val viewModel = viewModel()

            viewModel.settled { addInterest("  Pottery Wheel ") }

            assertThat(viewModel.blockedPick.value).isEqualTo("Pottery Wheel")
            coVerify(exactly = 0) { repository.addPreferred(any()) }
        }

    @Test
    fun `picked anyway, it is a pick and its block stays`() =
        runTest {
            val viewModel = viewModel()
            viewModel.settled { toggleInterest("Pottery") }

            viewModel.settled { pickBlocked() }

            assertThat(viewModel.blockedPick.value).isNull()
            assertThat(viewModel.interests.value).containsExactly("Pottery")
            assertThat(viewModel.blocked.value).containsExactly("pottery")
            coVerify(exactly = 0) { repository.removeBlocked(any()) }
        }

    @Test
    fun `cancelled, nothing is picked`() =
        runTest {
            val viewModel = viewModel()
            viewModel.settled { toggleInterest("Pottery") }

            viewModel.settled { dismissBlockedPick() }

            assertThat(viewModel.blockedPick.value).isNull()
            assertThat(viewModel.interests.value).isEmpty()
            coVerify(exactly = 0) { repository.addPreferred(any()) }
        }

    @Test
    fun `a topic no block hides is picked at once`() =
        runTest {
            val viewModel = viewModel()

            viewModel.settled { toggleInterest("Chess") }

            assertThat(viewModel.blockedPick.value).isNull()
            assertThat(viewModel.interests.value).containsExactly("Chess")
        }

    @Test
    fun `taking a blocked pick back never asks`() =
        runTest {
            picked += "Pottery"
            val viewModel = viewModel()

            viewModel.settled { toggleInterest("Pottery") }

            assertThat(viewModel.blockedPick.value).isNull()
            assertThat(viewModel.interests.value).isEmpty()
        }
}
