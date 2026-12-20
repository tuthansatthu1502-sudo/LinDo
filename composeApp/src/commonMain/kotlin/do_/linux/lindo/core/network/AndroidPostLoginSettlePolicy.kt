package do_.linux.lindo.core.network

/**
 * Pure state-machine policy governing how long an authenticated Android login `WebView`
 * stays parked offscreen after the visible login dialog closes.
 *
 * Why this exists:
 * After `POST /session` or `/session/otp/...` redirects `302 -> https://linux.do/`, the forum's
 * front-end initializers (such as `initializers/fingerprint` and `/srv/pv`) execute asynchronously
 * *after* `onPageFinished` / `#d-splash` dismissal to bind the newly minted `_t` session and rotate
 * `_rt`. Immediately calling `WebView.stopLoading()` + `loadUrl("about:blank")` + `destroy()` when
 * the modal closes aborts those in-flight requests, causing the server's 5-minute background sweep
 * to revoke the un-initialized `_t` session ~2–4.5 minutes later.
 */
object AndroidPostLoginSettlePolicy {
    const val POLL_INTERVAL_MS: Long = 750L

    /** Minimum time after `onPageFinished` even when `_rt` rotation has already been observed, so `/srv/pv` and trailing beacons finish. */
    const val MIN_POST_FINISH_SETTLE_MS: Long = 3_000L

    /** Post-`onPageFinished` grace window when `_rt` had already rotated before parking (or does not rotate again while parked). */
    const val UNROTATED_POST_FINISH_SETTLE_MS: Long = 6_500L

    /** Hard ceiling so slow cellular script downloads can still complete in the background without ever leaking a WebView. */
    const val HARD_MAX_PARK_MS: Long = 18_000L

    sealed interface Decision {
        data object Continue : Decision
        data object AbortSessionChanged : Decision
        data class Complete(val reason: String) : Decision
    }

    fun evaluateSettleTick(
        parkedElapsedMs: Long,
        pageFinishedElapsedMs: Long?,
        rtRotatedWhileParked: Boolean,
        sessionStillMatches: Boolean
    ): Decision {
        if (!sessionStillMatches) {
            return Decision.AbortSessionChanged
        }
        val safeParkedMs = parkedElapsedMs.coerceAtLeast(0L)
        val safeFinishedMs = pageFinishedElapsedMs?.coerceAtLeast(0L)
        if (rtRotatedWhileParked && safeFinishedMs != null && safeFinishedMs >= MIN_POST_FINISH_SETTLE_MS) {
            return Decision.Complete("rt_rotated_and_settled")
        }
        if (safeFinishedMs != null && safeFinishedMs >= UNROTATED_POST_FINISH_SETTLE_MS) {
            return Decision.Complete("post_finish_settled")
        }
        if (safeParkedMs >= HARD_MAX_PARK_MS) {
            return Decision.Complete("hard_cap_reached")
        }
        return Decision.Continue
    }
}
