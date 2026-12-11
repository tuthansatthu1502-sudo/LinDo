package do_.linux.lindo

import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.model.TopicUser
import do_.linux.lindo.core.network.BrowseTagOption
import do_.linux.lindo.core.network.CookieSentinel
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.network.NetworkPolicyEngine
import do_.linux.lindo.core.network.UserApiKeyAuthManager
import do_.linux.lindo.ui.buildBrowseTagSuggestions
import do_.linux.lindo.ui.normalizeTagInput
import kotlinx.coroutines.test.runTest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TagBrowsingTest {

    @BeforeTest
    fun setUp() {
        resetNetwork()
    }

    @AfterTest
    fun tearDown() {
        resetNetwork()
    }

    private fun resetNetwork() {
        UserApiKeyAuthManager.webViewHttpExecutor = null
        UserApiKeyAuthManager.webViewJsonFetcher = null
        UserApiKeyAuthManager.webViewBinaryFetcher = null
        UserApiKeyAuthManager.requireBrowserTransportOnly = false
        UserApiKeyAuthManager.logout()
        CookieSentinel.clearAll()
        LinuxDoRepository.clearUserSessionCaches()
        LinuxDoRepository.clearAllLocalCaches()
        LinuxDoRepository.clearChallengeCooldown()
        LinuxDoRepository.clearTransientRateLimit()
        NetworkPolicyEngine.resetForTesting()
    }

    @Test
    fun normalizeTagInputStripsWhitespaceAndLeadingHashes() {
        assertEquals("OpenAI", normalizeTagInput("  #OpenAI  "))
        assertEquals("Linux", normalizeTagInput("##Linux"))
        assertEquals("人工智能", normalizeTagInput(" 人工智能 "))
        assertEquals("Rust", normalizeTagInput("#  Rust"))
        assertEquals("", normalizeTagInput("   "))
        assertEquals("", normalizeTagInput(" ### "))
    }

    @Test
    fun buildBrowseTagSuggestionsRanksTopicFrequencyAndMergesRemoteCounts() {
        val op = TopicUser(1, "alice", "Alice")
        val topics = listOf(
            TopicSummary(id = 1, title = "T1", tags = listOf("Rust", "Linux"), originalPoster = op),
            TopicSummary(id = 2, title = "T2", tags = listOf("Linux", "Docker"), originalPoster = op),
            TopicSummary(id = 3, title = "T3", tags = listOf("Linux", "Rust", "Kotlin"), originalPoster = op)
        )

        // Empty query: frequency-ordered topic tags first, followed by deduplicated curated tags
        val emptySuggestions = buildBrowseTagSuggestions(topics, emptyList(), "")
        assertEquals("Linux", emptySuggestions[0].name)
        assertEquals("Rust", emptySuggestions[1].name)
        assertTrue(emptySuggestions.any { it.name == "OpenAI" })
        assertEquals(
            emptySuggestions.map { it.name.lowercase() }.distinct().size,
            emptySuggestions.size
        )

        // Query filtering + remote merge (deduped case-insensitively with remote count preserved)
        val merged = buildBrowseTagSuggestions(
            topics = topics,
            remoteTags = listOf(
                BrowseTagOption("linux", 4200),
                BrowseTagOption("linux-kernel", 88)
            ),
            query = "#lin"
        )
        assertEquals("Linux", merged.first().name)
        assertEquals(4200, merged.first().count)
        assertTrue(merged.any { it.name == "linux-kernel" && it.count == 88 })
        assertEquals(1, merged.count { it.name.equals("linux", ignoreCase = true) })
    }

    @Test
    fun searchBrowseTagsUsesSafeEndpointBackgroundHeaderAndFiveMinuteCache() = runTest {
        val requests = CopyOnWriteArrayList<Pair<String, Map<String, String>>>()
        UserApiKeyAuthManager.requireBrowserTransportOnly = true
        UserApiKeyAuthManager.webViewHttpExecutor = { url, _, _, headers ->
            requests.add(url to headers)
            200 to """
                {
                  "results": [
                    {"id": "openai", "text": "OpenAI", "name": "OpenAI", "count": 1280},
                    {"id": "openai-dup", "text": "openai", "count": 10},
                    {"id": "openwrt", "text": "OpenWrt", "count": 320}
                  ]
                }
            """.trimIndent()
        }

        // Blank / hash-only performs 0 requests
        assertTrue(LinuxDoRepository.searchBrowseTags("  # ").isEmpty())
        assertEquals(0, requests.size)

        val t0 = 1_000_000L
        val first = LinuxDoRepository.searchBrowseTags("#Open", nowMs = t0)
        assertEquals(listOf(BrowseTagOption("OpenAI", 1280), BrowseTagOption("OpenWrt", 320)), first)
        assertEquals(1, requests.size)
        val (url, headers) = requests.single()
        assertEquals("https://linux.do/tags/filter/search.json?q=Open", url)
        assertFalse(url.contains("filterForInput"), "Browse tag search must NOT pass filterForInput=true")
        assertFalse(url.contains("limit="), "Browse tag search must NOT pass limit=")
        assertEquals("true", headers["Discourse-Background"])

        // Within 5-minute TTL -> served from cache (case-insensitive key)
        val cached = LinuxDoRepository.searchBrowseTags("open", nowMs = t0 + 4L * 60_000L)
        assertEquals(first, cached)
        assertEquals(1, requests.size)

        // Past 5-minute TTL -> refreshes
        val refreshed = LinuxDoRepository.searchBrowseTags("open", nowMs = t0 + 5L * 60_000L + 1L)
        assertEquals(first, refreshed)
        assertEquals(2, requests.size)
    }

    @Test
    fun searchBrowseTagsSilentlyReturnsEmptyOn429ChallengeAndErrorsWithoutCachingFailure() = runTest {
        val calls = AtomicInteger(0)
        var mode = 429
        UserApiKeyAuthManager.requireBrowserTransportOnly = true
        UserApiKeyAuthManager.webViewHttpExecutor = { _, _, _, _ ->
            calls.incrementAndGet()
            when (mode) {
                429 -> 429 to """{"errors":["Too Many Requests"]}"""
                403 -> 403 to "<html><title>Just a moment...</title><div class=\"cf-turnstile\"></div></html>"
                500 -> throw IllegalStateException("offline")
                else -> 200 to """{"results":[{"name":"Docker","count":512}]}"""
            }
        }

        // 429 -> silent emptyList
        assertTrue(LinuxDoRepository.searchBrowseTags("docker", nowMs = 10_000L).isEmpty())
        assertEquals(1, calls.get())

        // Reset transient rate limit cooldown before testing CF challenge silent fallback
        LinuxDoRepository.clearTransientRateLimit()
        mode = 403
        assertTrue(LinuxDoRepository.searchBrowseTags("docker", nowMs = 20_000L).isEmpty())

        // Network exception -> silent emptyList
        LinuxDoRepository.clearChallengeCooldown()
        mode = 500
        assertTrue(LinuxDoRepository.searchBrowseTags("docker", nowMs = 30_000L).isEmpty())

        // Subsequent 200 succeeds because prior errors were NOT cached
        mode = 200
        val ok = LinuxDoRepository.searchBrowseTags("docker", nowMs = 40_000L)
        assertEquals(listOf(BrowseTagOption("Docker", 512)), ok)
    }
}
