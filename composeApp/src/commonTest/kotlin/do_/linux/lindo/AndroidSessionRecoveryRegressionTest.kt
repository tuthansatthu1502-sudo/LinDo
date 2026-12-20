package do_.linux.lindo

import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import do_.linux.lindo.core.network.*
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.*
import kotlinx.coroutines.*

class AndroidSessionRecoveryRegressionTest {
    private val fixture = Issue9SafetyTest()
    private val auth = UserApiKeyAuthManager
    private val repo = LinuxDoRepository
    private val oldGate = repo.postForegroundBgGateMs
    private val user = AuthenticatedUserProfile(1, "alpha", "A")
    private val session = "https://linux.do/session/current.json"
    private val valid = 200 to """{"current_user":{"id":1,"username":"alpha"}}"""

    @BeforeTest fun setup() {
        fixture.setup()
        repo.postForegroundBgGateMs = 0
        LinDoDiagnosticLogger.resetForTest()
        auth.restorePersistedSession(user, null, "_t=saved")
    }

    @AfterTest fun reset() {
        repo.postForegroundBgGateMs = oldGate
        fixture.reset()
        LinDoDiagnosticLogger.resetForTest()
    }

    @Test fun diagnosticsCorrelateAccountsWithoutIncludingTheLoginGrant() {
        val logger = LinDoDiagnosticLogger
        val account = logger.accountTag(" ALPHA ")
        assertEquals(account, logger.accountTag())
        assertNotEquals(account, logger.accountTag("beta"))
        assertEquals("unknown", logger.accountTag("linuxdo_user"))
        val grant = QrLoginManager.encodePayload("private-key", "private-otp", "alpha")
        assertEquals("lindo://qr-login?<REDACTED>", logger.sanitizeUrl(grant))
        assertEquals("received lindo://qr-login?<REDACTED>", logger.redactSecrets("received $grant"))
        for (prefix in listOf("lindo://qr-login/", "lindo:///qr-login/", "LINDO:/qr-login/sub")) {
            val uri = grant.replace("lindo://qr-login", prefix)
            assertIs<QrParseResult.Valid>(QrLoginManager.parsePayload(uri))
            val safe = "lindo://qr-login?<REDACTED>"
            assertEquals(safe, logger.sanitizeUrl(uri))
            assertEquals(safe, logger.redactSecrets(uri))
            assertEquals(safe, logger.redactSecrets(uri.replace("private-key", "<REDACTED>")))
            assertEquals(safe, logger.redactSecrets(safe))
        }
        val report = logger.buildExportReport()
        assertContains(report, "account=$account")
        assertFalse(report.contains("_t=saved"))
        assertFalse(report.contains("alpha"))
    }

    @Test fun profileNameAndOtherCookiesCannotAuthorizeAColdStart() {
        auth.logout()
        auth.restorePersistedSession(user, null, "_forum_session=fs; _rt=runtime")
        assertFalse(auth.isAuthorized())
        assertNull(auth.currentUser)
        auth.restorePersistedSession(user, "api-key", null)
        assertTrue(auth.isAuthorized())
        assertEquals(user, auth.currentUser)
    }

    @Test fun emptyOrShadowBrowserCookiesDoNotDestroyTheSnapshotOrPoisonFallback() {
        val generation = auth.sessionGeneration
        CookieSentinel.syncFromAuthoritativeBrowserCookieString("_rt=runtime; _t=")
        assertEquals("saved", CookieSentinel.resolveWinningCookies()["_t"]?.value)
        CookieSentinel.syncFromAuthoritativeBrowserCookieString("_t=saved; _t=shadow; _t=demo_session_token")
        assertNull(CookieSentinel.consumeFallbackTToken(generation, "saved"))
        val live = "_t=rotated; _t=; _t=demo_session_token"
        assertEquals("_t=rotated", sessionCookiesForRestore(live, "_t=stale"))
        CookieSentinel.syncFromAuthoritativeBrowserCookieString(live)
        assertEquals("rotated", CookieSentinel.resolveWinningCookies()["_t"]?.value)
        assertEquals("saved", CookieSentinel.consumeFallbackTToken(generation, "rotated"))
        assertNull(CookieSentinel.consumeFallbackTToken(generation, "rotated"))
        auth.logout()
        assertFalse(auth.hasValidWebSessionCookie())
        assertFalse(repo.noteBrowserSessionLoss("rotated", generation, false))
    }

