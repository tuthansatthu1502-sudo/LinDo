package do_.linux.lindo

import do_.linux.lindo.core.network.CF_MITIGATED_CHALLENGE_PREFIX
import do_.linux.lindo.core.network.CfClearanceAuthority
import do_.linux.lindo.core.network.CookieSentinel
import do_.linux.lindo.core.network.DiscourseSessionPage
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.network.NetworkPolicyEngine
import do_.linux.lindo.core.network.UserApiKeyAuthManager
import do_.linux.lindo.core.network.VerifyFlightStep
import do_.linux.lindo.core.network.looksLikeCloudflareChallenge
import do_.linux.lindo.core.network.looksLikeCloudflareChallengeResponse
import do_.linux.lindo.core.network.readDiscourseSessionPage
import do_.linux.lindo.core.network.runVerifyFlightFinalization
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Audit F2 (a 2xx is never a Cloudflare challenge by body text) and F3 (the verify flight always finishes).
 */
class ChallengeStatusAndVerifyFinalizerRegressionTest {

    private val markdownQuotingTurnstile = """
        # 给 Discourse 站点接入 Turnstile

        ```html
        <script src="https://challenges.cloudflare.com/turnstile/v0/api.js" async defer></script>
        <div class="cf-turnstile" data-sitekey="xxx"></div>
        ```
        访问 /cdn-cgi/challenge-platform 时会看到 <title>Just a moment...</title>
    """.trimIndent()

    private val justAMomentHtml =
        "<!DOCTYPE html><html><head><title>Just a moment...</title></head><body><script>window._cf_chl_opt={};</script></body></html>"

    @BeforeTest
    fun setUp() {
        CookieSentinel.clearAll()
        CfClearanceAuthority.reset()
        NetworkPolicyEngine.resetForTesting()
        LinuxDoRepository.clearChallengeCooldown()
        LinuxDoRepository.clearTransientRateLimit()
        UserApiKeyAuthManager.logout()
        UserApiKeyAuthManager.webViewHttpExecutor = null
        UserApiKeyAuthManager.onRequestClearancePrewarm = null
        UserApiKeyAuthManager.requireBrowserTransportOnly = false
        UserApiKeyAuthManager.platformHandlesChallengeAndRateLimit = false
    }

    @AfterTest
    fun tearDown() = setUp()

    @Test
    fun statusAwareChallengeHelperOnlyTrustsChallengeStatusesOrTaggedBodies() {
        // The legacy body-only heuristic still matches the markdown (that is the bug surface)…
        assertTrue(looksLikeCloudflareChallenge(markdownQuotingTurnstile))
        // …but a 200 /raw markdown (or HTML page) mentioning the challenge host is never a challenge.
        assertFalse(looksLikeCloudflareChallengeResponse(200, markdownQuotingTurnstile))
        assertFalse(looksLikeCloudflareChallengeResponse(200, justAMomentHtml))
        assertFalse(looksLikeCloudflareChallengeResponse(204, markdownQuotingTurnstile))
        assertFalse(looksLikeCloudflareChallengeResponse(404, justAMomentHtml))
        assertFalse(looksLikeCloudflareChallengeResponse(502, justAMomentHtml))

        // Real challenge statuses still classify by body.
        assertTrue(looksLikeCloudflareChallengeResponse(403, justAMomentHtml))
        assertTrue(looksLikeCloudflareChallengeResponse(503, justAMomentHtml))
        assertTrue(looksLikeCloudflareChallengeResponse(429, justAMomentHtml))
        assertFalse(looksLikeCloudflareChallengeResponse(403, """{"errors":["not allowed"],"error_type":"invalid_access"}"""))
        assertFalse(looksLikeCloudflareChallengeResponse(403, ""))
        assertFalse(looksLikeCloudflareChallengeResponse(403, null))

        // A cf-mitigated tagged body is a challenge whatever the status says.
        assertTrue(looksLikeCloudflareChallengeResponse(429, "${CF_MITIGATED_CHALLENGE_PREFIX}<html>rate limited</html>"))
        assertTrue(looksLikeCloudflareChallengeResponse(200, "${CF_MITIGATED_CHALLENGE_PREFIX}{}"))
    }

