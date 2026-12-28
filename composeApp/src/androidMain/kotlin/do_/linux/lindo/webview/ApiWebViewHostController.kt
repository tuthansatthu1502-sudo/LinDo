// @contract
// Owned state:    none (MainActivity extension functions / modal composable; state remains on MainActivity)
// Inputs/Events:  installBinaryBridgeHelperJs, fetchBinaryViaWebViewBridge, isChallengeResponse, executeHttpViaRustBridgeEngine
// Forbidden:      changing lock/mutex acquisition order or lifecycle callback sequence
// Log tag:        [webview.host]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.webview
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.*

import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import do_.linux.lindo.core.network.CF_MITIGATED_CHALLENGE_PREFIX
import do_.linux.lindo.core.network.CfClearanceAuthority
import do_.linux.lindo.core.policy.ForegroundChallenge429Action
import do_.linux.lindo.core.network.NetworkPolicyEngine
import do_.linux.lindo.core.network.NetworkRecoveryPolicy
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import do_.linux.lindo.core.connect.UserPresenceService
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject


internal val installBinaryBridgeHelperJs = """
    if (typeof window.__lindoFetchBinary !== 'function') {
        window.__lindoActiveBinary = window.__lindoActiveBinary || {};
        window.__lindoCancelBinary = window.__lindoCancelBinary || function(id) {
            const fn = window.__lindoActiveBinary && window.__lindoActiveBinary[id];
            if (fn) {
                delete window.__lindoActiveBinary[id];
                try { fn(); } catch (_) {}
            }
        };
        window.__lindoFetchBinary = async function(reqId, targetUrl, forceCache, skipRetry, maxBytes) {
            let cancelled = false;
            let activeCtrl = null;
            window.__lindoActiveBinary[reqId] = function() {
                cancelled = true;
                if (activeCtrl) {
                    try { activeCtrl.abort(); } catch (_) {}
                }
            };
            function reportBin(status, ct, b64) {
                if (cancelled) return;
                window.LinDoJsBridge.onBinaryResult(reqId, status, ct || '', b64 || '');
            }
            try {
                let isSameOrigin = true;
                try {
                    isSameOrigin = new URL(targetUrl, window.location.origin).origin === window.location.origin;
                } catch (_) {}
                const maxAttempts = skipRetry ? 1 : 2;
                // Preserve the original 8.5 s first attempt. A retry shares the 12.5 s
                // native deadline, including backoff, with headroom for serialization.
                const deadline = performance.now() + 12000;
                const cacheMode = forceCache ? 'force-cache' : 'default';
                let resp = null;
                let ct = 'image/png';
                let buf = null;
                for (let attempt = 0; attempt < maxAttempts; attempt++) {
                    if (cancelled) return;
                    const remaining = deadline - performance.now();
                    if (remaining <= 0) break;
                    const attemptCtrl = new AbortController();
                    activeCtrl = attemptCtrl;
                    // 超时覆盖 headers + arrayBuffer() 全过程，防止慢图卡死在响应体流式读取阶段并长期占死 Chromium 同源连接
                    const attemptTimer = setTimeout(() => {
                        try { attemptCtrl.abort(); } catch (_) {}
                    }, Math.min(8500, remaining));
                    try {
                        const credMode = isSameOrigin ? 'same-origin' : 'omit';
                        const binOpts = {
                            method: 'GET',
                            credentials: credMode,
                            cache: cacheMode,
                            referrerPolicy: 'strict-origin-when-cross-origin',
                            signal: attemptCtrl.signal
                        };
                        if (isSameOrigin && window.location.origin === 'https://linux.do') {
                            binOpts.referrer = 'https://linux.do/';
                        }
                        resp = await fetch(targetUrl, binOpts);
                        if (!resp) continue;
                        if (resp.headers?.get('cf-mitigated') === 'challenge') {
                            const ra = resp.headers?.get('Retry-After') || '';
                            reportBin(resp.ok ? 415 : resp.status, '__lindo_chl__|' + ra, '');
                            return;
                        }
                        if (!resp.ok) {
                            const ra = resp.headers?.get('Retry-After') || '';
                            const errCt = (resp.headers?.get('Content-Type') || '').toLowerCase();
                            if (ra || errCt.includes('text/html') ||
                                ![502, 503, 504].includes(resp.status) || attempt + 1 >= maxAttempts) {
                                const metaTag = resp.status === 429
                                    ? ('__lindo_429__|' + ra)
                                    : (errCt.includes('text/html') && [403, 429, 503].includes(resp.status) ? ('__lindo_chl__|' + ra) : '');
                                reportBin(resp.status, metaTag, '');
                                return;
                            }
                            await new Promise(r => setTimeout(r, 200));
                            continue;
                        }
                        ct = (resp.headers.get('Content-Type') || 'image/png').toLowerCase();
                        if (ct.includes('text/html')) {
                            const htmlFailStatus = resp.status >= 400 ? resp.status : 415;
                            reportBin(htmlFailStatus, ct, '');
                            return;
                        }
                        const clHeader = parseInt(resp.headers.get('Content-Length') || '0', 10);
                        if (!isNaN(clHeader) && clHeader > maxBytes) {
                            reportBin(-2, ct, '');
                            return;
                        }
                        buf = await resp.arrayBuffer();
                        break;
                    } catch (e) {
                        buf = null;
                        if (cancelled || attempt + 1 >= maxAttempts) throw e;
                    } finally {
                        clearTimeout(attemptTimer);
                        if (activeCtrl === attemptCtrl) activeCtrl = null;
                    }
                    await new Promise(r => setTimeout(r, 200));
                }
                if (!resp || !resp.ok || !buf) {
                    reportBin(resp ? resp.status : 0, '', '');
                    return;
                }
                if (buf.byteLength > maxBytes) {
                    reportBin(-2, ct, '');
                    return;
                }
                const bytes = new Uint8Array(buf);
                const chunkSize = 0x6000;
                const parts = [];
                for (let i = 0; i < bytes.length; i += chunkSize) {
                    parts.push(String.fromCharCode.apply(null, bytes.subarray(i, i + chunkSize)));
                }
                const b64 = btoa(parts.join(''));
                reportBin(resp.status, ct, b64);
            } catch (err) {
                reportBin(0, '', '');
            } finally {
                if (window.__lindoActiveBinary) {
                    delete window.__lindoActiveBinary[reqId];
                }
            }
        };
    }
""".trimIndent()