    @Test fun onlyASessionCheckCanRestoreAnUnprovenTokenAndNeverAfterRejection() {
        val generation = auth.sessionGeneration
        val guard = repo.sessionReseedGuard
        assertTrue(repo.noteBrowserSessionLoss("saved", generation, false))
        assertFalse(guard.canRestore("saved", generation))
        assertTrue(guard.canRestore("saved", generation, forSessionProbe = true))
        assertTrue(repo.noteBrowserSessionLoss("saved", generation, true))
        assertFalse(guard.canRestore("saved", generation, forSessionProbe = true))
        CookieSentinel.syncFromAuthoritativeBrowserCookieString("_t=rotated")
        assertFalse(repo.noteBrowserSessionLoss("saved", generation, true))
        assertFalse(repo.isBrowserSessionPending())
        auth.onSessionAuthenticated(user, "_t=saved")
        assertFalse(repo.noteBrowserSessionLoss("saved", generation, true))
        assertTrue(guard.canRestore("saved", auth.sessionGeneration))
        assertFalse(repo.isBrowserSessionPending())
    }

    @Test fun postVerifyProbeReachesTheAndroidGateOnceAndNeverSendsPrivateWritesWhilePending() = runBlocking {
        val calls = CopyOnWriteArrayList<String>()
        val gate = CompletableDeferred<Unit>()
        auth.webViewHttpExecutor = { url, method, _, headers ->
            val probe = currentCoroutineContext()[ActiveCallDeadlineContext]?.sessionCheck
            calls += "$url:$probe:" + headers["Discourse-Background"]
            gate.await()
            repo.backgroundBridgePause(method, url) ?: valid
        }
        repo.armPostVerifyBackgroundQuietWindow()
        assertNotNull(repo.backgroundDispatchPause("GET", "https://linux.do/site.json"))
        assertTrue(repo.noteBrowserSessionLoss("saved", auth.sessionGeneration, false))
        repo.noteBackgroundChallengeCooldown(isWrite = false)
        repo.resumePendingSessionCheck()
        delay(100)
        assertTrue(calls.isEmpty())
        repo.clearLocalChallengeRateLimitCooldown()
        repeat(5) { repo.resumePendingSessionCheck(afterVerification = true) }
        assertFailsWith<ApiMutationException> { repo.requireConfirmedWriteSession() }
        assertEquals(ApiFailureKind.Authentication, assertFailsWith<ApiReadException> {
            checkedApiBody(repo.localSessionCheck)
        }.kind)
        repo.refreshUnreadNotifications(background = true)
        withTimeout(6_000) { while (calls.isEmpty()) delay(10) }
        gate.complete(Unit)
        withTimeout(4_000) { while (repo.isBrowserSessionPending()) delay(10) }
        assertEquals(listOf("$session:auth-denial:true"), calls.toList())
        repo.requireConfirmedWriteSession()
        assertTrue(auth.isAuthorized())
        assertFalse(NetworkPolicyEngine.verifyAttentionNeeded)
    }

    @Test fun twoRealDenialsAndGuestPageStillExpireTheSessionDuringQuietWindow() = runBlocking {
        val calls = CopyOnWriteArrayList<String>()
        auth.webViewHttpExecutor = { url, method, _, _ ->
            val probe = currentCoroutineContext()[ActiveCallDeadlineContext]?.sessionCheck
            calls += "$url:$probe"
            repo.backgroundBridgePause(method, url) ?: if (url == session) 404 to ""
            else 200 to """<html class="anon"><script id="data-preloaded">{"site":{}}</script></html>"""
        }
        repo.armPostVerifyBackgroundQuietWindow()
        assertTrue(repo.noteBrowserSessionLoss("saved", auth.sessionGeneration, false))
        val previous = auth.onPrepareManualRecovery
        try {
            // A topic GET finishes between the 404 and the next session check.
            // Exercise this ordering in the existing test without an extra timer.
            auth.onPrepareManualRecovery = {
                assertTrue(repo.noteBrowserSessionLoss("saved", auth.sessionGeneration, false))
                repo.resumePendingSessionCheck()
            }
            repo.resumePendingSessionCheck()
            withTimeout(9_000) { while (auth.isAuthorized()) delay(20) }
        } finally {
            auth.onPrepareManualRecovery = previous
        }
        assertEquals(listOf("$session:auth-denial", "$session:confirm", "https://linux.do/:null"), calls.toList())
        assertFalse(auth.hasValidWebSessionCookie())
    }