    @Test
    fun sessionPageWithTurnstileMarkupStillParsesOn200() {
        val html = """
            <!doctype html>
            <html><head><script src="https://challenges.cloudflare.com/turnstile/v0/api.js" async defer></script></head>
            <body>
            <script id="data-preloaded" type="application/json">
              { "currentUser": "{\"id\":42,\"username\":\"jedilus\"}" }
            </script>
            </body></html>
        """.trimIndent()
        assertTrue(looksLikeCloudflareChallenge(html), "precondition: legacy heuristic matches the embedded Turnstile host")
        assertTrue(
            readDiscourseSessionPage(200, html) is DiscourseSessionPage.Authenticated,
            "A 200 page must not be rejected as a challenge just because it embeds Turnstile"
        )
        assertEquals(DiscourseSessionPage.Unknown, readDiscourseSessionPage(200, "${CF_MITIGATED_CHALLENGE_PREFIX}$html"))
        assertEquals(DiscourseSessionPage.Unknown, readDiscourseSessionPage(403, justAMomentHtml))
    }

    @Test
    fun raw200MarkdownMentioningChallengesNeverFalsifiesHealthyClearance() = runTest {
        val healthyCf = "cf_healthy_raw_markdown"
        CookieSentinel.syncFromAuthoritativeBrowserCookieString("_t=valid_session_t; cf_clearance=$healthyCf", verified = true)
        UserApiKeyAuthManager.recordWebSessionLogin(
            username = "tester",
            displayName = "Tester",
            avatarUrl = "",
            trustLevel = 2,
            userId = 7
        )
        UserApiKeyAuthManager.requireBrowserTransportOnly = true
        UserApiKeyAuthManager.platformHandlesChallengeAndRateLimit = true
        UserApiKeyAuthManager.webViewHttpExecutor = { url, _, _, _ ->
            when {
                url.contains("/posts/55.json") -> 200 to """{"id":55,"cooked":"<p>only cooked</p>"}"""
                url.contains("/raw/10/1") -> 200 to markdownQuotingTurnstile
                else -> 404 to "{}"
            }
        }

        val md = LinuxDoRepository.fetchPostRawMarkdown(postId = 55, topicId = 10, postNumber = 1)

        assertEquals(markdownQuotingTurnstile.trim(), md)
        assertFalse(CfClearanceAuthority.isChallenged(healthyCf), "A 200 body must never poison a healthy cf_clearance")
        assertFalse(LinuxDoRepository.isChallengeCooldownActive())
    }

    @Test
    fun verifyFlightFinishesEvenWhenPostPassSideEffectsThrow() = runTest {
        val ran = mutableListOf<String>()
        val failed = mutableListOf<String>()
        var finished = 0
        runVerifyFlightFinalization(
            steps = listOf(
                VerifyFlightStep("cookie_sync") { ran += "cookie_sync" },
                VerifyFlightStep("refresh_origin") { error("WebView destroyed") },
                VerifyFlightStep("clear_cooldown") { ran += "clear_cooldown" }
            ),
            onStepFailed = { name, _ -> failed += name },
            finishFlight = { finished++ }
        )
        assertEquals(listOf("cookie_sync", "clear_cooldown"), ran, "a failing step must not skip later steps")
        assertEquals(listOf("refresh_origin"), failed)
        assertEquals(1, finished)
    }

    @Test
    fun verifyFlightFinishesEvenWhenStepEscapesWithErrorOrLoggerThrows() = runTest {
        var finished = 0
        assertFailsWith<StackOverflowError> {
            runVerifyFlightFinalization(
                steps = listOf(VerifyFlightStep("boom") { throw StackOverflowError() }),
                onStepFailed = { _, _ -> },
                finishFlight = { finished++ }
            )
        }
        assertEquals(1, finished)

        runVerifyFlightFinalization(
            steps = listOf(VerifyFlightStep("bad") { error("x") }),
            onStepFailed = { _, _ -> error("logger broken") },
            finishFlight = { finished++ }
        )
        assertEquals(2, finished)
    }

    @Test
    fun verifyCoordinatorIsReleasedWhenFinalizationStepThrows() = runTest {
        val coordinator = NetworkPolicyEngine.verifyCoordinator
        val decision = coordinator.joinOrStart(
            requested = do_.linux.lindo.core.network.VerifyPresentation.MANUAL,
            nowMs = System.currentTimeMillis()
        )
        val leader = decision as? do_.linux.lindo.core.network.VerifyJoin.Leader ?: return@runTest
        assertTrue(coordinator.isActive())
        runVerifyFlightFinalization(
            steps = listOf(VerifyFlightStep("refresh_origin") { throw IllegalStateException("destroyed view") }),
            onStepFailed = { _, _ -> },
            finishFlight = {
                coordinator.finishFlight(
                    round = leader.round,
                    passed = true,
                    finalPresentation = do_.linux.lindo.core.network.VerifyPresentation.MANUAL
                )
            }
        )
        assertFalse(coordinator.isActive(), "a throwing post-pass step must never leave the verify round active")
    }
}
