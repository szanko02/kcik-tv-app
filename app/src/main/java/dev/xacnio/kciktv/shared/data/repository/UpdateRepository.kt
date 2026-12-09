/**
 * File: UpdateRepository.kt
 *
 * Description: Implementation of Update Repository functionality.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.data.repository

import android.content.Context
import dev.xacnio.kciktv.shared.data.api.GithubApiService
import dev.xacnio.kciktv.shared.data.api.RetrofitClient
import dev.xacnio.kciktv.shared.data.model.GithubRelease
import dev.xacnio.kciktv.shared.util.WhatsNewParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class UpdateRepository(
    private val githubService: GithubApiService = RetrofitClient.githubService,
    private val httpClient: OkHttpClient = RetrofitClient.githubHttpClient,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private data class CacheEntry(
        val releases: List<GithubRelease>,
        val fetchedAtMs: Long
    )

    private sealed interface RemoteNotesFetchResult {
        data class Found(val text: String) : RemoteNotesFetchResult
        data object NotFound : RemoteNotesFetchResult
    }

    private val notesHttpClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .callTimeout(20, TimeUnit.SECONDS)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    companion object {
        private const val TAG = "UpdateRepository"
        const val REPO_OWNER = "szanko02"
        const val REPO_NAME = "kcik-tv-app"
        internal const val CACHE_TTL_MS = 30_000L
        internal const val WHATS_NEW_ASSET_NAME = "whats-new.md"
        internal const val MAX_WHATS_NEW_BYTES = 256 * 1024

        @Volatile
        private var sharedCache: CacheEntry? = null
        private val fetchMutex = Mutex()
        private val remoteNotesCache = ConcurrentHashMap<String, String>()
        private val missingNotesCache = ConcurrentHashMap.newKeySet<String>()

        internal fun clearCacheForTesting() {
            sharedCache = null
            remoteNotesCache.clear()
            missingNotesCache.clear()
        }

        internal fun buildWhatsNewAssetUrl(
            owner: String = REPO_OWNER,
            repo: String = REPO_NAME,
            tag: String
        ): String {
            val encodedTag = URLEncoder.encode(tag.trim(), "UTF-8").replace("+", "%20")
            return "https://github.com/$owner/$repo/releases/download/$encodedTag/$WHATS_NEW_ASSET_NAME"
        }
    }

    suspend fun getLatestRelease(
        channel: String,
        forceRefresh: Boolean = false
    ): Result<GithubRelease?> = withContext(Dispatchers.IO) {
        try {
            val releases = fetchReleasesWithCacheAndFallback(forceRefresh)
            Result.success(UpdateReleaseSelector.selectLatest(releases, channel))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogE("getLatestRelease failed for $REPO_OWNER/$REPO_NAME ($channel)", e)
            Result.failure(e)
        }
    }

    suspend fun getAllReleases(
        forceRefresh: Boolean = false
    ): Result<List<GithubRelease>?> = withContext(Dispatchers.IO) {
        try {
            val releases = fetchReleasesWithCacheAndFallback(forceRefresh)
            Result.success(releases)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogE("getAllReleases failed for $REPO_OWNER/$REPO_NAME", e)
            Result.failure(e)
        }
    }

    suspend fun getFriendlyReleaseNotes(
        context: Context?,
        release: GithubRelease
    ): String = withContext(Dispatchers.IO) {
        val tag = release.safeTagName.trim()
        if (context != null && tag.isNotEmpty()) {
            WhatsNewParser.getBundledNotesForVersion(context, tag)
                ?.takeIf { it.isNotBlank() }
                ?.let { return@withContext it }
        }

        val notesAsset = release.safeAssets.firstOrNull {
            it.safeName.equals(WHATS_NEW_ASSET_NAME, ignoreCase = true)
        }
        val candidateUrl = when {
            notesAsset != null -> notesAsset.safeDownloadUrl.trim()
            tag.isNotEmpty() -> buildWhatsNewAssetUrl(tag = tag)
            else -> ""
        }
        if (candidateUrl.isNotEmpty() && isAllowedGithubAssetUrl(candidateUrl)) {
            remoteNotesCache[candidateUrl]?.takeIf { it.isNotBlank() }?.let { return@withContext it }
            if (!missingNotesCache.contains(candidateUrl)) {
                val outcome = try {
                    fetchRemoteWhatsNew(candidateUrl, tag)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    safeLogW("Failed to fetch $WHATS_NEW_ASSET_NAME for $tag: ${e.javaClass.simpleName}: ${e.message}")
                    null
                }
                when (outcome) {
                    is RemoteNotesFetchResult.Found -> {
                        remoteNotesCache[candidateUrl] = outcome.text
                        return@withContext outcome.text
                    }
                    is RemoteNotesFetchResult.NotFound -> {
                        missingNotesCache.add(candidateUrl)
                    }
                    null -> Unit
                }
            }
        }

        release.safeBody
    }

    internal fun isAllowedGithubAssetUrl(rawUrl: String): Boolean {
        val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return false
        return isAllowedGithubAssetHttpUrl(parsed)
    }

    internal fun isAllowedGithubAssetHttpUrl(url: HttpUrl): Boolean {
        if (!url.isHttps) return false
        val host = url.host.lowercase()
        return host == "github.com" ||
            host.endsWith(".github.com") ||
            host == "githubusercontent.com" ||
            host.endsWith(".githubusercontent.com")
    }

    private fun fetchRemoteWhatsNew(url: String, tag: String): RemoteNotesFetchResult? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "text/markdown, text/plain;q=0.9, */*;q=0.5")
            .build()
        notesHttpClient.newCall(request).execute().use { response ->
            val redirects = generateSequence(response) { it.priorResponse }
            if (redirects.any { !isAllowedGithubAssetHttpUrl(it.request.url) }) {
                safeLogW("Blocked untrusted redirect while fetching $WHATS_NEW_ASSET_NAME for $tag")
                return null
            }
            if (response.code == 404 || response.code == 410) {
                return RemoteNotesFetchResult.NotFound
            }
            if (!response.isSuccessful) return null
            val body = response.body ?: return null
            val rawText = body.byteStream().use { stream ->
                readBoundedUtf8(stream, MAX_WHATS_NEW_BYTES)
            }.trim()
            if (rawText.isEmpty()) return null

            val sections = WhatsNewParser.parseSections(rawText)
            if (sections.isNotEmpty()) {
                val normalizedTag = WhatsNewParser.normalizeVersion(tag)
                val matched = sections[normalizedTag]?.takeIf { it.isNotBlank() }
                    ?: sections.entries.firstOrNull { it.key.equals(normalizedTag, ignoreCase = true) }
                        ?.value
                        ?.takeIf { it.isNotBlank() }
                if (matched != null) return RemoteNotesFetchResult.Found(matched)
            }
            return RemoteNotesFetchResult.Found(rawText)
        }
    }

    private fun readBoundedUtf8(stream: InputStream, maxBytes: Int): String {
        val buffer = ByteArray(4096)
        val out = ByteArrayOutputStream()
        var total = 0
        while (total < maxBytes) {
            val toRead = minOf(buffer.size, maxBytes - total)
            val read = stream.read(buffer, 0, toRead)
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private suspend fun fetchReleasesWithCacheAndFallback(
        forceRefresh: Boolean
    ): List<GithubRelease> = fetchMutex.withLock {
        val now = clockMs()
        if (!forceRefresh) {
            val cached = sharedCache
            if (cached != null && now - cached.fetchedAtMs in 0 until CACHE_TTL_MS) {
                return@withLock cached.releases
            }
        }

        val apiFailureSummary: String = try {
            val response = githubService.getReleases(REPO_OWNER, REPO_NAME)
            if (response.isSuccessful) {
                val releases = response.body().orEmpty()
                sharedCache = CacheEntry(releases, clockMs())
                return@withLock releases
            }
            "API HTTP ${response.code()}"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "API ${e.javaClass.simpleName}: ${e.message ?: "error"}"
        }

        safeLogW("GitHub REST releases failed ($apiFailureSummary) for $REPO_OWNER/$REPO_NAME; falling back to releases.atom")

        val fallbackReleases = try {
            fetchViaAtomFallback()
        } catch (fallbackError: Exception) {
            throw IOException("$apiFailureSummary; Atom fallback ${fallbackError.message ?: fallbackError.javaClass.simpleName}", fallbackError)
        }

        sharedCache = CacheEntry(fallbackReleases, clockMs())
        fallbackReleases
    }

    private fun fetchViaAtomFallback(): List<GithubRelease> {
        val atomUrl = "https://github.com/$REPO_OWNER/$REPO_NAME/releases.atom"
        val atomRequest = Request.Builder()
            .url(atomUrl)
            .header("Accept", "application/atom+xml, application/xml, text/xml;q=0.9, */*;q=0.8")
            .build()

        val atomXml = httpClient.newCall(atomRequest).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}")
            }
            response.body?.string().orEmpty()
        }

        val initialReleases = GithubReleaseFallbackParser.parseAtomFeed(atomXml, REPO_OWNER, REPO_NAME)
        if (initialReleases.isEmpty()) return emptyList()

        // Enrich top releases (overall latest + latest stable) via expanded_assets so exact APK
        // filenames are resolved without extra GitHub REST API rate-limit cost.
        val tagsToEnrich = LinkedHashSet<String>()
        initialReleases.take(2).forEach { release ->
            if (release.safeTagName.isNotBlank()) tagsToEnrich.add(release.safeTagName)
        }
        initialReleases.firstOrNull { !it.prerelease && it.safeTagName.isNotBlank() }?.let { stable ->
            tagsToEnrich.add(stable.safeTagName)
        }

        return initialReleases.map { release ->
            val tag = release.safeTagName
            if (tag in tagsToEnrich) {
                val expandedHtml = fetchExpandedAssetsHtml(REPO_OWNER, REPO_NAME, tag)
                val resolvedAssets = GithubReleaseFallbackParser.resolveAssetsOrFallback(
                    expandedAssetsHtml = expandedHtml,
                    owner = REPO_OWNER,
                    repo = REPO_NAME,
                    tag = tag
                )
                release.copy(assets = resolvedAssets)
            } else {
                release
            }
        }
    }

    private fun fetchExpandedAssetsHtml(owner: String, repo: String, tag: String): String? {
        return runCatching {
            val encodedTag = URLEncoder.encode(tag, "UTF-8").replace("+", "%20")
            val url = "https://github.com/$owner/$repo/releases/expanded_assets/$encodedTag"
            val request = Request.Builder()
                .url(url)
                .header("Accept", "text/html, */*;q=0.8")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
        }.getOrNull()
    }

    private fun safeLogW(msg: String) {
        runCatching { android.util.Log.w(TAG, msg) }
    }

    private fun safeLogE(msg: String, tr: Throwable) {
        runCatching { android.util.Log.e(TAG, msg, tr) }
    }
}
