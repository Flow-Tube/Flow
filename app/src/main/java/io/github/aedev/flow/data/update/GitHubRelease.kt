package io.github.aedev.flow.data.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant

private val ReleaseJson = Json { ignoreUnknownKeys = true }
private const val SHA256_PREFIX = "sha256:"
private const val APK_SUFFIX = ".apk"
internal const val GITHUB_APK_PREFIX = "flow"
private val OtherFlavorApkPrefixes = listOf("flow-foss", "flow-auth")

@Serializable
internal data class GitHubRelease(
    @SerialName("tag_name") val tagName: String = "",
    val body: String? = null,
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("published_at") val publishedAt: String? = null,
    val assets: List<GitHubAsset> = emptyList(),
)

@Serializable
internal data class GitHubAsset(
    val name: String = "",
    @SerialName("browser_download_url") val downloadUrl: String = "",
    val size: Long = 0,
    val digest: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

internal fun parseGitHubRelease(json: String): GitHubRelease = ReleaseJson.decodeFromString(GitHubRelease.serializer(), json)

/** [release] as an [AppRelease] when it is newer than [currentVersion], otherwise null. */
internal fun GitHubRelease.toAppReleaseIfNewer(
    currentVersion: String,
    supportedAbis: List<String>,
    apkPrefix: String = GITHUB_APK_PREFIX,
): AppRelease? {
    if (tagName.isBlank() || !AppVersions.isNewer(tagName, currentVersion)) return null
    return AppRelease(
        version = AppVersions.normalize(tagName),
        tag = tagName,
        notes = body.orEmpty(),
        publishedAt = publishedAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
        pageUrl = htmlUrl,
        apk = selectApk(assets, supportedAbis, apkPrefix)?.toReleaseApk(),
    )
}

/**
 * The rolling nightly release as an [AppRelease] when its build is newer than [currentRun]. Nightly
 * builds are told apart by their CI run number, which the APK's name carries, so a local build
 * (run 0) never offers one.
 */
internal fun GitHubRelease.toNightlyReleaseIfNewer(
    currentRun: Int,
    apkPrefix: String = GITHUB_APK_PREFIX,
): AppRelease? {
    if (currentRun <= 0) return null
    val nightlyApk = Regex("""${Regex.escape(apkPrefix)}-nightly-(\d+)\.apk""", RegexOption.IGNORE_CASE)
    val (apk, run) =
        assets
            .firstNotNullOfOrNull { asset -> nightlyApk.matchEntire(asset.name)?.let { asset to it.groupValues[1].toInt() } }
            ?: return null
    if (run <= currentRun) return null
    return AppRelease(
        version = AppVersions.nightly(run),
        tag = tagName,
        notes = filterNightlyNotes(body.orEmpty(), installedRun = currentRun),
        // The rolling release is edited in place, so its published_at never moves; the APK is new each run.
        publishedAt = (apk.updatedAt ?: publishedAt)?.let { runCatching { Instant.parse(it) }.getOrNull() },
        pageUrl = htmlUrl,
        apk = apk.toReleaseApk(),
    )
}

/**
 * This flavour's APK for this device: the split build for its preferred ABI, else the universal
 * `<prefix>.apk`, else any APK of the flavour. Another flavour's APK is never picked: foss is signed
 * for other stores, and auth installs as a separate app.
 */
internal fun selectApk(
    assets: List<GitHubAsset>,
    supportedAbis: List<String>,
    prefix: String = GITHUB_APK_PREFIX,
): GitHubAsset? {
    val own = assets.filter { it.apkFlavorPrefix().equals(prefix, ignoreCase = true) }
    val universal = "$prefix$APK_SUFFIX"
    val splits = own.filter { asset -> supportedAbis.any { asset.name.equals("$prefix-$it$APK_SUFFIX", ignoreCase = true) } }
    if (splits.isNotEmpty()) {
        return supportedAbis.firstNotNullOfOrNull { abi ->
            splits.firstOrNull { it.name.equals("$prefix-$abi$APK_SUFFIX", ignoreCase = true) }
        }
    }
    val publishesSplits = own.any { it.name.startsWith("$prefix-", ignoreCase = true) }
    if (publishesSplits && own.none { it.name.equals(universal, ignoreCase = true) }) return null
    return own.firstOrNull { it.name.equals(universal, ignoreCase = true) } ?: own.firstOrNull()
}

private fun GitHubAsset.apkFlavorPrefix(): String? {
    if (!name.endsWith(APK_SUFFIX, ignoreCase = true)) return null
    val stem = name.dropLast(APK_SUFFIX.length)
    return OtherFlavorApkPrefixes.firstOrNull { stem.equals(it, ignoreCase = true) || stem.startsWith("$it-", ignoreCase = true) }
        ?: GITHUB_APK_PREFIX
}

private fun GitHubAsset.toReleaseApk(): ReleaseApk =
    ReleaseApk(
        name = name,
        url = downloadUrl,
        sizeBytes = size,
        sha256 = digest?.takeIf { it.startsWith(SHA256_PREFIX) }?.removePrefix(SHA256_PREFIX)?.lowercase(),
    )
