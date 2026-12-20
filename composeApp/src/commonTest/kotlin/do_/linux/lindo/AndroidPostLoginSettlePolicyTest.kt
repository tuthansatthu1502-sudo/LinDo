package do_.linux.lindo

import do_.linux.lindo.core.network.AndroidPostLoginSettlePolicy
import do_.linux.lindo.core.network.AndroidPostLoginSettlePolicy.Decision
import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidPostLoginSettlePolicyTest {

    @Test
    fun abortsImmediatelyWhenSessionGenerationOrAuthStateChanges() {
        assertEquals(
            Decision.AbortSessionChanged,
            AndroidPostLoginSettlePolicy.evaluateSettleTick(
                parkedElapsedMs = 750L,
                pageFinishedElapsedMs = 750L,
                rtRotatedWhileParked = true,
                sessionStillMatches = false
            )
        )
    }

    @Test
    fun waitsForOnPageFinishedWhenSlowCellularScriptsAreStillDownloadingAfterModalClose() {
        // Reproduces @7379 Sessions #1 and #2: modal closed at ~7.2s before onPageFinished fired.
        // Even at 7.5s parked, must NOT terminate early while pageFinishedElapsedMs == null.
        assertEquals(
            Decision.Continue,
            AndroidPostLoginSettlePolicy.evaluateSettleTick(
                parkedElapsedMs = 7_500L,
                pageFinishedElapsedMs = null,
                rtRotatedWhileParked = false,
                sessionStillMatches = true
            )
        )
        // Once onPageFinished fires and _rt rotates, waits MIN_POST_FINISH_SETTLE_MS (3s) then completes.
        assertEquals(
            Decision.Continue,
            AndroidPostLoginSettlePolicy.evaluateSettleTick(
                parkedElapsedMs = 9_000L,
                pageFinishedElapsedMs = 1_500L,
                rtRotatedWhileParked = true,
                sessionStillMatches = true
            )
        )
        assertEquals(
            Decision.Complete("rt_rotated_and_settled"),
            AndroidPostLoginSettlePolicy.evaluateSettleTick(
                parkedElapsedMs = 10_500L,
                pageFinishedElapsedMs = 3_000L,
                rtRotatedWhileParked = true,
                sessionStillMatches = true
            )
        )
    }

    @Test
    fun settlesCleanlyAfterPageFinishWhenRtAlreadyRotatedDuringVisibleSettle() {
        // Reproduces fast Wi-Fi (@7379 Session #3): onPageFinished already fired before parking;
        // if _rt already rotated during visible-login-session.js 1.5s settle, keeps WebView alive
        // UNROTATED_POST_FINISH_SETTLE_MS (6.5s) so /srv/pv and FingerprintJS POST cannot be truncated.
        assertEquals(
            Decision.Continue,
            AndroidPostLoginSettlePolicy.evaluateSettleTick(
                parkedElapsedMs = 3_500L,
                pageFinishedElapsedMs = 3_500L,
                rtRotatedWhileParked = false,
                sessionStillMatches = true
            )
        )
        assertEquals(
            Decision.Complete("post_finish_settled"),
            AndroidPostLoginSettlePolicy.evaluateSettleTick(
                parkedElapsedMs = 6_500L,
                pageFinishedElapsedMs = 6_500L,
                rtRotatedWhileParked = false,
                sessionStillMatches = true
            )
        )
    }

    @Test
    fun hardCapAlwaysReleasesWebViewEvenIfPageNeverFinishes() {
        assertEquals(
            Decision.Complete("hard_cap_reached"),
            AndroidPostLoginSettlePolicy.evaluateSettleTick(
                parkedElapsedMs = AndroidPostLoginSettlePolicy.HARD_MAX_PARK_MS,
                pageFinishedElapsedMs = null,
                rtRotatedWhileParked = false,
                sessionStillMatches = true
            )
        )
    }
}
