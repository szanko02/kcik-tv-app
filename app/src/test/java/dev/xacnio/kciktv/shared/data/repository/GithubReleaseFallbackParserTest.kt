package dev.xacnio.kciktv.shared.data.repository

import com.google.gson.Gson
import dev.xacnio.kciktv.shared.data.api.GithubApiService
import dev.xacnio.kciktv.shared.data.model.GithubAsset
import dev.xacnio.kciktv.shared.data.model.GithubRelease
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class GithubReleaseFallbackParserTest {

    @Before
    fun setUp() {
        UpdateRepository.clearCacheForTesting()
    }

    @Test
    fun gsonNullFields_neverThrowNullPointerException() {
        val json = """
            {
              "tag_name": "v2.5.1",
              "name": null,
              "prerelease": false,
              "published_at": null,
              "assets": null,
              "body": null
            }
        """.trimIndent()

        val release = Gson().fromJson(json, GithubRelease::class.java)
        assertEquals("v2.5.1", release.safeTagName)
        assertEquals("v2.5.1", release.safeName)
        assertEquals("", release.safePublishedAt)
        assertEquals("", release.safeBody)
        assertTrue(release.safeAssets.isEmpty())
    }

    @Test
    fun parseAtomFeed_extractsTagTitleTimestampBodyPrereleaseAndFallbackAsset() {
        val atomXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <id>tag:github.com,2008:Repository/1466604200/v2.5.2</id>
                <updated>2026-11-25T04:10:00Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/szanko02/kcik-tv-app/releases/tag/v2.5.2"/>
                <title>KCIKTV v2.5.2</title>
                <content type="html">&lt;h3&gt;Исправлено&lt;/h3&gt;
                &lt;ul&gt;
                  &lt;li&gt;&lt;strong&gt;OTA обновления:&lt;/strong&gt; Добавлен резервный канал &lt;code&gt;releases.atom&lt;/code&gt;.&lt;/li&gt;
                &lt;/ul&gt;</content>
              </entry>
              <entry>
                <id>tag:github.com,2008:Repository/999/v2.4.5-beta-d96786c</id>
                <updated>2026-11-20T12:00:00Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/xacnio/kcik-tv-app/releases/tag/v2.4.5-beta-d96786c"/>
                <title>2.4.5 Beta</title>
                <content type="html">&lt;p&gt;No content.&lt;/p&gt;</content>
              </entry>
            </feed>
        """.trimIndent()

        val releases = GithubReleaseFallbackParser.parseAtomFeed(atomXml, "szanko02", "kcik-tv-app")
        assertEquals(2, releases.size)

        val stable = releases[0]
        assertEquals("v2.5.2", stable.safeTagName)
        assertEquals("KCIKTV v2.5.2", stable.safeName)
        assertFalse(stable.prerelease)
        assertEquals("2026-11-25T04:10:00Z", stable.safePublishedAt)
        assertTrue(stable.safeBody.contains("### Исправлено"))
        assertTrue(stable.safeBody.contains("- **OTA обновления:** Добавлен резервный канал `releases.atom`."))
        assertEquals(1, stable.safeAssets.size)
        assertEquals("KCIKTV-2.5.2.apk", stable.safeAssets[0].safeName)
        assertEquals(
            "https://github.com/szanko02/kcik-tv-app/releases/download/v2.5.2/KCIKTV-2.5.2.apk",
            stable.safeAssets[0].safeDownloadUrl
        )

        val pre = releases[1]
        assertEquals("v2.4.5-beta-d96786c", pre.safeTagName)
        assertTrue(pre.prerelease)
        assertEquals("", pre.safeBody)
    }

    @Test
    fun parseExpandedAssets_extractsApkAndWhatsNewAndRejectsUntrustedLinks() {
        val html = """
            <div class="Box">
              <ul>
                <li class="Box-row">
                  <a href="/szanko02/kcik-tv-app/releases/download/v2.5.2/KCIKTV-2.5.2.apk" rel="nofollow">
                    <span class="text-bold">KCIKTV-2.5.2.apk</span>
                  </a>
                </li>
                <li class="Box-row">
                  <a href="/szanko02/kcik-tv-app/releases/download/v2.5.2/whats-new.md" rel="nofollow">
                    <span class="text-bold">whats-new.md</span>
                  </a>
                </li>
                <li class="Box-row">
                  <a href="http://github.com/szanko02/kcik-tv-app/releases/download/v2.5.2/insecure.apk">insecure.apk</a>
                </li>
                <li class="Box-row">
                  <a href="http://github.com/szanko02/kcik-tv-app/releases/download/v2.5.2/whats-new.md">whats-new.md</a>
                </li>
                <li class="Box-row">
                  <a href="/other/repo/releases/download/v9.9.9/evil.apk">evil.apk</a>
                </li>
                <li class="Box-row">
                  <a href="/other/repo/releases/download/v9.9.9/whats-new.md">whats-new.md</a>
                </li>
                <li class="Box-row">
                  <a href="/szanko02/kcik-tv-app/archive/refs/tags/v2.5.2.zip">Source code (zip)</a>
                </li>
                <li class="Box-row">
                  <a href="/szanko02/kcik-tv-app/archive/refs/tags/v2.5.2.tar.gz">Source code (tar.gz)</a>
                </li>
              </ul>
            </div>
        """.trimIndent()

        val assets = GithubReleaseFallbackParser.parseExpandedAssets(html, "szanko02", "kcik-tv-app", "v2.5.2")
        assertEquals(2, assets.size)
        assertEquals("KCIKTV-2.5.2.apk", assets[0].safeName)
        assertEquals(
            "https://github.com/szanko02/kcik-tv-app/releases/download/v2.5.2/KCIKTV-2.5.2.apk",
            assets[0].safeDownloadUrl
        )
        assertEquals("whats-new.md", assets[1].safeName)
        assertEquals(
            "https://github.com/szanko02/kcik-tv-app/releases/download/v2.5.2/whats-new.md",
            assets[1].safeDownloadUrl
        )

        val fallback = GithubReleaseFallbackParser.resolveAssetsOrFallback(null, "szanko02", "kcik-tv-app", "v2.5.1")
        assertEquals(1, fallback.size)
        assertEquals("KCIKTV-2.5.1.apk", fallback[0].safeName)
        assertEquals(
            "https://github.com/szanko02/kcik-tv-app/releases/download/v2.5.1/KCIKTV-2.5.1.apk",
            fallback[0].safeDownloadUrl
        )
    }

    @Test
    fun updateRepository_fallsBackToAtomOn403AndUses30sCacheUnlessForceRefreshed() = runBlocking {
        var apiCalls = 0
        var atomCalls = 0
        var nowMs = 1_000_000L

        val failingApi = object : GithubApiService {
            override suspend fun getReleases(owner: String, repo: String): Response<List<GithubRelease>> {
                apiCalls++
                return Response.error(403, """{"message":"API rate limit exceeded"}""".toResponseBody("application/json".toMediaType()))
            }

            override suspend fun getLatestRelease(owner: String, repo: String): Response<GithubRelease> {
                throw UnsupportedOperationException()
            }
        }

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val path = req.url.encodedPath
                val body = when {
                    path.endsWith("/releases.atom") -> {
                        atomCalls++
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <feed xmlns="http://www.w3.org/2005/Atom">
                          <entry>
                            <updated>2026-11-25T05:00:00Z</updated>
                            <link rel="alternate" type="text/html" href="https://github.com/szanko02/kcik-tv-app/releases/tag/v2.5.2"/>
                            <title>KCIKTV v2.5.2</title>
                            <content type="html">&lt;p&gt;OTA Ready&lt;/p&gt;</content>
                          </entry>
                        </feed>
                        """.trimIndent()
                    }
                    path.contains("/releases/expanded_assets/") -> {
                        throw IOException("Simulated expanded_assets failure")
                    }
                    else -> ""
                }
                okhttp3.Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/xml".toMediaType()))
                    .build()
            }
            .build()

        val repo = UpdateRepository(
            githubService = failingApi,
            httpClient = fakeClient,
            clockMs = { nowMs }
        )

        val first = repo.getLatestRelease("stable")
        assertTrue(first.isSuccess)
        val release = first.getOrNull()
        assertNotNull(release)
        assertEquals("v2.5.2", release?.safeTagName)
        assertEquals(
            "https://github.com/szanko02/kcik-tv-app/releases/download/v2.5.2/KCIKTV-2.5.2.apk",
            release?.safeAssets?.firstOrNull()?.safeDownloadUrl
        )
        assertEquals(1, apiCalls)
        assertEquals(1, atomCalls)

        // Second call within 30s hits cache (zero extra network calls)
        nowMs += 5_000L
        val cached = repo.getAllReleases()
        assertTrue(cached.isSuccess)
        assertEquals(1, apiCalls)
        assertEquals(1, atomCalls)

        // Manual check with forceRefresh=true bypasses cache
        val forced = repo.getLatestRelease("stable", forceRefresh = true)
        assertTrue(forced.isSuccess)
        assertEquals(2, apiCalls)
        assertEquals(2, atomCalls)
    }

    @Test
    fun getFriendlyReleaseNotes_usesWhatsNewAssetAcrossAtom403Fallback() = runBlocking {
        val failingApi = object : GithubApiService {
            override suspend fun getReleases(owner: String, repo: String): Response<List<GithubRelease>> =
                Response.error(403, """{"message":"API rate limit exceeded"}""".toResponseBody("application/json".toMediaType()))

            override suspend fun getLatestRelease(owner: String, repo: String): Response<GithubRelease> {
                throw UnsupportedOperationException()
            }
        }

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val path = req.url.encodedPath
                val (code, contentType, body) = when {
                    path.endsWith("/releases.atom") -> Triple(
                        200,
                        "application/xml",
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <feed xmlns="http://www.w3.org/2005/Atom">
                          <entry>
                            <updated>2026-12-09T06:29:57Z</updated>
                            <link rel="alternate" type="text/html" href="https://github.com/szanko02/kcik-tv-app/releases/tag/v2.6.8"/>
                            <title>KCIKTV v2.6.8</title>
                            <content type="html">&lt;h3&gt;Добавлено&lt;/h3&gt;&lt;ul&gt;&lt;li&gt;Technical CHANGELOG text&lt;/li&gt;&lt;/ul&gt;</content>
                          </entry>
                        </feed>
                        """.trimIndent()
                    )
                    path.endsWith("/releases/expanded_assets/v2.6.8") -> Triple(
                        200,
                        "text/html",
                        """
                        <ul>
                          <li><a href="/szanko02/kcik-tv-app/releases/download/v2.6.8/KCIKTV-2.6.8.apk">KCIKTV-2.6.8.apk</a></li>
                          <li><a href="/szanko02/kcik-tv-app/releases/download/v2.6.8/whats-new.md">whats-new.md</a></li>
                        </ul>
                        """.trimIndent()
                    )
                    path.endsWith("/releases/download/v2.6.8/whats-new.md") -> Triple(
                        200,
                        "text/markdown",
                        "### Что нового\n- **Таймер сна:** Понятное описание для пользователей."
                    )
                    else -> Triple(404, "text/plain", "Not Found")
                }
                okhttp3.Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code == 200) "OK" else "Not Found")
                    .body(body.toResponseBody(contentType.toMediaType()))
                    .build()
            }
            .build()

        val repo = UpdateRepository(githubService = failingApi, httpClient = fakeClient)
        val release = repo.getLatestRelease("stable").getOrNull()
        assertNotNull(release)
        assertTrue(release!!.safeAssets.any { it.safeName == "whats-new.md" })

        val friendly = repo.getFriendlyReleaseNotes(null, release)
        assertTrue(friendly.contains("Таймер сна"))
        assertFalse(friendly.contains("Technical CHANGELOG text"))
    }

    @Test
    fun getFriendlyReleaseNotes_probesDeterministicUrlAndCaches404Negatively() = runBlocking {
        var v268Calls = 0
        var v261Calls = 0
        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val path = req.url.encodedPath
                when {
                    path.endsWith("/v2.6.8/whats-new.md") -> {
                        v268Calls++
                        okhttp3.Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("### Что нового\n- **Дружелюбные заметки**".toResponseBody("text/markdown".toMediaType()))
                            .build()
                    }
                    path.endsWith("/v2.6.1/whats-new.md") -> {
                        v261Calls++
                        okhttp3.Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(404)
                            .message("Not Found")
                            .body("Not Found".toResponseBody("text/plain".toMediaType()))
                            .build()
                    }
                    else -> error("Unexpected path: $path")
                }
            }
            .build()

        val dummyApi = object : GithubApiService {
            override suspend fun getReleases(owner: String, repo: String) = throw UnsupportedOperationException()
            override suspend fun getLatestRelease(owner: String, repo: String) = throw UnsupportedOperationException()
        }
        val repo = UpdateRepository(githubService = dummyApi, httpClient = fakeClient)

        // Release with APK-only assets still resolves deterministic whats-new.md
        val r268 = GithubRelease(
            tagName = "v2.6.8",
            assets = listOf(GithubAsset("KCIKTV-2.6.8.apk", "https://github.com/szanko02/kcik-tv-app/releases/download/v2.6.8/KCIKTV-2.6.8.apk")),
            body = "Technical fallback body"
        )
        assertTrue(repo.getFriendlyReleaseNotes(null, r268).contains("Дружелюбные заметки"))
        assertEquals(1, v268Calls)

        // Pre-v2.6.2 release returning 404 falls back to release.body and is cached negatively
        val r261 = GithubRelease(tagName = "v2.6.1", assets = emptyList(), body = "Legacy release body")
        assertEquals("Legacy release body", repo.getFriendlyReleaseNotes(null, r261))
        assertEquals("Legacy release body", repo.getFriendlyReleaseNotes(null, r261))
        assertEquals(1, v261Calls)
    }

    @Test
    fun getFriendlyReleaseNotes_blocksUntrustedRedirectAndCapsOversizedPayload() = runBlocking {
        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val path = req.url.encodedPath
                when {
                    path.endsWith("/v2.6.8-redirect/whats-new.md") -> {
                        val untrustedHop = okhttp3.Response.Builder()
                            .request(okhttp3.Request.Builder().url("https://evil.example.com/whats-new.md").build())
                            .protocol(Protocol.HTTP_1_1)
                            .code(302)
                            .message("Found")
                            .build()
                        okhttp3.Response.Builder()
                            .request(req)
                            .priorResponse(untrustedHop)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("Evil payload".toResponseBody("text/plain".toMediaType()))
                            .build()
                    }
                    path.endsWith("/v2.6.8-big/whats-new.md") -> {
                        val oversized = "A".repeat(UpdateRepository.MAX_WHATS_NEW_BYTES + 16_384)
                        okhttp3.Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(oversized.toResponseBody("text/plain".toMediaType()))
                            .build()
                    }
                    else -> error("Unexpected path: $path")
                }
            }
            .build()

        val dummyApi = object : GithubApiService {
            override suspend fun getReleases(owner: String, repo: String) = throw UnsupportedOperationException()
            override suspend fun getLatestRelease(owner: String, repo: String) = throw UnsupportedOperationException()
        }
        val repo = UpdateRepository(githubService = dummyApi, httpClient = fakeClient)

        val redirectedRelease = GithubRelease(
            tagName = "v2.6.8-redirect",
            assets = listOf(
                GithubAsset(
                    "whats-new.md",
                    "https://github.com/szanko02/kcik-tv-app/releases/download/v2.6.8-redirect/whats-new.md"
                )
            ),
            body = "Safe fallback"
        )
        assertEquals("Safe fallback", repo.getFriendlyReleaseNotes(null, redirectedRelease))

        val oversizedRelease = GithubRelease(
            tagName = "v2.6.8-big",
            assets = listOf(
                GithubAsset(
                    "whats-new.md",
                    "https://github.com/szanko02/kcik-tv-app/releases/download/v2.6.8-big/whats-new.md"
                )
            ),
            body = "Fallback"
        )
        val bounded = repo.getFriendlyReleaseNotes(null, oversizedRelease)
        assertEquals(UpdateRepository.MAX_WHATS_NEW_BYTES, bounded.length)
    }
}
