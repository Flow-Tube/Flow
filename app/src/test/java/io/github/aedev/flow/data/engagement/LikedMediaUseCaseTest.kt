package io.github.aedev.flow.data.engagement

import io.github.aedev.flow.data.account.AccountActions
import io.github.aedev.flow.data.local.LikedVideoInfo
import io.github.aedev.flow.data.local.LikedVideosRepository
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.util.Optional

class LikedMediaUseCaseTest {
    private val likes = mockk<LikedVideosRepository>(relaxed = true)
    private val account = mockk<AccountActions>(relaxed = true)
    private val useCase = LikedMediaUseCase(likes, mockk(relaxed = true), mockk(relaxed = true), Optional.of(account))

    private fun like(
        id: String,
        music: Boolean = false,
    ) = LikedVideoInfo(id, title = id, thumbnail = "", channelName = "", isMusic = music)

    @Test
    fun `every unlike goes to the account, a like only the account holds too`() =
        runTest {
            coEvery { likes.takeLikes(any()) } returns listOf(like("video"), like("song", music = true))

            useCase.unlike(listOf("video", "song", "account only"))

            verify { account.onLikesChanged(mapOf("video" to false, "song" to true, "account only" to false), liked = false) }
        }

    @Test
    fun `an Undo likes them again on the account`() =
        runTest {
            useCase.restore(listOf(like("video"), like("song", music = true)))

            verify { account.onLikesChanged(mapOf("video" to false, "song" to true), liked = true) }
        }
}
