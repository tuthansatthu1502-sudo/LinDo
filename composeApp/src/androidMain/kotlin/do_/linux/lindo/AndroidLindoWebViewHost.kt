// @contract
// Owned state:    single Android WebView host leases, mask, and modal state
// Inputs/Events:  show/hide/navigate/evaluate/setCookies
// Forbidden:      duplicating Rust verify_routing state transitions
// Log tag:        [webview.android_host]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo
import do_.linux.lindo.core.copy.platformCopy

import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import do_.linux.lindo.core.LindoWebViewHostExecutor
import do_.linux.lindo.core.NativeLindoCoreBridge
import do_.linux.lindo.core.connect.ScreenTrackEngine
import do_.linux.lindo.core.diagnostics.DiagnosticCategory
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import do_.linux.lindo.core.network.CfClearanceAuthority
import do_.linux.lindo.core.cf.CookieSentinel
import do_.linux.lindo.core.network.EchRoutingMode
import do_.linux.lindo.core.network.EchRoutingPolicy
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.network.NetworkPolicyEngine
import do_.linux.lindo.core.network.SavedAccounts
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import do_.linux.lindo.core.runUiSafeStateWrite
import do_.linux.lindo.ech.EchGatewayManager
import do_.linux.lindo.ui.PlatformSessionRecovery
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import org.json.JSONObject
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Unified Android single-WebView `LindoWebViewHost` implementing the canonical 12-verb WebView
 * host protocol consumed by Rust `BridgeEngine` (`LindoHttpTransport`) via `NativeLindoCoreBridge`.
 *
 * Single-WebView reparent model (zero dual-WebView split-brain):
 * - When idle / hidden, `MainActivity`'s single persistent `apiWebView` is parked inside the
 *   1x1 `alpha = 0.01f` `apiWebViewHost` on `decorView`.
 * - When Rust `BridgeEngine` emits `"show"` (for interactive Turnstile or login), Compose mounts
 *   `AndroidBridgeWebModalOverlay` and reparents that EXACT same `apiWebView` into the visible
 *   modal container without reloading or tearing down DOM/cookies/Turnstile state.
 * - On `"hide"` or user close, the exact same `apiWebView` is reparented back to the tiny hidden
 *   host. All 12 verbs (`navigate`, `evaluate`, `status`, `show`, `hide`, `setVerifyMask`,
 *   `setRescueButton`, `cookies`, `setCookies`, `clearForumClearance`, `sweepAuthCookies`,
 *   `resetAccountBrowser`) therefore observe and mutate ONE single WebView instance.
 * - Persistence is 100% host-managed & Keystore-encrypted: Rust never writes plaintext `state.json`
 *   on Android; instead it pushes `lindo://persist-session-cookies`, which this host sinks into
 *   `CookieSentinel` + `MainActivity.persistSessionToDisk()`.
 */
