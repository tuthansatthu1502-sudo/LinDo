package do_.linux.lindo
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.login.*
import do_.linux.lindo.webview.*
import do_.linux.lindo.ui.PlatformSessionRecovery
import coil3.disk.directory
import do_.linux.lindo.core.network.SavedAccounts
import do_.linux.lindo.core.network.AccountSessionGate

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceError
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import do_.linux.lindo.core.cf.AndroidVerificationEnginePolicy
import do_.linux.lindo.core.session.AuthenticatedUserProfile
import do_.linux.lindo.core.network.CF_MITIGATED_CHALLENGE_PREFIX
import do_.linux.lindo.core.network.CfClearanceAuthority
import do_.linux.lindo.core.cf.CookieSentinel
import do_.linux.lindo.core.policy.ForegroundChallenge429Action
import do_.linux.lindo.core.network.NetworkPolicyEngine
import do_.linux.lindo.core.policy.VerifyPresentation
import do_.linux.lindo.core.network.WebPagePurpose
import do_.linux.lindo.core.network.isCompactBrowseWebUrl
import do_.linux.lindo.core.network.webPagePurpose
import do_.linux.lindo.core.network.webPageToolbarLabel
import do_.linux.lindo.core.network.NetworkRecoveryPolicy
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.discourse.PlatformMediaPicker
import do_.linux.lindo.core.network.QrLoginManager
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import do_.linux.lindo.core.network.accountCookieSnapshot
import do_.linux.lindo.core.network.resolveAndroidWebViewUserAgentForHost
import do_.linux.lindo.ui.PlatformQrScanner
import do_.linux.lindo.core.site.LinuxDoSiteRules
import do_.linux.lindo.ui.AppAppearance
import do_.linux.lindo.ui.theme.BrandThemeOption
import do_.linux.lindo.ui.LinDoIconBackground
import do_.linux.lindo.ui.navigation.BackNavigationBridge
import do_.linux.lindo.ui.profile.LinDoReadRegressionPreview
import do_.linux.lindo.ui.LinDoApp
import do_.linux.lindo.ui.GuestStartup
import do_.linux.lindo.ui.GuestChoice
import do_.linux.lindo.ui.RecentSearches
import do_.linux.lindo.ui.AppLibrary
import do_.linux.lindo.ui.CommunityCustomization
import do_.linux.lindo.ui.CustomizationPreferences
import do_.linux.lindo.ui.DiscoverSection
import do_.linux.lindo.ui.LinDoBrandWordmark
import do_.linux.lindo.ui.LinDoMascotLoginTransitionView
import do_.linux.lindo.ui.LinDoLoadingIndicator
import do_.linux.lindo.ui.LinDoMascotGallery
import do_.linux.lindo.ui.LinDoMascotState
import do_.linux.lindo.ui.LinDoStatePanel
import do_.linux.lindo.ui.LocalLinDoDarkTheme
import do_.linux.lindo.ui.theme.LocalPalette
import do_.linux.lindo.ui.LinDoWelcomeScreen
import do_.linux.lindo.ui.VerificationModalScaffold
import do_.linux.lindo.ui.WebModalInlineBanner
import do_.linux.lindo.ui.theme.buildLinDoPalette
import do_.linux.lindo.ui.verificationModalSurfaceColor
import do_.linux.lindo.core.connect.ScreenTrackEngine
import do_.linux.lindo.core.connect.UserPresenceService
import do_.linux.lindo.core.copy.DebugPreviewScene
import do_.linux.lindo.core.copy.LinDoAuthCopy
import do_.linux.lindo.core.copy.LinDoCommonCopy
import do_.linux.lindo.core.copy.LinDoMessagesCopy
import do_.linux.lindo.core.copy.LinDoNetworkCopy
import do_.linux.lindo.core.diagnostics.DiagnosticCategory
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import do_.linux.lindo.core.update.AppUpdateManager
import do_.linux.lindo.ui.components.PlatformWebLoginHost
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONArray
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.cancel


class MainActivity : ComponentActivity() {
    internal enum class WebViewHostRole {
        API_BRIDGE,
        SILENT_VERIFY,
        INTERACTIVE_MODAL
    }

    internal fun interface WebViewTestInterceptor {
        fun intercept(role: WebViewHostRole, request: WebResourceRequest): android.webkit.WebResourceResponse?
    }

