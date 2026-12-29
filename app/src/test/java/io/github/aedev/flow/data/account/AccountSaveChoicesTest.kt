package io.github.aedev.flow.data.account

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountSaveChoicesTest {
    private val queue = listOf("a", "b")
    private val account = FakeAccountPlaylists(listOf(choice("PLroad", saved = true), choice("SE", saved = false)))

    private fun choice(
        id: String,
        saved: Boolean,
    ) = AccountPlaylistChoice(id, id, PlaylistPrivacy.PRIVATE, containsVideo = saved)

    private fun TestScope.several() = AccountSaveChoices(account, backgroundScope).apply { loadForSeveral(queue) }

    @Test
    fun `a playlist holding only the first of several is not marked, and Episodes for Later is not offered`() =
        runTest(UnconfinedTestDispatcher()) {
            assertThat(several().choices.value).containsExactly(choice("PLroad", saved = false))
        }

    @Test
    fun `several videos go to a playlist once`() =
        runTest(UnconfinedTestDispatcher()) {
            val choices = several()

            choices.addAll(queue, "PLroad")
            choices.addAll(queue, "PLroad")

            assertThat(choices.isSaved("PLroad")).isTrue()
            assertThat(account.added).containsExactly("PLroad" to queue)
        }

    @Test
    fun `a refused save can be tried again`() =
        runTest(UnconfinedTestDispatcher()) {
            val choices = several()

            account.accepts = false
            choices.addAll(queue, "PLroad")
            assertThat(choices.isSaved("PLroad")).isFalse()

            account.accepts = true
            choices.addAll(queue, "PLroad")
            assertThat(choices.isSaved("PLroad")).isTrue()
        }

    @Test
    fun `one video asked about after several is marked again`() =
        runTest(UnconfinedTestDispatcher()) {
            val choices = several()

            choices.load("a")

            assertThat(choices.isSaved("PLroad")).isTrue()
        }
}
