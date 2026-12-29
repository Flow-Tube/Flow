package io.github.aedev.flow.auth.signing

import io.github.aedev.flow.auth.cookies.CookieJar
import io.github.aedev.flow.auth.session.AccountSession
import io.github.aedev.flow.auth.session.Identity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SONG_LIST = "get_playlist_filter_search_metadata"

class SigningTest {
    private fun session(
        cookies: String = "SID=s1; SAPISID=SAPI-123",
        identity: Identity = Identity("117||"),
    ) = AccountSession(
        generation = 7,
        cookies = CookieJar.parse(cookies),
        authUser = 1,
        visitorData = "account-visitor",
        identity = identity,
        createdAtEpochSeconds = 0,
    )

    @Test
    fun hashesTimestampSapisidAndOrigin() {
        assertEquals(
            "SAPISIDHASH 1700000000_abea7b84fb88e7ef11846e06172fd8cd0730a0a8",
            sapisidHash(CookieJar.parse("SAPISID=SAPI-123"), "https://www.youtube.com", 1_700_000_000),
        )
        assertEquals(
            "SAPISIDHASH 1700000000_5d42c294170144cd279e613abcf5eb29eb2e7a85",
            sapisidHash(CookieJar.parse("__Secure-3PAPISID=THREE-P"), "https://music.youtube.com", 1_700_000_000),
        )
        assertNull(sapisidHash(CookieJar.parse("SID=s1"), "https://www.youtube.com", 1))
    }

    @Test
    fun aSignedCallCarriesTheAccountHeadersAndContext() {
        val signed = assertNotNull(signCall(session(), InnerTubeCall("WEB", "www.youtube.com", "like/like"), 1_700_000_000))

        assertEquals(7, signed.generation)
        assertEquals("SID=s1; SAPISID=SAPI-123", signed.headers["Cookie"])
        assertEquals("SAPISIDHASH 1700000000_abea7b84fb88e7ef11846e06172fd8cd0730a0a8", signed.headers["Authorization"])
        assertEquals("1", signed.headers["X-Goog-AuthUser"])
        assertEquals("https://www.youtube.com", signed.headers["X-Origin"])
        assertEquals("account-visitor", signed.headers["X-Goog-Visitor-Id"])
        assertNull(signed.headers["X-Goog-PageId"])
        assertEquals("117", signed.onBehalfOfUser)
        assertFalse("SAPI-123" in signed.toString())
    }

    @Test
    fun aBrandChannelNamesItsPage() {
        val brand = session(identity = Identity("page-9||117", pageId = "page-9"))
        val signed =
            assertNotNull(
                signCall(brand, InnerTubeCall("WEB_REMIX", "music.youtube.com", "browse", "FEmusic_home", CallPurpose.PERSONAL), 1),
            )

        assertEquals("page-9", signed.headers["X-Goog-PageId"])
        assertEquals("page-9", signed.onBehalfOfUser)
    }

    @Test
    fun aJarWithoutSapisidSignsNothing() {
        assertNull(signCall(session(cookies = "SID=s1"), InnerTubeCall("WEB", "www.youtube.com", "like/like"), 1))
    }

    @Test
    fun onBehalfOfUserTakesTheFirstNonBlankHalf() {
        assertEquals("117", Identity("||117").onBehalfOfUser)
        assertEquals("page", Identity("page||117").onBehalfOfUser)
        assertEquals("plain", Identity("plain").onBehalfOfUser)
        assertNull(Identity("||").onBehalfOfUser)
    }

