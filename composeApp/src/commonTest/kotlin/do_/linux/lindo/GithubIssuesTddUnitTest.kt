package do_.linux.lindo

import do_.linux.lindo.core.connect.ScreenTrackEngine
import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.model.shouldHideInlinedChildFloor
import do_.linux.lindo.core.network.AndroidVerificationEnginePolicy
import do_.linux.lindo.core.network.NetworkPolicyEngine
import do_.linux.lindo.core.update.AppUpdateManager
import do_.linux.lindo.core.update.MobileUpdateInfo
import do_.linux.lindo.ui.CustomizationPreferences
import do_.linux.lindo.ui.floorForVerticalScrubberFraction
import do_.linux.lindo.ui.verticalScrubberFractionForFloor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GithubIssuesTddUnitTest {

    @Test
    fun issue47_stalePagesManifestDoesNotMaskNewerReleaseManifest() {
        val stalePages = MobileUpdateInfo(
            hasUpdate = false,
            currentVersionName = "1.1.73",
            currentVersionCode = 222,
            latestVersionName = "1.1.73",
            latestVersionCode = 222,
            apkUrl = "",
            sha256 = "",
            sizeBytes = 0L,
            notes = emptyList(),
            updatedAt = "2026-12-19"
        )
        val freshRelease = MobileUpdateInfo(
            hasUpdate = true,
            currentVersionName = "1.1.73",
            currentVersionCode = 222,
            latestVersionName = "1.1.74",
            latestVersionCode = 223,
            apkUrl = "https://github.com/lucaslus/LinDo/releases/download/v1.1.74/lindo-1.1.74-build223.apk",
            sha256 = "a".repeat(64),
            sizeBytes = 21_000_000L,
            notes = listOf("fix"),
            updatedAt = "2026-12-20"
        )
        val picked = AppUpdateManager.pickFreshestUpdateCandidate(listOf(stalePages, freshRelease))
        assertTrue(picked != null && picked.hasUpdate)
        assertEquals("1.1.74", picked.latestVersionName)

        val onlyStale = AppUpdateManager.pickFreshestUpdateCandidate(listOf(stalePages))
        assertTrue(onlyStale != null)
        assertFalse(onlyStale.hasUpdate)
    }

    @Test
    fun issue47_withCacheBustQueryAppendsTimestampCleanly() {
        assertEquals(
            "https://lucaslus.github.io/LinDo/update-manifest.json?_t=12345",
            AppUpdateManager.withCacheBustQuery("https://lucaslus.github.io/LinDo/update-manifest.json", 12345L)
        )
        assertEquals(
            "https://example.com/update-manifest.json?foo=bar&_t=99",
            AppUpdateManager.withCacheBustQuery("https://example.com/update-manifest.json?foo=bar", 99L)
        )
    }

    @Test
    fun issue45_shouldHideInlinedChildFloorRules() {
        fun sample(id: Int, num: Int, replyTo: Int? = null, replyCount: Int = 0) = PostItemModel(
            id = id,
            topicId = 1,
            postNumber = num,
            userId = num,
            username = "u$num",
            displayName = "U$num",
            avatarTemplate = "",
            createdAtText = "1m",
            cookedHtml = "<p>$num</p>",
            replyToPostNumber = replyTo,
            replyCount = replyCount
        )
        val leaf = sample(3, 3, replyTo = 2, replyCount = 0)
        assertTrue(
            shouldHideInlinedChildFloor(
                post = leaf,
                flatPostStreamLayout = false,
                filtered = false,
                expandedParentIds = setOf(2),
                parentPostByFloor = mapOf(2 to sample(2, 2, replyCount = 1)),
                localChildCountByFloor = mapOf(2 to 1),
                renderedInlineReplyIdsByParent = mapOf(2 to setOf(3)),
                activeJumpFloors = emptySet()
            )
        )
        // Flat layout -> never hide
        assertFalse(
            shouldHideInlinedChildFloor(
                post = leaf,
                flatPostStreamLayout = true,
                filtered = false,
                expandedParentIds = setOf(2),
                parentPostByFloor = mapOf(2 to sample(2, 2, replyCount = 1)),
                localChildCountByFloor = mapOf(2 to 1),
                renderedInlineReplyIdsByParent = mapOf(2 to setOf(3)),
                activeJumpFloors = emptySet()
            )
        )
        // Has grandchildren -> never hide
        assertFalse(
            shouldHideInlinedChildFloor(
                post = leaf.copy(replyCount = 1),
                flatPostStreamLayout = false,
                filtered = false,
                expandedParentIds = setOf(2),
                parentPostByFloor = mapOf(2 to sample(2, 2, replyCount = 1)),
                localChildCountByFloor = mapOf(2 to 1),
                renderedInlineReplyIdsByParent = mapOf(2 to setOf(3)),
                activeJumpFloors = emptySet()
            )
        )
        // Active jump target -> never hide
        assertFalse(
            shouldHideInlinedChildFloor(
                post = leaf,
                flatPostStreamLayout = false,
                filtered = false,
                expandedParentIds = setOf(2),
                parentPostByFloor = mapOf(2 to sample(2, 2, replyCount = 1)),
                localChildCountByFloor = mapOf(2 to 1),
                renderedInlineReplyIdsByParent = mapOf(2 to setOf(3)),
                activeJumpFloors = setOf(3)
            )
        )
    }

    @Test
    fun issue29_verticalFloorScrubberMathAndDefaultOff() {
        assertFalse(CustomizationPreferences().verticalFloorScrubber)
        assertEquals(0f, verticalScrubberFractionForFloor(1, 100))
        assertEquals(1f, verticalScrubberFractionForFloor(100, 100))
        assertEquals(0f, verticalScrubberFractionForFloor(1, 1))
        assertEquals(1, floorForVerticalScrubberFraction(0f, 100))
        assertEquals(51, floorForVerticalScrubberFraction(0.5f, 101))
        assertEquals(100, floorForVerticalScrubberFraction(1f, 100))
        assertEquals(1, floorForVerticalScrubberFraction(-0.5f, 50))
        assertEquals(50, floorForVerticalScrubberFraction(1.5f, 50))
    }

    @Test
    fun timingsVerifyStability_directChallengeReloadSnoozeAndBackoff() {
        // 1. Direct challenge start when unresolved timings challenge exists with empty clearances
        assertTrue(
            AndroidVerificationEnginePolicy.shouldStartDirectlyAtChallengeRoute(
                forumUrl = "https://linux.do/",
                currentClearances = emptySet(),
                isHardChallenged = { false },
                hasUnresolvedWriteChallenge = false,
                shouldRecheckReadAfterVpnChange = false,
                hasUnresolvedTimingsChallenge = true
            )
        )

        // 2. Reload during fresh-clearance session does NOT prematurely complete on unchallenged root HTML
        assertEquals(
            AndroidVerificationEnginePolicy.ForumDocumentVerificationDecision.ESCALATE_TO_CHALLENGE_ROUTE,
            AndroidVerificationEnginePolicy.evaluateForumDocumentCompletion(
                challengeObserved = false,
                pageFinished = true,
                hasHealthyClearance = false,
                challengeFallbackAttempted = false,
                reloadedAfterChallenge = true,
                freshClearanceRotated = false,
                recheckReadAfterVpnChange = false,
                requireFreshClearance = true
            )
        )

        // 3. NetworkPolicyEngine snooze & unresolved-verify suppression
        NetworkPolicyEngine.resetReadingSyncChallengeState()
        assertFalse(NetworkPolicyEngine.hasUnresolvedTimingsChallenge())
        assertFalse(NetworkPolicyEngine.noteTimingsHardChallenge("cf_old", nowMs = 1_000L))
        assertFalse(NetworkPolicyEngine.noteTimingsHardChallenge("cf_old", nowMs = 1_000L))
        assertTrue(NetworkPolicyEngine.noteTimingsHardChallenge("cf_old", nowMs = 1_000L))
        assertTrue(NetworkPolicyEngine.readingSyncVerifyNeeded)
        assertTrue(NetworkPolicyEngine.hasUnresolvedTimingsChallenge())

        // Dismiss on cf_old -> purging cf_clearance to null keeps it snoozed on same network within 30m
        NetworkPolicyEngine.dismissReadingSyncVerifyHint("cf_old", nowMs = 1_000L)
        assertFalse(NetworkPolicyEngine.readingSyncVerifyNeeded)
        assertFalse(NetworkPolicyEngine.noteTimingsHardChallenge(null, nowMs = 2_000L))
        assertFalse(NetworkPolicyEngine.noteTimingsHardChallenge(null, nowMs = 2_000L))
        assertFalse(NetworkPolicyEngine.noteTimingsHardChallenge(null, nowMs = 2_000L))
        assertFalse(NetworkPolicyEngine.readingSyncVerifyNeeded)

        // A brand new non-empty ticket still notifies
        assertFalse(NetworkPolicyEngine.noteTimingsHardChallenge("cf_brand_new", nowMs = 3_000L))
        assertFalse(NetworkPolicyEngine.noteTimingsHardChallenge("cf_brand_new", nowMs = 3_000L))
        assertTrue(NetworkPolicyEngine.noteTimingsHardChallenge("cf_brand_new", nowMs = 3_000L))
        assertTrue(NetworkPolicyEngine.readingSyncVerifyNeeded)

        // Armed manual verify finishing without pass snoozes for 15m
        NetworkPolicyEngine.armReadingSyncForceVerify()
        NetworkPolicyEngine.onVerificationFinishedWithoutPass(nowMs = 10_000L)
        assertFalse(NetworkPolicyEngine.noteTimingsHardChallenge(null, nowMs = 20_000L))
        assertFalse(NetworkPolicyEngine.noteTimingsHardChallenge(null, nowMs = 20_000L))
        assertFalse(NetworkPolicyEngine.noteTimingsHardChallenge(null, nowMs = 20_000L))
        assertFalse(NetworkPolicyEngine.readingSyncVerifyNeeded)

        // After 16m, it may notify again
        val after16m = 10_000L + 16L * 60_000L
        assertFalse(NetworkPolicyEngine.noteTimingsHardChallenge(null, nowMs = after16m))
        assertFalse(NetworkPolicyEngine.noteTimingsHardChallenge(null, nowMs = after16m))
        assertTrue(NetworkPolicyEngine.noteTimingsHardChallenge(null, nowMs = after16m))
        assertTrue(NetworkPolicyEngine.readingSyncVerifyNeeded)
        NetworkPolicyEngine.resetReadingSyncChallengeState()

        // 4. ScreenTrackEngine exponential backoff for consecutive verification blocks
        assertEquals(90_000L, ScreenTrackEngine.verificationBlockDelayMsForStreak(1))
        assertEquals(90_000L, ScreenTrackEngine.verificationBlockDelayMsForStreak(2))
        assertEquals(90_000L, ScreenTrackEngine.verificationBlockDelayMsForStreak(3))
        assertEquals(180_000L, ScreenTrackEngine.verificationBlockDelayMsForStreak(4))
        assertEquals(360_000L, ScreenTrackEngine.verificationBlockDelayMsForStreak(5))
        assertEquals(600_000L, ScreenTrackEngine.verificationBlockDelayMsForStreak(6))
        assertEquals(600_000L, ScreenTrackEngine.verificationBlockDelayMsForStreak(10))
    }
}
