package io.github.aedev.flow.discord

import android.app.Activity
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class DiscordCustomizationTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val mapper =
        DiscordPresenceMapper(
            appName = "Flow",
            playingFallback = "Playing in Flow",
            creatorLabel = { creator -> "by $creator" },
        )

    private val song =
        PlaybackSnapshot(
            kind = PlaybackKind.MUSIC,
            mediaId = "song-1",
            title = "Night Drive",
            subtitle = "Example Artist",
            artworkUrl = "https://i.ytimg.com/vi/song-1/maxresdefault.jpg",
            positionMs = 30_000L,
            durationMs = 180_000L,
            isPlaying = true,
            isLive = false,
            album = "Late Hours",
        )

    private val video = song.copy(kind = PlaybackKind.VIDEO, mediaId = "video-1", album = "")

    @Test
    fun `the defaults send the status exactly as before`() {
        val plain = mapper.map(song, 1_000L)
        val custom = mapper.map(song, 1_000L, DiscordCustomization.DEFAULT)

        assertThat(custom).isEqualTo(plain)
        assertThat(custom?.name).isNull()
        assertThat(custom?.buttons).isEmpty()
    }

    @Test
    fun `templates fill in from what is playing`() {
        val custom =
            DiscordCustomization(
                name = "{artist}",
                details = "{title} from {album}",
                state = "on {album}",
                imageText = "{album}",
            )

        val payload = mapper.map(song, 1_000L, custom)!!

        assertThat(payload.name).isEqualTo("Example Artist")
        assertThat(payload.details).isEqualTo("Night Drive from Late Hours")
        assertThat(payload.state).isEqualTo("on Late Hours")
        assertThat(payload.largeImageText).isEqualTo("Late Hours")
    }

    @Test
    fun `a template that fills in to nothing keeps the default text`() {
        val payload = mapper.map(video, 1_000L, DiscordCustomization(state = "{album}", name = "{album}"))!!

        assertThat(payload.state).isEqualTo("by Example Artist")
        assertThat(payload.name).isNull()
    }

    @Test
    fun `the activity type follows the choice`() {
        assertThat(mapper.map(song, 1_000L, DiscordCustomization(activityType = DiscordActivityChoice.PLAYING))?.type)
            .isEqualTo(DiscordActivityType.PLAYING)
        assertThat(mapper.map(video, 1_000L, DiscordCustomization(activityType = DiscordActivityChoice.LISTENING))?.type)
            .isEqualTo(DiscordActivityType.LISTENING)
        assertThat(mapper.map(video, 1_000L)?.type).isEqualTo(DiscordActivityType.WATCHING)
    }

    @Test
    fun `links point at the right site for each kind and are empty for local files`() {
        assertThat(DiscordTemplate.linkOf(song)).isEqualTo("https://music.youtube.com/watch?v=song-1")
        assertThat(DiscordTemplate.linkOf(video)).isEqualTo("https://www.youtube.com/watch?v=video-1")
        assertThat(DiscordTemplate.linkOf(video.copy(kind = PlaybackKind.SHORT))).isEqualTo("https://www.youtube.com/shorts/video-1")
        assertThat(DiscordTemplate.linkOf(video.copy(mediaId = "local_42"))).isEmpty()
    }

    @Test
    fun `buttons are sent only when on, labelled and linked over https`() {
        val custom =
            DiscordCustomization(
                button1 = DiscordButtonSetting(enabled = true, label = "Listen along", url = "{url}"),
                button2 = DiscordButtonSetting(enabled = false, label = "Hidden", url = "https://example.com"),
            )

        val payload = mapper.map(song, 1_000L, custom)!!

        assertThat(payload.buttons).containsExactly(DiscordButton("Listen along", "https://music.youtube.com/watch?v=song-1"))
    }

    @Test
    fun `a button without a usable link or label is left out`() {
        val local = video.copy(mediaId = "local_7")
        val linkToPage = DiscordButtonSetting(enabled = true, label = "Watch", url = "{url}")

        assertThat(DiscordTemplate.button(linkToPage, local)).isNull()
        assertThat(DiscordTemplate.button(linkToPage.copy(url = "http://example.com"), video)).isNull()
        assertThat(DiscordTemplate.button(linkToPage.copy(label = " "), video)).isNull()
        assertThat(DiscordTemplate.button(linkToPage.copy(label = "x".repeat(40)), video)?.label).hasLength(32)
    }

    @Test
    fun `the gateway sends the type number, name and buttons`() {
        val payload =
            mapper.map(
                song,
                1_000L,
                DiscordCustomization(
                    activityType = DiscordActivityChoice.COMPETING,
                    button1 = DiscordButtonSetting(enabled = true, label = "Open", url = "https://example.com/a"),
                ),
            )
        val activity =
            Json
                .parseToJsonElement(KizzyGatewayProtocol.presence(payload, "123", null, "Example"))
                .jsonObject
                .getValue("d")
                .jsonObject
                .getValue("activities")
                .jsonArray[0]
                .jsonObject

        assertThat(activity.getValue("type").jsonPrimitive.content).isEqualTo("5")
        assertThat(activity.getValue("name").jsonPrimitive.content).isEqualTo("Example")
        assertThat(activity.getValue("buttons").jsonArray.map { it.jsonPrimitive.content }).containsExactly("Open")
        assertThat(
            activity
                .getValue("metadata")
                .jsonObject
                .getValue("button_urls")
                .jsonArray
                .map { it.jsonPrimitive.content },
        ).containsExactly("https://example.com/a")
    }

    @Test
    fun `the gateway sends no buttons when there are none`() {
        val activity =
            Json
                .parseToJsonElement(KizzyGatewayProtocol.presence(mapper.map(song, 1_000L), "123", null, "Flow"))
                .jsonObject
                .getValue("d")
                .jsonObject
                .getValue("activities")
                .jsonArray[0]
                .jsonObject

        assertThat(activity).doesNotContainKey("buttons")
        assertThat(activity).doesNotContainKey("metadata")
    }

    @Test
    fun `changing the activity type updates the status at once`() =
        runTest {
            val custom = MutableStateFlow(DiscordCustomization.DEFAULT)
            val transport = RecordingTransport()
            val coordinator =
                DiscordPresenceCoordinator(
                    enabled = flowOf(true),
                    playback = MutableStateFlow(video),
                    transport = transport,
                    mapper = mapper,
                    nowEpochSeconds = { 1_000L },
                    nowElapsedMs = { 1_000L },
                    customization = custom,
                )
            val job = launch { coordinator.run() }
            runCurrent()

            custom.value = DiscordCustomization(activityType = DiscordActivityChoice.PLAYING)
            runCurrent()

            assertThat(
                transport.updates.map { it.type },
            ).containsExactly(DiscordActivityType.WATCHING, DiscordActivityType.PLAYING).inOrder()
            job.cancelAndJoin()
        }

    @Test
    fun `customization persists and updates in place`() =
        runTest {
            val file = File(temporaryFolder.root, "custom.preferences_pb")
            val preferences = DiscordPreferences(PreferenceDataStoreFactory.create(scope = backgroundScope, produceFile = { file }))

            assertThat(preferences.customization.first()).isEqualTo(DiscordCustomization.DEFAULT)

            preferences.updateCustomization { it.copy(activityType = DiscordActivityChoice.PLAYING, details = "{title}") }
            preferences.updateCustomization { it.copy(button2 = DiscordButtonSetting(true, "Go", "{url}")) }

            assertThat(preferences.customization.first())
                .isEqualTo(
                    DiscordCustomization(
                        activityType = DiscordActivityChoice.PLAYING,
                        details = "{title}",
                        button2 = DiscordButtonSetting(true, "Go", "{url}"),
                    ),
                )
        }

    private class RecordingTransport : DiscordPresenceTransport {
        override val isAvailable: Boolean = true
        override val connectionState = MutableStateFlow(DiscordConnectionState.CONNECTED)
        override val linkedAccountName = MutableStateFlow<String?>(null)
        override val lastError = MutableStateFlow<String?>(null)
        val updates = mutableListOf<DiscordPresencePayload>()

        override fun attachActivity(activity: Activity?) = Unit

        override suspend fun link(): DiscordLinkResult = DiscordLinkResult.Success

        override suspend fun connect(tokens: DiscordAuthTokens): DiscordLinkResult = DiscordLinkResult.Success

        override suspend fun update(payload: DiscordPresencePayload): Boolean {
            updates += payload
            return true
        }

        override suspend fun clear(): Boolean = true

        override suspend fun disconnect(): Boolean = true

        override suspend fun unlink(): Boolean = true

        override fun close() = Unit
    }
}
