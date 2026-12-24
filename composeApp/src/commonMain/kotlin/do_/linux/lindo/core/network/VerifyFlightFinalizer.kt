package do_.linux.lindo.core.network

/**
 * Audit F3: the verify Leader's post-pass side effects (cookie sync, cooldown clears, API WebView origin refresh…)
 * used to run inline before [VerifyCoordinator.finishFlight]. If any of them threw, `finishFlight` was skipped and
 * `VerifyCoordinator.active` stayed set for the rest of the process: background traffic paused forever, foreground
 * awaiters hung on a deferred that never completed and every later manual verify joined the dead flight as a Follower.
 *
 * This runner keeps the original ordering (side effects first, so Followers resume only after the cookie sync and
 * cooldown clears, exactly as before) but:
 *  - isolates every step: a failing step is reported through [onStepFailed] and the remaining steps still run;
 *  - always calls [finishFlight] from a `finally`, even if a step escapes with an Error.
 *
 * Callers on Android run this inside `withContext(NonCancellable)`, so swallowing a step's CancellationException
 * (e.g. an inner `withTimeout`) cannot hide a real cancellation of the caller: the caller's own exception is still
 * rethrown by the enclosing `try`.
 */
internal class VerifyFlightStep(val name: String, val action: suspend () -> Unit)

internal suspend fun runVerifyFlightFinalization(
    steps: List<VerifyFlightStep>,
    onStepFailed: (stepName: String, error: Throwable) -> Unit,
    finishFlight: () -> Unit
) {
    try {
        for (step in steps) {
            try {
                step.action()
            } catch (e: Exception) {
                runCatching { onStepFailed(step.name, e) }
            }
        }
    } finally {
        finishFlight()
    }
}
