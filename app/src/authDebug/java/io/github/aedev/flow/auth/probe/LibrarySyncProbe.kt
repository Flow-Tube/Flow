package io.github.aedev.flow.auth.probe

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.library.YouTubeLibrary
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * Debug builds only: checks the account library sync on a phone with Flow's real code, step by step. Anything a run
 * makes on the account is private and deleted again before it ends.
 */
internal class LibrarySyncProbe(
    private val accounts: YouTubeAccounts,
    private val playlists: AccountPlaylists,
    private val library: YouTubeLibrary,
) {
    private val steps = mutableListOf<String>()

    private fun step(
        name: String,
        ok: Boolean,
        detail: Any?,
    ) {
        steps += """{"step":"$name","ok":$ok,"detail":${Json.encodeToString(detail.toString())}}"""
    }

    private fun result(): String = steps.joinToString(",", "[", "]")

    /** Makes a private playlist the way YouTube Music ([music]) or the YouTube app would, so Flow has no record of it. */
    private suspend fun makeAsOfficialApp(
        title: String,
        music: Boolean,
        videoIds: List<String>,
    ): String? {
        val fields =
            buildJsonObject {
                put("title", title)
                put("privacyStatus", "PRIVATE")
                if (videoIds.isNotEmpty()) putJsonArray("videoIds") { videoIds.forEach { add(it) } }
            }
        val result =
            if (music) {
                accounts.call("playlist/create", fields, CallPurpose.PERSONAL, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST)
            } else {
                accounts.call("playlist/create", fields, CallPurpose.PERSONAL)
            }
        return (result as? SignedResult.Ok)?.body?.get("playlistId")?.stringOrNull()
    }

    /**
     * Playlists made in YouTube Music and in the YouTube app, one with an item and one empty of each, must each show in
     * exactly one of Flow's Library lists, Music for YouTube Music's, and stay there when the lists are read again.
     */
    suspend fun kindsRun(
        songId: String,
        videoId: String,
    ): String {
        val stamp = System.currentTimeMillis() % 100_000
        val made =
            listOf(
                Triple("Flow kind test M $stamp", true, listOf(songId)),
                Triple("Flow kind test V $stamp", false, listOf(videoId)),
                Triple("Flow kind test M0 $stamp", true, emptyList()),
                Triple("Flow kind test V0 $stamp", false, emptyList()),
            ).mapNotNull { (title, music, items) -> makeAsOfficialApp(title, music, items)?.let { Triple(it, title, music) } }
        step("create", made.size == 4, made.map { it.second })
        try {
            repeat(2) { round ->
                var placed: Map<String, Pair<Boolean, Boolean>> = emptyMap()
                for (attempt in 1..LIST_ATTEMPTS) {
                    library.forgetPlaylists()
                    val music =
                        library
                            .playlists(music = true)
                            .first()
                            .mapTo(HashSet()) { it.playlist.id }
                    val videos =
                        library
                            .playlists(music = false)
                            .first()
                            .mapTo(HashSet()) { it.playlist.id }
                    placed = made.associate { (id, _, _) -> id to ((id in music) to (id in videos)) }
                    if (placed.values.all { (inMusic, inVideos) -> inMusic || inVideos }) break
                    delay(LIST_WAIT_MS)
                }
                made.forEach { (id, title, music) ->
                    val (inMusic, inVideos) = placed[id] ?: (false to false)
                    val label = if (round == 0) "first read" else "read again"
                    step(
                        "$label: ${title.substringBefore(" $stamp")}",
                        inMusic == music && inVideos == !music,
                        "Music $inMusic, Videos $inVideos (expected ${if (music) "Music" else "Videos"} only)",
                    )
                }
            }
        } finally {
            val deleted = made.count { (id, _, _) -> playlists.delete(id) }
            step("delete", deleted == made.size, "deleted $deleted of ${made.size}")
        }
        return result()
    }

    private companion object {
        const val LIST_ATTEMPTS = 6
        const val LIST_WAIT_MS = 5_000L
    }
}