    @Test
    fun policySignsPersonalReadsActionsAndWatchState() {
        val signed =
            listOf(
                InnerTubeCall("WEB", "www.youtube.com", "browse", "FEwhat_to_watch"),
                InnerTubeCall("WEB", "www.youtube.com", "browse", "VLWL"),
                InnerTubeCall("WEB_REMIX", "music.youtube.com", "browse", "FEmusic_liked_videos"),
                InnerTubeCall("WEB_REMIX", "music.youtube.com", "browse", "FEmusic_library_corpus_artists"),
                InnerTubeCall("WEB", "www.youtube.com", "next"),
                InnerTubeCall("WEB", "www.youtube.com", "comment/create_comment"),
                InnerTubeCall("WEB", "www.youtube.com", "subscription/subscribe"),
                InnerTubeCall("WEB", "www.youtube.com", "browse/edit_playlist"),
                InnerTubeCall("WEB", "www.youtube.com", "history/pause_watch_history"),
                InnerTubeCall("WEB", "www.youtube.com", "account/accounts_list"),
                InnerTubeCall("MWEB", "m.youtube.com", "player", purpose = CallPurpose.AGE_GATE),
                InnerTubeCall("TVHTML5", "www.youtube.com", "player", purpose = CallPurpose.AGE_GATE),
                InnerTubeCall("WEB", "www.youtube.com", "browse", "VLPLprivate", CallPurpose.PERSONAL),
                InnerTubeCall("WEB_REMIX", "music.youtube.com", SONG_LIST, "VLPLprivate", CallPurpose.PERSONAL),
                InnerTubeCall("WEB_REMIX", "music.youtube.com", SONG_LIST, "VLLM"),
            )

        signed.forEach { assertTrue(CredentialPolicy.shouldSign(it), it.toString()) }
    }

    @Test
    fun policyKeepsStreamsSearchAndOtherClientsAnonymous() {
        val anonymous =
            listOf(
                InnerTubeCall("WEB", "www.youtube.com", "player"),
                InnerTubeCall("WEB", "www.youtube.com", "search"),
                InnerTubeCall("WEB", "www.youtube.com", "browse", "UCchannel"),
                InnerTubeCall("WEB", "www.youtube.com", "browse", "FEtrending"),
                InnerTubeCall("WEB", "www.youtube.com", "browse"),
                InnerTubeCall("WEB", "www.youtube.com", "reel/reel_watch_sequence"),
                InnerTubeCall("WEB", "www.youtube.com", "get_transcript"),
                InnerTubeCall("WEB", "www.youtube.com", "live_chat/get_live_chat"),
                InnerTubeCall("ANDROID", "www.youtube.com", "like/like"),
                InnerTubeCall("IOS", "www.youtube.com", "next"),
                InnerTubeCall("WEB_REMIX", "music.youtube.com", "next"),
                InnerTubeCall("WEB_REMIX", "music.youtube.com", SONG_LIST, "VLPLsomeone"),
                InnerTubeCall("WEB_REMIX", "music.youtube.com", "browse", "FEmusic_home"),
                InnerTubeCall("WEB_REMIX", "music.youtube.com", "browse"),
                InnerTubeCall("ANDROID_VR", "www.youtube.com", "player", purpose = CallPurpose.AGE_GATE),
                InnerTubeCall("TVHTML5", "www.youtube.com", "player"),
                InnerTubeCall("TVHTML5", "music.youtube.com", "player", purpose = CallPurpose.AGE_GATE),
                InnerTubeCall("TVHTML5", "www.youtube.com", "next", purpose = CallPurpose.AGE_GATE),
                InnerTubeCall("WEB", "www.youtube.com", "browse", "FEwhat_to_watch", CallPurpose.AGE_GATE),
                InnerTubeCall("TVHTML5", "www.youtube.com", "browse", "FEwhat_to_watch", CallPurpose.PERSONAL),
                InnerTubeCall("WEB", "youtubei.googleapis.com", "like/like"),
                InnerTubeCall("WEB", "evil.example", "browse", "FEwhat_to_watch"),
            )

        anonymous.forEach { assertFalse(CredentialPolicy.shouldSign(it), it.toString()) }
    }

    @Test
    fun premiumAudioSignsOneRequestOnly() {
        val clients = listOf("WEB", "MWEB", "WEB_REMIX", "TVHTML5", "ANDROID_VR", "VISIONOS", "IOS", "ANDROID_MUSIC")
        val hosts = listOf("www.youtube.com", "m.youtube.com", "music.youtube.com", "youtubei.googleapis.com", "evil.example")
        val endpoints = listOf("player", "next", "browse", "search", "like/like")
        val signed =
            clients
                .flatMap { client ->
                    hosts.flatMap { host ->
                        endpoints.map { InnerTubeCall(client, host, it, purpose = CallPurpose.PREMIUM_AUDIO) }
                    }
                }.filter(CredentialPolicy::shouldSign)

        assertEquals(listOf(InnerTubeCall("WEB_REMIX", "music.youtube.com", "player", purpose = CallPurpose.PREMIUM_AUDIO)), signed)
        assertFalse(CredentialPolicy.shouldSign(InnerTubeCall("WEB_REMIX", "music.youtube.com", "player")))
    }
}