    companion object {
        val pendingIncomingDeepLinkUrl: kotlinx.coroutines.flow.MutableStateFlow<String?>
            get() = do_.linux.lindo.core.links.PlatformDeepLinkBridge.pendingIncomingDeepLinkUrl

        internal const val REBUILD_ABORTED_STATUS = -2
        private const val REBUILD_ABORTED_BODY = "__REBUILD_ABORTED__"
        private const val BRIDGE_BOOTSTRAP_PATH = "/__lindo_bridge__"
        private const val BRIDGE_BOOTSTRAP_URL = "https://linux.do/__lindo_bridge__"
        private const val BRIDGE_BOOTSTRAP_HTML =
            "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta name=\"lindo-bridge-document\" content=\"1\"><meta name=\"referrer\" content=\"origin\"><link rel=\"icon\" href=\"data:,\"><title>Lindo</title></head><body></body></html>"

        private fun createSyntheticBridgeOriginResponse(): android.webkit.WebResourceResponse =
            android.webkit.WebResourceResponse(
                "text/html",
                "utf-8",
                200,
                "OK",
                mapOf("Cache-Control" to "no-store"),
                java.io.ByteArrayInputStream(BRIDGE_BOOTSTRAP_HTML.toByteArray(Charsets.UTF_8))
            )
        private const val ROTATED_PROFILE_PREFIX = "lindo_net_"
        internal const val NETWORK_CHANGE_DEBOUNCE_MS = 1_500L

        @Volatile
        internal var activeInstance: MainActivity? = null

        @Volatile
        internal var activeModalWebView: WebView? = null

        internal fun clearActiveModalWebView(view: WebView) {
            if (activeModalWebView === view) {
                activeModalWebView = null
            }
        }

        private fun clearanceSnapshot(cm: CookieManager, strict: Boolean): Pair<String, List<String>> {
            val header = runCatching { cm.getCookie("https://linux.do").orEmpty() }
                .getOrElse { if (strict) throw it else "" }
            return header to clearanceInfos(cm, strict)
        }

        internal fun clearanceInfos(cm: CookieManager, strict: Boolean): List<String> = runCatching {
            if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.GET_COOKIE_INFO)) {
                androidx.webkit.CookieManagerCompat.getCookieInfo(cm, "https://linux.do")
            } else emptyList()
        }.getOrElse { if (strict) throw it else emptyList() }

        /**
         * Inspects Chromium `CookieManager` before loading a visible site-verification page or after an upgrade.
         * Logs only non-secret attribute summaries (`cfCount`, `dup`, `challenged`, domain/path/SameSite/Partitioned).
         * If duplicate or already-challenged `cf_clearance` variants exist, expires ALL stale `cf_clearance` variants
         * and flushes before loading the forum page — NEVER touching `_t`/`_forum_session`/`__cf_bm`/`_cfuvid`
         * and NEVER synthesizing a fake `cf_clearance`.
         */
        internal suspend fun sanitizeStaleClearanceCookiesBeforeVerify(
            purgeIfOnlyChallenged: Boolean = false,
            upgrading: Boolean = false,
            forcePurgeAll: Boolean = false
        ): AndroidVerificationEnginePolicy.ClearanceHygieneReport =
            runOnCookieIo {
                val cm = currentWebViewCookieManager()
                cm.setAcceptCookie(true)
                val (rawHeader, rawInfos) = clearanceSnapshot(cm, strict = upgrading)
                if (upgrading || forcePurgeAll) {
                    AndroidVerificationEnginePolicy.clearanceValues(rawHeader, rawInfos)
                        .forEach { CfClearanceAuthority.noteChallenged(it) }
                }
                val report = AndroidVerificationEnginePolicy.inspectClearanceCookieHygiene(
                    rawCookieHeader = rawHeader,
                    rawCookieInfos = rawInfos,
                    isChallenged = CfClearanceAuthority::isChallenged,
                    purgeIfOnlyChallenged = upgrading || forcePurgeAll || purgeIfOnlyChallenged,
                    forcePurgeAll = forcePurgeAll
                )
                LinDoDiagnosticLogger.info(
                    DiagnosticCategory.NETWORK,
                    "SiteVerify",
                    "Pre-verify clearance check (${report.diagnosticSummary}, purge=${report.shouldPurgeStale})"
                )
                if (report.shouldPurgeStale && report.expirySpecs.isNotEmpty()) {
                    withContext(kotlinx.coroutines.NonCancellable) {
                        // 对齐 CFluxDo MainActivity.nukeAllVariants：同 (name, domain, path) 存在多份或 CHIPS 分区残留时，
                        // 单次 setCookie 只覆盖一份，需“清理 -> flush -> 计数 -> 复核”多轮收敛；
                        // 全程共享 2.5s 总预算，单轮超时或数量未降（含不可删 CHIPS）立即止损，避免阻塞验证页打开。
                        val maxRounds = 5
                        val purgeDeadlineMs = android.os.SystemClock.elapsedRealtime() + 2_500L
                        var remainingCf = AndroidVerificationEnginePolicy.ClearanceEntries(rawHeader, rawInfos).count
                        var roundsRun = 0
                        var timedOut = false
                        for (round in 1..maxRounds) {
                            val remainingBudgetMs = purgeDeadlineMs - android.os.SystemClock.elapsedRealtime()
                            if (remainingBudgetMs <= 0L) {
                                timedOut = true
                                break
                            }
                            roundsRun = round
                            val roundCompleted = withTimeoutOrNull(remainingBudgetMs.coerceAtMost(1_500L)) {
                                suspendCancellableCoroutine<Unit> { cont ->
                                    val remaining = java.util.concurrent.atomic.AtomicInteger(report.expirySpecs.size)
                                    for ((origin, spec) in report.expirySpecs) {
                                        cm.setCookie(origin, spec) {
                                            if (remaining.decrementAndGet() == 0 && cont.isActive) {
                                                cont.resume(Unit)
                                            }
                                        }
                                    }
                                }
                            } != null
                            runCatching { cm.flush() }
                            val prevRemainingCf = remainingCf
                            val (afterHeader, afterInfos) = clearanceSnapshot(cm, strict = upgrading)
                            remainingCf = AndroidVerificationEnginePolicy.ClearanceEntries(afterHeader, afterInfos).count
                            if (!roundCompleted) {
                                timedOut = true
                                break
                            }
                            if (remainingCf == 0 || remainingCf >= prevRemainingCf) {
                                break
                            }
                        }
                        CookieSentinel.purgeCfCookiesOnly(domain = "linux.do")
                        CfClearanceAuthority.clearIncumbent()
                        LinDoDiagnosticLogger.info(
                            DiagnosticCategory.NETWORK,
                            "SiteVerify",
                            "Purged stale/duplicate cf_clearance before verify (rounds=$roundsRun, remainingCfCount=$remainingCf, timedOut=$timedOut)"
                        )
                    }
                }
                report
            }

        internal suspend fun readCurrentClearanceValues(strict: Boolean = false): List<String> =
            runOnCookieIo {
                val (rawHeader, rawInfos) = clearanceSnapshot(currentWebViewCookieManager(), strict)
                AndroidVerificationEnginePolicy.clearanceValues(rawHeader, rawInfos).toList()
            }

        /**
         * Returns `true` when [rawUrl] targets a Cloudflare challenge or login/OTP document
         * (`/challenge`, `/login`, `/session/otp`).
         * Uses pure string parsing so JVM unit tests run without mocking `android.net.Uri`.
         */
        internal fun isChallengeOrAuthDocumentUrl(rawUrl: String?): Boolean {
            val trimmed = rawUrl?.trim().orEmpty()
            if (trimmed.isEmpty()) return false
            val withoutQuery = trimmed.substringBefore('?').substringBefore('#')
            val path = if (withoutQuery.contains("://")) {
                val afterScheme = withoutQuery.substringAfter("://")
                if (afterScheme.contains('/')) "/" + afterScheme.substringAfter('/') else "/"
            } else {
                withoutQuery
            }.lowercase()
            return path.startsWith("/challenge") ||
                path.startsWith("/login") ||
                path.startsWith("/session/otp")
        }

        @Volatile
        internal var activeWebViewProfileName: String = androidx.webkit.Profile.DEFAULT_PROFILE_NAME

        @Volatile
        private var activeProfileCookieManager: CookieManager? = null

        internal fun isMultiProfileSupported(): Boolean = runCatching {
            androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.MULTI_PROFILE)
        }.getOrDefault(false)

        internal fun currentProfileName(): String = activeWebViewProfileName

        internal fun resetActiveProfileToDefault() {
            activeWebViewProfileName = androidx.webkit.Profile.DEFAULT_PROFILE_NAME
            activeProfileCookieManager = null
        }

        internal fun applyRequestedWithHeaderPolicy(settings: WebSettings): Pair<Boolean, Boolean> {
            val supported = runCatching {
                androidx.webkit.WebViewFeature.isFeatureSupported(
                    androidx.webkit.WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST
                )
            }.getOrDefault(false)
            if (!supported) return false to false
            val applied = runCatching {
                @Suppress("DEPRECATION")
                androidx.webkit.WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
                true
            }.getOrDefault(false)
            return true to applied
        }

        internal fun currentWebViewCookieManager(): CookieManager =
            activeProfileCookieManager ?: CookieManager.getInstance()

        /**
         * 专用后台 Looper 线程处理所有 Android `CookieManager` IPC（getCookie / setCookie / flush），
         * 彻底撤离 UI 主线程，杜绝 120Hz 滚动与 vsync 竞争。
         */
        private val cookieIoThread: android.os.HandlerThread by lazy {
            android.os.HandlerThread("LindoCookieIo").apply { start() }
        }

        private val cookieIoHandler: android.os.Handler by lazy {
            android.os.Handler(cookieIoThread.looper)
        }

        internal val cookieIoDispatcher: kotlinx.coroutines.CoroutineDispatcher by lazy {
            object : kotlinx.coroutines.CoroutineDispatcher() {
                override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
                    cookieIoHandler.post(block)
                }
            }
        }

        internal fun postOnCookieIo(block: () -> Unit) {
            cookieIoHandler.post { runCatching(block) }
        }

        internal suspend fun <T> runOnCookieIo(block: suspend () -> T): T =
            withContext(cookieIoDispatcher) { block() }

        internal fun bindWebViewToActiveProfile(wv: WebView) {
            val profileName = activeWebViewProfileName
            if (profileName != androidx.webkit.Profile.DEFAULT_PROFILE_NAME && isMultiProfileSupported()) {
                runCatching { androidx.webkit.WebViewCompat.setProfile(wv, profileName) }
                    .onFailure { error ->
                        LinDoDiagnosticLogger.warn(DiagnosticCategory.AUTH, "WebViewProfile",
                            "Profile binding failed (requested=$profileName, view=${System.identityHashCode(wv)}, error=${error.javaClass.simpleName})")
                    }
            }
        }

        private val modalSessionNonceCounter = java.util.concurrent.atomic.AtomicLong(1L)

        /** 仅在 androidInstrumentedTest 中使用的内存级拦截钩子；生产环境恒为 null，绝不触碰系统网络或 VPN。 */
        @Volatile
        internal var webViewTestInterceptor: WebViewTestInterceptor? = null

        internal fun nextModalSessionNonce(): Long = modalSessionNonceCounter.getAndIncrement()
        internal fun currentModalSessionNonceForTest(): Long = modalSessionNonceCounter.get() - 1L
        internal fun isApiWebViewReadyForTest(): Boolean {
            val inst = activeInstance ?: return false
            return inst.apiWebView != null && inst.apiWebViewReady.isCompleted && inst.apiWebViewOriginHealthy
        }

        internal fun isParkedLoginWebView(wv: WebView?): Boolean =
            wv != null && activeInstance?.parkedLoginWebView === wv

        internal fun discardParkedLoginWebView(reason: String) {
            activeInstance?.releaseParkedLoginWebView(reason)
        }

        internal fun mirrorActiveCookiesToDefaultProfile() {
            if (activeWebViewProfileName == androidx.webkit.Profile.DEFAULT_PROFILE_NAME) return
            postOnCookieIo {
                val src = runCatching { currentWebViewCookieManager().getCookie("https://linux.do").orEmpty() }.getOrDefault("")
                if (src.isNotBlank()) {
                    val defaultCm = CookieManager.getInstance()
                    defaultCm.setAcceptCookie(true)
                    src.split(';').forEach { segment ->
                        val trimmed = segment.trim()
                        val eq = trimmed.indexOf('=')
                        if (eq > 0) {
                            val name = trimmed.substring(0, eq).trim()
                            val value = trimmed.substring(eq + 1).trim()
                            if (value.isNotEmpty() && value != "demo_session_token" &&
                                do_.linux.lindo.core.network.NetworkPolicyEngine.isSessionCookieAllowedForProfileMigration(name)
                            ) {
                                defaultCm.setCookie("https://linux.do", "$name=$value; Path=/; Max-Age=5184000; Secure; HttpOnly; SameSite=Lax", null)
                            }
                        }
                    }
                    defaultCm.flush()
                }
            }
        }

        internal fun cleanupStaleRotatedProfilesOnStartup() {
            activeWebViewProfileName = androidx.webkit.Profile.DEFAULT_PROFILE_NAME
            activeProfileCookieManager = null
            if (!isMultiProfileSupported()) return
            runCatching {
                val store = androidx.webkit.ProfileStore.getInstance()
                val stale = store.allProfileNames.filter { it.startsWith(ROTATED_PROFILE_PREFIX) }
                for (name in stale) {
                    runCatching { store.deleteProfile(name) }
                }
            }
        }
    }

    private var debugPreviewGeneration by mutableStateOf(0)

    internal val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    internal var lastCompletedVerificationWindow = 0L
    internal var passedWebSession: Long? = null
    private val iconManager by lazy { AndroidAppIconManager(this) }

    internal val prefs by lazy {
        KeystorePreferences(applicationContext)
    }
    @Volatile
    internal var savedAccountsDeferredForKeystore = false
    @Volatile internal var sessionRestoreIncomplete = false
    @Volatile
    internal var composerDraftsDeferredForKeystore = false

    // 常驻同源 Chromium WebView 引擎：共享 BoringSSL JA3/JA4 指纹、cf_clearance、_t 与 CSRF Token
    @Volatile
    internal var apiWebView: WebView? = null
    internal val androidLindoWebViewHost: AndroidLindoWebViewHost by lazy {
        AndroidLindoWebViewHost(
            scope = activityScope,
            getApiWebView = { apiWebView },
            ensureApiWebView = {
                withContext(Dispatchers.Main) {
                    if (apiWebView == null && !isFinishing && !isDestroyed) {
                        initPersistentApiWebView()
                    }
                    apiWebView
                }
            },
            getCookieManager = { currentWebViewCookieManager() },
            runOnCookieIo = { block -> runOnCookieIo { block() } },
            runWithNavLock = { block -> apiWebViewNavMutex.withLock { block() } },
            openExternalBrowser = { url -> UserApiKeyAuthManager.openExternalUrlLauncher?.invoke(url) },
            onParkWebViewInTinyHost = { parkApiWebViewInTinyHost() },
            onPersistEncryptedSession = {
                postOnCookieIo {
                    if (activeInstance === this@MainActivity &&
                        !sessionRestoreIncomplete &&
                        !SavedAccounts.busy &&
                        !NetworkRecoveryPolicy.androidSigningIn
                    ) {
                        persistSessionToDisk()
                    }
                }
            },
            onShowToast = { msg ->
                if (!isFinishing && !isDestroyed) {
                    android.widget.Toast.makeText(applicationContext, msg, android.widget.Toast.LENGTH_SHORT).show()
                }
            },
            isKeystoreTemporarilyUnavailable = {
                sessionRestoreIncomplete || prefs.hasAnyTransientlyUnreadable("raw_cookies", "api_key")
            },
            onWebViewWedged = {
                activityScope.launch(Dispatchers.Main) {
                    if (!isFinishing && !isDestroyed && !androidLindoWebViewHost.isBridgeModalVisible()) {
                        rebuildApiWebView(reason = "rust_eval_wedged")
                    }
                }
            },
            awaitStartupAndProxyReady = {
                BrowserEnvironmentReset.awaitStartupCookies()
                if (do_.linux.lindo.ech.EchGatewayManager.hasPendingProxyOverride()) {
                    do_.linux.lindo.ech.EchGatewayManager.awaitPendingProxyOverride(1_500L)
                }
            },
            onClearForumClearance = {
                MainActivity.sanitizeStaleClearanceCookiesBeforeVerify(
                    purgeIfOnlyChallenged = true,
                    forcePurgeAll = true
                )
            },
            onHiddenBridgeParkedCleanOrigin = {
                val live = apiWebView
                if (live != null && !isFinishing && !isDestroyed) {
                    val becameCommitted = !apiMainDocumentCommitted || !apiWebViewOriginHealthy
                    apiMainDocumentCommitted = true
                    apiWebViewOriginHealthy = true
                    apiWebViewBootstrapChallenged = false
                    apiMainDocumentFailed = false
                    if (becameCommitted) {
                        apiWebViewDocEpoch.incrementAndGet()
                    }
                    live.evaluateJavascript(installBinaryBridgeHelperJs, null)
                    if (restoreNavigationStarted) apiWebViewCommitSignal?.complete(true)
                    if (!apiWebViewReady.isCompleted) {
                        apiWebViewReady.complete(true)
                    }
                }
            }
        )
    }
    private var previousAuthStateListener: (() -> Unit)? = null
    private var activityAuthStateListener: (() -> Unit)? = null
    @Volatile
    internal var apiWebViewGeneration: Long = 0L
    private var apiWebViewHost: android.widget.FrameLayout? = null
    @Volatile
    internal var apiWebViewReady = CompletableDeferred<Boolean>()
    internal val apiWebViewDocEpoch = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    internal var apiWebViewOriginHealthy: Boolean = false
    @Volatile private var apiMainDocumentCommitted = false
    @Volatile private var apiMainDocumentFailed = false
    @Volatile
    private var apiWebViewCommitSignal: CompletableDeferred<Boolean>? = null
    // Only callbacks following the requested main-frame navigation can release its barrier.
    private var restoreNavigationStarted = false
    private val rebuildApiWebViewMutex = kotlinx.coroutines.sync.Mutex()
    private val apiWebViewNavMutex = kotlinx.coroutines.sync.Mutex()
    @Volatile
    internal var apiWebViewNavBarrier: CompletableDeferred<Boolean>? = null
    // A JS callback with status 0 proves only that the renderer is alive.
    // Confine failure accounting and the last idle check to the main thread.
    private val fetchFailures = do_.linux.lindo.core.policy.TimeoutBlackholeDetector(rotateCooldownMs = 60_000L)
    private var failureAccount = -1L
    private var recoveryStartedMs: Long? = null
    @Volatile
    private var lastApiWebViewRebuildAtMs: Long = 0L
    @Volatile
    private var lastApiWebViewRouteSignature: String = ""
    @Volatile
    internal var pendingTransportRecycleOnNextUse: Boolean = false
    @Volatile
    internal var pendingTransportRecycleReason: String = "network_changed_recycle"

    internal fun armPendingTransportRecycle(reason: String) {
        if (!pendingTransportRecycleOnNextUse || reason == "network_changed_recycle") {
            pendingTransportRecycleReason = reason
        }
        pendingTransportRecycleOnNextUse = true
    }

    private fun currentApiWebViewRouteSignature(): String {
        val snap = do_.linux.lindo.core.network.EchRoutingPolicy.snapshot
        return do_.linux.lindo.core.network.ApiWebViewRecyclePolicy.buildRouteSignature(
            echActive = snap.active,
            echListenPort = snap.listenPort,
            echBridgePort = snap.okhttpBridgePort,
            networkSignature = activeTransportSignature
        )
    }
    internal data class PendingHttpMeta(
        val isBackground: Boolean,
        val isRead: Boolean,
        val createdAtWallMs: Long,
        val docEpoch: Long = 0L,
        @Volatile var loggedOut: Boolean = false
    )
    internal data class PendingHttpEdgeMeta(
        val challengeHeader: Boolean,
        val loggedOutHeader: Boolean,
        val retryAfterHeader: String?,
        val rateLimitReset: String?,
        val cfRay: String,
        val server: String,
        val csrfSource: String,
        val responseSource: String,
        val targetDispatched: Boolean
    )
    internal val pendingHttpCallbacks = ConcurrentHashMap<String, CompletableDeferred<Pair<Int, String>>>()
    internal val pendingHttpMeta = ConcurrentHashMap<String, PendingHttpMeta>()
    internal val pendingHttpRetryAfter = ConcurrentHashMap<String, String>()
    internal val pendingHttpEdgeMeta = ConcurrentHashMap<String, PendingHttpEdgeMeta>()
    internal val pendingBinaryCallbacks = ConcurrentHashMap<String, CompletableDeferred<Triple<Int, String, String>>>()
    internal val pendingUploadPayloads = ConcurrentHashMap<String, ByteArray>()
    // delay/setCookie yield even on the single cookie thread. Serialize the complete repair.
    internal val authCookieRestoreMutex = kotlinx.coroutines.sync.Mutex()
    private val replySessionTrace = ReplySessionTrace()

    // 控制同源 Chromium WebView 上传与二进制并发槽位
    internal val webViewForegroundHttpSemaphore = kotlinx.coroutines.sync.Semaphore(3)
    internal val webViewTotalBinarySemaphore = kotlinx.coroutines.sync.Semaphore(3)
    internal val webViewEmojiSemaphore = kotlinx.coroutines.sync.Semaphore(2)
    internal val webViewAvatarSemaphore = kotlinx.coroutines.sync.Semaphore(1)
    internal val webViewMediaSemaphore = kotlinx.coroutines.sync.Semaphore(2)
    private var postLoginSettleHost: android.widget.FrameLayout? = null
    @Volatile
    private var parkedLoginWebView: WebView? = null
    @Volatile
    private var parkedLoginSettleJob: kotlinx.coroutines.Job? = null
    @Volatile
    internal var apiWebViewBootstrapChallenged: Boolean = false
    private var pendingQrImageCallback: ((Result<String>) -> Unit)? = null

    private val qrImagePickerLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val callback = pendingQrImageCallback
        pendingQrImageCallback = null
        if (callback == null || uri == null) return@registerForActivityResult
        activityScope.launch(Dispatchers.IO) {
            val decoded = runCatching {
                AndroidQrDecoder.decodeFromImageUri(applicationContext, uri)
            }.getOrNull()
            withContext(Dispatchers.Main) {
                if (decoded != null) {
                    callback(Result.success(decoded))
                } else {
                    callback(Result.failure(IllegalStateException(platformCopy("未能从图片中识别到有效二维码", "Không thể xác định được mã QR hợp lệ từ hình ảnh."))))
                }
            }
        }
    }

    internal val networkMonitorLock = Any()
    internal var networkMonitorRegistered: Boolean = false
    internal var connectivityCallback: ConnectivityManager.NetworkCallback? = null
    internal var trailingNetworkRestoreToken: Long = 0L
    internal var physicalUplinkDebounceToken: Long = 0L
    internal var networkChangeDebounceToken: Long = 0L
    @Volatile
    internal var activeValidatedNetworkHandle: Long = 0L
    @Volatile
    internal var activeTransportSignature: String = ""
    @Volatile
    internal var hadNetworkInterruption: Boolean = false
    @Volatile
    internal var lastNetworkRestoreNotifyAtMs: Long = 0L
    @Volatile
    internal var trailingNetworkRestoreJob: Job? = null
    @Volatile
    internal var networkChangeDebounceJob: Job? = null
    @Volatile
    internal var physicalUplinkDebounceJob: Job? = null
    @Volatile
    internal var lastCommittedEffectiveNetSig: String = ""
    @Volatile
    internal var lastCommittedPhysicalTransports: String = ""
    @Volatile
    internal var pendingVpnRouteFlipped: Boolean = false
    @Volatile
    private var pauseWebViewJob: Job? = null
    @Volatile
    private var lastPausedAtEpochMs: Long = 0L
    private var pendingMediaPickCallback: ((fileName: String, mimeType: String, bytes: ByteArray) -> Unit)? = null
    private var pendingMultiMediaPickCallback: ((List<do_.linux.lindo.ui.PickedMediaFile>) -> Unit)? = null
    private var pendingWebFileChooserCallback: ValueCallback<Array<Uri>>? = null
    private var pendingLogExportContent: String? = null
    private var pendingLogExportCallback: ((Boolean, String) -> Unit)? = null
    private var pendingTopicMarkdownExportContent: String? = null
    private var pendingTopicMarkdownExportCallback: ((Boolean, String) -> Unit)? = null
    private var activeTopicPrintWebView: WebView? = null
    private var pendingApkInstall: Pair<java.io.File, String>? = null

    private fun extractSigningDigests(pkg: android.content.pm.PackageInfo?): Set<String> {
        if (pkg == null) return emptySet()
        val rawSigs = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            val info = pkg.signingInfo
            when {
                info == null -> emptyArray()
                info.hasMultipleSigners() -> info.apkContentsSigners
                else -> info.signingCertificateHistory
            }
        } else {
            @Suppress("DEPRECATION")
            pkg.signatures
        } ?: emptyArray()
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return rawSigs.mapNotNull { sig ->
            runCatching {
                md.reset()
                md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
            }.getOrNull()
        }.toSet()
    }

    private fun hasCompatibleApkSignature(apkFile: java.io.File): Boolean = runCatching {
        val installedPkg = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(
                packageName,
                android.content.pm.PackageManager.PackageInfoFlags.of(
                    android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES.toLong()
                )
            )
        } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, android.content.pm.PackageManager.GET_SIGNATURES)
        }

        val archivePkg = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageArchiveInfo(
                apkFile.absolutePath,
                android.content.pm.PackageManager.PackageInfoFlags.of(
                    android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES.toLong()
                )
            )
        } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            packageManager.getPackageArchiveInfo(apkFile.absolutePath, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageArchiveInfo(apkFile.absolutePath, android.content.pm.PackageManager.GET_SIGNATURES)
        }

        val installedDigests = extractSigningDigests(installedPkg)
        val archiveDigests = extractSigningDigests(archivePkg)
        if (installedDigests.isEmpty() || archiveDigests.isEmpty()) {
            true
        } else {
            installedDigests.intersect(archiveDigests).isNotEmpty()
        }
    }.getOrDefault(true)

    private fun saveApkToSystemDownloads(apkFile: java.io.File): Boolean = runCatching {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return@runCatching false
        val resolver = applicationContext.contentResolver
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, apkFile.name)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
            put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return@runCatching false
        try {
            resolver.openOutputStream(uri)?.use { out ->
                apkFile.inputStream().use { input -> input.copyTo(out) }
                out.flush()
            } ?: return@runCatching false
            val done = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
            true
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            false
        }
    }.getOrDefault(false)

    private fun launchApkViewInstaller(apkFile: java.io.File) {
        val apkUri = androidx.core.content.FileProvider.getUriForFile(
            applicationContext,
            "${applicationContext.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runOnUiThread {
            val host = activeInstance
            if (host != null && !host.isFinishing && !host.isDestroyed) {
                runCatching { host.startActivity(installIntent) }
                    .onFailure { runCatching { applicationContext.startActivity(installIntent) } }
            } else {
                runCatching { applicationContext.startActivity(installIntent) }
            }
        }
    }

    private fun tryResumePendingApkInstall() {
        val (pendingApk, expected) = pendingApkInstall ?: return
        if (!pendingApk.exists()) {
            pendingApkInstall = null
            return
        }
        val allowed = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            packageManager.canRequestPackageInstalls()
        } else {
            true
        }
        if (allowed) {
            pendingApkInstall = null
            activityScope.launch {
                val valid = withContext(Dispatchers.IO) { runCatching { AppUpdateManager.cachedFileMatches(pendingApk, expected) }.getOrDefault(false) }
                if (valid) runCatching { launchApkViewInstaller(pendingApk) }
                else android.widget.Toast.makeText(applicationContext, platformCopy("安装包校验失败，请重新下载", "Việc xác minh gói cài đặt không thành công, vui lòng tải xuống lại."), android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    private val unknownAppSourcesLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        tryResumePendingApkInstall()
    }

    @Volatile
    private var pendingLegacyWritePermissionDeferred: CompletableDeferred<Boolean>? = null
    @Volatile
    private var pendingSafImageSaveDeferred: CompletableDeferred<Uri?>? = null

    private val legacyStoragePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted: Boolean ->
        val def = pendingLegacyWritePermissionDeferred
        pendingLegacyWritePermissionDeferred = null
        def?.complete(granted)
    }

    private val safImageSaveLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val def = pendingSafImageSaveDeferred
        pendingSafImageSaveDeferred = null
        val uri = if (result.resultCode == android.app.Activity.RESULT_OK) result.data?.data else null
        def?.complete(uri)
    }

    private suspend fun requestLegacyWriteStoragePermission(): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        val launched = withContext(Dispatchers.Main) {
            if (isFinishing || isDestroyed) return@withContext false
            pendingLegacyWritePermissionDeferred?.complete(false)
            pendingLegacyWritePermissionDeferred = deferred
            runCatching {
                legacyStoragePermissionLauncher.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                true
            }.getOrElse {
                pendingLegacyWritePermissionDeferred = null
                false
            }
        }
        if (!launched) return false
        return try {
            withTimeoutOrNull(60_000L) { deferred.await() } ?: false
        } finally {
            if (pendingLegacyWritePermissionDeferred === deferred) {
                pendingLegacyWritePermissionDeferred = null
            }
        }
    }

    private suspend fun saveImageViaSafFallback(
        fileName: String,
        mime: String,
        bytes: ByteArray
    ): Result<String> {
        val deferred = CompletableDeferred<Uri?>()
        val launched = withContext(Dispatchers.Main) {
            if (isFinishing || isDestroyed) return@withContext false
            pendingSafImageSaveDeferred?.complete(null)
            pendingSafImageSaveDeferred = deferred
            runCatching {
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = mime
                    putExtra(Intent.EXTRA_TITLE, fileName)
                }
                safImageSaveLauncher.launch(intent)
                true
            }.getOrElse {
                pendingSafImageSaveDeferred = null
                false
            }
        }
        if (!launched) return Result.failure(IllegalStateException(platformCopy("无法打开系统文件保存选择器", "Không thể mở bộ chọn lưu tệp hệ thống")))
        val targetUri = try {
            withTimeoutOrNull(120_000L) { deferred.await() }
        } finally {
            if (pendingSafImageSaveDeferred === deferred) {
                pendingSafImageSaveDeferred = null
            }
        } ?: return Result.failure(IllegalStateException(platformCopy("已取消保存图片", "Đã hủy lưu hình ảnh")))
        return withContext(Dispatchers.IO) {
            runCatching {
                contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: error(platformCopy("无法写入所选位置", "Không thể ghi vào vị trí đã chọn"))
                platformCopy("已保存图片到所选位置", "Đã lưu hình ảnh vào vị trí đã chọn")
            }
        }
    }

    private val logExportDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri: Uri? ->
        val content = pendingLogExportContent
        val cb = pendingLogExportCallback
        pendingLogExportContent = null
        pendingLogExportCallback = null
        if (cb == null) return@registerForActivityResult
        if (uri == null || content == null) {
            cb(false, LinDoMessagesCopy.EXPORT_CANCELLED.text)
            return@registerForActivityResult
        }
        activityScope.launch(Dispatchers.IO) {
            val result = runCatching {
                contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                } ?: error(LinDoMessagesCopy.CANNOT_WRITE_TARGET_FILE.text)
            }
            withContext(Dispatchers.Main) {
                if (result.isSuccess) {
                    LinDoDiagnosticLogger.info(
                        DiagnosticCategory.SYSTEM,
                        "LogExport",
                        "Exported diagnostic report via SAF (${content.length} chars)"
                    )
                    cb(true, LinDoMessagesCopy.EXPORT_SUCCESS_ANDROID.text)
                } else {
                    cb(
                        false,
                        LinDoMessagesCopy.EXPORT_FAILED_REASON.format(
                            result.exceptionOrNull()?.message ?: LinDoMessagesCopy.WRITE_ERROR_SHORT.text
                        )
                    )
                }
            }
        }
    }

    private val topicMarkdownExportLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val content = pendingTopicMarkdownExportContent
        val cb = pendingTopicMarkdownExportCallback
        pendingTopicMarkdownExportContent = null
        pendingTopicMarkdownExportCallback = null
        if (cb == null) return@registerForActivityResult
        val uri = result.data?.data
        if (result.resultCode != android.app.Activity.RESULT_OK || uri == null || content == null) {
            cb(false, LinDoMessagesCopy.EXPORT_CANCELLED.text)
            return@registerForActivityResult
        }
        activityScope.launch(Dispatchers.IO) {
            val writeResult = runCatching {
                contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                } ?: error(LinDoMessagesCopy.CANNOT_WRITE_TARGET_FILE.text)
            }
            withContext(Dispatchers.Main) {
                if (writeResult.isSuccess) {
                    cb(true, platformCopy("已导出 Markdown 文档", "Đã xuất tài liệu Markdown"))
                } else {
                    cb(false, platformCopy("导出失败：${writeResult.exceptionOrNull()?.message ?: "写入异常"}", "Xuất thất bại: ${writeResult.exceptionOrNull()?.message ?: "Lỗi ghi tệp"}"))
                }
            }
        }
    }

    private val webFileChooserLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = pendingWebFileChooserCallback
        pendingWebFileChooserCallback = null
        if (callback == null) return@registerForActivityResult
        val uris = if (result.resultCode == android.app.Activity.RESULT_OK) {
            result.data?.clipData?.let { clip ->
                (0 until clip.itemCount)
                    .mapNotNull { idx -> clip.getItemAt(idx)?.uri }
                    .takeIf { it.isNotEmpty() }
                    ?.toTypedArray()
            }
                ?: WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
                ?: result.data?.data?.let { arrayOf(it) }
        } else {
            null
        }
        callback.onReceiveValue(uris)
    }

    private fun launchWebFileChooser(
        filePathCallback: ValueCallback<Array<Uri>>?,
        fileChooserParams: WebChromeClient.FileChooserParams?
    ): Boolean {
        if (filePathCallback == null) return false
        pendingWebFileChooserCallback?.onReceiveValue(null)
        pendingWebFileChooserCallback = filePathCallback
        return runCatching {
            val allowMultiple = fileChooserParams?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
            val intent = (fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }).apply {
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, allowMultiple)
            }
            webFileChooserLauncher.launch(intent)
            true
        }.getOrElse {
            pendingWebFileChooserCallback = null
            filePathCallback.onReceiveValue(null)
            false
        }
    }

    private val multiMediaPickerLauncher = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris: List<Uri> ->
        val callback = pendingMultiMediaPickCallback
        pendingMultiMediaPickCallback = null
        if (uris.isEmpty() || callback == null) return@registerForActivityResult
        activityScope.launch(Dispatchers.IO) {
            val maxFileCount = 9
            val maxSingleUploadBytes = 20L * 1024L * 1024L
            val maxBatchMemoryBytes = 36L * 1024L * 1024L
            val truncatedCount = (uris.size - maxFileCount).coerceAtLeast(0)
            var oversizeCount = 0
            var batchLimitSkippedCount = 0
            var failedCount = 0
            var oomOccurred = false
            var batchBytesSoFar = 0L
            val picked = mutableListOf<do_.linux.lindo.ui.PickedMediaFile>()
            for ((idx, uri) in uris.take(maxFileCount).withIndex()) {
                val remainingBudget = (maxBatchMemoryBytes - batchBytesSoFar).coerceAtLeast(0L)
                if (remainingBudget == 0L) {
                    batchLimitSkippedCount++
                    continue
                }
                var item: do_.linux.lindo.ui.PickedMediaFile? = null
                try {
                    val cr = contentResolver
                    val mime = cr.getType(uri) ?: "image/png"
                    var displayName = "upload_${System.currentTimeMillis()}_$idx.png"
                    var reportedSize = -1L
                    cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                                cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                            }
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                                reportedSize = cursor.getLong(sizeIdx)
                            }
                        }
                    }
                    if (reportedSize > maxSingleUploadBytes) {
                        oversizeCount++
                        continue
                    }
                    if (reportedSize > 0L && reportedSize > remainingBudget) {
                        batchLimitSkippedCount++
                        continue
                    }
                    var hitSingleCap = false
                    var hitBatchCap = false
                    val bytes = cr.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > maxSingleUploadBytes) {
                                hitSingleCap = true
                                return@use null
                            }
                            if (total > remainingBudget) {
                                hitBatchCap = true
                                return@use null
                            }
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                    when {
                        hitSingleCap -> oversizeCount++
                        hitBatchCap -> batchLimitSkippedCount++
                        bytes == null || bytes.isEmpty() -> failedCount++
                        else -> {
                            batchBytesSoFar += bytes.size.toLong()
                            item = do_.linux.lindo.ui.PickedMediaFile(displayName, mime, bytes)
                        }
                    }
                } catch (_: OutOfMemoryError) {
                    oomOccurred = true
                    break
                } catch (_: Throwable) {
                    failedCount++
                }
                if (item != null) picked += item
            }
            val notices = buildList {
                if (truncatedCount > 0) add(platformCopy("单次最多选择 $maxFileCount 个文件，已略过 $truncatedCount 个", "Có thể chọn tối đa các tệp $maxFileCount cùng một lúc và các tệp $truncatedCount đã bị bỏ qua."))
                if (oversizeCount > 0) add(platformCopy("有 $oversizeCount 个文件超过 20MB 限制已跳过", "$oversizeCount các tệp vượt quá giới hạn 20MB đã bị bỏ qua"))
                if (batchLimitSkippedCount > 0) add(platformCopy("已达单批 36MB 内存上限，已跳过 $batchLimitSkippedCount 个文件", "Đã đạt đến giới hạn bộ nhớ lô đơn là 36 MB, các tệp $batchLimitSkippedCount bị bỏ qua"))
                if (oomOccurred) add(platformCopy("可用内存不足，已停止加载剩余图片", "Không đủ bộ nhớ khả dụng, đã ngừng tải các hình ảnh còn lại"))
                if (failedCount > 0) add(platformCopy("有 $failedCount 个文件读取失败", "$failedCount không đọc được tệp"))
            }
            withContext(Dispatchers.Main) {
                if (picked.isNotEmpty()) {
                    callback(picked)
                    if (notices.isNotEmpty()) {
                        android.widget.Toast.makeText(
                            this@MainActivity,
                            notices.joinToString("；"),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                } else {
                    val emptyMsg = notices.joinToString("；").ifBlank { platformCopy("所选文件无法读取或超过 20MB 限制", "Không thể đọc được tệp đã chọn hoặc vượt quá giới hạn 20MB") }
                    android.widget.Toast.makeText(
                        this@MainActivity,
                        emptyMsg,
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private val mediaPickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val callback = pendingMediaPickCallback
        pendingMediaPickCallback = null
        if (uri == null || callback == null) return@registerForActivityResult
        activityScope.launch(Dispatchers.IO) {
            val maxUploadBytes = 20L * 1024L * 1024L
            var oversize = false
            val readResult = runCatching {
                val cr = contentResolver
                var displayName = "upload_${System.currentTimeMillis()}"
                var reportedSize = -1L
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            val name = cursor.getString(nameIdx)
                            if (!name.isNullOrBlank()) displayName = name
                        }
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            reportedSize = cursor.getLong(sizeIdx)
                        }
                    }
                }
                val inferredExt = displayName.substringAfterLast('.', "").lowercase()
                val mime = cr.getType(uri)?.takeIf { it.isNotBlank() && it != "*/*" }
                    ?: inferredExt.takeIf { it.isNotEmpty() }?.let {
                        android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(it)
                    }
                    ?: "application/octet-stream"
                if (reportedSize > maxUploadBytes) {
                    oversize = true
                    return@runCatching Triple(displayName, mime, ByteArray(0))
                }
                val bytes = cr.openInputStream(uri)?.use { input ->
                    val out = java.io.ByteArrayOutputStream(
                        if (reportedSize in 1..maxUploadBytes) reportedSize.toInt() else 64 * 1024
                    )
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > maxUploadBytes) {
                            oversize = true
                            return@use ByteArray(0)
                        }
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                } ?: ByteArray(0)
                Triple(displayName, mime, bytes)
            }
            withContext(Dispatchers.Main) {
                when {
                    oversize -> {
                        android.widget.Toast.makeText(
                            this@MainActivity,
                            LinDoMessagesCopy.ATTACHMENT_OVER_20MB.text,
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                    readResult.isSuccess && readResult.getOrNull()?.third?.isNotEmpty() == true -> {
                        val (displayName, mime, bytes) = readResult.getOrThrow()
                        callback(displayName, mime, bytes)
                    }
                    else -> {
                        android.widget.Toast.makeText(
                            this@MainActivity,
                            LinDoMessagesCopy.CANNOT_READ_ATTACHMENT.text,
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }

    // All observations run on cookieIoDispatcher. Store only presence & redacted 6-hex SHA-256 tags, never raw cookie values.
    private var lastRtPresent: Boolean? = null
    private var lastObservedTTag: String = "t#none"
    private var lastObservedRtTag: String = "rt#none"
    private var lastRtStage = "none"
    private var lastRtSampleMs = 0L
    private var lastRtProfile = ""
    private var lastRtSession = -1L
    private data class BrowserSample(val session: Long, val profile: String, val at: Long, val hasT: Boolean, val hasRt: Boolean)
    @Volatile private var lastBrowserSample: BrowserSample? = null

    // Export is not on the CookieManager thread. Report the age of the last observation,
    // never represent the in-memory CookieSentinel snapshot as live browser state.
    internal fun browserSessionDiagnostic(): String {
        val sample = lastBrowserSample?.takeIf {
            it.session == UserApiKeyAuthManager.sessionGeneration && it.profile == currentProfileName()
        }
        val browser = if (sample == null) "lastBrowserT=unknown" else
            "lastBrowserT=${sample.hasT} lastBrowserRt=${sample.hasRt} sampleAgeMs=${android.os.SystemClock.elapsedRealtime() - sample.at}"
        return "$browser snapshotT=${UserApiKeyAuthManager.hasValidWebSessionCookie()} pending=${LinuxDoRepository.isBrowserSessionPending()}"
    }

    internal fun observeRuntimeCookie(cm: CookieManager, header: String?, stage: String) {
        if (cm !== currentWebViewCookieManager()) return
        val now = android.os.SystemClock.elapsedRealtime()
        val profile = currentProfileName()
        val generation = UserApiKeyAuthManager.sessionGeneration
        val rawT = getCookieValue(header, "_t")?.takeUnless { it == "demo_session_token" }
        val rawRt = getCookieValue(header, "_rt")
        val tTag = LinDoDiagnosticLogger.secretTag("t", rawT)
        val rtTag = LinDoDiagnosticLogger.secretTag("rt", rawRt)
        val present = !rawRt.isNullOrBlank()
        lastBrowserSample = BrowserSample(generation, profile, now, !rawT.isNullOrBlank(), present)
        val sameSession = profile == lastRtProfile && generation == lastRtSession
        val rtTransitioned = sameSession && (present != lastRtPresent || rtTag != lastObservedRtTag)
        val tTransitioned = sameSession && tTag != lastObservedTTag
        val firstObservedAuth = !sameSession && (present || !rawT.isNullOrBlank())
        if (rtTransitioned || tTransitioned || firstObservedAuth) {
            val attrs = if (present || !rawT.isNullOrBlank()) runCatching {
                if (!androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.GET_COOKIE_INFO)) return@runCatching "unavailable"
                androidx.webkit.CookieManagerCompat.getCookieInfo(cm, "https://linux.do")
                    .mapNotNull { spec ->
                        val name = spec.substringBefore(';').substringBefore('=').trim()
                        if (name != "_t" && name != "_rt") return@mapNotNull null
                        val fields = spec.split(';').drop(1).associate {
                            it.substringBefore('=').trim().lowercase() to it.substringAfter('=', "").trim()
                        }
                        val expires = fields["expires"]?.takeIf { it.matches(Regex("[A-Za-z0-9 ,:+-]{1,45}")) }
                        val maxAge = fields["max-age"]?.toLongOrNull()
                        "$name(expires=${expires ?: "unspecified"},maxAge=${maxAge ?: "unspecified"})"
                    }.joinToString("|").ifEmpty { "unavailable" }
            }.getOrDefault("unavailable") else "none"
            val prevTPart = if (sameSession) lastObservedTTag else "none"
            val prevRtPart = if (sameSession) lastObservedRtTag else "none"
            val obsMsg = "Browser observation (stage=$stage, t=$prevTPart->$tTag, rt=$prevRtPart->$rtTag, " +
                "emptyHeader=${header.isNullOrBlank()}, profile=$profile, sessionGen=$generation, webViewGen=$apiWebViewGeneration)"
            val detail = "previous=${if (sameSession) lastRtStage else "none"} " +
                "gapMs=${if (sameSession) now - lastRtSampleMs else 0} attributes=$attrs"
            if ((rtTransitioned && !present) || (tTransitioned && rawT.isNullOrBlank())) {
                LinDoDiagnosticLogger.warn(DiagnosticCategory.AUTH, "RuntimeCookie", obsMsg, detail)
            } else {
                LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "RuntimeCookie", obsMsg, detail)
            }
        } else if (!sameSession || stage == "bootstrap_result") {
            LinDoDiagnosticLogger.recordBreadcrumb(
                "RuntimeCookie",
                "stage=$stage present=$present t=$tTag rt=$rtTag empty=${header.isNullOrBlank()} profile=$profile"
            )
        }
        lastRtPresent = present
        lastObservedTTag = tTag
        lastObservedRtTag = rtTag
        lastRtStage = stage
        lastRtSampleMs = now
        lastRtProfile = profile
        lastRtSession = generation
    }

    private fun sampleRuntimeCookie(stage: String) {
        activityScope.launch(cookieIoDispatcher) {
            val cm = currentWebViewCookieManager()
            runCatching { cm.getCookie("https://linux.do") }.onSuccess { observeRuntimeCookie(cm, it, stage) }
        }
    }

    internal var lastObservedCookieSnapshot: String = ""
    internal var lastCookieFlushEpochMs: Long = 0L

    inner class LinDoJsBridge(private val boundWebViewGeneration: Long) {
        @JavascriptInterface
        fun onHttpResult(reqId: String, status: Int, body: String) {
            pendingHttpCallbacks.remove(reqId)?.complete(status to body)
        }

        @JavascriptInterface
        fun onHttpResultWithMeta(reqId: String, status: Int, body: String, cfMitigated: String) {
            onHttpResultWithRetryAfter(reqId, status, body, cfMitigated, "")
        }

        @JavascriptInterface
        fun onHttpResultWithRetryAfter(reqId: String, status: Int, body: String, cfMitigated: String, retryAfter: String) {
            onHttpResultFull(reqId, status, body, cfMitigated, retryAfter, "")
        }

        @JavascriptInterface
        fun onHttpResultDiag(
            reqId: String,
            status: Int,
            body: String,
            cfMitigated: String,
            retryAfter: String,
            loggedOutHeader: String,
            cfRay: String,
            server: String,
            csrfSource: String,
            responseSource: String,
            targetDispatched: Boolean,
            rateLimitReset: String
        ) {
            if (pendingHttpCallbacks.containsKey(reqId)) {
                pendingHttpEdgeMeta[reqId] = PendingHttpEdgeMeta(
                    challengeHeader = cfMitigated.trim().equals("challenge", ignoreCase = true),
                    loggedOutHeader = loggedOutHeader.trim().equals("true", ignoreCase = true),
                    retryAfterHeader = retryAfter.trim().ifBlank { null },
                    rateLimitReset = rateLimitReset.trim().ifBlank { null },
                    cfRay = cfRay.trim(),
                    server = server.trim(),
                    csrfSource = csrfSource.trim(),
                    responseSource = when (responseSource) { "target", "csrf", "local" -> responseSource; else -> "unknown" },
                    targetDispatched = targetDispatched
                )
            }
            val waitHeader = do_.linux.lindo.core.network.AndroidWebViewBridgeContract
                .effectiveRetryAfter(status, retryAfter, rateLimitReset)
            onHttpResultFull(reqId, status, body, cfMitigated, waitHeader, loggedOutHeader)
        }

        @JavascriptInterface
        fun onHttpResultFull(
            reqId: String,
            status: Int,
            body: String,
            cfMitigated: String,
            retryAfter: String,
            loggedOutHeader: String
        ) {
            val isChallengeMitigated = cfMitigated.contains("challenge", ignoreCase = true)
            val isPendingActive = pendingHttpCallbacks.containsKey(reqId)
            val reqMeta = pendingHttpMeta[reqId]

            if (status in 200..299 && !isChallengeMitigated) {
                do_.linux.lindo.core.network.NetworkPolicyEngine.timeoutBlackholeDetector.noteHealthyResponse()
                do_.linux.lindo.core.network.NetworkPolicyEngine.apiTokenBucket.onSuccess2xx()
            }
            if (isPendingActive && !isChallengeMitigated && loggedOutHeader.trim().equals("true", true)) {
                reqMeta?.loggedOut = true
            }
            if (isPendingActive && status == 429 && reqMeta?.isBackground == true) {
                LinuxDoRepository.recordBackgroundReadRateLimit(retryAfter, if (isChallengeMitigated) null else body)
            }
            if (isPendingActive) {
                if (status == 429) {
                    do_.linux.lindo.core.network.NetworkPolicyEngine.apiTokenBucket.onTrue429()
                    if (LinuxDoRepository.shouldRecordGlobalServerRateLimit(
                            isRead = reqMeta?.isRead ?: true,
                            isBackground = reqMeta?.isBackground ?: false,
                            isChallengeMitigated = isChallengeMitigated,
                            body = body
                        )
                    ) {
                        val errorJson = body.takeIf { !isChallengeMitigated && it.trimStart().startsWith("{") }
                        LinuxDoRepository.recordServerRateLimit(retryAfter, errorJson)
                    }
                }
                val cleanRetryAfter = retryAfter.trim()
                if (cleanRetryAfter.isNotEmpty()) {
                    pendingHttpRetryAfter[reqId] = cleanRetryAfter
                }
            }

            val taggedBody = do_.linux.lindo.core.network.tagWebViewChallengeBody(status, body, cfMitigated)
            pendingHttpCallbacks.remove(reqId)?.complete(status to taggedBody)
        }

        @JavascriptInterface
        fun onBinaryResult(reqId: String, status: Int, contentType: String, base64Body: String) {
            pendingBinaryCallbacks.remove(reqId)?.complete(Triple(status, contentType, base64Body))
        }

        @JavascriptInterface
        fun getUploadByteLength(reqId: String): Int = pendingUploadPayloads[reqId]?.size ?: -1

        @JavascriptInterface
        fun readUploadChunkBase64(reqId: String, offset: Int, length: Int): String {
            val data = pendingUploadPayloads[reqId] ?: return ""
            if (offset < 0 || offset >= data.size || length <= 0) return ""
            val end = (offset + length).coerceAtMost(data.size)
            return android.util.Base64.encodeToString(data, offset, end - offset, android.util.Base64.NO_WRAP)
        }

        @JavascriptInterface
        fun onCsrfTokenUpdated(token: String) {
            val clean = token.trim()
            if (clean.isNotEmpty()) {
                LinuxDoRepository.updateCsrfToken(clean)
                postOnCookieIo { runCatching { MainActivity.currentWebViewCookieManager().flush() } }
            } else {
                LinuxDoRepository.updateCsrfToken(null)
            }
        }

        @JavascriptInterface
        fun onBootstrapChallengeDetected() {
            apiWebViewBootstrapChallenged = true
            LinuxDoRepository.updateCsrfToken(null)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val startupMs = android.os.SystemClock.elapsedRealtime()
        LinDoDiagnosticLogger.info(DiagnosticCategory.SYSTEM, "Startup",
            "Activity created (restored=${savedInstanceState != null}, deepLink=${intent?.data != null})")
        NetworkRecoveryPolicy.androidEnabled = true
        activeInstance = this
        cleanupStaleRotatedProfilesOnStartup()
        UserApiKeyAuthManager.requireBrowserTransportOnly = true
        UserApiKeyAuthManager.platformHandlesChallengeAndRateLimit = true
        coil3.SingletonImageLoader.setSafe { context ->
            coil3.ImageLoader.Builder(context)
                .memoryCache {
                    coil3.memory.MemoryCache.Builder()
                        .maxSizePercent(context, 0.22)
                        .build()
                }
                .diskCache {
                    coil3.disk.DiskCache.Builder()
                        .directory(java.io.File(cacheDir, "lindo_image_cache"))
                        .maxSizeBytes(128L * 1024L * 1024L)
                        .build()
                }
                .components {
                    add(coil3.network.ktor3.KtorNetworkFetcherFactory(httpClient = { LinuxDoRepository.imageHttpClient }))
                    add(coil3.svg.SvgDecoder.Factory())
                    if (android.os.Build.VERSION.SDK_INT >= 28) add(coil3.gif.AnimatedImageDecoder.Factory())
                    else add(coil3.gif.GifDecoder.Factory())
                }
                .build()
        }
        val systemNightNow = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val initialDark = runCatching {
            AppAppearance.resolvePersistedDark(
                savedAppearance = prefs.getString("ui_appearance", null),
                legacyUiDarkPref = prefs.getBoolean("ui_dark_theme", false),
                hasLegacyUiDarkPref = prefs.contains("ui_dark_theme"),
                systemNight = systemNightNow
            )
        }.getOrDefault(false)
        val initialBarStyle = if (initialDark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = initialBarStyle,
            navigationBarStyle = initialBarStyle
        )
        super.onCreate(savedInstanceState)
        AndroidVpnBypassHelper.register(applicationContext)
        do_.linux.lindo.core.network.SmartDohDns.proxyForHost = do_.linux.lindo.ech.EchGatewayManager::isSystemHttpProxySet
        do_.linux.lindo.core.network.SmartDohDns.vpnOrProxyDetector = {
            do_.linux.lindo.ech.EchGatewayManager.isUpstreamFakeIpDetected() ||
                runCatching {
                    val cm = applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    val activeNet = cm?.activeNetwork
                    val caps = activeNet?.let { cm.getNetworkCapabilities(it) }
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
                }.getOrDefault(false)
        }
        do_.linux.lindo.core.network.SmartDohDns.onFakeIpObserved = { host, sampleIp ->
            do_.linux.lindo.ech.EchGatewayManager.notifyExternalFakeIpObserved(host, sampleIp)
        }
        val updatePrefs = prefs
        AppUpdateManager.lastPromptedRelease = updatePrefs.getString("last_prompted_release", "").orEmpty()
        AppUpdateManager.persistPromptedRelease = { release ->
            updatePrefs.edit().putString("last_prompted_release", release).apply()
        }
        AppUpdateManager.dismissedAnnouncementIds = updatePrefs.getString("dismissed_announcements_v1", "")
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        AppUpdateManager.persistDismissedAnnouncements = { ids ->
            updatePrefs.edit().putString("dismissed_announcements_v1", ids.joinToString(",")).apply()
        }
        AppUpdateManager.cacheDirProvider = { java.io.File(cacheDir, "updates") }
        activityScope.launch(Dispatchers.IO) {
            AppUpdateManager.cleanupObsoleteCache()
            kotlinx.coroutines.delay(1_400L)
            AppUpdateManager.checkAnnouncement(force = true)
        }
        runCatching {
            val savedTrustedHosts = prefs.getString("trusted_ext_hosts_v1", "")
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            LinuxDoSiteRules.hydrateTrustedExternalHosts(savedTrustedHosts)
        }
        LinuxDoSiteRules.onPersistTrustedHosts = { hostSet ->
            runCatching {
                prefs.edit()
                    .putString("trusted_ext_hosts_v1", hostSet.take(200).joinToString(","))
                    .apply()
            }
        }
        AppUpdateManager.apkInstaller = { apkFile, expected ->
            runCatching {
                if (!hasCompatibleApkSignature(apkFile)) {
                    pendingApkInstall = null
                    val exported = saveApkToSystemDownloads(apkFile)
                    if (exported) {
                        error(platformCopy("当前旧版测试包签名不一致，无法直接覆盖。新安装包已保存至系统「下载」目录，请先卸载旧版再安装（后续版本均可直接升级）", "Chữ ký của phiên bản cũ hiện tại của gói thử nghiệm không nhất quán và không thể ghi đè trực tiếp. Gói cài đặt mới đã được lưu vào thư mục \"Tải xuống\" của hệ thống. Vui lòng gỡ cài đặt phiên bản cũ trước khi cài đặt (các phiên bản tiếp theo có thể được nâng cấp trực tiếp)"))
                    } else {
                        error(platformCopy("当前旧版测试包签名不一致，请先卸载旧版后再下载安装新版本（后续版本均可直接升级）", "Chữ ký của phiên bản cũ hiện tại của gói thử nghiệm không nhất quán. Vui lòng gỡ cài đặt phiên bản cũ trước rồi tải xuống và cài đặt phiên bản mới (các phiên bản tiếp theo có thể được nâng cấp trực tiếp)"))
                    }
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                    !packageManager.canRequestPackageInstalls()
                ) {
                    pendingApkInstall = apkFile to expected
                    runOnUiThread {
                        android.widget.Toast.makeText(
                            applicationContext,
                            platformCopy("请先允许安装未知应用，授权后将自动继续升级", "Vui lòng cho phép cài đặt các ứng dụng không xác định trước. Sau khi ủy quyền, việc nâng cấp sẽ tự động tiếp tục."),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                        val settingsIntent = Intent(
                            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:$packageName")
                        )
                        val host = activeInstance
                        if (host != null && !host.isFinishing && !host.isDestroyed) {
                            host.unknownAppSourcesLauncher.launch(settingsIntent)
                        } else {
                            settingsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            applicationContext.startActivity(settingsIntent)
                        }
                    }
                } else {
                    pendingApkInstall = null
                    launchApkViewInstaller(apkFile)
                }
            }
        }
        LinDoDiagnosticLogger.exportSaveHandler = { suggestedFileName, content, onResult ->
            runOnUiThread {
                try {
                    pendingLogExportContent = content
                    pendingLogExportCallback = onResult
                    logExportDocumentLauncher.launch(suggestedFileName)
                } catch (err: Throwable) {
                    pendingLogExportContent = null
                    pendingLogExportCallback = null
                    onResult(false, LinDoMessagesCopy.CANNOT_OPEN_FILE_PICKER.format(err.message ?: err::class.simpleName))
                }
            }
        }
        requestHighRefreshRateDisplay()
        var appIcon by mutableStateOf(iconManager.initialIcon())

        // 1. 注册待授权 RSA 私钥同步持久化钩子，并恢复持久化的登录状态与 WebView Cookie
        UserApiKeyAuthManager.onPersistPendingKey = { pkB64, nonce ->
            runCatching {
                if (!pkB64.isNullOrBlank() || !nonce.isNullOrBlank()) {
                    prefs.clearTransientUnreadable("pending_rsa_priv_b64", "pending_rsa_nonce")
                }
                prefs.edit()
                    .putString("pending_rsa_priv_b64", pkB64)
                    .putString("pending_rsa_nonce", nonce)
                    .putLong("pending_rsa_created_at", UserApiKeyAuthManager.pendingAuthorizationCreatedAt())
                    .putString("client_id", UserApiKeyAuthManager.getClientId())
                    .commit()
            }
        }
        UserApiKeyAuthManager.onPersistQrClientId = { savedQrId ->
            runCatching { prefs.edit().putString("qr_client_id", savedQrId).apply() }
        }
        // Purge any legacy persisted pending timings left by older builds; ScreenTrack is strictly in-memory.
        runCatching {
            applicationContext.getSharedPreferences("lindo_screen_track_v1", MODE_PRIVATE)
                .edit().clear().apply()
        }
        restoreSessionFromDisk()
        val prevAuthChangedForTimings = UserApiKeyAuthManager.onAuthStateChanged
        previousAuthStateListener = prevAuthChangedForTimings
        val boundAuthListener: () -> Unit = {
            prevAuthChangedForTimings?.invoke()
            do_.linux.lindo.core.network.LindoDiscourseClient.clearCache(all = false)
            androidLindoWebViewHost.syncHostSessionAuth()
        }
        activityAuthStateListener = boundAuthListener
        UserApiKeyAuthManager.onAuthStateChanged = boundAuthListener
        // Device preference only, independent of account snapshots and login cookies.
        val startup = applicationContext.getSharedPreferences("lindo_startup", MODE_PRIVATE)
        val startupMode = restorePart("guest preference") { startup.getString("guest_v1", null) }
        GuestStartup.choice = GuestChoice.entries.firstOrNull { it.name == startupMode } ?: GuestChoice.WELCOME
        GuestStartup.persist = { choice -> startup.edit().putString("guest_v1", choice.name).apply() }
        GuestStartup.deferred = sessionRestoreIncomplete || prefs.hasAnyTransientlyUnreadable("raw_cookies", "api_key", "saved_accounts")
        LinDoDiagnosticLogger.info(DiagnosticCategory.SYSTEM, "Startup",
            "Session restored (authorized=${UserApiKeyAuthManager.isAuthorized()}, elapsedMs=${android.os.SystemClock.elapsedRealtime() - startupMs})")
        AppAppearance.appearance = prefs.getString("ui_appearance", null)
            ?: if (prefs.contains("ui_dark_theme")) { if (UserApiKeyAuthManager.uiDarkTheme) "dark" else "light" } else "system"
        AppAppearance.iconAppearance = appIcon.background.appearanceMode
        AppAppearance.onPersist = {
            prefs.edit().putString("ui_appearance", AppAppearance.appearance)
                .putBoolean("ui_dark_theme", isCurrentThemeDark())
                .putString("ui_icon_appearance", AppAppearance.iconAppearance).apply()
        }
        AppAppearance.onApplyIconAppearance = { mode ->
            val background = LinDoIconBackground.fromAppearance(mode)
            val nextIcon = appIcon.copy(background = background)
            iconManager.apply(appIcon, nextIcon).also { applied ->
                if (applied) {
                    appIcon = nextIcon
                }
            }
        }
        val restoredDrafts = prefs.getString("composer_drafts", null)
        if (prefs.isTransientlyUnreadable("composer_drafts")) {
            composerDraftsDeferredForKeystore = true
            LinDoDiagnosticLogger.warn(
                DiagnosticCategory.AUTH,
                "Keystore",
                "Deferring composer drafts restore while entry is transiently unreadable"
            )
        } else {
            composerDraftsDeferredForKeystore = false
            do_.linux.lindo.core.compose.LocalComposerDrafts.restore(restoredDrafts)
        }
        do_.linux.lindo.core.compose.LocalComposerDrafts.onPersist = { encoded ->
            if (!prefs.isTransientlyUnreadable("composer_drafts")) {
                prefs.edit().putString("composer_drafts", encoded).apply()
            }
        }
        RecentSearches.restore(prefs.getString("search_history", null))
        RecentSearches.onPersist = { encoded -> prefs.edit().putString("search_history", encoded).apply() }
        do_.linux.lindo.core.connect.ConnectReportCache.restore(prefs.getString("connect_report_cache", null))
        do_.linux.lindo.core.connect.ConnectReportCache.onPersist = { encoded -> prefs.edit().putString("connect_report_cache", encoded).apply() }
        do_.linux.lindo.core.discourse.UserBadgeDiskCache.restore(startup.getString("user_badges_v1", null))
        do_.linux.lindo.core.discourse.UserBadgeDiskCache.onPersist = { encoded ->
            startup.edit().putString("user_badges_v1", encoded).apply()
        }

        // Initialize BoringSSL ECH + DoH + physical-socket gateway before booting the shared WebView.
        do_.linux.lindo.ech.EchGatewayManager.initialize(applicationContext) {
            if (androidLindoWebViewHost.isRegistered() &&
                (androidLindoWebViewHost.bridgeModalVisible || androidLindoWebViewHost.modalVisible)
            ) {
                // B5/M9: Never destroy the visible single apiWebView or send static "{}" notify while
                // the verification/login modal is open (which would immediately trigger recycle AND a
                // second deferred recycle on close). Close the check-then-set race atomically.
                deferredRouteRecycleAfterModal.set(true)
                if (!androidLindoWebViewHost.bridgeModalVisible &&
                    !androidLindoWebViewHost.modalVisible &&
                    deferredRouteRecycleAfterModal.compareAndSet(true, false)
                ) {
                    armPendingTransportRecycle("deferred_post_modal_route_change")
                    dispatchNetworkRestoreRecycle(coalesceDelayMs = 300L)
                }
                return@initialize
            }
            armPendingTransportRecycle("network_changed_recycle")
            runOnUiThread {
                abortPendingHttpRequests("ech_route_changed") { true }
            }
            // Coalesce briefly (800ms) with NetMonitor's 1.5s debounce so a single network/VPN flip
            // does not trigger two separate recovery waves (t≈100ms + t≈2.5s).
            dispatchNetworkRestoreRecycle(coalesceDelayMs = 800L)
        }
        initPersistentApiWebView()

        // 3. 注册系统默认浏览器 & OAuth Custom Tabs 隔离跳转桥接器（LD-027 防自环 + 尊重系统默认浏览器 + LD-025 话题导出）
        UserApiKeyAuthManager.openExternalUrlLauncher = { url: String ->
            launchExternalBrowserUrl(url)
        }
        UserApiKeyAuthManager.openAuthTabLauncher = { url: String ->
            launchBrowserAuthCustomTab(url)
        }
        do_.linux.lindo.core.export.PlatformTopicExporter.saveMarkdown = { fileName, markdown, onResult ->
            runOnUiThread {
                pendingTopicMarkdownExportContent = markdown
                pendingTopicMarkdownExportCallback = onResult
                val createIntent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "text/markdown"
                    putExtra(Intent.EXTRA_TITLE, fileName)
                }
                runCatching { topicMarkdownExportLauncher.launch(createIntent) }.onFailure { err ->
                    pendingTopicMarkdownExportContent = null
                    pendingTopicMarkdownExportCallback = null
                    onResult(false, platformCopy("无法打开系统保存对话框：${err.message ?: "未知错误"}", "Không mở được hộp thoại lưu tệp: ${err.message ?: "Lỗi không xác định"}"))
                }
            }
        }
        do_.linux.lindo.core.export.PlatformTopicExporter.exportPdfViaSystemPrint = { jobTitle, printHtml, onResult ->
            launchIsolatedSystemPrintPdfExport(jobTitle, printHtml, onResult)
        }
        refreshAppLinkDefaultOpenState()
        do_.linux.lindo.core.links.PlatformAndroidSystemSettings.openAppLinkDefaultSettings = {
            openSystemAppLinkDefaultSettings()
        }
        applyPhonePortraitOrientationPolicy()
        PlatformQrScanner.scannerContent = { onDecodedText, onError ->
            AndroidQrScannerPreview(onDecodedText = onDecodedText, onError = onError)
        }
        PlatformQrScanner.pickImageAndDecodeQr = { onResult ->
            pendingQrImageCallback = onResult
            runCatching { qrImagePickerLauncher.launch("image/*") }.onFailure { err ->
                pendingQrImageCallback = null
                onResult(Result.failure(IllegalStateException(err.message ?: platformCopy("无法打开相册", "Không mở được album ảnh"))))
            }
        }

        // 4. 注册会话变更与 UI 偏好持久化钩子
        UserApiKeyAuthManager.onPersistSession = { user, apiKey ->
            if (!apiKey.isNullOrBlank()) {
                prefs.clearTransientUnreadable("api_key")
            }
            if (user != null && UserApiKeyAuthManager.hasValidWebSessionCookie()) {
                prefs.clearTransientUnreadable("raw_cookies", "api_key")
            }
            if (user != null && (UserApiKeyAuthManager.hasValidWebSessionCookie() || !apiKey.isNullOrBlank())) {
                sessionRestoreIncomplete = false
            }
            // M2: Never block the Android Main thread on CookieManager.flush() / Keystore writes.
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                postOnCookieIo { persistSessionToDisk() }
            } else {
                persistSessionToDisk()
            }
        }
        UserApiKeyAuthManager.onPersistUiPrefs = { fontScale, darkTheme, enableAnimations ->
            runCatching {
                prefs.edit()
                    .putFloat("ui_font_scale_v4", fontScale)
                    .putBoolean("ui_dark_theme", darkTheme)
                    .putBoolean("ui_enable_animations", enableAnimations)
                    .apply()
            }
        }
        AppLibrary.read = { owner -> prefs.getString("lindo.apps.$owner", null) }
        AppLibrary.write = { owner, data -> prefs.edit().putString("lindo.apps.$owner", data).apply() }
        do_.linux.lindo.ui.BookmarkTagHistoryStore.read = { owner ->
            prefs.getString("lindo.bookmark_tags.$owner", null)
        }
        do_.linux.lindo.ui.BookmarkTagHistoryStore.write = { owner, data ->
            prefs.edit().putString("lindo.bookmark_tags.$owner", data).apply()
        }
        CommunityCustomization.onPersist = { custom ->
            persistAndroidCommunityCustomization(prefs, custom)
            applyPhonePortraitOrientationPolicy()
        }
        UserApiKeyAuthManager.onPersistHomeSearchExpanded = { expanded ->
            prefs.edit().putBoolean("ui_home_search_expanded", expanded).apply()
        }
        UserApiKeyAuthManager.onPersistThemeAndDensity = { themeAccent, compactFeed ->
            runCatching {
                prefs.edit()
                    .putString("ui_theme_accent", themeAccent)
                    .putBoolean("ui_compact_feed", compactFeed)
                    .apply()
            }
        }
        UserApiKeyAuthManager.onPersistThemeStyle = { themeStyle ->
            runCatching {
                prefs.edit()
                    .putString("ui_theme_style", themeStyle)
                    .apply()
            }
        }
        UserApiKeyAuthManager.onPersistWideSplit = { enabled ->
            runCatching { prefs.edit().putBoolean("ui_wide_split", enabled).apply() }
        }
        UserApiKeyAuthManager.onPersistSplitFraction = { splitFraction ->
            runCatching {
                prefs.edit()
                    .putFloat("ui_split_fraction", splitFraction)
                    .apply()
            }
        }
        registerNetworkRecoveryMonitor()
        do_.linux.lindo.core.network.NetworkPolicyEngine.liveRuntimeMetaProvider = {
            Triple(
                activeWebViewProfileName,
                apiWebViewGeneration.toInt(),
                activeTransportSignature.ifBlank { "none" }
            )
        }
        do_.linux.lindo.core.network.NetworkPolicyEngine.tempCfBackupProvider = null
        UserApiKeyAuthManager.onPrepareManualRecovery = {
            ensureHealthyApiWebView(forceCheck = false)
            runOnCookieIo {
                val cm = MainActivity.currentWebViewCookieManager()
                ensureAuthCookiesInWebKit(cm)
            }
        }
        UserApiKeyAuthManager.canRecoverMissingBrowserSession = {
            ensureHealthyApiWebView(forceCheck = false)
            runOnCookieIo {
                val cm = MainActivity.currentWebViewCookieManager()
                val beforeRaw = runCatching { cm.getCookie("https://linux.do") }.getOrNull()
                val beforeT = getCookieValue(beforeRaw, "_t")?.takeIf { it != "demo_session_token" }
                val afterRaw = ensureAuthCookiesInWebKit(cm)
                val afterT = getCookieValue(afterRaw, "_t")?.takeIf { it != "demo_session_token" }
                !afterT.isNullOrBlank() && afterT != beforeT
            }
        }
        UserApiKeyAuthManager.onRequestClearancePrewarm = null
        do_.linux.lindo.ui.PlatformSessionRecovery.isBridgeModalVisible = {
            androidLindoWebViewHost.bridgeModalVisible
        }
        do_.linux.lindo.ui.PlatformSessionRecovery.onDismissBridgeModal = {
            if ((androidLindoWebViewHost.bridgeModalVisible || androidLindoWebViewHost.modalVisible) &&
                !androidLindoWebViewHost.bridgeModalLoginMode
            ) {
                androidLindoWebViewHost.noteModalDismissedByUser()
            }
        }
        do_.linux.lindo.ui.PlatformSessionRecovery.verifySession = {
            if (androidLindoWebViewHost.isRegistered()) {
                val dark = isCurrentThemeDark()
                val oneShotForce = do_.linux.lindo.ui.components.PlatformWebLoginHost.consumeOneShotForceRefresh(isVerificationFlow = true)
                val readingSyncForce = do_.linux.lindo.core.network.NetworkPolicyEngine.consumeForceRefreshClearanceOnNextManualVerify()
                val forceRefresh = oneShotForce || readingSyncForce
                val preferredUrl = do_.linux.lindo.ui.PlatformSessionRecovery.preferredVerifyPageUrl
                do_.linux.lindo.ui.PlatformSessionRecovery.preferredVerifyPageUrl = null
                do_.linux.lindo.core.connect.ScreenTrackEngine.pauseAndDropForSiteVerification()
                androidLindoWebViewHost.setOuterSiteVerifyActive(true)
                try {
                    val res = do_.linux.lindo.core.NativeLindoCoreBridge.invokeAsync(
                        "site_verify",
                        kotlinx.serialization.json.buildJsonObject {
                            put("login", kotlinx.serialization.json.JsonPrimitive(false))
                            put("isDark", kotlinx.serialization.json.JsonPrimitive(dark))
                            put("manual", kotlinx.serialization.json.JsonPrimitive(true))
                            put("forceRefresh", kotlinx.serialization.json.JsonPrimitive(forceRefresh))
                            preferredUrl?.takeIf { it.isNotBlank() }?.let {
                                put("url", kotlinx.serialization.json.JsonPrimitive(it))
                            }
                        }
                    )
                    val passed = (res.getOrNull() as? kotlinx.serialization.json.JsonPrimitive)?.content?.toBooleanStrictOrNull() == true
                    if (passed) {
                        lastCompletedVerificationWindow = MainActivity.nextModalSessionNonce()
                    }
                    passed
                } finally {
                    androidLindoWebViewHost.setOuterSiteVerifyActive(false)
                }
            } else {
                withContext(Dispatchers.Main.immediate) {
                    if (!isFinishing && !isDestroyed) {
                        android.widget.Toast.makeText(
                            applicationContext,
                            platformCopy("核心网络组件未就绪，请稍后重试", "Các thành phần mạng lõi chưa sẵn sàng, vui lòng thử lại sau"),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                false
            }
        }
        // Keep PlatformSessionRecovery.checkForumConnection = null in Android production runtime (matching Desktop):
        // once Cloudflare verification confirms a rotated cf_clearance or clean origin pass, release waiters immediately
        // without blocking on a redundant secondary /latest.json GET gate!
        PlatformSessionRecovery.checkForumConnection = null
        // C3: Route floating verify pill through SiteVerificationSheet so verifySession's Boolean
        // result triggers full onRetryVerified recovery (or restores the pill on dismiss).
        do_.linux.lindo.ui.PlatformSessionRecovery.onExpandVerifyPill = null
        UserApiKeyAuthManager.onPrepareFreshAuthExchange = {
            releaseParkedLoginWebView("prepare_fresh_auth")
            prefs.clearTransientUnreadable(
                "raw_cookies",
                "api_key",
                "pending_rsa_priv_b64",
                "pending_rsa_nonce"
            )
            runOnCookieIo {
                val cm = MainActivity.currentWebViewCookieManager()
                clearBrowserSessionCookies(cm, "fresh_login")
                CookieSentinel.clearAuthCookiesOnly()
            }
            withContext(Dispatchers.Main) {
                apiWebView?.evaluateJavascript(
                    "window.__lindoCsrf = null; window.__lindoCsrfPromise = null; window.__lindoCsrfCookieOwner = null; window.__lindoIgnoreDomCsrf = true;",
                    null
                )
            }
        }
        UserApiKeyAuthManager.onPersistReadTopics = { encoded ->
            runCatching {
                prefs.edit().putString("read_topic_posts", encoded).apply()
            }
        }
        do_.linux.lindo.core.site.TopicLastViewedFloorStore.onPersist = { encoded ->
            runCatching {
                prefs.edit().putString("topic_last_viewed_floors", encoded).apply()
            }
        }
        do_.linux.lindo.core.site.PinnedTopicsStore.onPersist = { encoded ->
            runCatching {
                prefs.edit().putString("pinned_topics", encoded).apply()
            }
        }
        do_.linux.lindo.core.network.NotificationReadCoordinator.onPersist = { encoded ->
            runCatching {
                prefs.edit().putString("notification_read_ledger", encoded).apply()
            }
        }
        do_.linux.lindo.core.network.ChatReadCoordinator.onPersist = { encoded ->
            runCatching {
                prefs.edit().putString("chat_read_ledger", encoded).apply()
            }
        }
        UserApiKeyAuthManager.onSyncCookieToPlatform = { rawSetCookie ->
            val generation = UserApiKeyAuthManager.sessionGeneration
            postOnCookieIo {
                if (generation != UserApiKeyAuthManager.sessionGeneration || activeInstance !== this) return@postOnCookieIo
                if (rawSetCookie.startsWith("_t=")) {
                    val value = rawSetCookie.substringBefore(';').substringAfter('=').trim()
                    if (value != CookieSentinel.resolveWinningCookies()["_t"]?.value.orEmpty()) return@postOnCookieIo
                }
                runCatching {
                    val cm = MainActivity.currentWebViewCookieManager()
                    cm.setCookie("https://linux.do", rawSetCookie)
                    cm.flush()
                }
            }
        }
        UserApiKeyAuthManager.onSyncCookieHeaderToPlatformSuspend = { cookieHeader, pendingImport ->
            val hostOnlyNames = setOf("_t", "_forum_session")
            if (cookieHeader.isNotBlank()) {
                runOnCookieIo {
                    runCatching {
                        val cm = MainActivity.currentWebViewCookieManager()
                        cookieHeader.split(';').forEach { segment ->
                            val trimmed = segment.trim()
                            val eqIdx = trimmed.indexOf('=')
                            if (eqIdx > 0) {
                                val name = trimmed.substring(0, eqIdx).trim()
                                val value = trimmed.substring(eqIdx + 1).trim()
                                if (name.isNotEmpty() && value.isNotEmpty()) {
                                    val formatted = if (name in hostOnlyNames) {
                                        val maxAge = if (name == "_t") "; Max-Age=5184000" else ""
                                        "$name=$value; Path=/$maxAge; Secure; HttpOnly; SameSite=Lax"
                                    } else {
                                        "$name=$value; Domain=.linux.do; Path=/; Secure"
                                    }
                                    cm.setCookie("https://linux.do", formatted)
                                }
                            }
                        }
                        cm.flush()
                    }
                }
            }
            // C1: Sync Rust host session auth synchronously BEFORE `/session/current.json` probes
            // (with `deferBrowserTSweep = true` on pending import, or reverting on rollback).
            androidLindoWebViewHost.syncHostSessionAuth(
                pendingImportRawCookies = if (pendingImport) cookieHeader else null
            )
        }
        UserApiKeyAuthManager.onDirectDiscourseReadSuccess = {
            do_.linux.lindo.ech.EchGatewayManager.noteSuccessfulRead(
                do_.linux.lindo.ech.EchGatewayManager.routeTicket()
            )
        }
        UserApiKeyAuthManager.onLogoutPlatformClear = {
            releaseParkedLoginWebView("logout")
            sessionRestoreIncomplete = false
            GuestStartup.select(if (UserApiKeyAuthManager.expiredSessionUsername != null) GuestChoice.EXPIRED else GuestChoice.WELCOME)
            do_.linux.lindo.core.network.NetworkPolicyEngine.verifyCoordinator.resetOnSessionChange()
            activityScope.launch(Dispatchers.Main.immediate) { passedWebSession = null; PlatformSessionRecovery.forumConnection.reset() }
            runCatching {
                // 仅清除 Discourse 账号会话 Cookie (_t / _forum_session / authentication_data / _rt)，保留 Cloudflare 信任通行证 (cf_clearance / __cf_bm / _cfuvid)。
                // 串行投递到 LindoCookieIo 队列，确保早于登出的异步读回包同步不会在清 Cookie 之后把旧 `_t` 回灌进 CookieSentinel。
                logSessionCookieClear("logout")
                val logoutGeneration = UserApiKeyAuthManager.sessionGeneration
                postOnCookieIo {
                    if (logoutGeneration != UserApiKeyAuthManager.sessionGeneration) return@postOnCookieIo
                    runCatching {
                        val cm = MainActivity.currentWebViewCookieManager()
                        val managersToClear = if (cm !== CookieManager.getInstance()) listOf(cm, CookieManager.getInstance()) else listOf(cm)
                        for (mgr in managersToClear) {
                            for (origin in listOf("https://linux.do", "https://www.linux.do")) {
                                for (name in listOf("_t", "_forum_session", "authentication_data", "_rt")) {
                                    mgr.setCookie(origin, "$name=; Max-Age=0; Path=/; Secure; HttpOnly")
                                    mgr.setCookie(origin, "$name=; Max-Age=0; Path=/; Secure")
                                    mgr.setCookie(origin, "$name=; Max-Age=0; Domain=.linux.do; Path=/; Secure; HttpOnly")
                                    mgr.setCookie(origin, "$name=; Max-Age=0; Domain=.linux.do; Path=/; Secure")
                                    mgr.setCookie(origin, "$name=; Max-Age=0; Domain=linux.do; Path=/; Secure; HttpOnly")
                                }
                            }
                            mgr.flush()
                        }
                    }
                }
                runOnUiThread {
                    apiWebView?.evaluateJavascript(
                        "window.__lindoCsrf = null; window.__lindoCsrfPromise = null; window.__lindoCsrfCookieOwner = null; window.__lindoIgnoreDomCsrf = true;",
                        null
                    )
                }
                do_.linux.lindo.ui.PlatformSessionRecovery.preferredVerifyPageUrl = null
                clearTempPreVerifyCfBackup()
                prefs.clearTransientUnreadable(
                    "raw_cookies",
                    "api_key",
                    "pending_rsa_priv_b64",
                    "pending_rsa_nonce"
                )
                if (UserApiKeyAuthManager.expiredSessionUsername == null) {
                    prefs.clearTransientUnreadable("composer_drafts")
                    composerDraftsDeferredForKeystore = false
                }
                prefs.edit().apply {
                    remove("api_key")
                    remove("username")
                    remove("display_name")
                    remove("avatar_template")
                    remove("animated_avatar")
                    remove("user_id")
                    remove("user_title")
                    remove("can_use_templates")
                    remove("trust_level")
                    remove("unread_notifications")
                    remove("read_topic_posts")
                    remove("topic_last_viewed_floors")
                    remove("notification_read_ledger")
                    remove("chat_read_ledger")
                    if (UserApiKeyAuthManager.expiredSessionUsername == null) remove("composer_drafts")
                    remove("raw_cookies")
                }.apply()
            }
        }

        // 5. 注册内置 WebView 登录与站内浏览容器（站点安全验证已全量收口至 Rust BridgeEngine `site_verify` + AndroidBridgeWebModalOverlay）
        PlatformWebLoginHost.webLoginRenderer = { initialUrl, onDismiss, onLoginSuccess, onOriginReachedWithoutChallenge ->
            if (do_.linux.lindo.core.network.webPagePurpose(initialUrl) == do_.linux.lindo.core.network.WebPagePurpose.VERIFICATION) {
                LaunchedEffect(initialUrl) {
                    val retryBefore = PlatformSessionRecovery.manualRetryVersion
                    val passed = PlatformSessionRecovery.verifySession?.invoke() == true
                    when {
                        passed -> onLoginSuccess()
                        retryBefore != PlatformSessionRecovery.manualRetryVersion -> onOriginReachedWithoutChallenge()
                        else -> onDismiss()
                    }
                }
            } else {
            val window = remember(initialUrl) { MainActivity.nextModalSessionNonce() }
            AndroidWebLoginModal(initialUrl, onDismiss = {
                onDismiss()
            }, onLoginSuccess = { view ->
                replySessionTrace.windowCompleted(window, view)
                prefs.clearTransientUnreadable(
                    "raw_cookies",
                    "api_key",
                    "pending_rsa_priv_b64",
                    "pending_rsa_nonce"
                )
                LinuxDoRepository.updateCsrfToken(null)
                runOnUiThread {
                    apiWebView?.evaluateJavascript(
                        "window.__lindoCsrf = null; window.__lindoCsrfPromise = null; window.__lindoCsrfCookieOwner = null; window.__lindoIgnoreDomCsrf = true; window.__lindoCsrfCooldownUntil = 0;",
                        null
                    )
                }
                val cm = MainActivity.currentWebViewCookieManager()
                val verifySessionGen = UserApiKeyAuthManager.sessionGeneration
                if (view != null) {
                    parkAuthenticatedLoginWebViewForSettle(view, verifySessionGen)
                }
                activityScope.launch(cookieIoDispatcher) {
                    if (verifySessionGen != UserApiKeyAuthManager.sessionGeneration || SavedAccounts.busy) return@launch
                    cm.flush()
                    do_.linux.lindo.ech.EchGatewayManager.recordSessionEvidence()
                    val cookies = cm.getCookie("https://linux.do/").orEmpty()
                    if (cookies.isNotEmpty() && verifySessionGen == UserApiKeyAuthManager.sessionGeneration && !SavedAccounts.busy) {
                        val nowMs = System.currentTimeMillis()
                        val freshCf = getAllCookieValues(cookies, "cf_clearance")
                            .lastOrNull()
                            ?.takeIf { it.isNotBlank() }
                        if (freshCf != null) {
                            CfClearanceAuthority.noteVerifyRotated(
                                value = freshCf,
                                nowMs = nowMs,
                                issueUpdatedAtMs = nowMs
                            )
                        }
                        CookieSentinel.syncFromAuthoritativeBrowserCookieString(
                            cookies,
                            verified = true,
                            allowAuthCookies = true,
                            verifiedIssueAtMs = if (freshCf != null) nowMs else 0L
                        )
                        withContext(Dispatchers.Main.immediate) {
                            if (verifySessionGen == UserApiKeyAuthManager.sessionGeneration && !SavedAccounts.busy) {
                                androidLindoWebViewHost.syncHostSessionAuth()
                            }
                        }
                    }
                    if (verifySessionGen == UserApiKeyAuthManager.sessionGeneration && !SavedAccounts.busy) {
                        persistSessionToDisk()
                    }
                }
                passedWebSession = window
                onLoginSuccess()
            }, onLaunchFileChooser = ::launchWebFileChooser)
            }
        }

        // 6. 注册统一 Rust BridgeEngine HTTP / 上传执行器 + 媒体选择器
        UserApiKeyAuthManager.webViewHttpExecutor = { url, method, formParams, headers ->
            AccountSessionGate.read {
                if (androidLindoWebViewHost.isRegistered()) {
                    executeHttpViaRustBridgeEngine(url, method, formParams, headers)
                } else {
                    0 to "[BRIDGE_DIAG:native_unavailable] Lindo native core is not ready"
                }
            }
        }
        UserApiKeyAuthManager.webViewJsonFetcher = { targetUrl ->
            AccountSessionGate.read {
                if (androidLindoWebViewHost.isRegistered()) {
                    executeHttpViaRustBridgeEngine(targetUrl, "GET", null, emptyMap())?.second
                } else {
                    null
                }
            }
        }
        UserApiKeyAuthManager.webViewBinaryFetcher = { targetUrl ->
            AccountSessionGate.read { fetchBinaryViaWebViewBridge(targetUrl) }
        }
        PlatformMediaPicker.launchPicker = { mimeType, onPicked ->
            pendingMediaPickCallback = onPicked
            runCatching {
                mediaPickerLauncher.launch(mimeType.ifBlank { "*/*" })
            }
        }
        do_.linux.lindo.ui.PlatformRichMediaBridge.pickMultipleMedia = { mimeType, onPicked ->
            pendingMultiMediaPickCallback = onPicked
            runCatching {
                multiMediaPickerLauncher.launch(mimeType.ifBlank { "image/*" })
            }
        }
        val appContext = applicationContext
        do_.linux.lindo.ui.PlatformRichMediaBridge.saveImageToGallery = { url, fileName ->
            saveImageToAndroidGallery(
                context = appContext,
                imageUrl = url,
                suggestedFileName = fileName,
                requestLegacyWritePermission = { requestLegacyWriteStoragePermission() },
                saveViaSafFallback = { finalName, mime, bytes ->
                    saveImageViaSafFallback(finalName, mime, bytes)
                }
            )
        }
        do_.linux.lindo.ui.PlatformRichMediaBridge.audioControllerFactory = {
            AndroidMediaPlayerAudioController(appContext)
        }
        do_.linux.lindo.ui.PlatformRichMediaBridge.inlineVideoPlayerContent = { url, onOpenExternal ->
            AndroidInlineVideoPlayer(url = url, onOpenExternal = onOpenExternal)
        }
        do_.linux.lindo.ui.PlatformRichMediaBridge.loadVideoPreview = { url ->
            AndroidVideoPreviewCache.load(appContext, url)
        }
        PlatformMediaPicker.webViewBinaryUploadExecutor = { fileName, mimeType, rawBytes ->
            AccountSessionGate.read {
                // C3: Stream payloads > 512KB through Android's proven 192KB chunked JavascriptInterface
                // bridge to avoid >200MB single-string Base64 JNI/V8 OOM on 15–30MB media uploads.
                if (androidLindoWebViewHost.isRegistered() && rawBytes.size <= 512 * 1024) {
                    executeUploadViaRustBridgeEngine(fileName, mimeType, rawBytes)
                } else {
                    executeMultipartUploadViaWebViewBridge(fileName, mimeType, rawBytes)
                }
            }
        }
        PlatformMediaPicker.webViewUploadExecutor = { fileName, mimeType, base64Bytes ->
            AccountSessionGate.read {
                if (androidLindoWebViewHost.isRegistered() && base64Bytes.length <= 700_000) {
                    executeUploadBase64ViaRustBridgeEngine(fileName, mimeType, base64Bytes)
                } else {
                    executeMultipartUploadViaWebViewBridge(fileName, mimeType, base64Bytes)
                }
            }
        }

        SavedAccounts.refreshBrowserCookies = {
            runOnCookieIo {
                val cm = MainActivity.currentWebViewCookieManager()
                runCatching { cm.flush() }
                CookieSentinel.syncFromAuthoritativeBrowserCookieString(cm.getCookie("https://linux.do").orEmpty())
            }
        }
        SavedAccounts.replaceBrowserCookies = { cookies -> replaceAccountCookies(cookies) }
        if (configureSavedAccountsIfReadable()) {
            activityScope.launch { SavedAccounts.recoverPendingSwitch() }
        }
        androidLindoWebViewHost.startAndRegister(
            appDataDir = "host-encrypted://${applicationContext.filesDir.absolutePath}",
            appVersion = LinDoDiagnosticLogger.APP_VERSION_NAME
        )
        // Push persisted ECH routing mode & snapshot into Rust right after host registration.
        do_.linux.lindo.ech.EchGatewayManager.syncCurrentSnapshotToRustCore()
        AndroidLocalNotificationBridge.install(this, prefs)

        // 7. 检查冷启动是否由 discourse://auth_redirect 唤起
        handleIncomingAuthIntent(intent)

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    val consumed = BackNavigationBridge.dispatchBack()
                    if (!consumed) {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            }
        )

        val systemAnimationsEnabled = android.provider.Settings.Global.getFloat(
            contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) > 0f
        val updateSystemBars: (Boolean) -> Unit = { dark ->
            val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        }
        setContent {
            LaunchedEffect(Unit) {
                LinDoDiagnosticLogger.info(DiagnosticCategory.SYSTEM, "Startup",
                    "First composition ready (elapsedMs=${android.os.SystemClock.elapsedRealtime() - startupMs})")
            }
            val currentIntent = remember(debugPreviewGeneration) { intent }
            val isDebuggable = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
            val previewScene = if (isDebuggable) {
                DebugPreviewScene.fromKey(
                    currentIntent?.getStringExtra("lindo.preview")
                        ?: currentIntent?.getStringExtra("lindo_preview")
                )
            } else {
                null
            }
            val closePreview: () -> Unit = {
                intent.removeExtra("lindo.preview")
                intent.removeExtra("lindo_preview")
                intent.removeExtra("lindo.brand_preview")
                debugPreviewGeneration++
            }
            when (previewScene) {
                DebugPreviewScene.ICON -> {
                    InstalledIconPreview(iconManager.component(appIcon))
                }
                DebugPreviewScene.WELCOME -> {
                    var dark by remember { mutableStateOf(false) }
                    LaunchedEffect(dark) { updateSystemBars(dark) }
                    LinDoWelcomeScreen(
                        isDark = dark,
                        onPrimaryWebLogin = closePreview,
                        onBrowserOneClickAuth = closePreview,
                        onToggleDark = { dark = !dark },
                        onOpenAppIcon = closePreview,
                        onGuestBrowse = closePreview
                    )
                }
                DebugPreviewScene.RICH,
                DebugPreviewScene.SEARCH,
                DebugPreviewScene.BOOKMARKS,
                DebugPreviewScene.NOTIFICATIONS,
                DebugPreviewScene.DRAFTS,
                DebugPreviewScene.HISTORY,
                DebugPreviewScene.ACTIVITY,
                DebugPreviewScene.MESSAGES -> {
                    var openedLink by remember { mutableStateOf<String?>(null) }
                    val cooked = remember {
                        java.io.File(filesDir, "lindo-rich-preview.html")
                            .takeIf { it.isFile && it.length() < 262144 }
                            ?.readText()
                            .orEmpty()
                    }
                    if (openedLink != null) {
                        AndroidWebLoginModal(openedLink!!, { openedLink = null }, { openedLink = null }, ::launchWebFileChooser)
                    } else {
                        LinDoReadRegressionPreview(previewScene.wireKey, cooked, closePreview, { openedLink = it })
                    }
                }
                DebugPreviewScene.WEB,
                DebugPreviewScene.WEB_CRASH,
                DebugPreviewScene.CONNECT -> {
                    val targetUrl = when (previewScene) {
                        DebugPreviewScene.WEB_CRASH -> "chrome://crash"
                        DebugPreviewScene.CONNECT -> "https://connect.linux.do/"
                        else -> "https://linux.do/"
                    }
                    val previewDark = AppAppearance.resolveDark(
                        AppAppearance.appearance,
                        (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                            android.content.res.Configuration.UI_MODE_NIGHT_YES
                    )
                    val previewPalette = remember(previewDark) {
                        buildLinDoPalette(isDark = previewDark, option = BrandThemeOption.WARM_ORANGE)
                    }
                    LaunchedEffect(previewDark) { updateSystemBars(previewDark) }
                    CompositionLocalProvider(
                        LocalLinDoDarkTheme provides previewDark,
                        LocalPalette provides previewPalette
                    ) {
                        AndroidWebLoginModal(
                            initialUrl = targetUrl,
                            onDismiss = { closePreview() },
                            onLoginSuccess = { closePreview() },
                            onLaunchFileChooser = ::launchWebFileChooser
                        )
                    }
                }
                null -> {
                    if (isDebuggable && currentIntent?.getBooleanExtra("lindo.brand_preview", false) == true) {
                        LinDoMascotGallery(
                            onClose = closePreview,
                            onThemeChanged = updateSystemBars,
                            systemAnimationsEnabled = systemAnimationsEnabled
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize()) {
                            LinDoApp(
                                onThemeChanged = updateSystemBars,
                                systemAnimationsEnabled = systemAnimationsEnabled,
                                appIcon = appIcon,
                                onApplyAppIcon = { selected ->
                                    iconManager.apply(appIcon, selected).also { applied ->
                                        if (applied) {
                                            appIcon = selected
                                            AppAppearance.iconAppearance = selected.background.appearanceMode
                                            AppAppearance.onPersist?.invoke()
                                            android.widget.Toast.makeText(
                                                this@MainActivity,
                                                LinDoMessagesCopy.SWITCH_ICON_APPLIED.text,
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                imageCacheDir = java.io.File(cacheDir, "lindo_image_cache"),
                                onUnreadStateChanged = { unreadCount, _ ->
                                    runCatching {
                                        if (UserApiKeyAuthManager.isAuthorized()) {
                                            prefs.edit().putInt("unread_notifications", unreadCount.coerceAtLeast(0)).apply()
                                        }
                                    }
                                },
                                onMessageBadgeChanged = { totalBadge, _ ->
                                    if (totalBadge <= 0) {
                                        AndroidLocalNotificationBridge.clearAllDelivered(applicationContext)
                                    }
                                },
                                addPlatformImageDecoders = {
                                    if (android.os.Build.VERSION.SDK_INT >= 28) add(coil3.gif.AnimatedImageDecoder.Factory())
                                    else add(coil3.gif.GifDecoder.Factory())
                                }
                            )
                            AndroidBridgeWebModalOverlay(
                                host = androidLindoWebViewHost,
                                isDarkTheme = isCurrentThemeDark(),
                                onAttachWebView = { container -> attachApiWebViewToModalContainer(container) },
                                onParkWebView = { parkApiWebViewInTinyHost() },
                                onReloadWebView = {
                                    apiWebView?.let { wv ->
                                        val liveUrl = wv.url.orEmpty()
                                        if (AndroidLindoWebViewHost.isLiveReloadableLinuxDoUrl(liveUrl)) {
                                            androidLindoWebViewHost.notePageStarted(liveUrl)
                                            wv.reload()
                                        } else {
                                            val fallback = if (androidLindoWebViewHost.bridgeModalLoginMode) {
                                                "https://linux.do/login"
                                            } else {
                                                "https://linux.do/challenge"
                                            }
                                            val target = androidLindoWebViewHost.modalUrl
                                                .takeIf { AndroidLindoWebViewHost.isLiveReloadableLinuxDoUrl(it) }
                                                ?: fallback
                                            androidLindoWebViewHost.notePageStarted(target)
                                            wv.loadUrl(target)
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        // Explicit debug-only, app-private import. Never put session values in Intent extras or logs.
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 &&
            intent.getBooleanExtra("lindo.import_cookies", false)) {
            activityScope.launch {
                BrowserEnvironmentReset.awaitStartupCookies()
                importPrivateDebugCookies()
            }
        }

        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 &&
            intent.getBooleanExtra("lindo.self_test", false)) {
            activityScope.launch {
                val reportFile = java.io.File(filesDir, "network-self-test.log")
                fun logLine(msg: String) {
                    runCatching {
                        reportFile.appendText("[${System.currentTimeMillis()}] $msg\n")
                    }
                }
                runCatching { reportFile.writeText("") }
                withContext(Dispatchers.Main) {
                    apiWebView?.onResume()
                    apiWebView?.resumeTimers()
                }
                val startCookies = withContext(Dispatchers.Main) {
                    runCatching { MainActivity.currentWebViewCookieManager().getCookie("https://linux.do").orEmpty() }.getOrDefault("")
                }
                logLine("START has_cf_clearance=${startCookies.contains("cf_clearance=")} cookie_len=${startCookies.length}")
                val topics = runCatching {
                    withContext(Dispatchers.IO) {
                        LinuxDoRepository.fetchTopics(
                            path = "/latest.json?no_definitions=true",
                            categoryId = null,
                            page = 0
                        )
                    }
                }.getOrElse { e ->
                    logLine("ERROR fetchTopics: ${e::class.simpleName}: ${e.message}")
                    emptyList()
                }
                val endCookies = withContext(Dispatchers.Main) {
                    runCatching { MainActivity.currentWebViewCookieManager().getCookie("https://linux.do").orEmpty() }.getOrDefault("")
                }
                logLine("RESULT topics_count=${topics.size} has_cf_clearance=${endCookies.contains("cf_clearance=")}")
                topics.take(3).forEachIndexed { idx, t ->
                    logLine("TOPIC[$idx] id=${t.id} title=${t.title} posts=${t.postsCount}")
                }
                if (topics.isNotEmpty()) {
                    val page1 = runCatching {
                        withContext(Dispatchers.IO) {
                            LinuxDoRepository.fetchTopics(
                                path = "/latest.json?no_definitions=true",
                                categoryId = null,
                                page = 1
                            )
                        }
                    }.getOrDefault(emptyList())
                    logLine("PAGE1 topics_count=${page1.size}")
                    val detail = runCatching {
                        withContext(Dispatchers.IO) {
                            LinuxDoRepository.fetchTopicDetail(topics.first().id, topics.first())
                        }
                    }.getOrNull()
                    logLine("DETAIL id=${detail?.id} posts=${detail?.posts?.size ?: 0}")
                }
            }
        }

        // 将常驻同源 apiWebView 挂载在 1x1 零透明度无交互容器内：
        // 1. 保持 isAttachedToWindow == true 且 windowVisibility == VISIBLE，防止后台切回或锁屏唤醒后 Blink 调度器/Promise 被系统冻结；
        // 2. 1x1 极微尺寸 + alpha=0f 绝不命中各家国产 ROM 对「全屏可见 WebView」的 60Hz 降频规则，保障主界面满血 120Hz/144Hz。
        window.decorView.post {
            requestHighRefreshRateDisplay()
            runCatching {
                apiWebView?.let { attachApiWebViewInTinyHost(it) }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        applyPhonePortraitOrientationPolicy(newConfig)
        window.decorView.post {
            requestHighRefreshRateDisplay()
            runCatching {
                apiWebView?.onResume()
                apiWebView?.resumeTimers()
                parkedLoginWebView?.onResume()
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            requestHighRefreshRateDisplay()
        }
    }

    /**
     * 主动向系统 WindowManager 申请当前物理分辨率下的最高刷新率档位（自适应 60 / 90 / 120 / 144 / 165Hz 高刷屏，含双折叠内外屏切换）
     */
    private fun requestHighRefreshRateDisplay() {
        runCatching {
            @Suppress("DEPRECATION")
            val activeDisplay = if (android.os.Build.VERSION.SDK_INT >= 30) {
                display ?: windowManager.defaultDisplay
            } else {
                windowManager.defaultDisplay
            } ?: return
            val modes = activeDisplay.supportedModes
            if (modes.isNullOrEmpty()) return
            val currentMode = activeDisplay.mode
            val sameResModes = modes.filter {
                it.physicalWidth == currentMode.physicalWidth &&
                    it.physicalHeight == currentMode.physicalHeight
            }
            val bestMode = (sameResModes.ifEmpty { modes.toList() })
                .maxByOrNull { it.refreshRate } ?: return
            val lp = window.attributes
            if (lp.preferredDisplayModeId != bestMode.modeId ||
                lp.preferredRefreshRate != bestMode.refreshRate
            ) {
                lp.preferredDisplayModeId = bestMode.modeId
                lp.preferredRefreshRate = bestMode.refreshRate
                window.attributes = lp
            }
            if (android.os.Build.VERSION.SDK_INT >= 35) {
                window.frameRateBoostOnTouchEnabled = true
            }
        }
    }

    private fun attachApiWebViewToModalContainer(container: android.widget.FrameLayout) {
        if (isFinishing || isDestroyed) return
        val wv = apiWebView ?: return
        val dark = isCurrentThemeDark()
        // Keep dark background surface to avoid white flash, but ALWAYS disable Chromium
        // algorithmic darkening / FORCE_DARK_ON on the verification/login bridge WebView:
        // Cloudflare Turnstile natively supports dark mode, whereas algorithmic darkening
        // inverts Turnstile's nested iframe/SVG/checkbox layers into white dots/squares.
        applyModalWebViewTheme(wv, if (dark) 0xFF141518.toInt() else 0xFFFAFAFB.toInt(), false)
        // Pin textZoom to 100% on the verification/login WebView so system fontScale (e.g. 1.15x)
        // never overflows or clips Cloudflare Turnstile's fixed-dimension widget iframe.
        runCatching { wv.settings.textZoom = 100 }
        if (wv.parent !== container) {
            (wv.parent as? ViewGroup)?.removeView(wv)
            container.removeAllViews()
            wv.alpha = 1f
            wv.isFocusable = true
            wv.isFocusableInTouchMode = true
            container.addView(
                wv,
                android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            wv.onResume()
            wv.resumeTimers()
        }
        androidLindoWebViewHost.noteModalWebViewAttached()
    }

    private val deferredRouteRecycleAfterModal = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun parkApiWebViewInTinyHost() {
        val wv = apiWebView ?: return
        runCatching {
            applyModalWebViewTheme(wv, android.graphics.Color.TRANSPARENT, false)
            wv.clearFocus()
            wv.isFocusable = false
            wv.isFocusableInTouchMode = false
            androidx.core.view.WindowInsetsControllerCompat(window, wv)
                .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        }
        attachApiWebViewInTinyHost(wv, force = true)
        if (!androidLindoWebViewHost.bridgeModalVisible &&
            !androidLindoWebViewHost.modalVisible &&
            deferredRouteRecycleAfterModal.compareAndSet(true, false)
        ) {
            armPendingTransportRecycle("deferred_post_modal_route_change")
            dispatchNetworkRestoreRecycle(coalesceDelayMs = 300L)
        }
    }

    internal fun attachApiWebViewInTinyHost(wv: WebView, force: Boolean = false) {
        if (wv !== apiWebView) return
        if (isFinishing || isDestroyed) return
        if (!force && androidLindoWebViewHost.bridgeModalVisible) return
        val decorGroup = window?.decorView as? ViewGroup ?: return
        val dm = resources.displayMetrics
        val viewportW = dm.widthPixels.coerceAtLeast(360)
        val viewportH = dm.heightPixels.coerceAtLeast(640)
        val host = apiWebViewHost?.takeIf { it.parent === decorGroup } ?: object : android.widget.FrameLayout(this) {
            override fun dispatchTouchEvent(ev: android.view.MotionEvent?): Boolean = false
        }.apply {
            // 与 ensureSilentVerifyHost 对齐使用 0.01f（避免 Android HWUI 对 alpha = 0f 执行剔除节流导致 FingerprintJS/定时器异常）
            alpha = 0.01f
            clipChildren = true
            clipToPadding = true
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            layoutParams = ViewGroup.LayoutParams(1, 1)
            decorGroup.addView(this)
            apiWebViewHost = this
        }
        if (wv.parent !== host) {
            (wv.parent as? ViewGroup)?.removeView(wv)
            host.removeAllViews()
            wv.isFocusable = false
            wv.isFocusableInTouchMode = false
            host.addView(wv, android.widget.FrameLayout.LayoutParams(viewportW, viewportH))
        }
    }

    private suspend fun recoverFetchTimeoutIfNeeded() {
        if (fetchFailures.shouldRotateProfile(android.os.SystemClock.elapsedRealtime())) {
            rebuildApiWebView("fetch_timeout", force = true, expectedGeneration = apiWebViewGeneration)
        }
    }

    internal suspend fun rebuildApiWebView(
        reason: String,
        force: Boolean = false,
        expectedGeneration: Long? = null
    ): Boolean {
        if (isFinishing || isDestroyed) return false
        return rebuildApiWebViewMutex.withLock {
            if (isFinishing || isDestroyed) return@withLock false
            if (androidLindoWebViewHost.isRegistered() &&
                apiWebView != null &&
                reason != "renderer_gone" &&
                reason != "account_changed" &&
                reason != "rust_eval_wedged"
            ) {
                // C1/C3/M4: Never tear down & destroy the single shared apiWebView from background
                // route/resume recycle callbacks. When modal or Rust nav/eval is active, keep
                // `pendingTransportRecycleOnNextUse` armed and defer; when idle outside modal,
                // recover in-place to lightweight synthetic `/__lindo_bridge__` (healing chrome-error://
                // and releasing heavy SPA V8 heap).
                if (androidLindoWebViewHost.isBridgeBusyOrModalVisible()) {
                    return@withLock false
                }
                val recoveredInPlace = apiWebViewNavMutex.withLock {
                    val wv = apiWebView ?: return@withLock false
                    if (androidLindoWebViewHost.isBridgeBusyOrModalVisible() ||
                        pendingHttpCallbacks.isNotEmpty() ||
                        apiWebViewNavBarrier != null
                    ) {
                        return@withLock false
                    }
                    val needSyntheticReset = !apiWebViewOriginHealthy ||
                        force ||
                        pendingTransportRecycleOnNextUse ||
                        wv.url.isNullOrBlank() ||
                        !wv.url.orEmpty().endsWith("/__lindo_bridge__", ignoreCase = true)
                    if (needSyntheticReset) {
                        val commitSig = CompletableDeferred<Boolean>()
                        withContext(Dispatchers.Main) {
                            apiWebViewCommitSignal = commitSig
                            apiWebViewOriginHealthy = false
                            loadBridgeOriginDocument(wv)
                        }
                        val ok = withTimeoutOrNull(800L) { commitSig.await() } == true || apiWebViewOriginHealthy
                        if (ok) {
                            pendingTransportRecycleOnNextUse = false
                            lastApiWebViewRouteSignature = currentApiWebViewRouteSignature()
                            lastApiWebViewRebuildAtMs = System.currentTimeMillis()
                        }
                        ok
                    } else {
                        pendingTransportRecycleOnNextUse = false
                        lastApiWebViewRouteSignature = currentApiWebViewRouteSignature()
                        true
                    }
                }
                return@withLock recoveredInPlace
            }
            if (reason == "rust_eval_wedged" && androidLindoWebViewHost.isBridgeModalVisible()) {
                return@withLock true
            }
            if (expectedGeneration != null &&
                !pendingTransportRecycleOnNextUse &&
                apiWebView != null &&
                apiWebViewReady.isCompleted &&
                apiWebViewOriginHealthy &&
                apiWebViewGeneration != expectedGeneration
            ) {
                return@withLock true
            }
            val now = System.currentTimeMillis()
            val routeSigNow = currentApiWebViewRouteSignature()
            val hasReadyHealthy = apiWebView != null && apiWebViewReady.isCompleted && apiWebViewOriginHealthy
            if (do_.linux.lindo.core.network.ApiWebViewRecyclePolicy.shouldSkipRedundantNetworkRecycle(
                    reason = reason,
                    hasReadyHealthyWebView = hasReadyHealthy,
                    currentRouteSignature = routeSigNow,
                    lastBuiltRouteSignature = lastApiWebViewRouteSignature,
                    lastRebuildAtMs = lastApiWebViewRebuildAtMs,
                    nowMs = now
                )
            ) {
                pendingTransportRecycleOnNextUse = false
                return@withLock true
            }
            if (!force && apiWebView != null && apiWebViewReady.isCompleted && now - lastApiWebViewRebuildAtMs < 2_500L) {
                return@withLock true
            }
            val rebuilt = withContext(Dispatchers.Main) {
                val elapsed = android.os.SystemClock.elapsedRealtime()
                if (reason == "fetch_timeout") {
                    if (expectedGeneration != apiWebViewGeneration || failureAccount != UserApiKeyAuthManager.sessionGeneration ||
                        !fetchFailures.shouldRotateProfile(elapsed) || pendingTransportRecycleOnNextUse
                    ) return@withContext false
                    val defer = when {
                        !UserPresenceService.isForeground -> "background"
                        NetworkRecoveryPolicy.androidVerifying || NetworkRecoveryPolicy.androidSigningIn ||
                            SavedAccounts.busy || apiWebViewNavBarrier != null -> "session"
                        LinuxDoRepository.hasActiveServerRateLimitWait() || LinuxDoRepository.isRateLimitedNow() ||
                            LinuxDoRepository.isBackgroundChallengeCooldownActive() -> "cooldown"
                        pendingHttpCallbacks.isNotEmpty() || pendingBinaryCallbacks.isNotEmpty() -> "in_flight"
                        else -> null
                    }
                    if (defer != null) {
                        LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "TransportRecovery",
                            "deferred=$defer gen=$apiWebViewGeneration pendingHttp=${pendingHttpCallbacks.size}")
                        return@withContext false
                    }
                    // Keep the current profile and cookies. Never replay the failed request.
                    fetchFailures.markProfileRotated(elapsed)
                }
                recoveryStartedMs = elapsed
                lastApiWebViewRebuildAtMs = now
                lastApiWebViewRouteSignature = routeSigNow
                pendingTransportRecycleOnNextUse = false
                val pendingHttpCount = pendingHttpCallbacks.size
                android.util.Log.i("LinDoNetwork", "Rebuilding persistent API WebView ($reason)")
                LinDoDiagnosticLogger.warn(
                    DiagnosticCategory.NETWORK,
                    "WebViewBridge",
                    "Rebuild apiWebView (reason=$reason, gen=$apiWebViewGeneration, abortedHttp=$pendingHttpCount, proxyOverride=${do_.linux.lindo.ech.EchGatewayManager.proxyOverrideDiagnosticTag()}, net=${activeTransportSignature.ifBlank { "none" }})"
                )
                runCatching {
                    val cm = MainActivity.currentWebViewCookieManager()
                    // M2: Offload Chromium CookieManager flush + Binder/SQLite read from UI Main thread.
                    postOnCookieIo {
                        runCatching { cm.flush() }
                        val cookies = runCatching { cm.getCookie("https://linux.do").orEmpty() }.getOrDefault("")
                        if (cookies.isNotBlank()) {
                            CookieSentinel.syncFromAuthoritativeBrowserCookieString(
                                cookies,
                                allowAuthCookies = UserApiKeyAuthManager.isAuthorized() &&
                                    !NetworkRecoveryPolicy.androidSigningIn &&
                                    !SavedAccounts.busy
                            )
                        }
                    }
                }
                val old = apiWebView
                apiWebView = null
                // 用非级联中止哨兵唤醒挂起回调而非 cancel() 或 0，确保外层 executeHttp 安静在已重建实例上自愈重试且不触发二次连环重建
                pendingHttpCallbacks.values.forEach { it.complete(REBUILD_ABORTED_STATUS to REBUILD_ABORTED_BODY) }
                pendingHttpCallbacks.clear()
                pendingHttpMeta.clear()
                pendingBinaryCallbacks.values.forEach { it.complete(Triple(REBUILD_ABORTED_STATUS, "", "")) }
                pendingBinaryCallbacks.clear()
                androidLindoWebViewHost.failAllPendingEvals("apiWebView rebuilt ($reason)")
                if (old != null) {
                    runCatching { releaseNativeWebView(old) }
                }
                apiWebViewReady = CompletableDeferred()
                initPersistentApiWebView()
                androidLindoWebViewHost.notifyApiWebViewRebuilt()
                true
            }
            if (!rebuilt) return@withLock false
            withTimeoutOrNull(8_000L) { apiWebViewReady.await() } == true
        }
    }

    internal suspend fun ensureHealthyApiWebView(forceCheck: Boolean = false) {
        if (isFinishing || isDestroyed) return
        apiWebViewNavBarrier?.let {
            it.await()
            return
        }
        recoverFetchTimeoutIfNeeded()
        if (apiWebView != null && !pendingTransportRecycleOnNextUse && !apiWebViewReady.isCompleted) {
            withTimeoutOrNull(8_000L) { apiWebViewReady.await() }
        }
        val observedGen = apiWebViewGeneration
        val current = apiWebView
        if (current == null || pendingTransportRecycleOnNextUse || !apiWebViewOriginHealthy) {
            val forceRecycle = pendingTransportRecycleOnNextUse || !apiWebViewOriginHealthy
            if (pendingTransportRecycleOnNextUse) {
                do_.linux.lindo.ech.EchGatewayManager.awaitReconcileAndProxyReady()
            }
            rebuildApiWebView(
                reason = when {
                    current == null -> "missing_webview"
                    pendingTransportRecycleOnNextUse -> pendingTransportRecycleReason
                    else -> "unhealthy_origin_doc"
                },
                force = forceRecycle,
                expectedGeneration = observedGen
            )
            return
        }
        withContext(Dispatchers.Main) {
            runCatching {
                attachApiWebViewInTinyHost(current)
                if (UserPresenceService.isForeground) {
                    current.onResume()
                    current.resumeTimers()
                }
            }
        }
        if (!forceCheck) return
        val pingDeferred = CompletableDeferred<Boolean>()
        withContext(Dispatchers.Main) {
            runCatching {
                val live = apiWebView
                if (live == null) {
                    pingDeferred.complete(false)
                } else {
                    live.evaluateJavascript(
                        "(function(){return (window.location && window.location.origin === 'https://linux.do' && window.location.protocol === 'https:') ? 'ok' : 'bad';})();"
                    ) { res ->
                        pingDeferred.complete(decodeJsStringResult(res) == "ok")
                    }
                }
            }.onFailure {
                pingDeferred.complete(false)
            }
        }
        val alive = withTimeoutOrNull(1_200L) { pingDeferred.await() } == true
        if (!alive) {
            rebuildApiWebView(reason = "js_origin_liveness_failed", force = false, expectedGeneration = observedGen)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    internal fun initPersistentApiWebView() {
        if (apiWebView != null) return
        runCatching {
            val wv = createSafeWebView(this, tag = "WebViewBridge").value
                ?: error("Android WebView provider unavailable")
            bindWebViewToActiveProfile(wv)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                runCatching {
                    wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
                }
            }
            // 保留 Chromium Android WebView 原生 User-Agent，确保 User-Agent 与 Chromium 原生发送的
            // Sec-CH-UA ("Android WebView") 100% 自洽，避免 UA 与 Client Hints 品牌冲突；
            // 仅在三方 Google OAuth (accounts.google.com) 导航时按 host 临时切换并在回到主站后立即恢复。
            val nativeWebViewUa = wv.settings.userAgentString.orEmpty().trim()
            UserApiKeyAuthManager.customUserAgent = nativeWebViewUa
            UserApiKeyAuthManager.androidWebViewClientHintsBrand = null
            wv.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                runCatching { databaseEnabled = true }
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                javaScriptCanOpenWindowsAutomatically = true
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                textZoom = 100
                applyRequestedWithHeaderPolicy(this)
            }
            val cm = currentWebViewCookieManager()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(wv, true)

            apiWebViewBootstrapChallenged = false
            apiWebViewOriginHealthy = false
            apiMainDocumentCommitted = false
            // 仅在文档完成提交且 V8 已确认处于 https://linux.do 同源上下文后才清空挑战 DOM；
            // 严禁在 onPageCommitVisible / 加载中途调用 live.stopLoading() 或 window.stop()，
            // 否则 Chromium NavigationController 会中止初始导航并将 window.location 回退到 about:blank！
            fun neutralizeBootstrapChallengePage(target: WebView?) {
                val live = target ?: return
                live.evaluateJavascript(
                    """
                    (function() {
                        try {
                            if (!window.location || window.location.origin !== 'https://linux.do' || window.location.protocol !== 'https:') {
                                return 'not_ready';
                            }
                            if (document && document.documentElement) {
                                document.documentElement.innerHTML = '<head><title>LinDo Bridge</title></head><body></body>';
                            }
                        } catch (_) {}
                        window.__lindoCsrf = null;
                        window.__lindoCsrfPromise = null;
                        window.__lindoIgnoreDomCsrf = true;
                        return 'ok';
                    })();
                    """.trimIndent(),
                    null
                )
                live.evaluateJavascript(installBinaryBridgeHelperJs, null)
            }
            fun confirmCommittedLinuxDoOrigin(
                target: WebView?,
                neutralizeChallengeDom: Boolean,
                onOriginVerified: ((Long) -> Unit)? = null
            ) {
                val live = target ?: return
                if (live !== apiWebView) return
                // Never evaluate into `pageWorld`, inject `window.__lindoFetchBinary`, or mark
                // `apiWebViewOriginHealthy = true` while `apiWebView` is on a Cloudflare Turnstile
                // challenge or login/OTP document (`/challenge`, `/login`, `/session/otp`).
                if (MainActivity.isChallengeOrAuthDocumentUrl(live.url)) {
                    apiWebViewOriginHealthy = false
                    return
                }
                val capturedNavEpoch = androidLindoWebViewHost.currentNavEpoch()
                live.evaluateJavascript(
                    """(function(){if(!window.location||window.location.origin!=='https://linux.do'||window.location.protocol!=='https:')return 'bad';var p=(window.location.pathname||'').toLowerCase();if(p.indexOf('/challenge')===0||p.indexOf('/login')===0||p.indexOf('/session/otp')===0)return 'skip';return 'ok';})();"""
                ) { raw ->
                    if (live !== apiWebView || androidLindoWebViewHost.currentNavEpoch() != capturedNavEpoch) {
                        return@evaluateJavascript
                    }
                    val verdict = decodeJsStringResult(raw)
                    if (verdict == "skip" || MainActivity.isChallengeOrAuthDocumentUrl(live.url)) {
                        apiWebViewOriginHealthy = false
                        return@evaluateJavascript
                    }
                    if (verdict != "ok") return@evaluateJavascript
                    val becameCommitted = !apiMainDocumentCommitted || !apiWebViewOriginHealthy
                    apiMainDocumentCommitted = true
                    apiWebViewOriginHealthy = true
                    if (becameCommitted) {
                        apiWebViewDocEpoch.incrementAndGet()
                    }
                    if (apiWebViewBootstrapChallenged && neutralizeChallengeDom) {
                        neutralizeBootstrapChallengePage(live)
                    } else {
                        live.evaluateJavascript(installBinaryBridgeHelperJs, null)
                    }
                    onOriginVerified?.invoke(capturedNavEpoch)
                    if (restoreNavigationStarted) apiWebViewCommitSignal?.complete(true)
                    if (!apiWebViewReady.isCompleted) {
                        apiWebViewReady.complete(true)
                    }
                }
            }
            fun probeBridgeManagedChallengeOrForum(
                target: WebView?,
                pageUrl: String?,
                expectedNavEpoch: Long,
                retryIndex: Int = 0
            ) {
                val live = target ?: return
                if (isDestroyed || live !== apiWebView || androidLindoWebViewHost.currentNavEpoch() != expectedNavEpoch) {
                    return
                }
                live.evaluateJavascript(
                    """
                    (function() {
                        try {
                            if (!window.location || window.location.origin !== 'https://linux.do') return 'bad_origin';
                            var hasForumShell = !!document.querySelector('#data-preloaded, header.d-header');
                            if (hasForumShell) return 'ok';
                            var turnstileEl = document.querySelector('.cf-turnstile,iframe[src*="challenges.cloudflare.com"]');
                            var hasVisibleTurnstile = false;
                            if (turnstileEl) {
                                var rect = turnstileEl.getBoundingClientRect ? turnstileEl.getBoundingClientRect() : null;
                                var cs = window.getComputedStyle ? window.getComputedStyle(turnstileEl) : null;
                                var visible = !cs || (cs.display !== 'none' && cs.visibility !== 'hidden' && cs.opacity !== '0');
                                hasVisibleTurnstile = visible && (!rect || (rect.width > 2 && rect.height > 2));
                            }
                            var isChl = hasVisibleTurnstile || !!document.querySelector('#challenge-running,#challenge-stage,#challenge-form') ||
                                /^(Just a moment|请稍候|Attention Required|Security Check)/i.test((document.title || '').trim());
                            if (isChl) return hasVisibleTurnstile ? 'interactive' : 'challenge';
                        } catch (_) {
                            return 'bad_origin';
                        }
                        return 'ok';
                    })();
                    """.trimIndent()
                ) { probeRaw ->
                    if (isDestroyed || live !== apiWebView || androidLindoWebViewHost.currentNavEpoch() != expectedNavEpoch) {
                        return@evaluateJavascript
                    }
                    when (decodeJsStringResult(probeRaw)) {
                        "interactive" -> androidLindoWebViewHost.noteModalChallengeDetected(interactive = true)
                        "challenge" -> {
                            androidLindoWebViewHost.noteModalChallengeDetected(interactive = false)
                            if (retryIndex < 4 && !androidLindoWebViewHost.bridgeModalVisible) {
                                val delayMs = when (retryIndex) {
                                    0 -> 600L
                                    1 -> 1_100L
                                    2 -> 1_700L
                                    else -> 2_300L
                                }
                                live.postDelayed({
                                    if (!isDestroyed &&
                                        live === apiWebView &&
                                        androidLindoWebViewHost.currentNavEpoch() == expectedNavEpoch &&
                                        androidLindoWebViewHost.mainFrameChallenge &&
                                        !androidLindoWebViewHost.interactiveRequired &&
                                        !androidLindoWebViewHost.bridgeModalVisible
                                    ) {
                                        probeBridgeManagedChallengeOrForum(live, pageUrl, expectedNavEpoch, retryIndex + 1)
                                    }
                                }, delayMs)
                            }
                        }
                        "ok" -> {
                            val resolvedUrl = live.url ?: pageUrl
                            if (!MainActivity.isChallengeOrAuthDocumentUrl(resolvedUrl)) {
                                androidLindoWebViewHost.noteOriginProbeClean(resolvedUrl)
                            }
                        }
                    }
                }
            }
            val nextWebViewGeneration = apiWebViewGeneration + 1L
            wv.addJavascriptInterface(LinDoJsBridge(nextWebViewGeneration), "LinDoJsBridge")
            wv.addJavascriptInterface(androidLindoWebViewHost.evalJsBridge, "LinDoCoreEval")
            wv.webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onPermissionRequest(request: android.webkit.PermissionRequest?) {
                    runCatching { request?.deny() }
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: android.webkit.ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    if (filePathCallback == null) return false
                    return launchWebFileChooser(filePathCallback, fileChooserParams)
                }
            }
            wv.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val targetUri = request?.url ?: return false
                    val fullUrl = targetUri.toString()
                    val allowed = runCatching {
                        AndroidVerificationEnginePolicy.shouldAllowModalNavigation(
                            isForMainFrame = request.isForMainFrame,
                            scheme = targetUri.scheme,
                            fullUrl = fullUrl
                        )
                    }.getOrDefault(false)
                    if (allowed) {
                        if (request.isForMainFrame && view != null && nativeWebViewUa.isNotBlank()) {
                            val desiredUa = resolveAndroidWebViewUserAgentForHost(nativeWebViewUa, targetUri.host)
                            if (desiredUa.isNotBlank() && view.settings.userAgentString != desiredUa) {
                                runCatching { view.settings.userAgentString = desiredUa }
                            }
                        }
                        return false
                    }
                    if (request.isForMainFrame &&
                        androidLindoWebViewHost.bridgeModalVisible &&
                        (targetUri.scheme.equals("https", ignoreCase = true) || targetUri.scheme.equals("http", ignoreCase = true))
                    ) {
                        runOnUiThread { launchExternalBrowserUrl(fullUrl) }
                    }
                    return true
                }
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): android.webkit.WebResourceResponse? {
                    if (request != null &&
                        request.isForMainFrame &&
                        request.url?.scheme.equals("https", ignoreCase = true) &&
                        request.url?.host.equals("linux.do", ignoreCase = true) &&
                        request.url?.path == BRIDGE_BOOTSTRAP_PATH
                    ) {
                        return createSyntheticBridgeOriginResponse()
                    }
                    if (request != null) {
                        MainActivity.webViewTestInterceptor?.intercept(MainActivity.WebViewHostRole.API_BRIDGE, request)?.let { return it }
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (view != null && view !== apiWebView) return
                    if (view != null && nativeWebViewUa.isNotBlank()) {
                        val pageHost = runCatching { Uri.parse(url.orEmpty()).host }.getOrNull()
                        val desiredUa = resolveAndroidWebViewUserAgentForHost(nativeWebViewUa, pageHost)
                        if (desiredUa.isNotBlank() && view.settings.userAgentString != desiredUa) {
                            runCatching { view.settings.userAgentString = desiredUa }
                        }
                    }
                    val preservedPreStart = androidLindoWebViewHost.notePageStarted(url)
                    if (apiWebViewCommitSignal != null && url?.startsWith(BRIDGE_BOOTSTRAP_URL, ignoreCase = true) == true) {
                        restoreNavigationStarted = true
                    }
                    apiMainDocumentFailed = false
                    apiMainDocumentCommitted = false
                    apiWebViewOriginHealthy = false
                    apiWebViewBootstrapChallenged = preservedPreStart && androidLindoWebViewHost.mainFrameChallenge
                    val nextEpoch = apiWebViewDocEpoch.incrementAndGet()
                    // 捕获非预期主文档跳转，立即结算旧 docEpoch 挂起请求，杜绝 V8 上下文销毁后盲等 19s/28.5s
                    if (pendingHttpMeta.isNotEmpty()) {
                        val staleIds = pendingHttpMeta.entries
                            .filter { it.value.docEpoch in 1L until nextEpoch }
                            .map { it.key }
                        for (staleId in staleIds) {
                            val meta = pendingHttpMeta.remove(staleId)
                            val cb = pendingHttpCallbacks.remove(staleId) ?: continue
                            if (meta?.isRead == true) {
                                cb.complete(REBUILD_ABORTED_STATUS to REBUILD_ABORTED_BODY)
                            } else {
                                cb.complete(0 to "[BRIDGE_DIAG:doc_nav_aborted] oldEpoch=${meta?.docEpoch ?: 0L} newEpoch=$nextEpoch")
                            }
                        }
                    }
                    if (pendingBinaryCallbacks.isNotEmpty()) {
                        val binIds = pendingBinaryCallbacks.keys.toList()
                        for (binId in binIds) {
                            pendingBinaryCallbacks.remove(binId)?.complete(Triple(REBUILD_ABORTED_STATUS, "", ""))
                        }
                    }
                }

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                    super.onPageCommitVisible(view, url)
                    if (view != null && view !== apiWebView) return
                    if (do_.linux.lindo.core.network.AndroidWebViewBridgeContract.isValidLinuxDoDocumentUrl(url)) {
                        if (!apiWebViewBootstrapChallenged) {
                            androidLindoWebViewHost.notePageCommitVisible(url)
                        }
                        val bridgeManaged = androidLindoWebViewHost.isRegistered()
                        if (!bridgeManaged ||
                            AndroidLindoWebViewHost.shouldRunBridgeDocumentJsProbes(
                                url = url,
                                mainFrameChallenge = androidLindoWebViewHost.mainFrameChallenge
                            )
                        ) {
                            confirmCommittedLinuxDoOrigin(view, neutralizeChallengeDom = false)
                        }
                    }
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: android.webkit.WebResourceResponse?
                ) {
                    super.onReceivedHttpError(view, request, errorResponse)
                    if (view != null && view !== apiWebView) return
                    if (request?.isForMainFrame == true &&
                        request.url?.host.equals("linux.do", ignoreCase = true)
                    ) {
                        val status = errorResponse?.statusCode ?: 0
                        apiMainDocumentFailed = status >= 400
                        val cfHdr = errorResponse?.responseHeaders?.entries?.firstOrNull {
                            it.key.equals("cf-mitigated", ignoreCase = true)
                        }?.value.orEmpty()
                        val isCfChallenge = status in setOf(403, 429, 503) && cfHdr.equals("challenge", ignoreCase = true)
                        androidLindoWebViewHost.noteMainFrameNavigation(request.url.toString(), status, isCfChallenge)
                        if (isCfChallenge) {
                            apiWebViewBootstrapChallenged = true
                        }
                        if (apiMainDocumentCommitted &&
                            do_.linux.lindo.core.network.AndroidWebViewBridgeContract.isValidLinuxDoDocumentUrl(view?.url)
                        ) {
                            confirmCommittedLinuxDoOrigin(view, neutralizeChallengeDom = false)
                        }
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: android.webkit.WebResourceError?
                ) {
                    super.onReceivedError(view, request, error)
                    if (view != null && view !== apiWebView) return
                    if (request?.isForMainFrame == true &&
                        request.url?.host.equals("linux.do", ignoreCase = true)
                    ) {
                        val normPath = LinDoDiagnosticLogger.normalizePathForTelemetry(request.url.toString())
                        LinDoDiagnosticLogger.warn(
                            DiagnosticCategory.NETWORK,
                            "WebViewBridge",
                            "apiWebView main-frame load error (code=${error?.errorCode ?: 0}, desc=${error?.description?.toString()?.take(120).orEmpty()}, path=$normPath, gen=$apiWebViewGeneration)"
                        )
                        // 主框架网络错误会落入 chrome-error://chromewebdata/（origin === "null"）：
                        // 严禁将其标为 true 放行，否则后续所有同源 fetch() 将以 3~8ms TypeError: Failed to fetch 连续报错！
                        apiMainDocumentFailed = true
                        apiWebViewOriginHealthy = false
                        androidLindoWebViewHost.noteNavigationError(
                            request.url.toString(),
                            error?.description?.toString().orEmpty()
                        )
                        apiWebViewCommitSignal?.complete(false)
                        if (!apiWebViewReady.isCompleted) {
                            apiWebViewReady.complete(false)
                        }
                    }
                }

                override fun onReceivedSslError(
                    view: WebView?,
                    handler: android.webkit.SslErrorHandler?,
                    error: android.net.http.SslError?
                ) {
                    val host = error?.url?.let { runCatching { Uri.parse(it).host }.getOrNull() }
                    if (do_.linux.lindo.ech.EchGatewayManager.verifyWebViewSslError(error, host)) {
                        handler?.proceed()
                    } else {
                        val normPath = LinDoDiagnosticLogger.normalizePathForTelemetry(error?.url.orEmpty())
                        LinDoDiagnosticLogger.error(
                            DiagnosticCategory.NETWORK,
                            "WebViewBridge",
                            "apiWebView SSL error cancelled (primaryError=${error?.primaryError ?: -1}, path=$normPath, gen=$apiWebViewGeneration)"
                        )
                        handler?.cancel()
                    }
                }

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    if (apiWebView !== view) {
                        runCatching { releaseNativeWebView(view, rendererGone = true) }
                        return true
                    }
                    LinDoDiagnosticLogger.error(
                        DiagnosticCategory.SYSTEM,
                        "WebViewBridge",
                        "Persistent apiWebView renderer process gone (didCrash=${detail.didCrash()}, gen=$apiWebViewGeneration, pendingHttp=${pendingHttpCallbacks.size})"
                    )
                    apiWebView = null
                    apiWebViewOriginHealthy = false
                    val willRecover = !isFinishing && !isDestroyed && (UserPresenceService.isForeground || androidLindoWebViewHost.modalVisible)
                    androidLindoWebViewHost.noteRenderProcessGone(willAutoRecover = willRecover)
                    apiWebViewCommitSignal?.complete(false)
                    pendingHttpCallbacks.values.forEach { it.complete(REBUILD_ABORTED_STATUS to REBUILD_ABORTED_BODY) }
                    pendingHttpCallbacks.clear()
                    pendingHttpMeta.clear()
                    pendingBinaryCallbacks.values.forEach { it.complete(Triple(REBUILD_ABORTED_STATUS, "", "")) }
                    pendingBinaryCallbacks.clear()
                    releaseNativeWebView(view, rendererGone = true)
                    apiWebViewReady = CompletableDeferred()
                    activityScope.launch {
                        delay(200L)
                        if (apiWebView == null && !isFinishing && !isDestroyed && (UserPresenceService.isForeground || androidLindoWebViewHost.modalVisible)) {
                            initPersistentApiWebView()
                        } else if (apiWebView == null) {
                            // If the app moved to background during the 200ms delay while not in a
                            // visible modal, drop auto-recover state so `loading` never wedges true.
                            androidLindoWebViewHost.noteRenderProcessGone(willAutoRecover = false)
                        }
                    }
                    return true
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (view != null && view !== apiWebView) return
                    val validLinuxDoDoc = do_.linux.lindo.core.network.AndroidWebViewBridgeContract.isValidLinuxDoDocumentUrl(url)
                    androidLindoWebViewHost.notePageFinished(url, validLinuxDoDoc)
                    if (!validLinuxDoDoc) {
                        if (url?.startsWith("chrome-error://", ignoreCase = true) == true) {
                            apiWebViewOriginHealthy = false
                            apiWebViewCommitSignal?.complete(false)
                            if (!apiWebViewReady.isCompleted) {
                                apiWebViewReady.complete(false)
                            }
                        }
                        return
                    }
                    // M2: Offload Chromium CookieManager Binder/SQLite read from UI Main thread.
                    // Never promote an unverified `cf_clearance` minted during an active 403 challenge
                    // loop into `CfClearanceAuthority` (`cfHealthy=true`), or subsequent verify windows
                    // will skip pre-verify clearance hygiene.
                    if (AndroidLindoWebViewHost.shouldSyncBrowserCookiesOnPageFinished(
                            url = url,
                            mainFrameChallenge = androidLindoWebViewHost.mainFrameChallenge,
                            bootstrapChallenged = apiWebViewBootstrapChallenged
                        )
                    ) {
                        postOnCookieIo {
                            val cookies = runCatching { cm.getCookie("https://linux.do").orEmpty() }.getOrDefault("")
                            if (cookies.isNotBlank()) {
                                CookieSentinel.syncFromAuthoritativeBrowserCookieString(
                                    cookies,
                                    allowAuthCookies = UserApiKeyAuthManager.isAuthorized() &&
                                        !NetworkRecoveryPolicy.androidSigningIn &&
                                        !SavedAccounts.busy
                                )
                            }
                        }
                    }
                    val bridgeManaged = androidLindoWebViewHost.isRegistered()
                    if (bridgeManaged &&
                        !AndroidLindoWebViewHost.shouldRunBridgeDocumentJsProbes(
                            url = url,
                            mainFrameChallenge = androidLindoWebViewHost.mainFrameChallenge
                        )
                    ) {
                        // Keep Cloudflare challenge & auth documents completely untouched by host JS probes.
                        return
                    }
                    confirmCommittedLinuxDoOrigin(view, neutralizeChallengeDom = !bridgeManaged) { verifiedNavEpoch ->
                        if (bridgeManaged) {
                            probeBridgeManagedChallengeOrForum(view, url, verifiedNavEpoch, retryIndex = 0)
                            return@confirmCommittedLinuxDoOrigin
                        }
                        if (apiWebViewBootstrapChallenged) {
                            return@confirmCommittedLinuxDoOrigin
                        }
                        postOnCookieIo {
                            val cookies = runCatching { cm.getCookie("https://linux.do").orEmpty() }.getOrDefault("")
                            runOnUiThread {
                                if (isDestroyed || view !== apiWebView) return@runOnUiThread
                                val seeded = LinuxDoRepository.getCachedCsrfToken().orEmpty()
                                val ownerTag = csrfOwnerTag(cookies)
                                val allowDomCsrf = hasCookieNamed(cookies, "_t") || !UserApiKeyAuthManager.isAuthorized()
                                view?.evaluateJavascript(
                                    """
                                    (function() {
                                        try {
                                            var isChl = !!document.querySelector('#challenge-running,#challenge-stage,#challenge-form,.cf-turnstile,iframe[src*="challenges.cloudflare.com"]') ||
                                                /^(Just a moment|请稍候)/i.test(document.title || '');
                                            if (isChl) {
                                                try {
                                                    if (document && document.documentElement) {
                                                        document.documentElement.innerHTML = '<head><title>LinDo Bridge</title></head><body></body>';
                                                    }
                                                } catch (_) {}
                                                window.__lindoCsrf = null;
                                                window.__lindoCsrfPromise = null;
                                                window.__lindoIgnoreDomCsrf = true;
                                                if (window.LinDoJsBridge && window.LinDoJsBridge.onBootstrapChallengeDetected) {
                                                    window.LinDoJsBridge.onBootstrapChallengeDetected();
                                                }
                                                return 'challenge';
                                            }
                                            var sp = document.getElementById('d-splash');
                                            if (sp) sp.remove();
                                            if (window.MessageBus && typeof window.MessageBus.stop === 'function') window.MessageBus.stop();
                                            var owner = ${JSONObject.quote(ownerTag)};
                                            var ownerChanged = (window.__lindoCsrfCookieOwner !== owner);
                                            if (ownerChanged) {
                                                window.__lindoCsrf = null;
                                                window.__lindoCsrfPromise = null;
                                                window.__lindoCsrfCookieOwner = owner;
                                            }
                                            var m = document.querySelector('meta[name="csrf-token"]');
                                            var domCsrf = (m && m.content) ? m.content : '';
                                            var allowDom = $allowDomCsrf;
                                            var seeded = ${JSONObject.quote(seeded)};
                                            if (domCsrf && allowDom) {
                                                window.__lindoIgnoreDomCsrf = false;
                                                window.__lindoCsrf = domCsrf;
                                                if (window.LinDoJsBridge && window.LinDoJsBridge.onCsrfTokenUpdated) {
                                                    window.LinDoJsBridge.onCsrfTokenUpdated(domCsrf);
                                                }
                                            } else if (seeded && !window.__lindoCsrf && !ownerChanged) {
                                                window.__lindoCsrf = seeded;
                                            }
                                            return domCsrf ? 'ready' : 'no_csrf';
                                        } catch (_) {
                                            return 'err';
                                        }
                                    })();
                                    """.trimIndent(),
                                    null
                                )
                            }
                        }
                    }
                }
            }
            apiWebView = wv
            fetchFailures.noteHealthyResponse()
            apiWebViewGeneration = nextWebViewGeneration
            lastApiWebViewRouteSignature = currentApiWebViewRouteSignature()
            attachApiWebViewInTinyHost(wv)
            // M6: Notify Compose AndroidView to re-attach whenever `apiWebView` is (re)built
            // (including `onRenderProcessGone` recovery during an open verification modal).
            androidLindoWebViewHost.notifyApiWebViewRebuilt()
            val dm = resources.displayMetrics
            val viewportW = dm.widthPixels.coerceAtLeast(360)
            val viewportH = dm.heightPixels.coerceAtLeast(640)
            wv.measure(
                View.MeasureSpec.makeMeasureSpec(viewportW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(viewportH, View.MeasureSpec.EXACTLY)
            )
            wv.layout(0, 0, viewportW, viewportH)
            if (UserPresenceService.isForeground) {
                wv.onResume()
                wv.resumeTimers()
            }
            // 通过 shouldInterceptRequest 内存级返回 https://linux.do/__lindo_bridge__ 同源空文档（不发起外部网络请求），
            // 避免联网加载 /about 在 VPN 握手或触发挑战时造成 8s~16s 空转等待与 chrome-error:// 掉源。
            // C3/M4: Hold apiWebViewNavMutex so this bootstrap load never stomps a concurrent Rust
            // `navigate` or first-screen request, and if recovering a crashed renderer while the
            // verify/login modal is open, reload `modalUrl` instead of `/__lindo_bridge__`.
            activityScope.launch(Dispatchers.Main.immediate) {
                BrowserEnvironmentReset.awaitStartupCookies()
                if (do_.linux.lindo.ech.EchGatewayManager.hasPendingProxyOverride()) {
                    do_.linux.lindo.ech.EchGatewayManager.awaitPendingProxyOverride(600L)
                }
                apiWebViewNavMutex.withLock {
                    if (apiWebView !== wv || isFinishing || isDestroyed) return@withLock
                    // Always consume crash recovery regardless of `modalVisible` so both visible
                    // modals AND silent pre-modal verify/login windows reload immediately instead of
                    // sitting on about:blank with sticky `loading == true`.
                    val crashRecovering = androidLindoWebViewHost.consumeRendererCrashRecoveryPending()
                    if (crashRecovering) {
                        androidLindoWebViewHost.clearMaskForRecovery()
                        val modalVisibleNow = androidLindoWebViewHost.isBridgeModalVisible()
                        // In silent (non-modal) windows, use ONLY `currentUrl` (never fall back to
                        // a stale `modalUrl` from an earlier closed modal); both paths exclude
                        // one-time `/session/otp/` URLs via `isLiveReloadableLinuxDoUrl`.
                        val liveTarget = if (modalVisibleNow) {
                            androidLindoWebViewHost.modalUrl
                                .takeIf { AndroidLindoWebViewHost.isLiveReloadableLinuxDoUrl(it) }
                                ?: androidLindoWebViewHost.currentUrl
                                    .takeIf { AndroidLindoWebViewHost.isLiveReloadableLinuxDoUrl(it) }
                        } else {
                            androidLindoWebViewHost.currentUrl
                                .takeIf { AndroidLindoWebViewHost.isLiveReloadableLinuxDoUrl(it) }
                        }
                        val recoverTarget = liveTarget ?: if (modalVisibleNow) {
                            if (androidLindoWebViewHost.bridgeModalLoginMode) {
                                "https://linux.do/login"
                            } else {
                                "https://linux.do/challenge"
                            }
                        } else {
                            null
                        }
                        if (recoverTarget != null) {
                            runCatching { wv.loadUrl(recoverTarget) }.onFailure {
                                androidLindoWebViewHost.noteNavigationError(recoverTarget, "render_process_gone")
                            }
                        } else {
                            runCatching { loadBridgeOriginDocument(wv) }.onFailure {
                                androidLindoWebViewHost.noteNavigationError("https://linux.do/__lindo_bridge__", "render_process_gone")
                            }
                        }
                    } else if (androidLindoWebViewHost.isBridgeModalVisible()) {
                        val liveUrl = wv.url.orEmpty()
                        if ((liveUrl.isBlank() || liveUrl == "about:blank") && !androidLindoWebViewHost.loading) {
                            val fallbackUrl = if (androidLindoWebViewHost.bridgeModalLoginMode) {
                                "https://linux.do/login"
                            } else {
                                "https://linux.do/challenge"
                            }
                            val recoverTarget = androidLindoWebViewHost.modalUrl
                                .takeIf { AndroidLindoWebViewHost.isLiveReloadableLinuxDoUrl(it) }
                                ?: fallbackUrl
                            wv.loadUrl(recoverTarget)
                        }
                    } else if (!apiWebViewOriginHealthy &&
                        !androidLindoWebViewHost.isBridgeBusyOrModalVisible() &&
                        wv.url.isNullOrBlank()
                    ) {
                        loadBridgeOriginDocument(wv)
                    }
                }
            }
        }.onFailure {
            apiWebView = null
            apiWebViewOriginHealthy = false
            androidLindoWebViewHost.noteNavigationError(null, "webview_init_failed")
            if (!apiWebViewReady.isCompleted) {
                apiWebViewReady.complete(false)
            }
            android.util.Log.w("LinDoNetwork", "Could not initialize API WebView", it)
        }
    }

    private fun loadBridgeOriginDocument(wv: WebView) {
        wv.loadUrl(BRIDGE_BOOTSTRAP_URL)
    }

    /**
     * C3 / Major 2: When unified Rust BridgeEngine parked the single `apiWebView` on `about:blank`
     * after 3 min idle, wake the same-origin synthetic `/__lindo_bridge__` document IN-PLACE
     * (zero WebView destroy) for non-migrated binary fetch / chunked >512KB upload calls:
     * - Lock-free + double-checked fast path lets concurrent image fetches 2..N queue behind
     *   `apiWebViewNavMutex` and succeed instead of returning null / broken images.
     * - Waits briefly (up to 800ms) for transient Rust API eval/loading without stomping live
     *   `/challenge`, `/login`, or real `/about` documents during silent verify poll gaps.
     */
    internal suspend fun ensureBridgeOriginDocumentInPlace(): Boolean {
        if (isFinishing || isDestroyed || !UserPresenceService.isForeground) return false
        if (apiWebViewOriginHealthy && apiWebViewReady.isCompleted) return true
        return apiWebViewNavMutex.withLock {
            if (isFinishing || isDestroyed || !UserPresenceService.isForeground) return@withLock false
            if (apiWebViewOriginHealthy && apiWebViewReady.isCompleted) return@withLock true
            if (NetworkRecoveryPolicy.androidVerifying ||
                NetworkRecoveryPolicy.androidSigningIn ||
                androidLindoWebViewHost.isBridgeModalVisible()
            ) {
                return@withLock false
            }
            val wv = apiWebView ?: return@withLock false
            var waitedMs = 0L
            while (androidLindoWebViewHost.isLoadingOrEvaluating() && waitedMs < 800L) {
                if (apiWebViewOriginHealthy && apiWebViewReady.isCompleted) return@withLock true
                if (NetworkRecoveryPolicy.androidVerifying ||
                    NetworkRecoveryPolicy.androidSigningIn ||
                    androidLindoWebViewHost.isBridgeModalVisible()
                ) {
                    return@withLock false
                }
                delay(50L)
                waitedMs += 50L
            }
            if (apiWebViewOriginHealthy && apiWebViewReady.isCompleted) return@withLock true
            if (NetworkRecoveryPolicy.androidVerifying ||
                NetworkRecoveryPolicy.androidSigningIn ||
                androidLindoWebViewHost.isBridgeBusyOrModalVisible()
            ) {
                return@withLock false
            }
            val liveUrl = withContext(Dispatchers.Main) {
                if (apiWebView === wv && !isFinishing && !isDestroyed) wv.url.orEmpty().trim() else null
            } ?: return@withLock false
            val isParkedIdleUrl = liveUrl.isEmpty() ||
                liveUrl.equals("about:blank", ignoreCase = true) ||
                liveUrl.startsWith("chrome-error://", ignoreCase = true) ||
                MainActivity.isChallengeOrAuthDocumentUrl(liveUrl)
            if (!isParkedIdleUrl) {
                return@withLock apiWebViewOriginHealthy
            }
            val nextReady = CompletableDeferred<Boolean>()
            apiWebViewReady = nextReady
            withContext(Dispatchers.Main) {
                if (apiWebView === wv &&
                    !isFinishing &&
                    !isDestroyed &&
                    !NetworkRecoveryPolicy.androidVerifying &&
                    !NetworkRecoveryPolicy.androidSigningIn &&
                    !androidLindoWebViewHost.isBridgeBusyOrModalVisible()
                ) {
                    loadBridgeOriginDocument(wv)
                } else if (!nextReady.isCompleted) {
                    nextReady.complete(false)
                }
            }
            withTimeoutOrNull(4_000L) { nextReady.await() } == true && apiWebViewOriginHealthy
        }
    }

    /**
     * 过盾成功拿到新 `cf_clearance` 或检测到 `origin_lost` 后，确保常驻 `apiWebView` 处于健康同源文档上下文：
     * - 快路径：已处于健康同源文档时仅清理冷却标记，绝不重载文档腰斩在途 `fetch()`；
     * - 重载路径：使用内存级 `loadBridgeOriginDocument` 秒级恢复同源上下文，零网络阻塞。
     */
    internal suspend fun refreshApiWebViewOriginAfterVerify(forceReload: Boolean = false): Boolean =
        apiWebViewNavMutex.withLock {
            if (isFinishing || isDestroyed) return@withLock false
            val target = withContext(Dispatchers.Main) {
                if (apiWebView == null) initPersistentApiWebView()
                apiWebView
            } ?: return@withLock false
            if (!forceReload && !apiWebViewReady.isCompleted) {
                withTimeoutOrNull(3_000L) { apiWebViewReady.await() }
            }
            suspend fun documentReady(): Boolean = withContext(Dispatchers.Main) {
                val ready = apiWebView === target && apiWebViewOriginHealthy &&
                    apiMainDocumentCommitted &&
                    do_.linux.lindo.core.network.AndroidWebViewBridgeContract.isValidLinuxDoDocumentUrl(target.url)
                if (ready) {
                    apiWebViewBootstrapChallenged = false
                    apiMainDocumentFailed = false
                    target.evaluateJavascript("window.__lindoCsrfCooldownUntil = 0;", null)
                }
                ready
            }
            if (!forceReload && documentReady()) return@withLock true
            val drainDeadline = System.currentTimeMillis() + 1_200L
            while (System.currentTimeMillis() < drainDeadline &&
                (pendingHttpCallbacks.isNotEmpty() || pendingBinaryCallbacks.isNotEmpty())
            ) {
                delay(50L)
            }
            val barrier = CompletableDeferred<Boolean>()
            val commitSignal = CompletableDeferred<Boolean>()
            val epochBefore = apiWebViewDocEpoch.get()
            apiWebViewNavBarrier = barrier
            try {
                withContext(Dispatchers.Main) {
                    if (apiWebView === target) {
                        restoreNavigationStarted = false
                        apiWebViewCommitSignal = commitSignal
                        apiWebViewBootstrapChallenged = false
                        apiMainDocumentFailed = false
                        loadBridgeOriginDocument(target)
                    } else commitSignal.complete(false)
                }
                val committed = withTimeoutOrNull(8_000L) { commitSignal.await() } == true
                val ready = committed && apiWebViewDocEpoch.get() > epochBefore && documentReady()
                barrier.complete(ready)
                ready
            } finally {
                if (apiWebViewCommitSignal === commitSignal) apiWebViewCommitSignal = null
                if (!barrier.isCompleted) barrier.complete(false)
                if (apiWebViewNavBarrier === barrier) apiWebViewNavBarrier = null
            }
        }

    private fun ensurePostLoginSettleHost(): ViewGroup? {
        if (isFinishing || isDestroyed) return null
        val decorGroup = window?.decorView as? ViewGroup ?: return null
        postLoginSettleHost?.takeIf { it.parent === decorGroup }?.let { return it }
        val host = object : android.widget.FrameLayout(this@MainActivity) {
            override fun dispatchTouchEvent(ev: android.view.MotionEvent?): Boolean = false
        }.apply {
            // Keep alpha = 0.01f (never 0f / GONE / off-screen translation) so Android HWUI does not
            // cull RenderNode draws or throttle V8 timers while FingerprintJS + /srv/pv complete.
            alpha = 0.01f
            clipChildren = true
            clipToPadding = true
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            layoutParams = ViewGroup.LayoutParams(1, 1)
        }
        decorGroup.addView(host)
        postLoginSettleHost = host
        return host
    }

    internal fun releaseParkedLoginWebView(reason: String, target: WebView? = null) {
        fun releaseOnMain() {
            val current = parkedLoginWebView
            if (target != null && current !== target) return
            if (current == null && target == null) {
                parkedLoginSettleJob?.cancel()
                parkedLoginSettleJob = null
                return
            }
            val job = parkedLoginSettleJob
            parkedLoginSettleJob = null
            parkedLoginWebView = null
            job?.cancel()
            val toRelease = target ?: current ?: return
            runCatching { (toRelease.parent as? ViewGroup)?.removeView(toRelease) }
            runCatching { releaseNativeWebView(toRelease) }
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            releaseOnMain()
        } else {
            android.os.Handler(android.os.Looper.getMainLooper()).post { releaseOnMain() }
        }
    }

    /**
     * Aligns Android login completion with Desktop's `hide` (non-destructive) WebView lifecycle:
     * detaches the authenticated login `WebView` from the closing dialog and keeps it alive inside
     * the 1x1 `postLoginSettleHost` for a bounded background grace window so Discourse's post-load
     * initializers (`initializers/fingerprint` -> `_rt` rotation, `/srv/pv`) complete instead of
     * being aborted mid-flight by `stopLoading()` / `loadUrl("about:blank")` / `destroy()`.
     */
    private fun parkAuthenticatedLoginWebViewForSettle(view: WebView, expectedSessionGen: Long) {
        if (isFinishing || isDestroyed || NativeWebViewReleaseGuard.isReleased(view)) return
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            runOnUiThread { parkAuthenticatedLoginWebViewForSettle(view, expectedSessionGen) }
            return
        }
        releaseParkedLoginWebView("superseded")
        val host = ensurePostLoginSettleHost() ?: return
        MainActivity.clearActiveModalWebView(view)
        (view.parent as? ModalWebViewHostContainer)?.detachAndClearWebView(view)
            ?: runCatching { (view.parent as? ViewGroup)?.removeView(view) }
        parkedLoginWebView = view
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            runCatching {
                view.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
            }
        }
        val parkedAtMs = android.os.SystemClock.elapsedRealtime()
        val initialFinished = runCatching {
            view.progress >= 100 &&
                do_.linux.lindo.core.network.AndroidWebViewBridgeContract.isValidLinuxDoDocumentUrl(view.url)
        }.getOrDefault(false)
        val pageFinishedAtMs = java.util.concurrent.atomic.AtomicLong(if (initialFinished) parkedAtMs else 0L)
        runCatching { view.setDownloadListener(null) }
        runCatching {
            view.webChromeClient = object : WebChromeClient() {
                override fun onJsAlert(v: WebView?, url: String?, message: String?, result: android.webkit.JsResult?): Boolean {
                    runCatching { result?.cancel() }
                    return true
                }

                override fun onJsConfirm(v: WebView?, url: String?, message: String?, result: android.webkit.JsResult?): Boolean {
                    runCatching { result?.cancel() }
                    return true
                }

                override fun onJsPrompt(
                    v: WebView?,
                    url: String?,
                    message: String?,
                    defaultValue: String?,
                    result: android.webkit.JsPromptResult?
                ): Boolean {
                    runCatching { result?.cancel() }
                    return true
                }

                override fun onJsBeforeUnload(v: WebView?, url: String?, message: String?, result: android.webkit.JsResult?): Boolean {
                    runCatching { result?.confirm() }
                    return true
                }

                override fun onShowFileChooser(
                    v: WebView?,
                    callback: ValueCallback<Array<Uri>>?,
                    params: FileChooserParams?
                ): Boolean {
                    runCatching { callback?.onReceiveValue(null) }
                    return true
                }

                override fun onPermissionRequest(request: android.webkit.PermissionRequest?) {
                    runCatching { request?.deny() }
                }

                override fun onGeolocationPermissionsShowPrompt(
                    origin: String?,
                    callback: android.webkit.GeolocationPermissions.Callback?
                ) {
                    runCatching { callback?.invoke(origin, false, false) }
                }
            }
            view.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean =
                    runCatching {
                        !AndroidVerificationEnginePolicy.shouldAllowModalNavigation(
                            isForMainFrame = request?.isForMainFrame == true,
                            scheme = request?.url?.scheme,
                            fullUrl = request?.url?.toString()
                        )
                    }.getOrDefault(true)

                override fun onPageFinished(v: WebView?, url: String?) {
                    super.onPageFinished(v, url)
                    if (v === view && do_.linux.lindo.core.network.AndroidWebViewBridgeContract.isValidLinuxDoDocumentUrl(url)) {
                        pageFinishedAtMs.compareAndSet(0L, android.os.SystemClock.elapsedRealtime())
                    }
                }

                override fun onReceivedSslError(
                    v: WebView?,
                    handler: android.webkit.SslErrorHandler?,
                    error: android.net.http.SslError?
                ) {
                    val sslHost = error?.url?.let { runCatching { Uri.parse(it).host }.getOrNull() }
                    if (do_.linux.lindo.ech.EchGatewayManager.verifyWebViewSslError(error, sslHost)) {
                        handler?.proceed()
                    } else {
                        handler?.cancel()
                    }
                }

                override fun shouldInterceptRequest(v: WebView?, req: WebResourceRequest?): android.webkit.WebResourceResponse? =
                    req?.let { MainActivity.webViewTestInterceptor?.intercept(MainActivity.WebViewHostRole.INTERACTIVE_MODAL, it) }
                        ?: super.shouldInterceptRequest(v, req)

                override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
                    if (parkedLoginWebView === v) {
                        parkedLoginWebView = null
                        parkedLoginSettleJob?.cancel()
                        parkedLoginSettleJob = null
                    }
                    runCatching { (v.parent as? ViewGroup)?.removeView(v) }
                    runCatching { releaseNativeWebView(v, rendererGone = true) }
                    return true
                }
            }
        }
        val dm = resources.displayMetrics
        val viewportW = dm.widthPixels.coerceAtLeast(360)
        val viewportH = dm.heightPixels.coerceAtLeast(640)
        host.removeAllViews()
        host.addView(view, android.widget.FrameLayout.LayoutParams(viewportW, viewportH))
        runCatching {
            view.visibility = View.VISIBLE
            view.onResume()
            view.resumeTimers()
        }

        parkedLoginSettleJob = activityScope.launch {
            try {
                fun sessionMatches(): Boolean =
                    activeInstance === this@MainActivity &&
                        expectedSessionGen == UserApiKeyAuthManager.sessionGeneration &&
                        !SavedAccounts.busy &&
                        !NetworkRecoveryPolicy.androidSigningIn &&
                        UserApiKeyAuthManager.isAuthorized()

                var baselineRt = runOnCookieIo {
                    val cm = MainActivity.currentWebViewCookieManager()
                    getCookieValue(cm.getCookie("https://linux.do").orEmpty(), "_rt").orEmpty()
                }
                var rtRotatedWhileParked = false

                while (parkedLoginWebView === view && !NativeWebViewReleaseGuard.isReleased(view)) {
                    delay(do_.linux.lindo.core.network.AndroidPostLoginSettlePolicy.POLL_INTERVAL_MS)
                    if (parkedLoginWebView !== view || NativeWebViewReleaseGuard.isReleased(view)) return@launch
                    val stillValid = sessionMatches()
                    if (stillValid) {
                        val rotatedNow = runOnCookieIo {
                            if (!sessionMatches()) return@runOnCookieIo false
                            val cm = MainActivity.currentWebViewCookieManager()
                            cm.flush()
                            val cookies = cm.getCookie("https://linux.do").orEmpty()
                            val curRt = getCookieValue(cookies, "_rt").orEmpty()
                            val changed = curRt.isNotBlank() && curRt != baselineRt
                            if (changed) {
                                baselineRt = curRt
                                if (hasCookieNamed(cookies, "_t") && sessionMatches()) {
                                    CookieSentinel.syncFromAuthoritativeBrowserCookieString(
                                        cookies,
                                        verified = true,
                                        allowAuthCookies = true
                                    )
                                    persistSessionToDisk()
                                }
                            }
                            changed
                        }
                        if (rotatedNow) {
                            rtRotatedWhileParked = true
                        }
                    }
                    val nowElapsed = android.os.SystemClock.elapsedRealtime()
                    val parkedElapsed = (nowElapsed - parkedAtMs).coerceAtLeast(0L)
                    val finishedAt = pageFinishedAtMs.get()
                    val finishedElapsed = if (finishedAt > 0L) (nowElapsed - finishedAt).coerceAtLeast(0L) else null
                    when (
                        val decision = do_.linux.lindo.core.network.AndroidPostLoginSettlePolicy.evaluateSettleTick(
                            parkedElapsedMs = parkedElapsed,
                            pageFinishedElapsedMs = finishedElapsed,
                            rtRotatedWhileParked = rtRotatedWhileParked,
                            sessionStillMatches = stillValid
                        )
                    ) {
                        do_.linux.lindo.core.network.AndroidPostLoginSettlePolicy.Decision.Continue -> Unit
                        do_.linux.lindo.core.network.AndroidPostLoginSettlePolicy.Decision.AbortSessionChanged -> break
                        is do_.linux.lindo.core.network.AndroidPostLoginSettlePolicy.Decision.Complete -> {
                            withContext(Dispatchers.Main.immediate) {
                                if (parkedLoginWebView === view && !NativeWebViewReleaseGuard.isReleased(view)) {
                                    runCatching {
                                        view.evaluateJavascript(
                                            "if(window.MessageBus&&typeof window.MessageBus.stop==='function')window.MessageBus.stop();",
                                            null
                                        )
                                    }
                                }
                            }
                            runOnCookieIo {
                                if (!sessionMatches()) return@runOnCookieIo
                                val cm = MainActivity.currentWebViewCookieManager()
                                cm.flush()
                                do_.linux.lindo.ech.EchGatewayManager.recordSessionEvidence()
                                val finalCookies = cm.getCookie("https://linux.do").orEmpty()
                                val finalRt = getCookieValue(finalCookies, "_rt").orEmpty()
                                if (finalRt.isNotBlank() && finalRt != baselineRt) {
                                    rtRotatedWhileParked = true
                                }
                                if (hasCookieNamed(finalCookies, "_t") && sessionMatches()) {
                                    CookieSentinel.syncFromAuthoritativeBrowserCookieString(
                                        finalCookies,
                                        verified = true,
                                        allowAuthCookies = true
                                    )
                                    persistSessionToDisk()
                                }
                                LinDoDiagnosticLogger.info(
                                    DiagnosticCategory.AUTH,
                                    "WebLogin",
                                    "Post-login WebView settle completed (reason=${decision.reason}, rtRotated=$rtRotatedWhileParked, pageFinished=${finishedAt > 0L}, t=${LinDoDiagnosticLogger.secretTag("t", getCookieValue(finalCookies, "_t"))}, rt=${LinDoDiagnosticLogger.secretTag("rt", finalRt)}, parkedMs=$parkedElapsed)"
                                )
                            }
                            break
                        }
                    }
                }
            } finally {
                withContext(kotlinx.coroutines.NonCancellable) {
                    releaseParkedLoginWebView("settle_done", target = view)
                }
            }
        }
    }

    private fun isCurrentThemeDark(): Boolean =
        AppAppearance.resolveDark(
            AppAppearance.appearance,
            (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        )

    private fun resolveCustomTabsBrowserPackage(): String? = runCatching {
        val selfPkg = packageName
        val probeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val candidates = packageManager.queryIntentActivities(probeIntent, android.content.pm.PackageManager.MATCH_ALL)
            .mapNotNull { it.activityInfo?.packageName }
        val defaultResolved = packageManager.resolveActivity(
            probeIntent,
            android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
        )?.activityInfo?.packageName
        do_.linux.lindo.core.links.AndroidExternalBrowserPolicy.resolveCustomTabsPackage(
            selfPkg = selfPkg,
            defaultResolved = defaultResolved,
            candidates = candidates,
            supportsCustomTabs = ::supportsCustomTabsService
        )
    }.getOrNull()

    private fun resolveExternalBrowserPackageForUri(targetUri: Uri): String? = runCatching {
        val selfPkg = packageName
        val isLinuxDo = do_.linux.lindo.core.links.AndroidExternalBrowserPolicy.isLinuxDoHost(targetUri.host)
        val probeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val defaultResolved = packageManager.resolveActivity(
            probeIntent,
            android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
        )?.activityInfo?.packageName
        val browserSelector = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)
        val browserCategoryCandidates = packageManager.queryIntentActivities(
            browserSelector,
            android.content.pm.PackageManager.MATCH_ALL
        ).mapNotNull { it.activityInfo?.packageName }
        val allBrowsableCandidates = if (isLinuxDo) {
            packageManager.queryIntentActivities(probeIntent, android.content.pm.PackageManager.MATCH_ALL)
                .mapNotNull { it.activityInfo?.packageName }
        } else {
            emptyList()
        }
        do_.linux.lindo.core.links.AndroidExternalBrowserPolicy.resolveExternalBrowserPackage(
            selfPkg = selfPkg,
            defaultResolved = defaultResolved,
            browserCategoryCandidates = browserCategoryCandidates,
            allBrowsableCandidates = allBrowsableCandidates,
            isLinuxDoTarget = isLinuxDo
        )
    }.getOrNull()

    private fun supportsCustomTabsService(pkg: String): Boolean = runCatching {
        val serviceIntent = Intent("android.support.customtabs.action.CustomTabsService").setPackage(pkg)
        packageManager.resolveService(serviceIntent, 0) != null
    }.getOrDefault(false)

    private fun launchExternalBrowserViewIntentExcludingSelf(targetUri: Uri) {
        runCatching {
            val scheme = targetUri.scheme?.lowercase()
            val externalPkg = if (scheme == "http" || scheme == "https") {
                resolveExternalBrowserPackageForUri(targetUri)
            } else null
            val browserIntent = Intent(Intent.ACTION_VIEW, targetUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (!externalPkg.isNullOrBlank()) {
                    setPackage(externalPkg)
                }
            }
            startActivity(browserIntent)
        }.onFailure {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, targetUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    private fun launchExternalBrowserUrl(url: String) {
        val targetUri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        launchExternalBrowserViewIntentExcludingSelf(targetUri)
    }

    private fun applyPhonePortraitOrientationPolicy(
        config: android.content.res.Configuration = resources.configuration
    ) {
        val shouldLock = do_.linux.lindo.core.site.AndroidOrientationPolicy.shouldLockPortrait(
            lockPhonePortrait = CommunityCustomization.preferences.lockPhonePortrait,
            smallestScreenWidthDp = config.smallestScreenWidthDp
        )
        val target = if (shouldLock) {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        if (requestedOrientation != target) {
            runCatching { requestedOrientation = target }
        }
    }

    private fun refreshAppLinkDefaultOpenState() {
        val supported = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
        do_.linux.lindo.core.links.PlatformAndroidSystemSettings.supportsAppLinkDefaultSetting = supported
        if (!supported) {
            do_.linux.lindo.core.links.PlatformAndroidSystemSettings.isLinuxDoDefaultOpenEnabled = false
            return
        }
        val enabled = runCatching {
            val dvm = getSystemService(android.content.pm.verify.domain.DomainVerificationManager::class.java)
            val userState = dvm?.getDomainVerificationUserState(packageName)
            val hostState = userState?.hostToStateMap?.get("linux.do")
            userState?.isLinkHandlingAllowed == true && (
                hostState == android.content.pm.verify.domain.DomainVerificationUserState.DOMAIN_STATE_SELECTED ||
                    hostState == android.content.pm.verify.domain.DomainVerificationUserState.DOMAIN_STATE_VERIFIED
                )
        }.getOrDefault(false)
        do_.linux.lindo.core.links.PlatformAndroidSystemSettings.isLinuxDoDefaultOpenEnabled = enabled
    }

    private fun openSystemAppLinkDefaultSettings() {
        val pkgUri = Uri.parse("package:$packageName")
        val openedByDefault = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            runCatching {
                startActivity(
                    Intent(android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, pkgUri)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                true
            }.getOrDefault(false)
        } else {
            false
        }
        if (!openedByDefault) {
            runCatching {
                startActivity(
                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    private fun destroyIsolatedTopicPrintWebView() {
        val old = activeTopicPrintWebView ?: return
        activeTopicPrintWebView = null
        runCatching { old.stopLoading() }
        runCatching { old.webViewClient = WebViewClient() }
        runCatching { old.destroy() }
    }

    private fun launchIsolatedSystemPrintPdfExport(
        jobTitle: String,
        printHtml: String,
        onResult: (Boolean, String) -> Unit
    ) {
        runOnUiThread {
            if (isFinishing || isDestroyed) {
                onResult(false, platformCopy("页面已关闭，无法调起打印", "Trang đã bị đóng và không thể bắt đầu in"))
                return@runOnUiThread
            }
            destroyIsolatedTopicPrintWebView()
            runCatching {
                val transparent1x1Gif = byteArrayOf(
                    0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00,
                    0x80.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
                    0x21, 0xF9.toByte(), 0x04, 0x01, 0x00, 0x00, 0x00, 0x00,
                    0x2C, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00,
                    0x02, 0x02, 0x44, 0x01, 0x00, 0x3B
                )
                val printWebView = WebView(this).apply {
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.domStorageEnabled = false
                    settings.loadsImagesAutomatically = true
                }
                runCatching { CookieManager.getInstance().setAcceptThirdPartyCookies(printWebView, false) }
                activeTopicPrintWebView = printWebView
                printWebView.webViewClient = object : WebViewClient() {
                    private var dispatched = false

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): android.webkit.WebResourceResponse? {
                        val reqUri = request?.url ?: return null
                        val scheme = reqUri.scheme?.lowercase() ?: ""
                        if (scheme == "about" || scheme == "data") return null
                        val host = reqUri.host?.lowercase() ?: ""
                        val isAllowedPublicCdn = scheme == "https" && (
                            host == "ldstatic.com" ||
                                host.endsWith(".ldstatic.com") ||
                                host == "avatars.discourse-cdn.com"
                            )
                        if (isAllowedPublicCdn) return null
                        // Block direct subresource requests to `linux.do` origin and unknown
                        // third-party domains during PDF rendering so printing emits 0 origin
                        // requests (0% 429 / CF challenge risk) and never stalls `onPageFinished`.
                        return android.webkit.WebResourceResponse(
                            "image/gif",
                            null,
                            java.io.ByteArrayInputStream(transparent1x1Gif)
                        )
                    }

                    override fun onPageFinished(view: WebView, url: String?) {
                        if (dispatched || isFinishing || isDestroyed) return
                        dispatched = true
                        val printManager = getSystemService(android.content.Context.PRINT_SERVICE) as? android.print.PrintManager
                        if (printManager == null) {
                            onResult(false, platformCopy("系统打印服务不可用", "Dịch vụ in hệ thống không khả dụng"))
                            return
                        }
                        runCatching {
                            val safeJobName = jobTitle.ifBlank { "Lindo-Topic" }
                            val adapter = view.createPrintDocumentAdapter(safeJobName)
                            printManager.print(
                                safeJobName,
                                adapter,
                                android.print.PrintAttributes.Builder().build()
                            )
                            onResult(true, platformCopy("已调起系统打印预览（可另存为 PDF）", "Bản xem trước bản in hệ thống đã được khởi chạy (có thể lưu dưới dạng PDF)"))
                        }.onFailure { err ->
                            onResult(false, platformCopy("调起系统打印失败：${err.message ?: "未知错误"}", "Không mở được chức năng in: ${err.message ?: "Lỗi không xác định"}"))
                        }
                    }
                }
                printWebView.loadDataWithBaseURL("about:blank", printHtml, "text/html", "UTF-8", null)
            }.onFailure { err ->
                destroyIsolatedTopicPrintWebView()
                onResult(false, platformCopy("创建打印预览失败：${err.message ?: "未知错误"}", "Không tạo được bản xem trước khi in: ${err.message ?: "Lỗi không xác định"}"))
            }
        }
    }

    private fun launchBrowserAuthCustomTab(url: String) {
        val targetUri = Uri.parse(url)
        val customTabsPkg = resolveCustomTabsBrowserPackage()
        val launched = if (customTabsPkg != null) {
            runCatching {
                val isDark = isCurrentThemeDark()
                val barColor = if (isDark) 0xFF14161A.toInt() else 0xFFF4F6F8.toInt()
                val colorScheme = if (isDark) CustomTabsIntent.COLOR_SCHEME_DARK else CustomTabsIntent.COLOR_SCHEME_LIGHT
                val colorParams = CustomTabColorSchemeParams.Builder()
                    .setToolbarColor(barColor)
                    .setNavigationBarColor(barColor)
                    .build()
                val customTabsIntent = CustomTabsIntent.Builder()
                    .setColorScheme(colorScheme)
                    .setDefaultColorSchemeParams(colorParams)
                    .setShowTitle(true)
                    .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
                    .build()
                customTabsIntent.intent.setPackage(customTabsPkg)
                customTabsIntent.launchUrl(this, targetUri)
                true
            }.getOrDefault(false)
        } else {
            false
        }
        if (!launched) launchExternalBrowserViewIntentExcludingSelf(targetUri)
    }



    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        debugPreviewGeneration++
        setIntent(intent)
        handleIncomingAuthIntent(intent)
    }

    private fun handleIncomingAuthIntent(intent: Intent?) {
        if (intent == null) return
        if (AndroidLocalNotificationBridge.handleIntent(intent)) return
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
            // Consume once so rotation / recreation never replays the shared link.
            intent.removeExtra(Intent.EXTRA_TEXT)
            intent.clipData = null
            intent.action = Intent.ACTION_MAIN
            val inAppRoute = runCatching {
                do_.linux.lindo.core.links.AndroidDeepLinkPolicy.extractFirstSharedInAppRouteUrl(sharedText)
            }.getOrNull()
            if (inAppRoute != null) {
                pendingIncomingDeepLinkUrl.value = inAppRoute
                LinDoDiagnosticLogger.info(
                    DiagnosticCategory.SYSTEM,
                    "DeepLink",
                    "Captured incoming ACTION_SEND content link"
                )
            } else {
                android.widget.Toast.makeText(
                    this,
                    platformCopy("未识别到可直达的 LINUX DO 帖子或页面链接", "Không xác định được bài đăng hoặc liên kết trang LINUX DO có thể truy cập được"),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
            return
        }
        val dataUri = intent.data?.toString() ?: return
        if (dataUri.startsWith("discourse://auth_redirect") ||
            dataUri.startsWith("lindo://auth_redirect")
        ) {
            val handled = UserApiKeyAuthManager.handleAuthRedirectUri(dataUri) {
                android.widget.Toast.makeText(this, platformCopy("授权返回缺少有效的一次性登录码，请重新授权", "Việc trả lại ủy quyền thiếu mã đăng nhập một lần hợp lệ, vui lòng ủy quyền lại."), android.widget.Toast.LENGTH_LONG).show()
            }
            LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "BrowserAuth", "Browser callback processed (accepted=$handled)")
            // 清空 intent.data 防止旋转或重建重复消费一次性 OTP
            intent.data = null
            if (handled) {
                finalizeIncomingAuthDeepLink(
                    clearPendingRsa = true,
                    isAuthorized = UserApiKeyAuthManager.isAuthorized(),
                    prefs = prefs,
                    persistSession = ::persistSessionToDisk
                )
            }
        } else if (runCatching { QrLoginManager.isQrLoginUri(dataUri) }.getOrDefault(false)) {
            intent.data = null
            // Security: NEVER silently auto-redeem an external `lindo://qr-login?...` deep link
            // without explicit user confirmation (prevents login-CSRF / forced account switch).
            when (val parsed = runCatching { QrLoginManager.parsePayload(dataUri) }.getOrNull()) {
                is do_.linux.lindo.core.network.QrParseResult.Valid -> {
                    do_.linux.lindo.core.links.PlatformDeepLinkBridge.publishQrLogin(dataUri)
                    LinDoDiagnosticLogger.info(
                        DiagnosticCategory.AUTH,
                        "QrLogin",
                        "Captured incoming QR login deep link for explicit user confirmation"
                    )
                }
                is do_.linux.lindo.core.network.QrParseResult.Invalid -> {
                    LinDoDiagnosticLogger.warn(
                        DiagnosticCategory.AUTH,
                        "QrLogin",
                        "Rejected incoming QR deep link: ${parsed.message}"
                    )
                    android.widget.Toast.makeText(this, parsed.message, android.widget.Toast.LENGTH_SHORT).show()
                }
                null -> {
                    LinDoDiagnosticLogger.warn(
                        DiagnosticCategory.AUTH,
                        "QrLogin",
                        "Rejected incoming QR deep link: parse error"
                    )
                }
            }
        } else {
            val inAppRoute = runCatching {
                do_.linux.lindo.core.links.AndroidDeepLinkPolicy.extractInAppRouteUrl(intent.dataString)
            }.getOrNull()
            if (inAppRoute != null) {
                pendingIncomingDeepLinkUrl.value = inAppRoute
                // Clear intent.data immediately so screen rotation never replays the deep link
                intent.data = null
                LinDoDiagnosticLogger.info(
                    DiagnosticCategory.SYSTEM,
                    "DeepLink",
                    "Captured incoming content deep link"
                )
            }
        }
    }



    override fun onDestroy() {
        androidLindoWebViewHost.unregister()
        if (UserApiKeyAuthManager.onAuthStateChanged === activityAuthStateListener) {
            UserApiKeyAuthManager.onAuthStateChanged = previousAuthStateListener
        }
        activityAuthStateListener = null
        previousAuthStateListener = null
        unregisterNetworkRecoveryMonitor()
        releaseParkedLoginWebView("activity_destroy")
        pauseWebViewJob?.cancel()
        pauseWebViewJob = null
        activityScope.cancel()
        pendingMediaPickCallback = null
        pendingMultiMediaPickCallback = null
        pendingQrImageCallback = null
        pendingLogExportContent = null
        pendingLogExportCallback = null
        pendingTopicMarkdownExportContent = null
        pendingTopicMarkdownExportCallback = null
        destroyIsolatedTopicPrintWebView()
        pendingLegacyWritePermissionDeferred?.complete(false)
        pendingLegacyWritePermissionDeferred = null
        pendingSafImageSaveDeferred?.complete(null)
        pendingSafImageSaveDeferred = null
        pendingWebFileChooserCallback?.onReceiveValue(null)
        pendingWebFileChooserCallback = null
        pendingUploadPayloads.clear()
        pendingHttpCallbacks.values.forEach { it.cancel() }
        pendingHttpCallbacks.clear()
        pendingHttpMeta.clear()
        pendingHttpRetryAfter.clear()
        pendingHttpEdgeMeta.clear()
        pendingBinaryCallbacks.values.forEach { it.cancel() }
        pendingBinaryCallbacks.clear()
        if (activeInstance === this) {
            activeInstance = null
            SavedAccounts.refreshBrowserCookies = null
            SavedAccounts.replaceBrowserCookies = null
            AppAppearance.onPersist = null
            AppAppearance.onApplyIconAppearance = null
            do_.linux.lindo.core.compose.LocalComposerDrafts.onPersist = null
            do_.linux.lindo.core.connect.ConnectReportCache.onPersist = null
            do_.linux.lindo.core.discourse.UserBadgeDiskCache.onPersist = null
            UserApiKeyAuthManager.onPersistPendingKey = null
            UserApiKeyAuthManager.openExternalUrlLauncher = null
            UserApiKeyAuthManager.openAuthTabLauncher = null
            UserApiKeyAuthManager.onPersistQrClientId = null
            UserApiKeyAuthManager.onPersistSession = null
            UserApiKeyAuthManager.onPersistReadTopics = null
            do_.linux.lindo.core.site.TopicLastViewedFloorStore.onPersist = null
            do_.linux.lindo.core.site.PinnedTopicsStore.onPersist = null
            do_.linux.lindo.core.network.NotificationReadCoordinator.onPersist = null
            do_.linux.lindo.core.network.ChatReadCoordinator.onPersist = null
            UserApiKeyAuthManager.onPersistUiPrefs = null
            UserApiKeyAuthManager.onPersistThemeAndDensity = null
            RecentSearches.onPersist = null
            AppLibrary.read = null
            AppLibrary.write = null
            do_.linux.lindo.ui.BookmarkTagHistoryStore.read = null
            do_.linux.lindo.ui.BookmarkTagHistoryStore.write = null
            CommunityCustomization.onPersist = null
            do_.linux.lindo.core.export.PlatformTopicExporter.saveMarkdown = null
            do_.linux.lindo.core.export.PlatformTopicExporter.exportPdfViaSystemPrint = null
            do_.linux.lindo.core.links.PlatformAndroidSystemSettings.openAppLinkDefaultSettings = null
            UserApiKeyAuthManager.onPersistHomeSearchExpanded = null
            UserApiKeyAuthManager.onPersistSplitFraction = null
            UserApiKeyAuthManager.onPersistWideSplit = null
            UserApiKeyAuthManager.onPrepareManualRecovery = null
            UserApiKeyAuthManager.onPrepareFreshAuthExchange = null
            UserApiKeyAuthManager.onSyncCookieToPlatform = null
            UserApiKeyAuthManager.onSyncCookieHeaderToPlatformSuspend = null
            UserApiKeyAuthManager.onDirectDiscourseReadSuccess = null
            UserApiKeyAuthManager.onLogoutPlatformClear = null
            UserApiKeyAuthManager.webViewHttpExecutor = null
            UserApiKeyAuthManager.webViewJsonFetcher = null
            UserApiKeyAuthManager.webViewBinaryFetcher = null
            PlatformMediaPicker.launchPicker = null
            PlatformMediaPicker.webViewBinaryUploadExecutor = null
            PlatformMediaPicker.webViewUploadExecutor = null
            do_.linux.lindo.ui.PlatformRichMediaBridge.resetForTest()
            PlatformWebLoginHost.webLoginRenderer = null
            PlatformQrScanner.scannerContent = null
            PlatformQrScanner.pickImageAndDecodeQr = null
            UserApiKeyAuthManager.onRequestClearancePrewarm = null
            do_.linux.lindo.core.network.SmartDohDns.proxyForHost = null
            do_.linux.lindo.core.network.SmartDohDns.vpnOrProxyDetector = null
            do_.linux.lindo.core.network.SmartDohDns.onFakeIpObserved = null
            AppUpdateManager.persistPromptedRelease = {}
            AppUpdateManager.persistDismissedAnnouncements = {}
            AppUpdateManager.cacheDirProvider = null
            AppUpdateManager.apkInstaller = null
            LinuxDoSiteRules.onPersistTrustedHosts = null
            LinDoDiagnosticLogger.exportSaveHandler = null
            do_.linux.lindo.ech.EchGatewayManager.clearRouteChangedListener()
            do_.linux.lindo.core.network.NetworkPolicyEngine.liveRuntimeMetaProvider = null
            do_.linux.lindo.ui.PlatformSessionRecovery.verifySession = null
            do_.linux.lindo.ui.PlatformSessionRecovery.isBridgeModalVisible = null
            do_.linux.lindo.ui.PlatformSessionRecovery.onDismissBridgeModal = null
            PlatformSessionRecovery.checkForumConnection = null
            PlatformSessionRecovery.forumConnection.reset()
            do_.linux.lindo.ui.PlatformSessionRecovery.onExpandVerifyPill = null
            AndroidLocalNotificationBridge.uninstall(this)
        }
        apiWebView?.let { releaseNativeWebView(it) }
        apiWebView = null
        apiWebViewHost?.let { host ->
            (host.parent as? ViewGroup)?.removeView(host)
        }
        apiWebViewHost = null
        postLoginSettleHost?.let { host ->
            (host.parent as? ViewGroup)?.removeView(host)
        }
        postLoginSettleHost = null
        iconManager.flushPendingOnBackground(isChangingConfigurations)
        super.onDestroy()
    }

    internal fun persistSessionToDiskForReset() {
        persistSessionToDisk()
    }

    internal fun clearPassedWebSessionForReset() {
        passedWebSession = null
    }

    internal suspend fun rebuildApiWebViewForReset(reason: String): Boolean =
        rebuildApiWebView(reason = reason, force = true)

    internal fun abortAllInFlightBridgeWorkForReset(tag: String) {
        releaseParkedLoginWebView("env_reset:$tag")
        abortPendingHttpRequests(tag) { true }
        val binIds = pendingBinaryCallbacks.keys.toList()
        for (binId in binIds) {
            pendingBinaryCallbacks.remove(binId)?.complete(Triple(0, "", ""))
        }
        runCatching { apiWebView?.stopLoading() }
    }

    private fun abortPendingHttpRequests(
        tag: String,
        extraInfo: String = "",
        predicate: (PendingHttpMeta) -> Boolean
    ): Int {
        // C6: Also cancel matching in-flight Rust BridgeEngine async calls (`site_request` / `discourse_call`)
        // so PriorityGate(3, 1) slots & JS AbortControllers release immediately on app pause / route change / reap.
        var aborted = do_.linux.lindo.core.NativeLindoCoreBridge.cancelMatchingAsyncCalls(tag) { meta ->
            meta.cmd != "site_verify" &&
                meta.cmd != "add_account_web_login" &&
                predicate(
                    PendingHttpMeta(
                        isBackground = meta.isBackground,
                        isRead = meta.isRead,
                        createdAtWallMs = meta.createdAtWallMs
                    )
                )
        }
        val toAbort = mutableListOf<String>()
        for ((reqId, meta) in pendingHttpMeta.entries) {
            if (predicate(meta)) {
                toAbort += reqId
            }
        }
        if (toAbort.isEmpty()) return aborted
        val nowWall = System.currentTimeMillis()
        val wv = apiWebView
        for (reqId in toAbort) {
            val meta = pendingHttpMeta.remove(reqId)
            val deferred = pendingHttpCallbacks.remove(reqId)
            if (deferred != null && !deferred.isCompleted) {
                val ageMs = meta?.let { (nowWall - it.createdAtWallMs).coerceAtLeast(0L) } ?: 0L
                val diag = buildString {
                    append("[BRIDGE_DIAG:")
                    append(tag)
                    append("] wallAge=")
                    append(ageMs)
                    append("ms")
                    if (extraInfo.isNotBlank()) {
                        append(' ')
                        append(extraInfo)
                    }
                }
                if (deferred.complete(0 to diag)) {
                    aborted++
                }
                if (wv != null) {
                    val quoted = JSONObject.quote(reqId)
                    runOnUiThread {
                        if (wv === apiWebView) {
                            runCatching {
                                wv.evaluateJavascript("if(window.__lindoCancelHttp)window.__lindoCancelHttp($quoted);", null)
                            }
                        }
                    }
                }
            }
        }
        return aborted
    }

    override fun onResume() {
        super.onResume()
        refreshAppLinkDefaultOpenState()
        applyPhonePortraitOrientationPolicy()
        LinDoDiagnosticLogger.recordBreadcrumb(
            "Lifecycle",
            "onResume(bgSec=${if (lastPausedAtEpochMs > 0L) (System.currentTimeMillis() - lastPausedAtEpochMs) / 1000L else 0L})"
        )
        sampleRuntimeCookie("resume")
        tryResumePendingApkInstall()
        pauseWebViewJob?.cancel()
        pauseWebViewJob = null
        val pausedAt = lastPausedAtEpochMs
        lastPausedAtEpochMs = 0L
        do_.linux.lindo.ech.EchGatewayManager.refreshStatusAsync()
        activityScope.launch(Dispatchers.IO) {
            AppUpdateManager.checkAnnouncement(force = false)
        }
        UserPresenceService.setAppForeground(true)
        do_.linux.lindo.core.NativeLindoCoreBridge.setForeground(true)
        requestHighRefreshRateDisplay()
        runCatching {
            apiWebView?.onResume()
            apiWebView?.resumeTimers()
            activeModalWebView?.onResume()
            activeModalWebView?.resumeTimers()
            parkedLoginWebView?.onResume()
            parkedLoginWebView?.resumeTimers()
        }
        val pausedMs = if (pausedAt > 0L) (System.currentTimeMillis() - pausedAt).coerceAtLeast(0L) else 0L
        if (pausedMs >= 30_000L) {
            ScreenTrackEngine.deferSendingAfterResume(delayMs = 4_000L)
        }
        var reapedStale = 0
        if (pausedMs >= 60_000L) {
            // 休眠满 60s（如通勤切网解锁）：清理休眠前暂存的旧网络 WebView 与挂起验证窗，杜绝拿着旧网络态反复卡盾；
            // 绝不关闭活跃登录弹窗（bridgeModalLoginMode == true），防止切去邮箱/验证器查 2FA 验证码返回时丢失登录页
            releaseParkedLoginWebView("long_resume")
            if (!NetworkRecoveryPolicy.androidVerifying && !androidLindoWebViewHost.bridgeModalLoginMode) {
                do_.linux.lindo.ui.PlatformSessionRecovery.dismissStaleVerifyModalOnLongResume?.invoke()
            }
        }
        if (pausedMs >= 15_000L) {
            val nowWall = System.currentTimeMillis()
            reapedStale = abortPendingHttpRequests(
                tag = "stale_after_pause",
                extraInfo = "pausedMs=${pausedMs}ms"
            ) { meta ->
                val ageMs = nowWall - meta.createdAtWallMs
                val maxAge = if (meta.isRead || meta.isBackground) 12_000L else 20_000L
                ageMs >= maxAge
            }
        }
        if (pausedMs >= 5_000L || reapedStale > 0) {
            LinDoDiagnosticLogger.info(
                DiagnosticCategory.SYSTEM,
                "Lifecycle",
                "App resumed after ${pausedMs / 1000L}s (reapedStale=$reapedStale, pendingHttp=${pendingHttpCallbacks.size}, net=${activeTransportSignature.ifBlank { "none" }}, gen=$apiWebViewGeneration)"
            )
        }
        val nowResumeMs = System.currentTimeMillis()
        if (do_.linux.lindo.core.network.ApiWebViewRecyclePolicy.shouldArmLongResumeRecycle(
                pausedAtMs = pausedAt,
                pausedMs = pausedMs,
                lastRebuildAtMs = lastApiWebViewRebuildAtMs,
                nowMs = nowResumeMs
            )
        ) {
            // 深度休眠满 5 分钟且唤醒期间尚未因切网完成重建：标记在下次发请求前无损刷新常驻 apiWebView，防止复用僵尸连接超时
            armPendingTransportRecycle("long_resume_recycle")
        }
        if (pausedMs >= 60_000L) {
            activityScope.launch {
                ensureHealthyApiWebView(forceCheck = false)
                runOnCookieIo {
                    runCatching { ensureAuthCookiesInWebKit(MainActivity.currentWebViewCookieManager()) }
                }
            }
        }
        if (savedAccountsDeferredForKeystore && configureSavedAccountsIfReadable()) {
            activityScope.launch { SavedAccounts.recoverPendingSwitch() }
        }
        if (composerDraftsDeferredForKeystore) {
            val recoveredDrafts = prefs.getString("composer_drafts", null)
            if (!prefs.isTransientlyUnreadable("composer_drafts")) {
                composerDraftsDeferredForKeystore = false
                do_.linux.lindo.core.compose.LocalComposerDrafts.restore(recoveredDrafts)
            }
        }
        if (prefs.hasAnyTransientlyUnreadable("pending_rsa_priv_b64", "pending_rsa_nonce")) {
            val recoveredPriv = prefs.getString("pending_rsa_priv_b64", null)
            val recoveredNonce = prefs.getString("pending_rsa_nonce", null)
            if (!prefs.hasAnyTransientlyUnreadable("pending_rsa_priv_b64", "pending_rsa_nonce") &&
                !recoveredPriv.isNullOrBlank() && !recoveredNonce.isNullOrBlank()
            ) {
                UserApiKeyAuthManager.restorePendingPrivateKeyBase64(
                    recoveredPriv,
                    recoveredNonce,
                    prefs.getLong("pending_rsa_created_at", 0L)
                )
            }
        }
        if (sessionRestoreIncomplete && !UserApiKeyAuthManager.isAuthorized()) {
            restoreSessionFromDisk()
        } else if (prefs.hasAnyTransientlyUnreadable("raw_cookies", "api_key")) {
            val recoveredCookies = prefs.getString("raw_cookies", "").orEmpty()
            val recoveredApiKey = prefs.getString("api_key", null)
            val hasLiveCredentials = UserApiKeyAuthManager.hasValidWebSessionCookie() ||
                !UserApiKeyAuthManager.getApiKey().isNullOrBlank()
            if (shouldRestoreSessionAfterTransientRecovery(
                    hasLiveCredentials = hasLiveCredentials,
                    stillHasTransientError = prefs.hasAnyTransientlyUnreadable("raw_cookies", "api_key"),
                    recoveredCookies = recoveredCookies,
                    recoveredApiKey = recoveredApiKey
                )
            ) {
                restoreSessionFromDisk()
            }
        }
        GuestStartup.deferred = sessionRestoreIncomplete || prefs.hasAnyTransientlyUnreadable("raw_cookies", "api_key", "saved_accounts")
        LinuxDoRepository.resumePendingSessionCheck()
        do_.linux.lindo.core.network.NetworkPolicyEngine.consumePendingInteractiveVerify()
    }

    override fun onPause() {
        LinDoDiagnosticLogger.recordBreadcrumb("Lifecycle", "onPause")
        sampleRuntimeCookie("pause")
        lastPausedAtEpochMs = System.currentTimeMillis()
        ScreenTrackEngine.enqueueCurrentTopic()
        UserPresenceService.setAppForeground(false)
        do_.linux.lindo.core.NativeLindoCoreBridge.setForeground(false)
        postOnCookieIo {
            runCatching {
                do_.linux.lindo.ech.EchGatewayManager.recordSessionEvidence()
                do_.linux.lindo.core.compose.LocalComposerDrafts.flushPendingPersist()
                do_.linux.lindo.core.site.TopicLastViewedFloorStore.flushPendingPersist()
                currentWebViewCookieManager().flush()
                mirrorActiveCookiesToDefaultProfile()
            }
            // Explicit logout/switch owns removal. A paused, uninitialized Activity must never
            // erase a previously valid disk snapshot.
            if (activeInstance === this && !sessionRestoreIncomplete && !SavedAccounts.busy &&
                !NetworkRecoveryPolicy.androidSigningIn && UserApiKeyAuthManager.isAuthorized()) {
                persistSessionToDisk()
            }
        }
        // 切后台前主动释放仍在途的后台轮询/草稿及图片二进制拉取，杜绝 WebView 冻结后占死并发槽位
        abortPendingHttpRequests(tag = "app_paused") { meta -> meta.isBackground && meta.isRead }
        if (pendingBinaryCallbacks.isNotEmpty()) {
            val wv = apiWebView
            val binIds = pendingBinaryCallbacks.keys.toList()
            for (binId in binIds) {
                pendingBinaryCallbacks.remove(binId)?.complete(Triple(0, "", ""))
                if (wv != null) {
                    val q = JSONObject.quote(binId)
                    runCatching { wv.evaluateJavascript("if(window.__lindoCancelBinary)window.__lindoCancelBinary($q);", null) }
                }
            }
        }
        val hasTimingFlush = ScreenTrackEngine.hasPendingWork()
        pauseWebViewJob?.cancel()
        if (hasTimingFlush && UserApiKeyAuthManager.isAuthorized() && apiWebView != null) {
            pauseWebViewJob = activityScope.launch {
                try {
                    withTimeoutOrNull(500L) {
                        while (true) {
                            val batch = LinuxDoRepository.pollReadingTimings() ?: break
                            var status: Int? = null
                            try {
                                status = LinuxDoRepository.sendTopicTimings(batch)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                status = null
                            } finally {
                                ScreenTrackEngine.onBatchSendResult(batch, status)
                            }
                            if (status == null || status !in 200..299) break
                        }
                    }
                } finally {
                    if (!UserPresenceService.isForeground) {
                        runCatching { apiWebView?.onPause() }
                        runCatching { activeModalWebView?.onPause() }
                    }
                }
            }
        } else {
            runCatching { apiWebView?.onPause() }
            runCatching { activeModalWebView?.onPause() }
        }
        super.onPause()
    }

    override fun onStop() {
        abortPendingHttpRequests(tag = "app_paused") { meta -> meta.isBackground }
        super.onStop()
        iconManager.flushPendingOnBackground(isChangingConfigurations)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        UserPresenceService.markUserActivity()
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN &&
            event.keyCode != android.view.KeyEvent.KEYCODE_BACK &&
            event.keyCode != android.view.KeyEvent.KEYCODE_VOLUME_UP &&
            event.keyCode != android.view.KeyEvent.KEYCODE_VOLUME_DOWN
        ) {
            val imeOpen = runCatching {
                androidx.core.view.ViewCompat.getRootWindowInsets(window.decorView)
                    ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
            }.getOrDefault(false)
            if (imeOpen) {
                do_.linux.lindo.core.network.NetworkPolicyEngine.noteUserTyping()
            }
        }
        return try {
            super.dispatchKeyEvent(event)
        } catch (err: IllegalStateException) {
            if (isComposeWebViewKeyDispatchCrash(err)) {
                LinDoDiagnosticLogger.warn(
                    DiagnosticCategory.SYSTEM,
                    "Input",
                    "Recovered Compose/WebView key dispatch race: ${err.message.orEmpty().take(160)}"
                )
                false
            } else {
                throw err
            }
        }
    }
}

/**
 * Safe replacement for Android `org.json.JSONObject.optString`: returns [fallback] instead of literal `"null"`
 * whenever [key] is absent or mapped to `JSONObject.NULL`.
 */
internal fun JSONObject.optCleanString(key: String, fallback: String = ""): String =
    if (!has(key) || isNull(key)) fallback else optString(key, fallback)

internal fun decodeJsStringResult(raw: String?): String? {
    if (raw.isNullOrBlank() || raw == "null") return null
    return runCatching {
        val obj = JSONObject("{\"v\":$raw}")
        if (obj.isNull("v")) null else obj.optString("v")
    }.getOrNull()
}