internal suspend fun MainActivity.fetchBinaryViaWebViewBridge(
    url: String
): UserApiKeyAuthManager.BinaryHttpPayload? {
    if (LinuxDoRepository.shouldPauseForSiteVerification(url) ||
        LinuxDoRepository.isRateLimitedNow() ||
        LinuxDoRepository.isBackgroundChallengeCooldownActive() ||
        do_.linux.lindo.core.network.NetworkPolicyEngine.isMediaInCooldown()
    ) {
        return null
    }
    if (androidLindoWebViewHost.isRegistered() &&
        (androidLindoWebViewHost.bridgeModalVisible || androidLindoWebViewHost.modalVisible)
    ) {
        return null
    }
    if (pendingTransportRecycleOnNextUse && !isFinishing && !isDestroyed) {
        val recycleGen = apiWebViewGeneration
        val recycleReason = pendingTransportRecycleReason
        do_.linux.lindo.ech.EchGatewayManager.awaitReconcileAndProxyReady()
        rebuildApiWebView(reason = recycleReason, force = true, expectedGeneration = recycleGen)
    }
    if (apiWebView == null && !isFinishing && !isDestroyed) {
        withContext(Dispatchers.Main) {
            if (apiWebView == null && !isFinishing && !isDestroyed) {
                initPersistentApiWebView()
            }
        }
    }
    if (apiWebView == null) return null
    val preBinWaitGen = apiWebViewGeneration
    val isReady = withTimeoutOrNull(8_000L) { apiWebViewReady.await() }
    if (isReady != true || !apiWebViewOriginHealthy) {
        // C1/C3: When unified Rust BridgeEngine owns the single apiWebView, never destroy apiWebView
        // from image fetch; if idle-parked on about:blank (and Rust isn't busy), wake `/__lindo_bridge__` in-place.
        if (androidLindoWebViewHost.isRegistered()) {
            if (!ensureBridgeOriginDocumentInPlace()) return null
        } else {
            if (!UserPresenceService.isForeground) return null
            val recovered = !isFinishing && !isDestroyed &&
                rebuildApiWebView(
                    reason = if (isReady == false) "bootstrap_origin_error" else "ready_await_timeout",
                    force = isReady == false,
                    expectedGeneration = preBinWaitGen
                ) &&
                apiWebViewOriginHealthy
            if (!recovered) return null
        }
    }

    val maxBridgeBytes = 15 * 1024 * 1024
    val lowerUrl = url.lowercase()
    val forceCache = "/user_avatar/" in lowerUrl ||
        "/letter_avatar_proxy/" in lowerUrl ||
        "/images/emoji/" in lowerUrl ||
        "/svg-sprite/" in lowerUrl
    val skipRetry = "/letter_avatar_proxy/" in lowerUrl ||
        "/images/emoji/" in lowerUrl ||
        "/svg-sprite/" in lowerUrl

    suspend fun invokeOnce(injectHelperFirst: Boolean): Triple<Int, String, String>? {
        val reqId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<Triple<Int, String, String>>()
        val quotedReq = JSONObject.quote(reqId)
        val quotedUrl = JSONObject.quote(url)
        val callExpr = "if (typeof window.__lindoFetchBinary === 'function') { window.__lindoFetchBinary($quotedReq, $quotedUrl, $forceCache, $skipRetry, $maxBridgeBytes); } else { window.LinDoJsBridge.onBinaryResult($quotedReq, -3, '', ''); }"
        pendingBinaryCallbacks[reqId] = deferred
        var done = false
        var dispatchedWv: WebView? = null
        return try {
            if (!apiWebViewReady.isCompleted) {
                val ready = withTimeoutOrNull(4500L) { apiWebViewReady.await() } == true
                if (!ready) return null
            }
            if (do_.linux.lindo.ech.EchGatewayManager.hasPendingProxyOverride()) {
                do_.linux.lindo.ech.EchGatewayManager.awaitPendingProxyOverride(1_500L)
            }
            apiWebViewNavBarrier?.let { if (!it.await()) return null }
            val liveWv = withContext(Dispatchers.Main) {
                val wv = apiWebView ?: return@withContext null
                dispatchedWv = wv
                attachApiWebViewInTinyHost(wv)
                if (injectHelperFirst) {
                    wv.evaluateJavascript(installBinaryBridgeHelperJs, null)
                }
                wv.evaluateJavascript(callExpr, null)
                wv
            }
            if (liveWv == null) return null
            val out = withTimeoutOrNull(12_500L) {
                deferred.await()
            }
            if (out != null) done = true
            out
        } finally {
            pendingBinaryCallbacks.remove(reqId)
            val targetWv = dispatchedWv
            if (!done && targetWv != null) {
                runOnUiThread {
                    if (targetWv === apiWebView) {
                        runCatching {
                            targetWv.evaluateJavascript("if(window.__lindoCancelBinary)window.__lindoCancelBinary($quotedReq);", null)
                        }
                    }
                }
            }
        }
    }

    var fgYieldMs = 0L
    while (fgYieldMs < 560L && (LinuxDoRepository.hasInFlightForegroundApi() ||
        LinuxDoRepository.sinceLastForegroundApiFinishedMs() < 1_000L)
    ) {
        delay(80L)
        fgYieldMs += 80L
    }
    val mediaLaneSemaphore = when {
        "/images/emoji/" in lowerUrl || "/svg-sprite/" in lowerUrl || "twemoji" in lowerUrl || "noto" in lowerUrl -> webViewEmojiSemaphore
        "/user_avatar/" in lowerUrl || "/letter_avatar" in lowerUrl -> webViewAvatarSemaphore
        else -> webViewMediaSemaphore
    }
    val mediaStartMs = android.os.SystemClock.elapsedRealtime()
    mediaLaneSemaphore.acquire()
    val rawTriple = try {
        webViewTotalBinarySemaphore.acquire()
        try {
            val mediaPaceDelayMs = do_.linux.lindo.core.network.NetworkPolicyEngine.mediaTokenBucket.reserveDelayMs()
            if (mediaPaceDelayMs > 0L) delay(mediaPaceDelayMs)
            if (LinuxDoRepository.shouldPauseForSiteVerification(url) ||
                LinuxDoRepository.isRateLimitedNow() ||
                LinuxDoRepository.isBackgroundChallengeCooldownActive() ||
                do_.linux.lindo.core.network.NetworkPolicyEngine.isMediaInCooldown()
            ) {
                return null
            }
            val first = invokeOnce(injectHelperFirst = false)
            if (first != null && first.first == -3) {
                invokeOnce(injectHelperFirst = true)
            } else {
                first
            }
        } finally {
            webViewTotalBinarySemaphore.release()
        }
    } finally {
        mediaLaneSemaphore.release()
    } ?: run {
        LinDoDiagnosticLogger.recordMediaObservation(
            statusCode = 0,
            elapsedMs = android.os.SystemClock.elapsedRealtime() - mediaStartMs,
            route = "wv_bin"
        )
        return null
    }

    val (status, rawContentType, b64Body) = rawTriple
    val isBinaryChallenge = rawContentType.startsWith("__lindo_chl__|")
    val isBinary429Meta = rawContentType.startsWith("__lindo_429__|")
    val binaryRetryAfter = when {
        isBinaryChallenge -> rawContentType.removePrefix("__lindo_chl__|").takeIf { it.isNotBlank() }
        isBinary429Meta -> rawContentType.removePrefix("__lindo_429__|").takeIf { it.isNotBlank() }
        else -> null
    }
    val contentType = if (isBinaryChallenge || isBinary429Meta) "" else rawContentType
    LinDoDiagnosticLogger.recordMediaObservation(
        statusCode = status,
        elapsedMs = android.os.SystemClock.elapsedRealtime() - mediaStartMs,
        route = "wv_bin"
    )
    if (status in 200..299 && !isBinaryChallenge) {
        do_.linux.lindo.core.network.NetworkPolicyEngine.mediaTokenBucket.onSuccess2xx()
    } else if (status == 429 || isBinaryChallenge) {
        do_.linux.lindo.core.network.NetworkPolicyEngine.noteMediaRateLimit(
            isChallenge = isBinaryChallenge,
            retryAfterHeader = binaryRetryAfter
        )
        if (isBinaryChallenge) {
            LinuxDoRepository.noteBackgroundChallengeCooldown(isWrite = false)
            if (status == 429) {
                do_.linux.lindo.core.network.NetworkPolicyEngine.noteChallenge429ForLoop(background = true)
            }
        }
    }
    // A rejected payload is not a connectivity failure. Do not redownload it on restore.
    if (status == -2) return UserApiKeyAuthManager.BinaryHttpPayload(413, contentType, ByteArray(0))
    if (status <= 0) return null
    if (status !in 200..299) {
        return UserApiKeyAuthManager.BinaryHttpPayload(status, contentType, ByteArray(0))
    }
    if (b64Body.isEmpty()) return null
    return withContext(Dispatchers.Default) {
        try {
            val decoded = android.util.Base64.decode(b64Body, android.util.Base64.DEFAULT)
            if (decoded.isEmpty()) null else UserApiKeyAuthManager.BinaryHttpPayload(status, contentType, decoded)
        } catch (_: Throwable) {
            null
        }
    }
}