    @Test fun aRealChallengeKeepsTheAccountPendingWithoutOpeningVerification() = runBlocking {
        val calls = CopyOnWriteArrayList<String>()
        auth.webViewHttpExecutor = { url, _, _, headers ->
            calls += "$url:" + headers["Discourse-Background"]
            429 to "${CF_MITIGATED_CHALLENGE_PREFIX}<html>Just a moment...</html>"
        }
        assertTrue(repo.noteBrowserSessionLoss("saved", auth.sessionGeneration, false))
        repo.resumePendingSessionCheck()
        withTimeout(6_000) { while (!repo.isBackgroundChallengeCooldownActive()) delay(10) }
        assertTrue(repo.isBrowserSessionPending())
        assertTrue(auth.isAuthorized())
        assertFalse(NetworkPolicyEngine.verifyAttentionNeeded)
        assertNotNull(repo.backgroundDispatchPause("GET", session, "auth-denial"))
        assertEquals(listOf("$session:true"), calls.toList())
        assertTrue(LinDoDiagnosticLogger.snapshot().any { it.summary.contains("429") })
    }

    @Test fun homeMissAllowsANewerPrivateResponseToProveLogin() = runBlocking {
        val calls = CopyOnWriteArrayList<String>()
        auth.webViewHttpExecutor = { url, _, _, _ ->
            calls += url.substringBefore('?')
            if (url == session) 404 to "" else 200 to """{"notifications":[]}"""
        }
        repo.confirmHomeSession()
        assertTrue(repo.isBrowserSessionPending())
        assertFalse(repo.sessionReseedGuard.canRestore("saved", auth.sessionGeneration, forSessionProbe = true))
        repo.refreshUnreadNotifications(background = true)
        assertFalse(repo.isBrowserSessionPending())
        repo.requireConfirmedWriteSession()
        assertEquals(listOf(session, "https://linux.do/notifications.json"), calls.toList())
    }