internal class AndroidLindoWebViewHost(
    private val scope: CoroutineScope,
    private val getApiWebView: () -> WebView?,
    private val ensureApiWebView: suspend () -> WebView?,
    private val getCookieManager: () -> CookieManager,
    private val runOnCookieIo: suspend (block: suspend () -> Unit) -> Unit,
    private val runWithNavLock: suspend (block: suspend () -> Unit) -> Unit,
    private val openExternalBrowser: (String) -> Unit,
    private val onParkWebViewInTinyHost: () -> Unit,
    private val onPersistEncryptedSession: () -> Unit,
    private val onShowToast: (String) -> Unit = {},
    private val isKeystoreTemporarilyUnavailable: () -> Boolean = { false },
    private val onWebViewWedged: () -> Unit = {},
    private val awaitStartupAndProxyReady: suspend () -> Unit = {},
    private val onClearForumClearance: (suspend () -> Unit)? = null,
    private val onHiddenBridgeParkedCleanOrigin: () -> Unit = {}
) : LindoWebViewHostExecutor {

    private data class PendingEval(val nonce: String, val reaper: Job)
    private data class PreStartMainFrameHttpError(
        val url: String,
        val status: Int,
        val isCfChallenge: Boolean,
        val origin404: Boolean,
        val atElapsedMs: Long
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val evalNonceRng = SecureRandom()
    private val registered = AtomicBoolean(false)
    private val outerSiteVerifyActive = AtomicBoolean(false)
    private val switchingDirectActive = AtomicBoolean(false)
    private val persistCookieMutex = Mutex()
    private val rendererCrashRecoveryPending = AtomicBoolean(false)
    private val pendingEvalJobs = ConcurrentHashMap<Long, PendingEval>()
    private val consecutiveEvalTimeouts = java.util.concurrent.atomic.AtomicInteger(0)
    private var coreEventUnsub: (() -> Unit)? = null
    private var openUrlCallback: ((String) -> Boolean)? = null
    @Volatile private var postVerifyWakeupJob: Job? = null

    private fun nextEvalNonce(): String {
        val bytes = ByteArray(16)
        evalNonceRng.nextBytes(bytes)
        val sb = StringBuilder(32)
        for (b in bytes) {
            sb.append(String.format("%02x", b.toInt() and 0xFF))
        }
        return sb.toString()
    }

    private fun syncAndroidVerifyingFlag() {
        do_.linux.lindo.core.network.NetworkRecoveryPolicy.androidVerifying =
            outerSiteVerifyActive.get() || (modalVisible && !bridgeModalLoginMode)
    }

    fun setOuterSiteVerifyActive(active: Boolean) {
        outerSiteVerifyActive.set(active)
        syncAndroidVerifyingFlag()
    }

    @Volatile var cancelled: Boolean = false
    @Volatile var loading: Boolean = false
    @Volatile var currentUrl: String = ""
    private val navEpoch = java.util.concurrent.atomic.AtomicLong(0L)

    fun currentNavEpoch(): Long = navEpoch.get()
    @Volatile var processTerminated: Boolean = false
    @Volatile var origin404: Boolean = false
    @Volatile var interactiveRequired: Boolean = false
    @Volatile var mainFrameStatus: Int = 0
    @Volatile var mainFrameChallenge: Boolean = false
    @Volatile var mainFrameChallengeCount: Int = 0
    @Volatile private var docChallengeCounted: Boolean = false
    @Volatile private var awaitingInitialPageStarted: Boolean = false
    @Volatile private var currentPageHasHttpError: Boolean = false
    @Volatile private var pendingPreStartHttpError: PreStartMainFrameHttpError? = null
    @Volatile var observedMainFrameChallenge: Boolean = false
    @Volatile var originCommitted: Boolean = false
    @Volatile var maskVisible: Boolean = false
    @Volatile var maskMessage: String = ""
    @Volatile var maskDark: Boolean = true
    @Volatile var rescueBtnVisible: Boolean = false
    @Volatile var modalVisible: Boolean = false
    @Volatile var modalUrl: String = ""
    @Volatile var lastNavigationError: String = ""
    @Volatile var bridgeUserAgent: String = ""

    // Observable Compose UI state driving `AndroidBridgeWebModalOverlay` (single-WebView reparent).
    var bridgeModalVisible by mutableStateOf(false)
        private set
    var bridgeModalLoginMode by mutableStateOf(false)
        private set
    var bridgeMaskVisible by mutableStateOf(false)
        private set
    var bridgeMaskMessage by mutableStateOf("")
        private set
    var bridgeMaskDark by mutableStateOf(true)
        private set
    var bridgeRescueVisible by mutableStateOf(false)
        private set
    var bridgeRescueTargetMode by mutableStateOf<String?>(null)
        private set
    var bridgeRescueVpnYielded by mutableStateOf(false)
        private set
    @Volatile
    private var rescueTextGuidanceActive: Boolean = false
    @Volatile
    private var modalAttachSignal: CompletableDeferred<Unit>? = null

    fun noteModalWebViewAttached() {
        modalAttachSignal?.complete(Unit)
    }

    var bridgeRescueLabel by mutableStateOf("")
        private set
    var bridgeRescueReason by mutableStateOf("widget_blocked")
        private set

    fun dismissRescueBanner() {
        rescueBtnVisible = false
        rescueTextGuidanceActive = false
        runUiSafeStateWrite {
            bridgeRescueVisible = false
            bridgeRescueTargetMode = null
            bridgeRescueVpnYielded = false
            bridgeRescueLabel = ""
        }
    }
    var bridgeLoading by mutableStateOf(false)
        private set
    var bridgeCurrentUrl by mutableStateOf("")
        private set
    var bridgeSwitchingDirect by mutableStateOf(false)
        private set
    var webViewAttachEpoch by mutableIntStateOf(0)
        private set

    /**
     * Switches ECH routing to `FORCE_DIRECT` on the host lifecycle coroutine scope (not the modal
     * composable's scope, which would cancel if the user closes the overlay mid-switch) with an
     * atomic debounce lock so double-taps cannot race.
     */
    fun switchToForceDirect(onReloadWebView: () -> Unit) {
        switchNetworkMode("ech_force_direct", onReloadWebView)
    }

    /**
     * Switches ECH routing bidirectionally (`ech_force_direct`, `smart_auto`, `system_default`)
     * on the host lifecycle coroutine scope with an atomic debounce lock so double-taps cannot race.
     */
    fun switchNetworkMode(targetModeRaw: String, onReloadWebView: () -> Unit) {
        if (!switchingDirectActive.compareAndSet(false, true)) return
        val normalized = when (targetModeRaw.trim().lowercase()) {
            "ech_force_direct", "force_direct" -> "ech_force_direct"
            "system_default" -> "system_default"
            else -> "smart_auto"
        }
        val kotlinMode = when (normalized) {
            "ech_force_direct" -> EchRoutingMode.FORCE_DIRECT
            "system_default" -> EchRoutingMode.SYSTEM_DEFAULT
            else -> EchRoutingMode.SMART_AUTO
        }
        runUiSafeStateWrite { bridgeSwitchingDirect = true }
        scope.launch {
            try {
                EchRoutingPolicy.selectMode(kotlinMode)
                EchGatewayManager.awaitReconcileAndProxyReady(timeoutMs = 2_500L)
                if (NativeLindoCoreBridge.isAsyncCoreStarted()) {
                    NativeLindoCoreBridge.invokeAsync(
                        "switch_site_window_network_mode",
                        buildJsonObject { put("targetMode", normalized) }
                    )
                } else {
                    withContext(Dispatchers.Main) { onReloadWebView() }
                }
            } finally {
                switchingDirectActive.set(false)
                runUiSafeStateWrite { bridgeSwitchingDirect = false }
            }
        }
    }

    fun consumeRendererCrashRecoveryPending(): Boolean =
        rendererCrashRecoveryPending.getAndSet(false)

    fun clearMaskForRecovery() {
        maskVisible = false
        runUiSafeStateWrite {
            bridgeMaskVisible = false
        }
    }

    fun isRegistered(): Boolean = registered.get()

    fun isBridgeModalVisible(): Boolean = bridgeModalVisible || modalVisible

    fun isLoadingOrEvaluating(): Boolean = loading || pendingEvalJobs.isNotEmpty()

    fun isBridgeBusyOrModalVisible(): Boolean =
        bridgeModalVisible || modalVisible || loading || pendingEvalJobs.isNotEmpty()

    internal fun notifyApiWebViewRebuilt() {
        consecutiveEvalTimeouts.set(0)
        runUiSafeStateWrite {
            webViewAttachEpoch++
        }
    }

    /**
     * Installed as `window.LinDoCoreEval` on `MainActivity`'s single persistent `apiWebView` so
     * Rust `BridgeEngine` `evaluate` commands (async JS / `window.fetch`) resolve back into Rust
     * without busy-polling.
     */
    inner class CoreEvalJsBridge {
        @JavascriptInterface
        fun resolve(reqIdStr: String, nonce: String, resultJson: String) {
            val reqId = reqIdStr.toLongOrNull() ?: return
            val pending = pendingEvalJobs[reqId] ?: return
            // Cryptographic per-call nonce prevents spoofed cross-origin subframe callbacks
            // from resolving or aborting an active top-frame evaluation.
            if (pending.nonce != nonce) return
            if (!pendingEvalJobs.remove(reqId, pending)) return
            pending.reaper.cancel()
            consecutiveEvalTimeouts.set(0)
            NativeLindoCoreBridge.completeWebViewCommand(reqId, true, resultJson.ifBlank { "null" })
        }

        @JavascriptInterface
        fun reject(reqIdStr: String, nonce: String, errorMsg: String) {
            val reqId = reqIdStr.toLongOrNull() ?: return
            val pending = pendingEvalJobs[reqId] ?: return
            if (pending.nonce != nonce) return
            if (!pendingEvalJobs.remove(reqId, pending)) return
            pending.reaper.cancel()
            consecutiveEvalTimeouts.set(0)
            val payload = buildJsonObject {
                put("error", errorMsg.ifBlank { "WebView JS evaluation failed" })
            }.toString()
            NativeLindoCoreBridge.completeWebViewCommand(reqId, false, payload)
        }
    }

    val evalJsBridge: CoreEvalJsBridge = CoreEvalJsBridge()

    fun startAndRegister(appDataDir: String, appVersion: String): Boolean {
        if (!NativeLindoCoreBridge.loaded) return false
        val openCb: (String) -> Boolean = { url ->
            scope.launch(Dispatchers.Main) { openExternalBrowser(url) }
            true
        }
        val effectiveDataDir = if (appDataDir.startsWith("host-encrypted://")) {
            appDataDir
        } else {
            "host-encrypted://$appDataDir"
        }
        val started = NativeLindoCoreBridge.startAsyncCore(effectiveDataDir, appVersion, openCb)
        if (!started) {
            LinDoDiagnosticLogger.warn(
                DiagnosticCategory.NETWORK,
                "AndroidWebViewHost",
                "Failed to start unified async Rust BridgeEngine"
            )
            return false
        }
        openUrlCallback = openCb
        coreEventUnsub?.invoke()
        coreEventUnsub = NativeLindoCoreBridge.addCoreEventListener { event, payloadJson ->
            handleCorePushEvent(event, payloadJson)
        }
        val ok = NativeLindoCoreBridge.registerWebViewHost(this)
        registered.set(ok)
        if (ok) {
            syncHostSessionAuth()
        } else {
            coreEventUnsub?.invoke()
            coreEventUnsub = null
            NativeLindoCoreBridge.clearOpenUrlHandler(openCb)
            openUrlCallback = null
        }
        return ok
    }

    internal fun failAllPendingEvals(reason: String) {
        if (pendingEvalJobs.isEmpty()) return
        val errJson = buildJsonObject { put("error", reason) }.toString()
        pendingEvalJobs.keys.toList().forEach { reqId ->
            val pending = pendingEvalJobs.remove(reqId) ?: return@forEach
            pending.reaper.cancel()
            NativeLindoCoreBridge.completeWebViewCommand(reqId, false, errJson)
        }
    }

    fun unregister() {
        postVerifyWakeupJob?.cancel()
        postVerifyWakeupJob = null
        failAllPendingEvals("AndroidLindoWebViewHost unregistered")
        coreEventUnsub?.invoke()
        coreEventUnsub = null
        openUrlCallback?.let { NativeLindoCoreBridge.clearOpenUrlHandler(it) }
        openUrlCallback = null
        modalVisible = false
        maskVisible = false
        rescueBtnVisible = false
        rendererCrashRecoveryPending.set(false)
        outerSiteVerifyActive.set(false)
        syncAndroidVerifyingFlag()
        runUiSafeStateWrite {
            bridgeModalVisible = false
            bridgeMaskVisible = false
            bridgeRescueVisible = false
        }
        if (registered.compareAndSet(true, false)) {
            NativeLindoCoreBridge.unregisterWebViewHost(this)
        }
    }

    internal fun handleCorePushEvent(event: String, payloadJson: String) {
        when (event) {
            "lindo://persist-session-cookies" -> {
                val obj = runCatching { json.parseToJsonElement(payloadJson).jsonObject }.getOrNull() ?: return
                val rawCookies = obj["rawCookies"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val hasCfClearance = obj["hasCfClearance"]?.jsonPrimitive?.booleanOrNull == true
                val verifiedClearance = obj["verifiedClearance"]?.jsonPrimitive?.booleanOrNull == true ||
                    obj["verifiedWithoutRotation"]?.jsonPrimitive?.booleanOrNull == true
                val cfUpdatedAtMs = obj["cfClearanceUpdatedAtMs"]?.jsonPrimitive?.longOrNull ?: 0L
                val eventGen = obj["sessionGeneration"]?.jsonPrimitive?.longOrNull
                val isLoggedIn = obj["isLoggedIn"]?.jsonPrimitive?.booleanOrNull == true
                if (rawCookies.isNotBlank() && !SavedAccounts.busy) {
                    val sessionGen = UserApiKeyAuthManager.sessionGeneration
                    if (eventGen != null && eventGen != sessionGen) return
                    scope.launch(Dispatchers.IO) {
                        // B3/B4/M1: Serialize persist handling so parallel IO launches never reorder
                        // a stale passive sync behind an authoritative verified clearance commit.
                        persistCookieMutex.withLock {
                            if (sessionGen != UserApiKeyAuthManager.sessionGeneration || SavedAccounts.busy) return@withLock
                            if (eventGen != null && eventGen != UserApiKeyAuthManager.sessionGeneration) return@withLock
                            if (verifiedClearance && hasCfClearance) {
                                val cfVal = extractCookieValue(rawCookies, "cf_clearance")
                                if (cfVal.isNotEmpty()) {
                                    CfClearanceAuthority.noteVerifyRotated(
                                        value = cfVal,
                                        nowMs = System.currentTimeMillis(),
                                        issueUpdatedAtMs = cfUpdatedAtMs
                                    )
                                }
                            }
                            CookieSentinel.syncFromAuthoritativeBrowserCookieString(
                                rawCookies,
                                verified = verifiedClearance,
                                allowAuthCookies = isLoggedIn && UserApiKeyAuthManager.isAuthorized(),
                                verifiedIssueAtMs = if (verifiedClearance) cfUpdatedAtMs else 0L
                            )
                            if (sessionGen == UserApiKeyAuthManager.sessionGeneration && !SavedAccounts.busy) {
                                onPersistEncryptedSession()
                            }
                        }
                    }
                }
            }
            "lindo://verify-pill" -> {
                val obj = runCatching { json.parseToJsonElement(payloadJson).jsonObject }.getOrNull()
                val visible = obj?.get("visible")?.jsonPrimitive?.booleanOrNull == true
                runUiSafeStateWrite {
                    PlatformSessionRecovery.verifyPillVisible = visible
                }
            }
            "lindo://cf-attention-needed" -> {
                val needed = parseBooleanPayload(payloadJson)
                NetworkPolicyEngine.syncVerifyAttentionFromCore(needed)
                if (!needed) {
                    runUiSafeStateWrite {
                        PlatformSessionRecovery.verifyPillVisible = false
                        PlatformSessionRecovery.verificationMessage = null
                    }
                }
            }
            "lindo://reading-sync-verify-needed" -> {
                val needed = parseBooleanPayload(payloadJson)
                NetworkPolicyEngine.syncReadingSyncVerifyFromCore(needed)
                if (!needed) {
                    ScreenTrackEngine.clearSendBlock()
                }
            }
            "lindo://message-bus-recovered" -> {
                do_.linux.lindo.core.network.discourseMessageBus.onVerifiedOrRecovered()
            }
            "lindo://site-window-rescue" -> {
                val obj = runCatching { json.parseToJsonElement(payloadJson).jsonObject }.getOrNull()
                val visible = obj?.get("visible")?.jsonPrimitive?.booleanOrNull == true
                val canForceDirect = obj?.get("canForceDirect")?.jsonPrimitive?.booleanOrNull == true
                val vpnYielded = obj?.get("vpnYielded")?.jsonPrimitive?.booleanOrNull == true
                val recMode = obj?.get("recommendedMode")?.jsonPrimitive?.contentOrNull?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: if (canForceDirect) "ech_force_direct" else null
                val reason = obj?.get("reason")?.jsonPrimitive?.contentOrNull?.trim()
                    .orEmpty().ifBlank { "widget_blocked" }
                val recLabel = when (recMode) {
                    "ech_force_direct" -> platformCopy("切内置直连", "Cắt kết nối trực tiếp tích hợp")
                    "smart_auto" -> platformCopy("切代理优先", "Tất cả các đại lý đều được ưu tiên")
                    "system_default" -> platformCopy("跟随系统", "Theo hệ thống")
                    else -> ""
                }
                rescueBtnVisible = visible && recMode != null
                rescueTextGuidanceActive = visible && recMode == null
                runUiSafeStateWrite {
                    bridgeRescueVisible = visible
                    if (visible) {
                        bridgeRescueTargetMode = recMode
                        bridgeRescueVpnYielded = vpnYielded
                        bridgeRescueLabel = recLabel
                        bridgeRescueReason = reason
                    } else {
                        bridgeRescueTargetMode = null
                        bridgeRescueVpnYielded = false
                        bridgeRescueLabel = ""
                    }
                }
            }
            "lindo://verified" -> {
                val obj = runCatching { json.parseToJsonElement(payloadJson).jsonObject }.getOrNull()
                val silent = obj?.get("silent")?.jsonPrimitive?.booleanOrNull == true
                val autoReplaying = obj?.get("autoReplaying")?.jsonPrimitive?.booleanOrNull == true
                val refreshBlocked = obj?.get("refreshBlocked")?.jsonPrimitive?.booleanOrNull ?: !autoReplaying
                val delayAuxiliaryWakeups = !silent && (autoReplaying || !refreshBlocked)
                NetworkPolicyEngine.syncVerifyAttentionFromCore(false)
                NetworkPolicyEngine.syncReadingSyncVerifyFromCore(false)
                NetworkPolicyEngine.clearVerifyAttentionAndSnooze()
                NetworkPolicyEngine.cf429Classifier.reset()
                NetworkPolicyEngine.backgroundChallengeTracker.reset()
                NetworkPolicyEngine.resetReadingSyncChallengeState()
                // Rust `BridgeEngine` already records each pass once in `ChallengeLoopDetector`;
                // never double-count `noteVerifyPassedForLoop()` on the host side.
                LinuxDoRepository.clearChallengeCooldown(clearTimingsSendBlock = !delayAuxiliaryWakeups)
                LinuxDoRepository.clearLocalChallengeRateLimitCooldown()
                LinuxDoRepository.armPostVerifyBackgroundQuietWindow()
                runUiSafeStateWrite {
                    PlatformSessionRecovery.verifyPillVisible = false
                    PlatformSessionRecovery.verificationMessage = null
                    PlatformSessionRecovery.forumConnection.reset()
                    // When `silent == true`, never trigger foreground UI reloads.
                    // When `autoReplaying == true` (Rust 1x auto-replay is already in flight),
                    // `onBridgeVerified` only recovers surfaces already sitting in a settled error state.
                    if (!silent) {
                        val bridgeHandler = PlatformSessionRecovery.onBridgeVerified
                        if (bridgeHandler != null) {
                            bridgeHandler(autoReplaying, refreshBlocked)
                        } else {
                            PlatformSessionRecovery.onSilentVerifyPassed?.invoke()
                        }
                    }
                }
                fun wakeAuxiliaryBackgroundWork() {
                    ScreenTrackEngine.clearSendBlock()
                    do_.linux.lindo.core.network.discourseMessageBus.onVerifiedOrRecovered()
                    if (!LinuxDoRepository.rustBridgeOwnsSessionExpiry()) {
                        LinuxDoRepository.resumePendingSessionCheck(afterVerification = true)
                    }
                    LinuxDoRepository.drainPendingNotificationReadsAsync()
                    LinuxDoRepository.drainPendingChatReadsAsync()
                }
                postVerifyWakeupJob?.cancel()
                if (delayAuxiliaryWakeups) {
                    postVerifyWakeupJob = scope.launch {
                        delay(800L)
                        wakeAuxiliaryBackgroundWork()
                    }
                } else {
                    wakeAuxiliaryBackgroundWork()
                }
            }
            "lindo://session-login-hint" -> {
                val obj = runCatching { json.parseToJsonElement(payloadJson).jsonObject }.getOrNull()
                val hintUser = obj?.get("username")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val needed = obj?.get("needed")?.jsonPrimitive?.booleanOrNull == true
                if (needed && UserApiKeyAuthManager.isAuthorized()) {
                    val activeUser = UserApiKeyAuthManager.currentUser?.username.orEmpty()
                    if (hintUser.isEmpty() || activeUser.isEmpty() || hintUser.equals(activeUser, ignoreCase = true)) {
                        val msg = if (hintUser.isNotEmpty()) {
                            platformCopy("账号 @$hintUser 登录状态可能已失效，请重新登录", "Trạng thái đăng nhập của tài khoản @$hintUser có thể đã hết hạn, vui lòng đăng nhập lại")
                        } else {
                            platformCopy("当前登录状态可能已失效，请重新登录", "Trạng thái đăng nhập hiện tại có thể đã hết hạn, vui lòng đăng nhập lại")
                        }
                        LinDoDiagnosticLogger.warn(DiagnosticCategory.AUTH, "SessionHint", msg)
                        scope.launch(Dispatchers.Main) { onShowToast(msg) }
                    }
                }
            }
            "lindo://state-updated" -> {
                val obj = runCatching { json.parseToJsonElement(payloadJson).jsonObject }.getOrNull()
                val expired = obj?.get("expired")?.jsonPrimitive?.booleanOrNull == true
                val isAuthorized = obj?.get("isAuthorized")?.jsonPrimitive?.booleanOrNull
                val eventGen = obj?.get("sessionGeneration")?.jsonPrimitive?.longOrNull
                val expectedGen = UserApiKeyAuthManager.sessionGeneration
                val genMatches = eventGen == null || eventGen == expectedGen
                if ((expired || isAuthorized == false) && genMatches && UserApiKeyAuthManager.isAuthorized()) {
                    scope.launch(Dispatchers.IO) {
                        UserApiKeyAuthManager.handleServerAuthInvalidated(
                            expectedGeneration = expectedGen,
                            reason = "rust_bridge_session_expired"
                        )
                    }
                }
            }
            "lindo://diag-event" -> {
                val obj = runCatching { json.parseToJsonElement(payloadJson).jsonObject }.getOrNull() ?: return
                val level = obj["level"]?.jsonPrimitive?.contentOrNull?.uppercase().orEmpty()
                val catStr = obj["category"]?.jsonPrimitive?.contentOrNull?.uppercase().orEmpty()
                val tag = obj["tag"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "RustCore"
                val message = obj["summary"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: obj["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val detail = obj["detail"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                if (message.isNotBlank()) {
                    val category = when (catStr) {
                        "AUTH" -> DiagnosticCategory.AUTH
                        "CRASH" -> DiagnosticCategory.CRASH
                        "SYSTEM" -> DiagnosticCategory.SYSTEM
                        else -> DiagnosticCategory.NETWORK
                    }
                    when (level) {
                        "ERROR" -> LinDoDiagnosticLogger.error(category, tag, message, detail)
                        "WARN" -> LinDoDiagnosticLogger.warn(category, tag, message, detail)
                        else -> LinDoDiagnosticLogger.info(category, tag, message, detail)
                    }
                }
            }
            "lindo://cf-origin-without-challenge" -> {
                runUiSafeStateWrite {
                    PlatformSessionRecovery.returnFromUnchallengedPage()
                }
            }
            "lindo://auth-notice" -> {
                val msg = parseStringPayload(payloadJson).trim()
                if (msg.isNotEmpty()) {
                    runUiSafeStateWrite {
                        PlatformSessionRecovery.verificationMessage = msg
                    }
                    scope.launch(Dispatchers.Main) { onShowToast(msg) }
                }
            }
        }
    }

    private fun parseBooleanPayload(payloadJson: String): Boolean {
        val trimmed = payloadJson.trim()
        if (trimmed == "true") return true
        if (trimmed == "false") return false
        val el = runCatching { json.parseToJsonElement(trimmed) }.getOrNull() ?: return false
        return (el as? kotlinx.serialization.json.JsonPrimitive)?.booleanOrNull
            ?: (el as? JsonObject)?.get("needed")?.jsonPrimitive?.booleanOrNull
            ?: (el as? JsonObject)?.get("visible")?.jsonPrimitive?.booleanOrNull
            ?: false
    }

    private fun parseStringPayload(payloadJson: String): String {
        val trimmed = payloadJson.trim()
        val el = runCatching { json.parseToJsonElement(trimmed) }.getOrNull() ?: return trimmed
        return (el as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
            ?: (el as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
            ?: (el as? JsonObject)?.get("error")?.jsonPrimitive?.contentOrNull
            ?: ""
    }

    fun syncHostSessionAuth(pendingImportRawCookies: String? = null) {
        if (!NativeLindoCoreBridge.isAsyncCoreStarted()) return
        val hasPendingImport = !pendingImportRawCookies.isNullOrBlank()
        val isLoggedIn = hasPendingImport || UserApiKeyAuthManager.isAuthorized()
        val apiKey = if (!hasPendingImport && isLoggedIn) UserApiKeyAuthManager.getApiKey()?.takeIf { it.isNotBlank() } else null
        val clientId = UserApiKeyAuthManager.getClientId().takeIf { it.isNotBlank() }
        val user = if (!hasPendingImport && isLoggedIn) UserApiKeyAuthManager.currentUser else null
        val sessionGen = UserApiKeyAuthManager.sessionGeneration
        val sentinelCookies = when {
            hasPendingImport -> pendingImportRawCookies.orEmpty()
            isLoggedIn -> CookieSentinel.buildCookieHeader(includeCloudflareCookies = true)
            else -> ""
        }
        val nowMs = System.currentTimeMillis()
        val authoritySnap = CfClearanceAuthority.snapshot(nowMs)
        val sentinelCf = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["cf_clearance"]
        // Major 3: Prefer CfClearanceAuthority's authoritative first-seen timestamp / ageSecs so
        // routine cookie syncs never reset ticket age to `now` and break 10.5h near-expiry refresh.
        val cfUpdatedAtMs = when {
            authoritySnap.updatedAtEpochMs > 0L &&
                (sentinelCf == null || authoritySnap.incumbent == sentinelCf.value) ->
                authoritySnap.updatedAtEpochMs
            authoritySnap.ageSecs != null && authoritySnap.ageSecs >= 0L ->
                (nowMs - authoritySnap.ageSecs * 1000L).coerceAtLeast(1L)
            else -> sentinelCf?.updatedAtEpochMs?.takeIf { it > 0L }
        }
        fun pushSync(rawCookies: String?) {
            NativeLindoCoreBridge.callSync(
                "ug_sync_host_session_auth",
                buildJsonObject {
                    put("scope", do_.linux.lindo.core.network.LindoDiscourseClient.SCOPE)
                    put("isLoggedIn", isLoggedIn)
                    put("sessionGeneration", sessionGen)
                    // C1/M4: Protect live browser `_t` during manual cookie import probe or transient Keystore lock.
                    if (hasPendingImport || (!isLoggedIn && isKeystoreTemporarilyUnavailable())) {
                        put("deferBrowserTSweep", true)
                    }
                    // Omit `rawCookies` on logout/guest so Rust preserves `cf_clearance` across logout (M7).
                    if (!rawCookies.isNullOrBlank()) {
                        put("rawCookies", rawCookies)
                    }
                    cfUpdatedAtMs?.let { put("cfClearanceUpdatedAtMs", it) }
                    apiKey?.let { put("userApiKey", it) }
                    clientId?.let { put("userApiClientId", it) }
                    user?.username?.takeIf { it.isNotBlank() && it != "linuxdo_user" }?.let { put("username", it) }
                    user?.userId?.takeIf { it > 0 }?.let { put("userId", it) }
                }
            )
        }
        // Synchronous push guarantees strict ordering across rapid account switches/logouts.
        pushSync(if (isLoggedIn) sentinelCookies.takeIf { it.isNotBlank() } else null)
        if (isLoggedIn && sentinelCookies.isBlank()) {
            scope.launch(Dispatchers.IO) {
                var cmCookies = ""
                runCatching {
                    runOnCookieIo {
                        cmCookies = getCookieManager().getCookie("https://linux.do").orEmpty()
                    }
                }
                if (cmCookies.isNotBlank() && UserApiKeyAuthManager.sessionGeneration == sessionGen) {
                    pushSync(cmCookies)
                }
            }
        }
    }

    fun notePageStarted(
        url: String?,
        nowElapsedMs: Long = System.nanoTime() / 1_000_000L
    ): Boolean {
        navEpoch.incrementAndGet()
        consecutiveEvalTimeouts.set(0)
        awaitingInitialPageStarted = false
        val cleanUrl = url.orEmpty()
        if (cleanUrl.isNotBlank()) {
            currentUrl = cleanUrl
            if (modalVisible && isLiveReloadableLinuxDoUrl(cleanUrl)) modalUrl = cleanUrl
        }
        loading = true
        rendererCrashRecoveryPending.set(false)
        lastNavigationError = ""
        // Android SDK 37 (Chromium WebView 159) can deliver `onReceivedHttpError(403/404)`
        // ~100ms BEFORE `onPageStarted(url)` for the exact same main-frame response.
        // Consume a matching fresh pre-start error once instead of wiping `mainFrameStatus`,
        // `mainFrameChallenge`, `docChallengeCounted`, and `origin404` back to zero.
        val pending = pendingPreStartHttpError
        pendingPreStartHttpError = null
        val ageMs = if (pending != null) nowElapsedMs - pending.atElapsedMs else -1L
        val preservedPreStartError = pending != null &&
            ageMs in 0L..PRE_START_HTTP_ERROR_TTL_MS &&
            sameNavigationUrl(cleanUrl, pending.url)
        if (preservedPreStartError && pending != null) {
            currentPageHasHttpError = true
            mainFrameStatus = pending.status
            mainFrameChallenge = pending.isCfChallenge
            origin404 = pending.origin404
            docChallengeCounted = pending.isCfChallenge
            originCommitted = false
            if (pending.isCfChallenge) {
                maskVisible = false
            } else if (pending.origin404 && modalVisible && !bridgeModalLoginMode) {
                maskVisible = true
                maskMessage = "正在确认验证结果…"
            }
        } else {
            currentPageHasHttpError = false
            origin404 = false
            mainFrameStatus = 0
            mainFrameChallenge = false
            docChallengeCounted = false
        }
        // Fail any in-flight `evaluate` commands from the previous V8 document immediately so
        // BridgeEngine never stalls for 27 seconds waiting on a destroyed context.
        failAllPendingEvals("WebView navigated")
        val syncMaskVisible = maskVisible
        val syncMaskMessage = maskMessage
        runUiSafeStateWrite {
            bridgeLoading = true
            bridgeMaskVisible = syncMaskVisible
            if (syncMaskMessage.isNotBlank()) bridgeMaskMessage = syncMaskMessage
            if (isAllowedLinuxDoUrl(cleanUrl)) bridgeCurrentUrl = cleanUrl
        }
        return preservedPreStartError
    }

    /**
     * Marks main-frame visual commit without EVER clobbering an already-recorded >= 400 HTTP
     * error, Cloudflare challenge status, or `/challenge` origin 404.
     */
    fun notePageCommitVisible(url: String?) {
        val cleanUrl = url.orEmpty()
        if (cleanUrl.isNotBlank()) currentUrl = cleanUrl
        if (!mainFrameChallenge && !origin404 && (mainFrameStatus == 0 || mainFrameStatus in 200..399)) {
            originCommitted = true
        }
    }

    fun notePageFinished(url: String?, isValidOrigin: Boolean) {
        val cleanUrl = url.orEmpty()
        if (cleanUrl.isNotBlank()) {
            currentUrl = cleanUrl
            if (modalVisible && isLiveReloadableLinuxDoUrl(cleanUrl)) modalUrl = cleanUrl
        }
        loading = false
        processTerminated = false
        if (isValidOrigin && !mainFrameChallenge && !origin404 && mainFrameStatus < 400) {
            originCommitted = true
        }
        runUiSafeStateWrite {
            bridgeLoading = false
            if (isAllowedLinuxDoUrl(cleanUrl)) bridgeCurrentUrl = cleanUrl
        }
    }

    fun noteNavigationError(url: String?, errorMessage: String) {
        val cleanUrl = url.orEmpty()
        if (cleanUrl.isNotBlank()) currentUrl = cleanUrl
        loading = false
        originCommitted = false
        lastNavigationError = errorMessage
        runUiSafeStateWrite {
            bridgeLoading = false
        }
    }

    fun noteRenderProcessGone(willAutoRecover: Boolean = false) {
        consecutiveEvalTimeouts.set(0)
        processTerminated = true
        originCommitted = false
        failAllPendingEvals("WebView render process gone")
        if (willAutoRecover) {
            // Keep `loading = true` and suppress `lastNavigationError` while `MainActivity`
            // recreates the persistent WebView (both visible modal AND silent pre-modal verify/login),
            // and arm `rendererCrashRecoveryPending` so the new instance unconditionally loads `recoverTarget`.
            rendererCrashRecoveryPending.set(true)
            loading = true
            lastNavigationError = ""
            runUiSafeStateWrite {
                bridgeLoading = true
            }
            return
        }
        rendererCrashRecoveryPending.set(false)
        loading = false
        lastNavigationError = "render_process_gone"
        runUiSafeStateWrite {
            bridgeLoading = false
        }
    }

    fun noteModalChallengeDetected(interactive: Boolean) {
        observedMainFrameChallenge = true
        mainFrameChallenge = true
        if (!docChallengeCounted) {
            docChallengeCounted = true
            mainFrameChallengeCount += 1
        }
        origin404 = false
        originCommitted = false
        // C1: Never leave full-screen settle mask covering a live Cloudflare challenge or Turnstile checkbox.
        maskVisible = false
        if (interactive) {
            interactiveRequired = true
        }
        runUiSafeStateWrite {
            bridgeMaskVisible = false
        }
    }

    /**
     * Marks a settled Discourse forum DOM (`#data-preloaded` / `header.d-header`) clean after a
     * post-Turnstile HTTP 200 reload (where Android `WebViewClient` does not emit `onReceivedHttpError`,
     * leaving `mainFrameStatus == 0`). Never clobbers `/challenge` 404 or any `>= 400` HTTP error.
     */
    fun noteOriginProbeClean(url: String?) {
        val cleanUrl = url.orEmpty().trim()
        if (cleanUrl.isNotBlank()) {
            currentUrl = cleanUrl
            if (modalVisible && isLiveReloadableLinuxDoUrl(cleanUrl)) modalUrl = cleanUrl
            if (isAllowedLinuxDoUrl(cleanUrl)) {
                runUiSafeStateWrite { bridgeCurrentUrl = cleanUrl }
            }
        }
        if (origin404 || mainFrameStatus >= 400) {
            loading = false
            runUiSafeStateWrite { bridgeLoading = false }
            return
        }
        mainFrameStatus = 200
        mainFrameChallenge = false
        interactiveRequired = false
        origin404 = false
        originCommitted = true
        loading = false
        val maskSettlingForum = (modalVisible || bridgeModalVisible) && !bridgeModalLoginMode
        if (maskSettlingForum) {
            maskVisible = true
            maskMessage = "正在确认验证结果…"
        }
        runUiSafeStateWrite {
            bridgeLoading = false
            if (maskSettlingForum) {
                bridgeMaskMessage = "正在确认验证结果…"
                bridgeMaskDark = maskDark
                bridgeMaskVisible = true
            }
        }
    }

    fun noteModalDismissedByUser() {
        cancelled = true
        modalVisible = false
        modalUrl = ""
        maskVisible = false
        rescueBtnVisible = false
        interactiveRequired = false
        rendererCrashRecoveryPending.set(false)
        observedMainFrameChallenge = false
        mainFrameChallengeCount = 0
        docChallengeCounted = false
        awaitingInitialPageStarted = false
        currentPageHasHttpError = false
        pendingPreStartHttpError = null
        runUiSafeStateWrite {
            bridgeModalLoginMode = false
            bridgeModalVisible = false
            bridgeMaskVisible = false
            bridgeRescueVisible = false
            bridgeRescueTargetMode = null
            bridgeRescueVpnYielded = false
            bridgeRescueLabel = ""
        }
        syncAndroidVerifyingFlag()
        scope.launch(Dispatchers.Main) {
            onParkWebViewInTinyHost()
        }
    }

    fun noteModalVerifyPassed() {
        cancelled = false
        modalVisible = false
        modalUrl = ""
        maskVisible = false
        rescueBtnVisible = false
        interactiveRequired = false
        rendererCrashRecoveryPending.set(false)
        mainFrameChallenge = false
        observedMainFrameChallenge = false
        mainFrameChallengeCount = 0
        docChallengeCounted = false
        awaitingInitialPageStarted = false
        currentPageHasHttpError = false
        pendingPreStartHttpError = null
        origin404 = false
        runUiSafeStateWrite {
            bridgeModalLoginMode = false
            bridgeModalVisible = false
            bridgeMaskVisible = false
            bridgeRescueVisible = false
            bridgeRescueTargetMode = null
            bridgeRescueVpnYielded = false
            bridgeRescueLabel = ""
        }
        syncAndroidVerifyingFlag()
    }

    fun noteMainFrameNavigation(
        url: String?,
        httpStatus: Int,
        isCfChallenge: Boolean,
        nowElapsedMs: Long = System.nanoTime() / 1_000_000L
    ) {
        val cleanUrl = url.orEmpty()
        val isPreStart = httpStatus >= 400 && (
            awaitingInitialPageStarted ||
                !loading ||
                currentPageHasHttpError ||
                (cleanUrl.isNotBlank() && currentUrl.isNotBlank() && !sameNavigationUrl(cleanUrl, currentUrl))
            )
        if (cleanUrl.isNotBlank()) {
            currentUrl = cleanUrl
            if (modalVisible && isLiveReloadableLinuxDoUrl(cleanUrl)) modalUrl = cleanUrl
        }
        mainFrameStatus = httpStatus
        mainFrameChallenge = isCfChallenge
        if (isCfChallenge) {
            observedMainFrameChallenge = true
            if (isPreStart || !docChallengeCounted) {
                docChallengeCounted = true
                mainFrameChallengeCount += 1
            }
            origin404 = false
            originCommitted = false
            maskVisible = false
            runUiSafeStateWrite {
                bridgeMaskVisible = false
            }
        } else {
            val lowerPath = runCatching {
                android.net.Uri.parse(cleanUrl).path
            }.getOrNull()?.lowercase()
                ?: runCatching { java.net.URI(cleanUrl).path?.lowercase() }.getOrNull()
                .orEmpty()
            val isOriginChallenge404 = httpStatus == 404 && (
                lowerPath == "/challenge" ||
                    lowerPath == "/challenge/"
                )
            origin404 = isOriginChallenge404
            if (isOriginChallenge404) {
                interactiveRequired = false
                if ((modalVisible || bridgeModalVisible) && !bridgeModalLoginMode) {
                    maskVisible = true
                    maskMessage = "正在确认验证结果…"
                    runUiSafeStateWrite {
                        bridgeMaskMessage = "正在确认验证结果…"
                        bridgeMaskDark = maskDark
                        bridgeMaskVisible = true
                    }
                }
            }
            if (httpStatus in 200..399) {
                originCommitted = true
            }
        }
        if (httpStatus >= 400) {
            if (isPreStart) {
                pendingPreStartHttpError = PreStartMainFrameHttpError(
                    url = cleanUrl,
                    status = httpStatus,
                    isCfChallenge = isCfChallenge,
                    origin404 = origin404,
                    atElapsedMs = nowElapsedMs
                )
                currentPageHasHttpError = false
            } else {
                pendingPreStartHttpError = null
                currentPageHasHttpError = true
            }
        } else {
            pendingPreStartHttpError = null
            currentPageHasHttpError = false
        }
    }

    override fun onWebViewCommand(reqId: Long, method: String, paramsJson: String, timeoutMs: Long) {
        val params = runCatching {
            json.parseToJsonElement(paramsJson.ifBlank { "{}" }).jsonObject
        }.getOrDefault(JsonObject(emptyMap()))

        scope.launch(Dispatchers.IO) {
            try {
                when (method) {
                    "init" -> {
                        // C3: Wait for startup cookies and ECH ProxyController override before
                        // Rust issues any cold-start navigation or first-screen request.
                        awaitStartupAndProxyReady()
                        val wv = ensureApiWebView()
                        if (wv == null) {
                            NativeLindoCoreBridge.completeWebViewCommand(
                                reqId,
                                false,
                                """{"error":"Android WebView unavailable"}"""
                            )
                            return@launch
                        }
                        withContext(Dispatchers.Main) {
                            wv.settings.userAgentString?.let { bridgeUserAgent = it }
                        }
                        cancelled = false
                        NativeLindoCoreBridge.completeWebViewCommand(reqId, true, "{}")
                    }
                    "navigate" -> {
                        awaitStartupAndProxyReady()
                        val rawTargetUrl = params["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        val backgroundBootstrap = params["backgroundBootstrap"]?.jsonPrimitive?.booleanOrNull == true
                        val allowSyntheticBootstrap = params["allowSyntheticBootstrap"]?.jsonPrimitive?.booleanOrNull
                            ?: backgroundBootstrap
                        val valid = rawTargetUrl == "about:blank" || isAllowedLinuxDoUrl(rawTargetUrl)
                        if (!valid) {
                            NativeLindoCoreBridge.completeWebViewCommand(reqId, false, """{"error":"Invalid navigation target"}""")
                            return@launch
                        }
                        // C2/C4 cold-start fast path: `allowSyntheticBootstrap` controls synthetic
                        // `/__lindo_bridge__` (separate from `backgroundBootstrap` so Windows keeps SPA blocking).
                        val targetUrl = if (allowSyntheticBootstrap &&
                            (rawTargetUrl == "https://linux.do/about" || rawTargetUrl == "https://linux.do/about/")
                        ) {
                            "https://linux.do/__lindo_bridge__"
                        } else {
                            rawTargetUrl
                        }
                        runWithNavLock {
                            cancelled = false
                            processTerminated = false
                            origin404 = false
                            interactiveRequired = false
                            mainFrameStatus = 0
                            mainFrameChallenge = false
                            mainFrameChallengeCount = 0
                            docChallengeCounted = false
                            awaitingInitialPageStarted = true
                            currentPageHasHttpError = false
                            pendingPreStartHttpError = null
                            observedMainFrameChallenge = false
                            originCommitted = false
                            lastNavigationError = ""
                            maskVisible = false
                            val wv = ensureApiWebView()
                            if (wv == null) {
                                NativeLindoCoreBridge.completeWebViewCommand(reqId, false, """{"error":"WebView unavailable"}""")
                                return@runWithNavLock
                            }
                            withContext(Dispatchers.Main) {
                                loading = true
                                currentUrl = targetUrl
                                if (modalVisible) modalUrl = targetUrl
                                bridgeLoading = true
                                bridgeMaskVisible = false
                                bridgeCurrentUrl = targetUrl
                                if ((modalVisible || bridgeModalVisible) && !bridgeModalLoginMode) {
                                    // Clear stale Discourse `#d-splash` / forum shell before escalating `/` -> `/challenge`
                                    // so the previous giant Linux.do splash logo never freezes under `linux.do/challenge`.
                                    runCatching {
                                        wv.evaluateJavascript(
                                            "try{var s=document.getElementById('d-splash');if(s)s.remove();if(document.querySelector('#data-preloaded,header.d-header')&&document.body){document.body.innerHTML='';}}catch(_){}",
                                            null
                                        )
                                    }
                                }
                                wv.loadUrl(targetUrl)
                            }
                            NativeLindoCoreBridge.completeWebViewCommand(reqId, true, "{}")
                        }
                    }
                    "evaluate" -> {
                        if (!modalVisible) {
                            awaitStartupAndProxyReady()
                        }
                        val script = params["script"]?.jsonPrimitive?.contentOrNull ?: "null"
                        val wv = getApiWebView() ?: ensureApiWebView()
                        if (wv == null) {
                            NativeLindoCoreBridge.completeWebViewCommand(reqId, false, """{"error":"WebView unavailable"}""")
                            return@launch
                        }
                        val evalNonce = nextEvalNonce()
                        val effectiveTimeoutMs = (if (timeoutMs > 0L) timeoutMs else 25_000L) + 2_000L
                        val reaper = scope.launch(Dispatchers.Default) {
                            delay(effectiveTimeoutMs)
                            val expired = pendingEvalJobs[reqId]
                            if (expired != null && expired.nonce == evalNonce && pendingEvalJobs.remove(reqId, expired)) {
                                NativeLindoCoreBridge.completeWebViewCommand(
                                    reqId,
                                    false,
                                    """{"error":"WebView JS evaluation timed out"}"""
                                )
                                // M4/M6: Self-heal wedged hidden apiWebView after 2 consecutive foreground eval timeouts.
                                if (!modalVisible && do_.linux.lindo.core.connect.UserPresenceService.isForeground) {
                                    if (consecutiveEvalTimeouts.incrementAndGet() >= 2) {
                                        consecutiveEvalTimeouts.set(0)
                                        onWebViewWedged()
                                    }
                                } else {
                                    consecutiveEvalTimeouts.set(0)
                                }
                            }
                        }
                        val pendingEntry = PendingEval(evalNonce, reaper)
                        pendingEvalJobs.put(reqId, pendingEntry)?.reaper?.cancel()
                        val reqIdQuoted = JSONObject.quote(reqId.toString())
                        val nonceQuoted = JSONObject.quote(evalNonce)
                        val wrapped = """
                            (() => {
                              if (!window.LinDoCoreEval) return "__LINDO_NO_BRIDGE__";
                              (async () => {
                                try {
                                  const __res = await (
$script
                                  );
                                  const __raw = JSON.stringify(__res === undefined ? null : __res);
                                  const __out = typeof __raw === 'string' ? __raw : 'null';
                                  if (window.LinDoCoreEval) window.LinDoCoreEval.resolve($reqIdQuoted, $nonceQuoted, __out);
                                } catch (err) {
                                  const __msg = err && err.message ? String(err.message) : String(err);
                                  if (window.LinDoCoreEval) window.LinDoCoreEval.reject($reqIdQuoted, $nonceQuoted, __msg);
                                }
                              })();
                              return "__LINDO_EVAL_DISPATCHED__";
                            })()
                        """.trimIndent()
                        withContext(Dispatchers.Main) {
                            wv.evaluateJavascript(wrapped) { syncResult ->
                                if (syncResult != null && syncResult.contains("__LINDO_NO_BRIDGE__")) {
                                    if (pendingEvalJobs.remove(reqId, pendingEntry)) {
                                        pendingEntry.reaper.cancel()
                                        NativeLindoCoreBridge.completeWebViewCommand(
                                            reqId,
                                            false,
                                            """{"error":"LinDoCoreEval JS bridge not injected in current document"}"""
                                        )
                                    }
                                } else if (syncResult == null || syncResult == "null" || !syncResult.contains("__LINDO_EVAL_DISPATCHED__")) {
                                    // Android WebView immediately invokes the callback with "null" on JS syntax errors
                                    // or aborted documents; fail fast instead of hanging until the 27s reaper fires.
                                    if (pendingEvalJobs.remove(reqId, pendingEntry)) {
                                        pendingEntry.reaper.cancel()
                                        NativeLindoCoreBridge.completeWebViewCommand(
                                            reqId,
                                            false,
                                            """{"error":"WebView JS evaluation failed to dispatch (syntax error or detached document)"}"""
                                        )
                                    }
                                }
                            }
                        }
                    }
                    "status" -> {
                        val liveUrl = withContext(Dispatchers.Main) {
                            getApiWebView()?.url ?: currentUrl
                        }
                        val effectiveUrl = liveUrl.ifBlank { modalUrl }
                        val statusJson = buildJsonObject {
                            put("cancelled", cancelled)
                            put("loading", loading)
                            put("url", effectiveUrl)
                            put("processTerminated", processTerminated)
                            put("origin404", origin404)
                            put("interactiveRequired", interactiveRequired)
                            put("mainFrameStatus", mainFrameStatus)
                            put("mainFrameChallenge", mainFrameChallenge)
                            put("mainFrameChallengeCount", mainFrameChallengeCount)
                            put("observedMainFrameChallenge", observedMainFrameChallenge)
                            put("originCommitted", originCommitted)
                            put("maskVisible", maskVisible)
                            put("maskMessage", maskMessage)
                            put("bridgeUa", bridgeUserAgent)
                            put("error", lastNavigationError)
                        }.toString()
                        NativeLindoCoreBridge.completeWebViewCommand(reqId, true, statusJson)
                    }
                    "show" -> {
                        cancelled = false
                        val loginMode = params["login"]?.jsonPrimitive?.booleanOrNull == true
                        val darkParam = params["dark"]?.jsonPrimitive?.booleanOrNull
                        if (darkParam != null) maskDark = darkParam
                        val explicitUrl = params["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        val wv = ensureApiWebView()
                        if (wv == null) {
                            NativeLindoCoreBridge.completeWebViewCommand(
                                reqId,
                                false,
                                """{"error":"Android WebView unavailable"}"""
                            )
                            return@launch
                        }
                        modalVisible = true
                        // C1: Always clear any prior settle mask when showing interactive modal.
                        maskVisible = false
                        if (!loginMode) {
                            do_.linux.lindo.core.network.NetworkRecoveryPolicy.androidVerifying = true
                        }
                        if (explicitUrl.isNotEmpty() && isLiveReloadableLinuxDoUrl(explicitUrl)) {
                            modalUrl = explicitUrl
                        } else if (!isLiveReloadableLinuxDoUrl(modalUrl)) {
                            modalUrl = currentUrl.takeIf { isLiveReloadableLinuxDoUrl(it) }
                                ?: if (loginMode) "https://linux.do/login" else "https://linux.do/challenge"
                        }
                        val wasModalVisible = bridgeModalVisible
                        val attachWaiter = if (!wasModalVisible) {
                            CompletableDeferred<Unit>().also { modalAttachSignal = it }
                        } else {
                            null
                        }
                        withContext(Dispatchers.Main) {
                            bridgeMaskVisible = false
                            if (darkParam != null) bridgeMaskDark = darkParam
                            if (explicitUrl.isNotEmpty() && isAllowedLinuxDoUrl(explicitUrl) &&
                                wv.url != explicitUrl
                            ) {
                                loading = true
                                currentUrl = explicitUrl
                                bridgeLoading = true
                                bridgeCurrentUrl = explicitUrl
                                wv.loadUrl(explicitUrl)
                            } else if (wv.url?.isNotBlank() == true && isAllowedLinuxDoUrl(wv.url.orEmpty())) {
                                bridgeCurrentUrl = wv.url.orEmpty()
                            }
                            bridgeModalLoginMode = loginMode
                            bridgeModalVisible = true
                            syncAndroidVerifyingFlag()
                        }
                        if (attachWaiter != null) {
                            withTimeoutOrNull(180L) { attachWaiter.await() }
                            if (modalAttachSignal === attachWaiter) {
                                modalAttachSignal = null
                            }
                        }
                        NativeLindoCoreBridge.completeWebViewCommand(reqId, true, "{}")
                    }
                    "hide" -> {
                        modalVisible = false
                        modalUrl = ""
                        maskVisible = false
                        origin404 = false
                        rescueBtnVisible = false
                        observedMainFrameChallenge = false
                        mainFrameChallengeCount = 0
                        docChallengeCounted = false
                        awaitingInitialPageStarted = false
                        currentPageHasHttpError = false
                        pendingPreStartHttpError = null
                        interactiveRequired = false
                        withContext(Dispatchers.Main) {
                            bridgeModalLoginMode = false
                            bridgeModalVisible = false
                            bridgeMaskVisible = false
                            bridgeRescueVisible = false
                            bridgeRescueTargetMode = null
                            bridgeRescueVpnYielded = false
                            bridgeRescueLabel = ""
                            onParkWebViewInTinyHost()
                        }
                        syncAndroidVerifyingFlag()
                        NativeLindoCoreBridge.completeWebViewCommand(reqId, true, "{}")
                    }
                    "parkHiddenFrame", "parkIdle" -> {
                        val explicitParkHidden = method == "parkHiddenFrame"
                        if (!modalVisible && !bridgeModalVisible && !outerSiteVerifyActive.get()) {
                            withContext(Dispatchers.Main) {
                                // 🟠 #3a (Round 14): Re-check modal/verify state on Main thread right
                                // before parking so a concurrent `show()` never loses its Turnstile DOM.
                                if (modalVisible || bridgeModalVisible || outerSiteVerifyActive.get()) {
                                    return@withContext
                                }
                                onParkWebViewInTinyHost()
                                val wv = getApiWebView()
                                val liveUrl = wv?.url.orEmpty()
                                val urlNoQuery = liveUrl.substringBefore('?').substringBefore('#')
                                val livePath = if (urlNoQuery.contains("://")) {
                                    val afterScheme = urlNoQuery.substringAfter("://")
                                    if (afterScheme.contains('/')) "/" + afterScheme.substringAfter('/') else "/"
                                } else {
                                    urlNoQuery
                                }.lowercase()
                                val isActiveAuthOnly = livePath == "/login" ||
                                    livePath.startsWith("/login/") ||
                                    livePath == "/session/otp" ||
                                    livePath.startsWith("/session/otp/")
                                val isActiveChallenge = livePath == "/challenge" ||
                                    livePath.startsWith("/challenge/")
                                if (wv != null && explicitParkHidden && liveUrl.endsWith("/__lindo_bridge__", ignoreCase = true)) {
                                    // 0-RTT post-verify fast path: `/challenge` 404 was already neutralized
                                    // and renamed via `history.replaceState(null, '', '/__lindo_bridge__')`.
                                    onHiddenBridgeParkedCleanOrigin()
                                } else if (wv != null &&
                                    !isActiveAuthOnly &&
                                    (explicitParkHidden || (!loading && !isActiveChallenge)) &&
                                    liveUrl.isNotBlank() &&
                                    liveUrl != "about:blank" &&
                                    !liveUrl.endsWith("/__lindo_bridge__", ignoreCase = true)
                                ) {
                                    if (loading) runCatching { wv.stopLoading() }
                                    wv.loadUrl("https://linux.do/__lindo_bridge__")
                                }
                            }
                        }
                        NativeLindoCoreBridge.completeWebViewCommand(reqId, true, "{}")
                    }
                    "setVerifyMask" -> {
                        val vis = params["visible"]?.jsonPrimitive?.booleanOrNull == true
                        val msg = params["message"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        val dark = params["dark"]?.jsonPrimitive?.booleanOrNull
                        maskVisible = vis
                        if (msg != null) maskMessage = msg
                        if (dark != null) maskDark = dark
                        withContext(Dispatchers.Main) {
                            bridgeMaskVisible = vis
                            if (msg != null) bridgeMaskMessage = msg
                            if (dark != null) bridgeMaskDark = dark
                        }
                        NativeLindoCoreBridge.completeWebViewCommand(reqId, true, "{}")
                    }
                    "setRescueButton" -> {
                        val vis = params["visible"]?.jsonPrimitive?.booleanOrNull == true
                        val targetMode = params["targetMode"]?.jsonPrimitive?.contentOrNull?.trim()
                            ?.takeIf { it.isNotEmpty() }
                        val reason = params["reason"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        val resolvedLabel = when (targetMode) {
                            "ech_force_direct" -> platformCopy("切内置直连", "Cắt kết nối trực tiếp tích hợp")
                            "smart_auto" -> platformCopy("切代理优先", "Tất cả các đại lý đều được ưu tiên")
                            "system_default" -> platformCopy("跟随系统", "Theo hệ thống")
                            else -> ""
                        }
                        rescueBtnVisible = vis && targetMode != null
                        if (vis && targetMode != null) {
                            rescueTextGuidanceActive = false
                        }
                        withContext(Dispatchers.Main) {
                            if (vis && targetMode != null) {
                                bridgeRescueVisible = true
                                bridgeRescueTargetMode = targetMode
                                bridgeRescueLabel = resolvedLabel
                                if (reason.isNotEmpty()) bridgeRescueReason = reason
                            } else if (!vis && !bridgeRescueVpnYielded && !rescueTextGuidanceActive) {
                                // Do not clobber a text-only guidance banner emitted via
                                // `lindo://site-window-rescue` when `setRescueButton(visible=false)` follows.
                                bridgeRescueVisible = false
                                bridgeRescueTargetMode = null
                                bridgeRescueLabel = ""
                            }
                        }
                        NativeLindoCoreBridge.completeWebViewCommand(reqId, true, "{}")
                    }
                    "cookies" -> {
                        var header = ""
                        var cookieInfos: List<String> = emptyList()
                        runOnCookieIo {
                            val cm = getCookieManager()
                            // M2: Never call blocking SQLite fsync `cm.flush()` on read-only `"cookies"` polls.
                            header = runCatching { cm.getCookie("https://linux.do").orEmpty() }.getOrDefault("")
                            cookieInfos = runCatching {
                                if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.GET_COOKIE_INFO)) {
                                    androidx.webkit.CookieManagerCompat.getCookieInfo(cm, "https://linux.do")
                                } else {
                                    emptyList()
                                }
                            }.getOrDefault(emptyList())
                        }
                        val payload = buildJsonObject {
                            put("cookies", parseCookieInfoToJsonArray(header, cookieInfos))
                        }.toString()
                        NativeLindoCoreBridge.completeWebViewCommand(reqId, true, payload)
                    }
                    "setCookies" -> {
                        val incoming = (params["cookies"] as? JsonArray).orEmpty()
                        runOnCookieIo {
                            applyBridgeSetCookies(incoming, cookieManagerStoreOps(getCookieManager()))
                        }
                        NativeLindoCoreBridge.completeWebViewCommand(reqId, true, "{}")
                    }
                    "clearForumClearance" -> {
                        val keepValue = params["keepValue"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        val customClear = onClearForumClearance
                        if (customClear != null && keepValue.isEmpty()) {
                            runCatching { customClear() }
                        } else {
                            runOnCookieIo {
                                clearForumClearanceCookies(keepValue, cookieManagerStoreOps(getCookieManager()))
                            }
                        }
                        NativeLindoCoreBridge.completeWebViewCommand(reqId, true, "{}")
                    }
                    "sweepAuthCookies" -> {
                        val mode = params["mode"]?.jsonPrimitive?.contentOrNull ?: "dedupe"
                        val preferredT = params["preferredT"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        runOnCookieIo {
                            val cm = getCookieManager()
                            val existingHeader = if (mode == "dedupe" && preferredT.isEmpty()) {
                                runCatching { cm.getCookie("https://linux.do").orEmpty() }.getOrDefault("")
                            } else {
                                ""
                            }
                            val fallbackT = if (mode == "dedupe" && preferredT.isEmpty()) {
                                extractCookieValue(existingHeader, "_t")
                            } else {
                                ""
                            }
                            val authNames = listOf("_t", "_forum_session", "authentication_data", "_rt")
                            for (name in authNames) {
                                if (mode == "clear") {
                                    runCatching { cm.setCookie("https://linux.do", "$name=; Max-Age=0; Path=/; Secure; HttpOnly") }
                                }
                                runCatching { cm.setCookie("https://linux.do", "$name=; Max-Age=0; Domain=.linux.do; Path=/; Secure; HttpOnly") }
                                runCatching { cm.setCookie("https://linux.do", "$name=; Max-Age=0; Domain=.linux.do; Path=/; Secure") }
                            }
                            // Preserve host-only `_t` in `dedupe` mode (aligning macOS/iOS WKWebView):
                            // Chromium CookieManager can drop host-only cookies alongside domain sweeps,
                            // so explicitly re-pin `preferredT` (or the pre-sweep `_t`) on `https://linux.do`.
                            if (mode == "dedupe") {
                                val effectiveT = preferredT.ifBlank { fallbackT }
                                if (effectiveT.isNotBlank()) {
                                    runCatching {
                                        cm.setCookie(
                                            "https://linux.do",
                                            "_t=$effectiveT; Path=/; Max-Age=5184000; Secure; HttpOnly; SameSite=Lax"
                                        )
                                    }
                                }
                            }
                            runCatching { cm.flush() }
                        }
                        NativeLindoCoreBridge.completeWebViewCommand(reqId, true, "{}")
                    }
                    "resetAccountBrowser" -> {
                        runOnCookieIo {
                            val cm = getCookieManager()
                            val subdomains = listOf(
                                "https://connect.linux.do",
                                "https://credit.linux.do",
                                "https://cdk.linux.do",
                                "https://hub.linux.do",
                                "https://lottery.linux.do"
                            )
                            for (sub in subdomains) {
                                runCatching { cm.setCookie(sub, "_t=; Max-Age=0; Path=/; Secure; HttpOnly") }
                                runCatching { cm.setCookie(sub, "_forum_session=; Max-Age=0; Path=/; Secure; HttpOnly") }
                            }
                            runCatching { cm.flush() }
                        }
                        NativeLindoCoreBridge.completeWebViewCommand(reqId, true, "{}")
                    }
                    "openBrowser" -> {
                        val url = params["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        if (isAllowedLinuxDoUrl(url)) {
                            withContext(Dispatchers.Main) { openExternalBrowser(url) }
                            NativeLindoCoreBridge.completeWebViewCommand(reqId, true, "{}")
                        } else {
                            NativeLindoCoreBridge.completeWebViewCommand(reqId, false, """{"error":"Invalid browser URL"}""")
                        }
                    }
                    "setDockBadge" -> {
                        NativeLindoCoreBridge.completeWebViewCommand(reqId, true, "{}")
                    }
                    else -> {
                        NativeLindoCoreBridge.completeWebViewCommand(
                            reqId,
                            false,
                            """{"error":"Unsupported AndroidLindoWebViewHost command: $method"}"""
                        )
                    }
                }
            } catch (err: Throwable) {
                pendingEvalJobs.remove(reqId)?.reaper?.cancel()
                val msg = err.message?.takeIf { it.isNotBlank() } ?: err::class.simpleName.orEmpty()
                NativeLindoCoreBridge.completeWebViewCommand(
                    reqId,
                    false,
                    buildJsonObject { put("error", msg) }.toString()
                )
            }
        }
    }

    internal interface BridgeCookieStoreOps {
        suspend fun setCookiesBatch(entries: List<Pair<String, String>>): Boolean
        fun getCookieHeader(origin: String): String
        fun flush()
    }

    companion object {
        private const val PRE_START_HTTP_ERROR_TTL_MS: Long = 1_500L

        internal fun sameNavigationUrl(a: String?, b: String?): Boolean {
            val normA = a.orEmpty().trim().substringBefore('#').trimEnd('/')
            val normB = b.orEmpty().trim().substringBefore('#').trimEnd('/')
            return normA.isNotEmpty() && normA == normB
        }

        internal fun isAllowedLinuxDoUrl(rawUrl: String): Boolean {
            if (!rawUrl.startsWith("https://", ignoreCase = true)) return false
            val host = runCatching { java.net.URI(rawUrl).host?.lowercase().orEmpty() }.getOrDefault("")
            return host == "linux.do" || host.endsWith(".linux.do")
        }

        internal fun isLiveReloadableLinuxDoUrl(rawUrl: String): Boolean {
            if (!isAllowedLinuxDoUrl(rawUrl)) return false
            val cleanPath = rawUrl.substringBefore('#').substringBefore('?').trimEnd('/').lowercase()
            return !cleanPath.endsWith("/__lindo_bridge__") && !cleanPath.contains("/session/otp/")
        }

        internal fun extractCookieValue(header: String, cookieName: String): String {
            if (header.isBlank()) return ""
            // C1 (RFC 6265 §5.4): Chromium serializes older `.linux.do` cookies BEFORE newer
            // host-only rotated cookies; always select the LAST non-empty match.
            var winner = ""
            for (part in header.split(';')) {
                val idx = part.indexOf('=')
                if (idx <= 0) continue
                val name = part.substring(0, idx).trim()
                if (name == cookieName) {
                    val value = part.substring(idx + 1).trim()
                    if (value.isNotEmpty()) {
                        winner = value
                    }
                }
            }
            return winner
        }

        internal fun shouldSyncBrowserCookiesOnPageFinished(
            url: String?,
            mainFrameChallenge: Boolean,
            bootstrapChallenged: Boolean
        ): Boolean {
            if (mainFrameChallenge || bootstrapChallenged) return false
            if (MainActivity.isChallengeOrAuthDocumentUrl(url)) return false
            return true
        }

        internal fun shouldRunBridgeDocumentJsProbes(
            url: String?,
            mainFrameChallenge: Boolean
        ): Boolean {
            if (mainFrameChallenge) return false
            if (MainActivity.isChallengeOrAuthDocumentUrl(url)) return false
            return true
        }

        internal fun parseCookieInfoToJsonArray(rawHeader: String, cookieInfos: List<String>): JsonArray {
            if (cookieInfos.isEmpty()) {
                return parseCookieHeaderToJsonArray(rawHeader)
            }
            return buildJsonArray {
                for (rawLine in cookieInfos) {
                    val segments = rawLine.split(';')
                    val first = segments.firstOrNull()?.trim().orEmpty()
                    val eqIdx = first.indexOf('=')
                    if (eqIdx <= 0) continue
                    val name = first.substring(0, eqIdx).trim()
                    val value = first.substring(eqIdx + 1).trim()
                    if (name.isEmpty()) continue
                    var domain = "linux.do"
                    var path = "/"
                    var hostOnly = true
                    for (i in 1 until segments.size) {
                        val attr = segments[i].trim()
                        val aEq = attr.indexOf('=')
                        if (aEq <= 0) continue
                        val k = attr.substring(0, aEq).trim()
                        val v = attr.substring(aEq + 1).trim()
                        if (k.equals("domain", ignoreCase = true) && v.isNotEmpty()) {
                            domain = v
                            hostOnly = !v.startsWith(".")
                        } else if (k.equals("path", ignoreCase = true) && v.isNotEmpty()) {
                            path = v
                        }
                    }
                    add(buildJsonObject {
                        put("name", name)
                        put("value", value)
                        put("domain", domain)
                        put("path", path)
                        put("hostOnly", hostOnly)
                    })
                }
            }
        }

        private fun cookieManagerStoreOps(cm: CookieManager): BridgeCookieStoreOps = object : BridgeCookieStoreOps {
            override suspend fun setCookiesBatch(entries: List<Pair<String, String>>): Boolean {
                if (entries.isEmpty()) return true
                return withTimeoutOrNull(1_500L) {
                    suspendCancellableCoroutine<Unit> { cont ->
                        val remaining = java.util.concurrent.atomic.AtomicInteger(entries.size)
                        for ((origin, spec) in entries) {
                            val dispatched = runCatching {
                                cm.setCookie(origin, spec) {
                                    if (remaining.decrementAndGet() == 0 && cont.isActive) {
                                        cont.resume(Unit)
                                    }
                                }
                                true
                            }.getOrDefault(false)
                            if (!dispatched && remaining.decrementAndGet() == 0 && cont.isActive) {
                                cont.resume(Unit)
                            }
                        }
                    }
                } != null
            }

            override fun getCookieHeader(origin: String): String =
                runCatching { cm.getCookie(origin).orEmpty() }.getOrDefault("")

            override fun flush() {
                runCatching { cm.flush() }
            }
        }

        internal suspend fun applyBridgeSetCookies(incoming: List<JsonElement>, store: BridgeCookieStoreOps) {
            val batch = ArrayList<Pair<String, String>>()
            for (elem in incoming) {
                val obj = elem as? JsonObject ?: continue
                val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val value = obj["value"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (value.isBlank()) continue
                // Never write synthetic unpartitioned `cf_clearance` via `setCookies`:
                // only session cookies (`_t`, `_forum_session`) are written here.
                if (name == "_t" || name == "_forum_session") {
                    val maxAge = if (name == "_t") "; Max-Age=5184000" else ""
                    val spec = "$name=$value; Path=/$maxAge; Secure; HttpOnly; SameSite=Lax"
                    batch += "https://linux.do" to spec
                }
            }
            if (batch.isNotEmpty()) {
                store.setCookiesBatch(batch)
                store.flush()
            }
        }

        private fun extractAllClearanceValues(header: String): List<String> =
            header.split(';')
                .map { it.trim() }
                .filter { it.startsWith("cf_clearance=") }
                .map { it.removePrefix("cf_clearance=").trim() }
                .filter { it.isNotEmpty() }

        internal fun buildHostOnlyClearanceExpiryBatch(origins: List<String>): List<Pair<String, String>> {
            val entries = LinkedHashSet<Pair<String, String>>()
            for (origin in origins) {
                for (httpOnlyAttr in listOf("; HttpOnly", "")) {
                    for (partitionAttr in listOf("", "; SameSite=None", "; SameSite=None; Partitioned")) {
                        entries += origin to "cf_clearance=; Path=/; Secure$httpOnlyAttr$partitionAttr; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT"
                    }
                }
            }
            return entries.toList()
        }

        internal fun buildAllClearanceExpiryBatch(origins: List<String>): List<Pair<String, String>> {
            val entries = LinkedHashSet<Pair<String, String>>(buildHostOnlyClearanceExpiryBatch(origins))
            for (origin in origins) {
                for (domainAttr in listOf("; Domain=.linux.do", "; Domain=linux.do")) {
                    for (httpOnlyAttr in listOf("; HttpOnly", "")) {
                        for (partitionAttr in listOf("", "; SameSite=None", "; SameSite=None; Partitioned")) {
                            entries += origin to "cf_clearance=; Path=/$domainAttr; Secure$httpOnlyAttr$partitionAttr; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT"
                        }
                    }
                }
            }
            return entries.toList()
        }

        internal suspend fun clearForumClearanceCookies(
            keepValue: String,
            store: BridgeCookieStoreOps,
            maxRounds: Int = 5
        ) {
            val origins = listOf("https://linux.do", "https://www.linux.do")
            val hostOnlyBatch = buildHostOnlyClearanceExpiryBatch(origins)
            val allBatch = buildAllClearanceExpiryBatch(origins)
            val boundedRounds = maxRounds.coerceIn(1, 5)

            if (keepValue.isNotEmpty()) {
                var cfValues = extractAllClearanceValues(store.getCookieHeader("https://linux.do"))
                for (round in 1..boundedRounds) {
                    val prevCount = cfValues.size
                    val completed = store.setCookiesBatch(hostOnlyBatch)
                    store.flush()
                    cfValues = extractAllClearanceValues(store.getCookieHeader("https://linux.do"))
                    if (!completed) break
                    if ((cfValues.size == 1 && cfValues.first() == keepValue) || cfValues.size >= prevCount) {
                        break
                    }
                }
                val needFullReseed = cfValues.size != 1 || cfValues.first() != keepValue
                if (needFullReseed) {
                    for (round in 1..boundedRounds) {
                        val prevCount = cfValues.size
                        val completed = store.setCookiesBatch(allBatch)
                        store.flush()
                        cfValues = extractAllClearanceValues(store.getCookieHeader("https://linux.do"))
                        if (!completed || cfValues.isEmpty() || cfValues.size >= prevCount) {
                            break
                        }
                    }
                    store.setCookiesBatch(
                        listOf(
                            "https://linux.do" to "cf_clearance=$keepValue; Domain=.linux.do; Path=/; Max-Age=39600; Secure; HttpOnly; SameSite=None; Partitioned"
                        )
                    )
                    store.flush()
                }
            } else {
                var cfValues = extractAllClearanceValues(store.getCookieHeader("https://linux.do"))
                for (round in 1..boundedRounds) {
                    val prevCount = cfValues.size
                    val completed = store.setCookiesBatch(allBatch)
                    store.flush()
                    cfValues = extractAllClearanceValues(store.getCookieHeader("https://linux.do"))
                    if (!completed || cfValues.isEmpty() || cfValues.size >= prevCount) {
                        break
                    }
                }
            }
        }

        internal fun parseCookieHeaderToJsonArray(header: String): JsonArray = buildJsonArray {
            if (header.isBlank()) return@buildJsonArray
            for (part in header.split(';')) {
                val idx = part.indexOf('=')
                if (idx <= 0) continue
                val name = part.substring(0, idx).trim()
                val value = part.substring(idx + 1).trim()
                if (name.isEmpty()) continue
                add(buildJsonObject {
                    put("name", name)
                    put("value", value)
                    put("domain", "linux.do")
                    put("path", "/")
                    put("hostOnly", true)
                })
            }
        }
    }
}