internal fun MainActivity.isChallengeResponse(candidate: Pair<Int, String>?): Boolean {
    if (candidate == null) return false
    return candidate.first in setOf(403, 429, 503) &&
        !LinuxDoRepository.isLocalPausedVerificationResponse(candidate.second) &&
        (candidate.second.startsWith(CF_MITIGATED_CHALLENGE_PREFIX) ||
            do_.linux.lindo.core.network.looksLikeCloudflareChallenge(candidate.second))
}

internal suspend fun MainActivity.executeHttpViaRustBridgeEngine(
    url: String,
    method: String,
    formParams: Map<String, String>?,
    headers: Map<String, String>
): Pair<Int, String>? {
    val upperMethod = method.uppercase()
    val isRead = upperMethod == "GET" || upperMethod == "HEAD"
    val isBackground = headers.any { (k, v) ->
        k.equals("Discourse-Background", ignoreCase = true) && v.equals("true", ignoreCase = true)
    } || url.contains("/message-bus/")
    val isSilentTiming = url.contains("/topics/timings")
    val isApiKeyRevoke = url.contains("/user-api-key/revoke")
    // M6: Enforce foreground/background pause guard before invoking Rust BridgeEngine
    // so backgrounded app state never wakes non-timings background traffic.
    if (!UserPresenceService.isForeground && isBackground && !isSilentTiming && !isApiKeyRevoke) {
        return 0 to "[BRIDGE_DIAG:app_paused] skippedInBg=true"
    }
    if (do_.linux.lindo.ech.EchGatewayManager.hasPendingProxyOverride()) {
        do_.linux.lindo.ech.EchGatewayManager.awaitPendingProxyOverride(1_500L)
    }
    val requestAccount = UserApiKeyAuthManager.sessionGeneration
    val verifyWindowAtDispatch = lastCompletedVerificationWindow
    val routeTicket = do_.linux.lindo.ech.EchGatewayManager.routeTicket()
    val callerDiagSink = kotlin.coroutines.coroutineContext[do_.linux.lindo.core.policy.BridgeCallDiagSink]
    val args = kotlinx.serialization.json.buildJsonObject {
        put("url", kotlinx.serialization.json.JsonPrimitive(url))
        put("method", kotlinx.serialization.json.JsonPrimitive(upperMethod))
        if (!formParams.isNullOrEmpty()) {
            put("form", kotlinx.serialization.json.buildJsonObject {
                formParams.forEach { (k, v) -> put(k, kotlinx.serialization.json.JsonPrimitive(v)) }
            })
        }
        if (headers.isNotEmpty()) {
            put("headers", kotlinx.serialization.json.buildJsonObject {
                headers.forEach { (k, v) -> put(k, kotlinx.serialization.json.JsonPrimitive(v)) }
            })
        }
    }
    val res = do_.linux.lindo.core.NativeLindoCoreBridge.invokeAsync(
        cmd = "site_request",
        args = args,
        isBackground = isBackground,
        isRead = isRead
    )
    val obj = res.getOrNull() as? kotlinx.serialization.json.JsonObject
    if (obj == null) {
        val errMsg = res.exceptionOrNull()?.message.orEmpty()
        if (errMsg.isBlank()) return null
        // Round 14 (🔴 #1): Fail-safe default MUST be unconfirmed (`bridge_engine_err` +
        // `targetDispatched = true`) so cancelled/aborted/unknown in-flight POST /posts.json
        // calls NEVER auto-retry and duplicate posts. Only explicit structured pre-dispatch
        // markers map to `csrf_failed` (pre-send abort).
        val isAppPaused = errMsg.contains("app_paused")
        val isExplicitPreSend = errMsg.contains("pre_send_abort") ||
            errMsg.contains("csrf_failed") ||
            errMsg.contains(platformCopy("内容尚未提交", "Nội dung chưa được gửi")) ||
            errMsg.contains(platformCopy("发送前的连接准备中断", "Chuẩn bị kết nối trước khi gửi bị gián đoạn")) ||
            errMsg.contains(platformCopy("请先完成登录", "Vui lòng hoàn tất đăng nhập trước"))
        val isVerifyBlocked = errMsg.contains(platformCopy("请先完成已打开的站点验证", "Vui lòng hoàn tất xác minh trang web đã mở trước")) ||
            errMsg.contains(platformCopy("正在进行站点验证", "Đang xác minh trang web"))
        val diagTag = when {
            isAppPaused -> "app_paused"
            isVerifyBlocked -> "silent_blocked_during_verify"
            isExplicitPreSend -> "csrf_failed"
            else -> "bridge_engine_err"
        }
        if (diagTag == "bridge_engine_err") {
            callerDiagSink?.targetDispatched = true
        }
        return 0 to "[BRIDGE_DIAG:$diagTag] $errMsg"
    }
    val status = obj["status"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() } ?: 0
    val rawBody = (obj["body"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
    val isChallenge = (obj["isChallenge"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toBooleanStrictOrNull() == true
    val isUnauthenticated = (obj["isUnauthenticated"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toBooleanStrictOrNull() == true
    val rateLimitedMs = (obj["rateLimitedMs"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull() ?: 0L
    val diagObj = obj["diag"] as? kotlinx.serialization.json.JsonObject
    val isLocalCooldown = diagObj?.get("localCooldown")?.let {
        (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toBooleanStrictOrNull()
    } == true
    val isSharedCsrf = diagObj?.get("sharedCsrf")?.let {
        (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toBooleanStrictOrNull()
    } == true
    val cfRay = (diagObj?.get("cfRay") as? kotlinx.serialization.json.JsonPrimitive)?.content
    val retryAfter = (diagObj?.get("retryAfter") as? kotlinx.serialization.json.JsonPrimitive)?.content
    val rateLimitReset = (diagObj?.get("rateLimitReset") as? kotlinx.serialization.json.JsonPrimitive)?.content
    val cfMitigated = (diagObj?.get("cfMitigated") as? kotlinx.serialization.json.JsonPrimitive)?.content
    val responseSource = (diagObj?.get("responseSource") as? kotlinx.serialization.json.JsonPrimitive)?.content
    val targetDispatched = diagObj?.get("targetDispatched")?.let {
        (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toBooleanStrictOrNull()
    }
    // M6: Populate BridgeCallDiagSink so cfRay, Retry-After, RateLimit-Reset, and responseSource
    // remain intact in Android diagnostics and rate-limit handling.
    callerDiagSink?.apply {
        if (!cfRay.isNullOrBlank()) this.cfRay = cfRay
        if (!retryAfter.isNullOrBlank()) {
            this.retryAfter = retryAfter
        } else if (!isLocalCooldown && rateLimitedMs > 0L) {
            this.retryAfter = ((rateLimitedMs + 999L) / 1000L).coerceAtLeast(1L).toString()
        }
        if (!rateLimitReset.isNullOrBlank()) this.rateLimitReset = rateLimitReset
        if (!cfMitigated.isNullOrBlank() && cfMitigated.contains("challenge", ignoreCase = true)) {
            this.challengeHeader = true
        }
        if (!responseSource.isNullOrBlank()) {
            this.responseSource = responseSource
        } else if (isLocalCooldown) {
            this.responseSource = "local"
        }
        if (targetDispatched != null) {
            this.targetDispatched = targetDispatched
        } else {
            this.targetDispatched = !isLocalCooldown
        }
        if (isUnauthenticated && !isChallenge) {
            this.loggedOutHeader = true
        }
        this.isBackground = isBackground
    }
    // C2: Map Rust local synthetic pauses to Kotlin's recognized local sentinel responses so
    // LinDoNetworkStack never mistakes them for live upstream CF 403/429 challenges.
    if (isLocalCooldown || rawBody == "${CF_MITIGATED_CHALLENGE_PREFIX}verifying") {
        return if (status == 429) {
            LinuxDoRepository.localRateLimitResponse()
        } else {
            403 to "${CF_MITIGATED_CHALLENGE_PREFIX}cooldown"
        }
    }
    // C2: Exclude action-level write JSON 429s (e.g. daily like cap wait_seconds=86400) from
    // global read rate-limit freeze via canonical `shouldRecordGlobalServerRateLimit`.
    if (status == 429 && rateLimitedMs > 0L && !isSilentTiming &&
        LinuxDoRepository.shouldRecordGlobalServerRateLimit(isRead, isBackground, isChallenge, rawBody)
    ) {
        LinuxDoRepository.noteRateLimitHit(rateLimitedMs)
    }
    // M6: Report healthy foreground JSON reads to EchGatewayManager so SMART_AUTO 24h learning works.
    val trimmedRawBody = rawBody.trimStart()
    val isJsonOk = status in 200..299 && !isChallenge &&
        (trimmedRawBody.startsWith("{") || trimmedRawBody.startsWith("["))
    if (isRead && !isBackground && isJsonOk) {
        do_.linux.lindo.ech.EchGatewayManager.noteSuccessfulRead(routeTicket)
    }
    val body = if (isChallenge && status in setOf(403, 429, 503) && !rawBody.startsWith(CF_MITIGATED_CHALLENGE_PREFIX)) {
        CF_MITIGATED_CHALLENGE_PREFIX + rawBody
    } else {
        rawBody
    }
    // Rust `BridgeEngine::new_for_app` shares the canonical `Cf429AdaptiveClassifierState`,
    // `CfClearanceAuthority`, `ChallengeLoopDetectorState`, and `VerifyCoordinatorState` with
    // Android's `NetworkPolicyEngine`. Mirror the passive UI attention badge using the canonical
    // classifier threshold (>= 2 session hits) and clear it only on genuinely healthy foreground
    // 2xx (excluding silent timings, active 429 read backoffs, and unresolved write challenges).
    val isHealthyForeground2xx = !isBackground && !isSilentTiming && status in 200..299 && !isChallenge &&
        (isJsonOk || status == 204 || trimmedRawBody.isEmpty())
    val hasUnresolvedWriteChallenge = isRead && (
        NetworkPolicyEngine.backgroundChallengeTracker.hasUnresolvedWriteChallenges() ||
            NetworkPolicyEngine.hasUnresolvedForegroundWriteChallenge()
        )
    if (isHealthyForeground2xx &&
        !NetworkPolicyEngine.cf429Classifier.isBackingOffOrHasPendingRead() &&
        !hasUnresolvedWriteChallenge
    ) {
        if (NetworkPolicyEngine.verifyAttentionNeeded) {
            NetworkPolicyEngine.updateVerifyAttentionNeeded(false)
        }
    } else if (!isBackground && !isSilentTiming && !isSharedCsrf &&
        status == 429 && isChallenge && rateLimitedMs <= 0L &&
        requestAccount == UserApiKeyAuthManager.sessionGeneration &&
        verifyWindowAtDispatch == lastCompletedVerificationWindow &&
        !NetworkRecoveryPolicy.androidVerifying &&
        NetworkPolicyEngine.cf429Classifier.totalHitsSinceReset() >= 2
    ) {
        NetworkPolicyEngine.updateVerifyAttentionNeeded(true)
    }
    return status to body
}