    @Test fun notificationDispatchedBeforeHomeDenialCannotReleaseTheHold() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        var reads = 0
        auth.webViewHttpExecutor = { url, _, _, _ ->
            if (url == session) 404 to "" else {
                if (++reads == 1) {
                    started.complete(Unit)
                    finish.await()
                }
                200 to """{"notifications":[]}"""
            }
        }
        val old = async { repo.refreshUnreadNotifications(background = false) }
        try {
            withTimeout(4_000) { started.await() }
            repo.confirmHomeSession()
            assertTrue(repo.isBrowserSessionPending())
        } finally {
            finish.complete(Unit)
        }
        old.await()
        assertTrue(repo.isBrowserSessionPending())
        assertFalse(repo.sessionReseedGuard.canRestore("saved", auth.sessionGeneration, true))
        repo.refreshUnreadNotifications(background = false)
        assertFalse(repo.isBrowserSessionPending())
        assertEquals(2, reads)
    }

    @Test fun freshPrivateReadCannotJoinRequestFromBeforeTheDenial() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        var reads = 0
        auth.webViewHttpExecutor = { url, _, _, _ ->
            if (url == session) 404 to "" else {
                if (++reads == 1) {
                    started.complete(Unit)
                    finish.await()
                }
                200 to """{"notifications":[]}"""
            }
        }
        val old = async { repo.refreshUnreadNotifications(background = false) }
        try {
            withTimeout(4_000) { started.await() }
            repo.confirmHomeSession()
            assertTrue(repo.isBrowserSessionPending())
            assertEquals(0, withTimeout(4_000) { repo.refreshUnreadNotifications(background = false) })
            assertEquals(2, reads)
            assertFalse(repo.isBrowserSessionPending())
        } finally {
            finish.complete(Unit)
        }
        assertNull(old.await())
    }

    @Test fun oldSessionSuccessCannotReleaseANewerLogoutEvenWhenNextCheckFails() = runBlocking<Unit> {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        var probes = 0
        auth.webViewHttpExecutor = { url, _, _, _ ->
            assertEquals(session, url)
            if (++probes == 1) {
                started.complete(Unit)
                finish.await()
                valid
            } else 503 to "transient"
        }
        val old = async { repo.confirmHomeSession() }
        try {
            withTimeout(4_000) { started.await() }
            assertTrue(repo.noteBrowserSessionLoss("saved", auth.sessionGeneration, sessionDenied = true))
        } finally {
            finish.complete(Unit)
        }
        old.await()
        assertTrue(repo.isBrowserSessionPending())
        assertFalse(repo.sessionReseedGuard.canRestore("saved", auth.sessionGeneration, true))
        repo.fetchCurrentUserProfile(background = true)
        assertEquals(2, probes)
        assertTrue(repo.isBrowserSessionPending())
        assertFailsWith<ApiMutationException> { repo.requireBrowserWriteCredential(true, false) }
    }

    @Test fun mismatchedHomeAccountBlocksPrivateTrafficAndSurvivesRotationUntilIdentityMatches() = runBlocking {
        val calls = CopyOnWriteArrayList<String>()
        var response = 200 to """{"current_user":{"id":2,"username":"beta"}}"""
        auth.webViewHttpExecutor = { url, _, _, _ ->
            calls += url
            if (url == session) response else 200 to "{}"
        }
        repo.confirmHomeSession()
        assertTrue(repo.hasAccountMismatch())
        assertTrue(repo.isBrowserSessionPending())
        assertEquals(user, auth.currentUser)
        assertNull(repo.refreshUnreadNotifications(background = false))
        assertFailsWith<ApiMutationException> { repo.requireBrowserWriteCredential(true, false) }
        assertEquals(listOf(session), calls.toList())
        CookieSentinel.syncFromAuthoritativeBrowserCookieString("_t=rotated")
        assertTrue(repo.isBrowserSessionPending())
        assertFalse(repo.sessionReseedGuard.canRestore("rotated", auth.sessionGeneration, true))
        response = valid
        assertEquals("alpha", repo.fetchCurrentUserProfile()?.username)
        assertFalse(repo.hasAccountMismatch())
        assertFalse(repo.isBrowserSessionPending())
        repo.requireBrowserWriteCredential(true, false)
    }

    @Test fun fullProfileRejectsDifferentIdEvenWithIdenticalNameAndAllowsExplicitSwitch() = runBlocking {
        val calls = CopyOnWriteArrayList<String>()
        auth.webViewHttpExecutor = { url, _, _, _ ->
            calls += url
            200 to """{"current_user":{"id":2,"username":"alpha"}}"""
        }
        assertNull(repo.fetchCurrentUserProfile())
        assertEquals(listOf(session), calls.toList())
        assertEquals(user, auth.currentUser)
        assertTrue(repo.isBrowserSessionPending())
        assertNull(auth.fullProfileCache)
        auth.onSessionAuthenticated(AuthenticatedUserProfile(2, "beta", "B"), "_t=new")
        assertFalse(repo.hasAccountMismatch())
        repo.requireBrowserWriteCredential(true, false)
    }

    @Test fun rejectedManualImportPreservesMismatchAndOnlyVerifiedImportMaySwitchAccounts() = runBlocking {
        val calls = CopyOnWriteArrayList<String>()
        auth.webViewHttpExecutor = { url, _, _, _ ->
            calls += url
            if (CookieSentinel.resolveWinningCookies()["_t"]?.value == "rejected") {
                403 to """{"error_type":"not_logged_in"}"""
            } else 200 to """{"current_user":{"id":2,"username":"beta"}}"""
        }
        repo.confirmHomeSession()
        assertTrue(repo.hasAccountMismatch())
        assertTrue(repo.importManualAuthInput("Cookie: _t=rejected").isFailure)
        assertEquals(user, auth.currentUser)
        assertEquals("saved", CookieSentinel.resolveWinningCookies()["_t"]?.value)
        assertTrue(repo.hasAccountMismatch())
        val accepted = repo.importManualAuthInput("Cookie: _t=approved").getOrThrow()
        assertEquals("beta", accepted.username)
        assertEquals(2, auth.currentUser?.userId)
        assertFalse(repo.isBrowserSessionPending())
        assertEquals(List(3) { session }, calls.toList())
        repo.requireBrowserWriteCredential(true, false)
    }

    @Test fun explicitLogoutOn403OrEmptyCookieReadCannotReseedAndPreflightCannotDeny() {
        val policy = AndroidVerificationEnginePolicy
        assertFalse(policy.isTargetLogout(true, false, "csrf", true))
        assertFalse(policy.isTargetLogout(true, false, "local", false))
        assertFalse(policy.isTargetLogout(true, true, "target", true))
        val header = policy.isTargetLogout(true, false, "target", true)
        assertTrue(header)
        for (status in listOf(200, 401, 403)) {
            assertTrue(policy.shouldSchedulePassiveAuthCheckAfterResponse(
                header, true, "saved", null, status, false, latestCookiesNonBlank = false))
            assertFalse(policy.shouldSchedulePassiveAuthCheckAfterResponse(
                header, true, "saved", "new", status, false, latestCookiesNonBlank = true))
            assertFalse(policy.shouldSchedulePassiveAuthCheckAfterResponse(
                header, true, "saved", null, status, true, latestCookiesNonBlank = false))
        }
        assertTrue(repo.noteBrowserSessionLoss("saved", auth.sessionGeneration, header))
        assertFalse(repo.sessionReseedGuard.canRestore("saved", auth.sessionGeneration, forSessionProbe = true))
        CookieSentinel.syncFromAuthoritativeBrowserCookieString("_t=next")
        assertTrue(repo.noteBrowserSessionLoss("next", auth.sessionGeneration, true))
        val fallback = assertNotNull(CookieSentinel.consumeFallbackTToken(auth.sessionGeneration, "next"))
        assertFalse(repo.sessionReseedGuard.canRestore(fallback, auth.sessionGeneration))
    }

    @Test fun verificationCannotOverrideAServerWaitOrCarryAProbeToANewLogin() = runBlocking {
        val calls = CopyOnWriteArrayList<String>()
        auth.webViewHttpExecutor = { url, _, _, _ -> calls += url; 404 to "" }
        repo.recordBackgroundReadRateLimit("60", null)
        assertTrue(repo.noteBrowserSessionLoss("saved", auth.sessionGeneration, false))
        repo.resumePendingSessionCheck(afterVerification = true)
        assertNotNull(repo.backgroundDispatchPause("GET", session, "auth-denial"))
        assertFailsWith<ApiMutationException> { repo.requireConfirmedWriteSession() }
        auth.onSessionAuthenticated(user, "_t=new-login")
        assertFalse(repo.isBrowserSessionPending())
        repo.requireConfirmedWriteSession()
        assertTrue(calls.isEmpty())
    }

    @Test fun localQuietPeriodIsNotACloudflareOrHttp429Failure() = runBlocking {
        var calls = 0
        auth.webViewHttpExecutor = { url, method, _, _ ->
            ++calls
            repo.armPostVerifyBackgroundQuietWindow()
            repo.backgroundBridgePause(method, url)
        }
        repo.confirmHomeSession()
        assertEquals(1, calls)
        val entries = LinDoDiagnosticLogger.snapshot()
        assertTrue(entries.any { it.summary.contains("post_verify_quiet") })
        assertTrue(entries.any { it.summary.contains("outcome=local-pause sent=false") })
        assertFalse(entries.any { it.summary.contains("429") })
        assertFalse(repo.isRateLimitedNow())
        assertFalse(NetworkPolicyEngine.verifyAttentionNeeded)
    }

    @Test fun sameSessionRotationDuringSuspectProbeProfileSubReadsAndPostMissNotificationsPreservesLogin() = runBlocking {
        // 1. Cold-start / suspect token rotated during /session/current.json AND again during /notifications.json sub-read
        assertTrue(repo.noteBrowserSessionLoss("saved", auth.sessionGeneration, sessionDenied = false))
        assertTrue(repo.isBrowserSessionPending())
        auth.webViewHttpExecutor = { url, _, _, _ ->
            when {
                url == session -> {
                    CookieSentinel.syncFromAuthoritativeBrowserCookieString("_t=rotated1")
                    valid
                }
                url.contains("/notifications.json") -> {
                    CookieSentinel.syncFromAuthoritativeBrowserCookieString("_t=rotated2")
                    200 to """{"notifications":[]}"""
                }
                else -> 200 to "{}"
            }
        }
        val profile = repo.fetchCurrentUserProfile()
        assertEquals("alpha", profile?.username)
        assertFalse(repo.isBrowserSessionPending())
        assertFalse(repo.sessionReseedGuard.checking.value)
        repo.requireConfirmedWriteSession()

        // 2. Passive home miss followed by /notifications.json 200 that rotates _t ("miss_origin" -> "rotated3")
        auth.restorePersistedSession(user, null, "_t=miss_origin")
        auth.webViewHttpExecutor = { url, _, _, _ ->
            when {
                url == session -> 404 to ""
                url.contains("/notifications.json") -> {
                    CookieSentinel.syncFromAuthoritativeBrowserCookieString("_t=rotated3")
                    200 to """{"notifications":[]}"""
                }
                else -> 200 to "{}"
            }
        }
        repo.confirmHomeSession()
        assertTrue(repo.isBrowserSessionPending())
        val page = repo.fetchUserNotificationsPage()
        assertTrue(page.items.isEmpty())
        assertFalse(repo.isBrowserSessionPending())
        assertTrue(auth.isAuthorized())
    }
}
