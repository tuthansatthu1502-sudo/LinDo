package do_.linux.lindo

import do_.linux.lindo.ui.VerificationDialogResult
import do_.linux.lindo.ui.PlatformSessionRecovery
import do_.linux.lindo.core.network.AndroidForumRead
import do_.linux.lindo.core.network.AndroidVerificationPage
import do_.linux.lindo.core.network.AndroidVerificationTarget
import do_.linux.lindo.core.network.ForumConnectionStage
import coil3.disk.directory
import do_.linux.lindo.core.network.SavedAccounts
import do_.linux.lindo.core.network.AccountSessionGate
import do_.linux.lindo.core.network.CallDeadline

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
import do_.linux.lindo.core.network.AndroidVerificationEnginePolicy
import do_.linux.lindo.core.network.AuthenticatedUserProfile
import do_.linux.lindo.core.network.CF_MITIGATED_CHALLENGE_PREFIX
import do_.linux.lindo.core.network.CfClearanceAuthority
import do_.linux.lindo.core.network.CookieSentinel
import do_.linux.lindo.core.network.ForegroundChallenge429Action
import do_.linux.lindo.core.network.NetworkPolicyEngine
import do_.linux.lindo.core.network.VerifyPresentation
import do_.linux.lindo.core.network.WebPagePurpose
import do_.linux.lindo.core.network.isCompactBrowseWebUrl
import do_.linux.lindo.core.network.webPagePurpose
import do_.linux.lindo.core.network.webPageToolbarLabel
import do_.linux.lindo.core.network.NetworkRecoveryPolicy
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.network.PlatformMediaPicker
import do_.linux.lindo.core.network.QrLoginManager
import do_.linux.lindo.core.network.UserApiKeyAuthManager
import do_.linux.lindo.core.network.accountCookieSnapshot
import do_.linux.lindo.core.network.sanitizeAndroidWebViewUserAgent
import do_.linux.lindo.ui.PlatformQrScanner
import do_.linux.lindo.core.site.LinuxDoSiteRules
import do_.linux.lindo.ui.AppAppearance
import do_.linux.lindo.ui.BrandThemeOption
import do_.linux.lindo.ui.LinDoIconBackground
import do_.linux.lindo.ui.BackNavigationBridge
import do_.linux.lindo.ui.LinDoReadRegressionPreview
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
import do_.linux.lindo.ui.LocalPalette
import do_.linux.lindo.ui.LinDoWelcomeScreen
import do_.linux.lindo.ui.VerificationModalScaffold
import do_.linux.lindo.ui.WebModalInlineBanner
import do_.linux.lindo.ui.buildLinDoPalette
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
import do_.linux.lindo.ui.PlatformWebLoginHost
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

internal data class HandoffVerifyMetadata(
    val preVerifyClearances: Set<String> = emptySet(),
    val backupClearance: String? = null,
    val backupWasChallenged: Boolean = false,
    val backupRawCfSpecs: List<String> = emptyList()
)

private fun getAllCookieValues(rawCookieHeader: String?, targetName: String): List<String> {
    if (rawCookieHeader.isNullOrBlank()) return emptyList()
    val values = mutableListOf<String>()
    rawCookieHeader.split(';').forEach { segment ->
        val trimmed = segment.trim()
        val eq = trimmed.indexOf('=')
        if (eq > 0) {
            val name = trimmed.substring(0, eq).trim()
            if (name == targetName) {
                trimmed.substring(eq + 1).trim().takeIf { it.isNotEmpty() }?.let { values += it }
            }
        }
    }
    return values
}

private fun getCookieValue(rawCookieHeader: String?, targetName: String): String? {
    return getAllCookieValues(rawCookieHeader, targetName).lastOrNull()
}

private fun hasCookieNamed(rawCookieHeader: String?, targetName: String): Boolean {
    val v = getCookieValue(rawCookieHeader, targetName) ?: return false
    return !(targetName == "_t" && v == "demo_session_token")
}

internal fun shouldApplyPreloadedWebUser(
    capturedGeneration: Long,
    currentGeneration: Long,
    accountSwitchBusy: Boolean,
    rawCookies: String,
    accountTransportBlocked: Boolean = false,
    boundWebViewGeneration: Long = 0L,
    currentWebViewGeneration: Long = 0L
): Boolean =
    capturedGeneration == currentGeneration &&
        boundWebViewGeneration == currentWebViewGeneration &&
        !accountSwitchBusy &&
        !accountTransportBlocked &&
        hasCookieNamed(rawCookies, "_t")

internal fun finalizeIncomingAuthDeepLink(
    clearPendingRsa: Boolean,
    isAuthorized: Boolean,
    prefs: KeystorePreferences,
    persistSession: () -> Unit
) {
    if (clearPendingRsa) {
        prefs.clearTransientUnreadable("pending_rsa_priv_b64", "pending_rsa_nonce")
        prefs.edit()
            .remove("pending_rsa_priv_b64")
            .remove("pending_rsa_nonce")
            .apply()
    }
    if (isAuthorized) {
        persistSession()
    }
}

private fun logSessionCookieClear(reason: String) {
    LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "CookieSweep",
        "Clearing browser session cookies (reason=$reason, sessionGen=${UserApiKeyAuthManager.sessionGeneration})")
}

private fun csrfOwnerTag(rawCookieHeader: String?): String {
    val t = getCookieValue(rawCookieHeader, "_t")?.takeUnless { it == "demo_session_token" }.orEmpty()
    val fs = getCookieValue(rawCookieHeader, "_forum_session").orEmpty()
    return if (t.isEmpty() && fs.isEmpty()) "" else "${t.hashCode()}_${t.length}_${fs.hashCode()}_${fs.length}"
}

private fun releaseNativeWebView(view: WebView, rendererGone: Boolean = false) {
    if (!NativeWebViewReleaseGuard.tryClaimRelease(view)) return
    runCatching { MainActivity.currentWebViewCookieManager().flush() }
    runCatching { view.visibility = View.GONE }
    runCatching { view.onPause() }
    runCatching { androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(view, null) }
    runCatching { (view.parent as? ViewGroup)?.removeView(view) }
    if (!rendererGone) {
        runCatching { view.stopLoading() }
        runCatching { view.setDownloadListener(null) }
        runCatching { view.removeJavascriptInterface("LinDoJsBridge") }
        runCatching { view.webChromeClient = null }
        runCatching { view.webViewClient = WebViewClient() }
        runCatching { view.loadUrl("about:blank") }
        runCatching { view.removeAllViews() }
    }
    runCatching { view.destroy() }
}

internal fun persistAndroidCommunityCustomization(
    prefs: SharedPreferences,
    custom: CustomizationPreferences
) {
    prefs.edit()
        .putBoolean("ui_show_home_motto", custom.showHomeMotto)
        .putBoolean("ui_keep_open_topics", custom.keepOpenTopics)
        .putBoolean("ui_auto_open_first_topic", custom.autoOpenFirstTopic)
        .putBoolean("ui_remember_reading_floor", custom.rememberReadingFloor)
        .putString("ui_nav_order", custom.navOrder.joinToString(",") { it.name })
        .putString("ui_discover_section_order", DiscoverSection.serialize(custom.discoverSectionOrder))
        .putBoolean("ui_hide_mascot", custom.hideMascot)
        .putBoolean("ui_expand_floor_replies_by_default", custom.expandFloorRepliesByDefault)
        .putBoolean("ui_show_exact_post_time", custom.showExactPostTime)
        .putBoolean("ui_compact_adjacent_reply_quote", custom.compactAdjacentReplyQuote)
        .putBoolean("ui_floating_refresh_button", custom.floatingRefreshButton)
        .putBoolean("ui_floating_refresh_on_right", custom.floatingRefreshOnRight)
        .putFloat("ui_floating_refresh_y_ratio", custom.floatingRefreshYRatio)
        .putBoolean("ui_vertical_floor_scrubber", custom.verticalFloorScrubber)
        .putBoolean("ui_flat_post_stream_layout", custom.flatPostStreamLayout)
        .putBoolean("ui_quick_silent_bookmark", custom.quickSilentBookmark)
        .putBoolean("ui_show_post_signatures", custom.showPostSignatures)
        .putBoolean("ui_play_animated_signatures", custom.playAnimatedSignatures)
        .putString("ui_reader_font_family", custom.readerFontFamily)
        .putInt("ui_reader_font_step", custom.readerFontStep)
        .putString("ui_reader_width_mode", custom.readerWidthMode)
        .putString("ui_reader_paper_mode", custom.readerPaperMode)
        .putBoolean("ui_open_external_links_in_app_tab", custom.openExternalLinksInAppTab)
        .putBoolean("ui_lock_phone_portrait", custom.lockPhonePortrait)
        .putBoolean("ui_pending_feed_new_topics_only", custom.pendingFeedNewTopicsOnly)
        .putString("ui_color_scheme_preset", custom.colorSchemePreset.key)
        .putString("ui_default_feed_sort", custom.defaultFeedSort)
        .putBoolean("ui_quick_immersive_reader", custom.quickImmersiveReader)
        .putBoolean("ui_default_immersive_reader", custom.defaultImmersiveReader)
        .apply()
}

internal fun restoreAndroidCommunityCustomization(prefs: SharedPreferences) {
    CommunityCustomization.restore(
        showMotto = prefs.getBoolean("ui_show_home_motto", false),
        keepTopics = prefs.getBoolean("ui_keep_open_topics", false),
        order = prefs.getString("ui_nav_order", null),
        autoOpenFirstTopic = prefs.getBoolean("ui_auto_open_first_topic", false),
        rememberReadingFloor = true,
        discoverSectionOrder = prefs.getString("ui_discover_section_order", null),
        hideMascot = prefs.getBoolean("ui_hide_mascot", false),
        floatingRefreshButton = prefs.getBoolean("ui_floating_refresh_button", false),
        floatingRefreshOnRight = prefs.getBoolean("ui_floating_refresh_on_right", true),
        floatingRefreshYRatio = prefs.getFloat("ui_floating_refresh_y_ratio", do_.linux.lindo.ui.FLOATING_REFRESH_DEFAULT_Y_RATIO),
        verticalFloorScrubber = prefs.getBoolean("ui_vertical_floor_scrubber", false),
        expandFloorRepliesByDefault = prefs.getBoolean("ui_expand_floor_replies_by_default", false),
        showExactPostTime = prefs.getBoolean("ui_show_exact_post_time", false),
        compactAdjacentReplyQuote = true,
        flatPostStreamLayout = prefs.getBoolean("ui_flat_post_stream_layout", false),
        quickSilentBookmark = prefs.getBoolean("ui_quick_silent_bookmark", false),
        showPostSignatures = prefs.getBoolean("ui_show_post_signatures", true),
        playAnimatedSignatures = prefs.getBoolean("ui_play_animated_signatures", true),
        readerFontFamily = prefs.getString("ui_reader_font_family", "sans") ?: "sans",
        readerFontStep = prefs.getInt("ui_reader_font_step", 0),
        readerWidthMode = prefs.getString("ui_reader_width_mode", "standard") ?: "standard",
        readerPaperMode = prefs.getString("ui_reader_paper_mode", "theme") ?: "theme",
        openExternalLinksInAppTab = prefs.getBoolean("ui_open_external_links_in_app_tab", true),
        lockPhonePortrait = prefs.getBoolean("ui_lock_phone_portrait", false),
        pendingFeedNewTopicsOnly = prefs.getBoolean("ui_pending_feed_new_topics_only", false),
        colorSchemePreset = prefs.getString("ui_color_scheme_preset", null),
        defaultFeedSort = prefs.getString("ui_default_feed_sort", null),
        quickImmersiveReader = prefs.getBoolean("ui_quick_immersive_reader", true),
        defaultImmersiveReader = prefs.getBoolean("ui_default_immersive_reader", false)
    )
}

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

        private const val REBUILD_ABORTED_STATUS = -2
        private const val REBUILD_ABORTED_BODY = "__REBUILD_ABORTED__"
        private const val BRIDGE_BOOTSTRAP_PATH = "/__lindo_bridge__"
        private const val BRIDGE_BOOTSTRAP_URL = "https://linux.do/__lindo_bridge__"
        private const val BRIDGE_BOOTSTRAP_HTML =
            "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta name=\"referrer\" content=\"origin\"><link rel=\"icon\" href=\"data:,\"><title>Lindo</title></head><body></body></html>"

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
        private const val NETWORK_CHANGE_DEBOUNCE_MS = 1_500L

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

        private fun clearanceInfos(cm: CookieManager, strict: Boolean): List<String> = runCatching {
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
            upgrading: Boolean = false
        ): AndroidVerificationEnginePolicy.ClearanceHygieneReport =
            runOnCookieIo {
                val cm = currentWebViewCookieManager()
                cm.setAcceptCookie(true)
                val (rawHeader, rawInfos) = clearanceSnapshot(cm, strict = upgrading)
                if (upgrading) {
                    AndroidVerificationEnginePolicy.clearanceValues(rawHeader, rawInfos)
                        .forEach { CfClearanceAuthority.noteChallenged(it) }
                }
                val report = AndroidVerificationEnginePolicy.inspectClearanceCookieHygiene(
                    rawCookieHeader = rawHeader,
                    rawCookieInfos = rawInfos,
                    isChallenged = CfClearanceAuthority::isChallenged,
                    purgeIfOnlyChallenged = upgrading || purgeIfOnlyChallenged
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

        internal suspend fun flushWebViewCookies() =
            runOnCookieIo {
                runCatching { currentWebViewCookieManager().flush() }
            }

        internal suspend fun hasHealthyUnchallengedClearanceInWebView(
            excluding: Set<String> = emptySet()
        ): Boolean =
            AndroidVerificationEnginePolicy.hasUsableClearance(
                readCurrentClearanceValues(), excluding, CfClearanceAuthority::isChallenged
            )

        @Volatile
        private var activeWebViewProfileName: String = androidx.webkit.Profile.DEFAULT_PROFILE_NAME

        @Volatile
        private var activeProfileCookieManager: CookieManager? = null

        @Volatile
        private var rotatedProfileSeq: Int = 0

        @Volatile
        private var lastProfileRotateAtMs: Long = 0L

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

        /** 单实例静默→前台原位升舱暂存池：防止静默验证检测到交互式 Turnstile 后销毁并二次重载 `/challenge` */
        @Volatile
        private var handoffVerifyWebView: WebView? = null
        @Volatile
        private var handoffVerifyWebViewAtMs: Long = 0L
        @Volatile
        private var handoffVerifyTransportSig: String = ""
        @Volatile
        private var handoffVerifyMetadata: HandoffVerifyMetadata = HandoffVerifyMetadata()
        @Volatile
        private var lastTakenHandoffMetadata: HandoffVerifyMetadata? = null
        private val modalSessionNonceCounter = java.util.concurrent.atomic.AtomicLong(1L)

        /** 仅在 androidInstrumentedTest 中使用的内存级拦截钩子；生产环境恒为 null，绝不触碰系统网络或 VPN。 */
        @Volatile
        internal var webViewTestInterceptor: WebViewTestInterceptor? = null

        /** 仅在测试中记录首轮挑战提交跳转后（`postChallengeNavCount >= 1`）完成前遮罩意外提前跌落的次数。 */
        @Volatile
        internal var postChallengeMaskDropCountForTest: Int = 0

        internal fun nextModalSessionNonce(): Long = modalSessionNonceCounter.getAndIncrement()
        internal fun currentModalSessionNonceForTest(): Long = modalSessionNonceCounter.get() - 1L
        internal fun isApiWebViewReadyForTest(): Boolean {
            val inst = activeInstance ?: return false
            return inst.apiWebView != null && inst.apiWebViewReady.isCompleted && inst.apiWebViewOriginHealthy
        }
        internal fun currentApiWebViewGenerationForTest(): Long = activeInstance?.apiWebViewGeneration ?: 0L

        internal fun isParkedLoginWebView(wv: WebView?): Boolean =
            wv != null && activeInstance?.parkedLoginWebView === wv

        internal fun discardParkedLoginWebView(reason: String) {
            activeInstance?.releaseParkedLoginWebView(reason)
        }

        internal fun discardHandoffVerifyWebView() {
            handoffVerifyMetadata = HandoffVerifyMetadata()
            lastTakenHandoffMetadata = null
            val prev = handoffVerifyWebView ?: return
            handoffVerifyWebView = null
            handoffVerifyTransportSig = ""
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                runCatching { releaseNativeWebView(prev) }
            } else {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    runCatching { releaseNativeWebView(prev) }
                }
            }
        }

        internal fun stashHandoffVerifyWebView(
            wv: WebView,
            preVerifyClearances: Set<String> = emptySet(),
            backupClearance: String? = null,
            backupWasChallenged: Boolean = false,
            backupRawCfSpecs: List<String> = emptyList()
        ) {
            val prev = handoffVerifyWebView
            if (prev != null && prev !== wv) {
                runCatching { releaseNativeWebView(prev) }
            }
            (wv.parent as? ViewGroup)?.removeView(wv)
            handoffVerifyWebView = wv
            handoffVerifyWebViewAtMs = System.currentTimeMillis()
            handoffVerifyTransportSig = activeInstance?.activeTransportSignature.orEmpty()
            handoffVerifyMetadata = HandoffVerifyMetadata(
                preVerifyClearances = preVerifyClearances,
                backupClearance = backupClearance,
                backupWasChallenged = backupWasChallenged,
                backupRawCfSpecs = backupRawCfSpecs
            )
            // 8s 安全 TTL：若前台弹窗因用户切走/取消未接管，自动回收防止 WebView 泄漏或复用过期挑战态
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                if (handoffVerifyWebView === wv && System.currentTimeMillis() - handoffVerifyWebViewAtMs >= 7_500L) {
                    handoffVerifyWebView = null
                    handoffVerifyTransportSig = ""
                    handoffVerifyMetadata = HandoffVerifyMetadata()
                    runCatching { releaseNativeWebView(wv) }
                }
            }, 8_000L)
        }

        internal fun takeHandoffVerifyWebView(): WebView? {
            val wv = handoffVerifyWebView ?: return null
            val savedSig = handoffVerifyTransportSig
            val savedMeta = handoffVerifyMetadata
            handoffVerifyWebView = null
            handoffVerifyTransportSig = ""
            handoffVerifyMetadata = HandoffVerifyMetadata()
            val curSig = activeInstance?.activeTransportSignature.orEmpty()
            val sigChanged = savedSig.isNotEmpty() && curSig.isNotEmpty() && savedSig != curSig
            if (System.currentTimeMillis() - handoffVerifyWebViewAtMs > 8_000L || sigChanged) {
                lastTakenHandoffMetadata = null
                runCatching { releaseNativeWebView(wv) }
                return null
            }
            lastTakenHandoffMetadata = savedMeta
            (wv.parent as? ViewGroup)?.removeView(wv)
            return wv
        }

        internal fun consumeLastTakenHandoffMetadata(): HandoffVerifyMetadata? {
            val saved = lastTakenHandoffMetadata
            lastTakenHandoffMetadata = null
            return saved
        }

        /**
         * 严格按白名单仅迁移 Discourse 账号会话 Cookie（`_t` / `_forum_session` / `authentication_data`），
         * 并逐条 await `ValueCallback<Boolean>` 后再 `flush()`；
         * **严禁手工合成或回写 `cf_clearance` / `__cf_bm` / `_cfuvid`**，避免丢失 CHIPS `Partitioned` 属性导致持续 403！
         */
        internal suspend fun copySessionCookiesInto(sourceRaw: String, targetCm: CookieManager) {
            withContext(cookieIoDispatcher) {
                runCatching {
                    targetCm.setAcceptCookie(true)
                    val merged = LinkedHashMap<String, String>()
                    if (sourceRaw.isNotBlank()) {
                        sourceRaw.split(';').forEach { segment ->
                            val trimmed = segment.trim()
                            val eq = trimmed.indexOf('=')
                            if (eq > 0) {
                                val name = trimmed.substring(0, eq).trim()
                                val value = trimmed.substring(eq + 1).trim()
                                if (name.isNotEmpty() && value.isNotEmpty() &&
                                    do_.linux.lindo.core.network.NetworkPolicyEngine.isSessionCookieAllowedForProfileMigration(name)
                                ) {
                                    merged[name] = value
                                }
                            }
                        }
                    }
                    CookieSentinel.resolveWinningCookies(targetHost = "linux.do").forEach { (name, cookie) ->
                        if (name.isNotBlank() && cookie.value.isNotBlank() &&
                            cookie.value != "demo_session_token" &&
                            do_.linux.lindo.core.network.NetworkPolicyEngine.isSessionCookieAllowedForProfileMigration(name)
                        ) {
                            merged.putIfAbsent(name, cookie.value)
                        }
                    }
                    for ((name, value) in merged) {
                        if (value == "demo_session_token") continue
                        val cookieStr = "$name=$value; Path=/; Max-Age=5184000; Secure; HttpOnly; SameSite=Lax"
                        withTimeoutOrNull(3_000L) {
                            suspendCancellableCoroutine<Unit> { cont ->
                                targetCm.setCookie("https://linux.do", cookieStr) {
                                    if (cont.isActive) cont.resume(Unit)
                                }
                            }
                        }
                    }
                    targetCm.flush()
                }
            }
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
    private val verificationTarget = AndroidVerificationTarget()
    @Volatile private var verificationPage: AndroidVerificationPage? = null
    private var lastCompletedVerificationWindow = 0L
    private var passedWebSession: Long? = null
    private val iconManager by lazy { AndroidAppIconManager(this) }

    private val prefs by lazy {
        KeystorePreferences(applicationContext)
    }
    private val screenTrackPrefs by lazy {
        applicationContext.getSharedPreferences("lindo_screen_track_v1", MODE_PRIVATE)
    }
    @Volatile
    private var lastRestoredTimingsOwnerKey: String? = null
    @Volatile
    private var savedAccountsDeferredForKeystore = false
    @Volatile private var sessionRestoreIncomplete = false
    @Volatile
    private var composerDraftsDeferredForKeystore = false

    // 常驻同源 Chromium WebView 引擎：共享 BoringSSL JA3/JA4 指纹、cf_clearance、_t 与 CSRF Token
    @Volatile
    internal var apiWebView: WebView? = null
    @Volatile
    private var apiWebViewGeneration: Long = 0L
    private var apiWebViewHost: android.widget.FrameLayout? = null
    @Volatile
    private var apiWebViewReady = CompletableDeferred<Boolean>()
    private val apiWebViewDocEpoch = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    private var apiWebViewOriginHealthy: Boolean = false
    @Volatile private var apiMainDocumentCommitted = false
    @Volatile private var apiMainDocumentFailed = false
    @Volatile
    private var apiWebViewCommitSignal: CompletableDeferred<Boolean>? = null
    // Only callbacks following the requested main-frame navigation can release its barrier.
    private var restoreNavigationStarted = false
    private val rebuildApiWebViewMutex = kotlinx.coroutines.sync.Mutex()
    private val apiWebViewNavMutex = kotlinx.coroutines.sync.Mutex()
    @Volatile
    private var apiWebViewNavBarrier: CompletableDeferred<Boolean>? = null
    private val consecutiveBridgeFailures = java.util.concurrent.atomic.AtomicInteger(0)
    // A JS callback with status 0 proves only that the renderer is alive.
    // Confine failure accounting and the last idle check to the main thread.
    private val fetchFailures = do_.linux.lindo.core.network.TimeoutBlackholeDetector(rotateCooldownMs = 60_000L)
    private var failureAccount = -1L
    private var recoveryStartedMs: Long? = null
    @Volatile
    private var lastApiWebViewRebuildAtMs: Long = 0L
    @Volatile
    private var lastApiWebViewRouteSignature: String = ""
    @Volatile
    private var pendingTransportRecycleOnNextUse: Boolean = false
    @Volatile
    private var pendingTransportRecycleReason: String = "network_changed_recycle"

    private fun armPendingTransportRecycle(reason: String) {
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
    private data class PendingHttpMeta(
        val isBackground: Boolean,
        val isRead: Boolean,
        val createdAtWallMs: Long,
        val docEpoch: Long = 0L,
        @Volatile var loggedOut: Boolean = false
    )
    private data class PendingHttpEdgeMeta(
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
    private val pendingHttpCallbacks = ConcurrentHashMap<String, CompletableDeferred<Pair<Int, String>>>()
    private val pendingHttpMeta = ConcurrentHashMap<String, PendingHttpMeta>()
    private val pendingHttpRetryAfter = ConcurrentHashMap<String, String>()
    private val pendingHttpEdgeMeta = ConcurrentHashMap<String, PendingHttpEdgeMeta>()
    private val pendingBinaryCallbacks = ConcurrentHashMap<String, CompletableDeferred<Triple<Int, String, String>>>()
    private val pendingBootstrapCallbacks = ConcurrentHashMap<String, CompletableDeferred<String>>()
    private val pendingUploadPayloads = ConcurrentHashMap<String, ByteArray>()
    private val sessionBootstrapMutex = kotlinx.coroutines.sync.Mutex()
    // delay/setCookie yield even on the single cookie thread. Serialize the complete repair.
    private val authCookieRestoreMutex = kotlinx.coroutines.sync.Mutex()
    @Volatile
    private var activeSessionBootstrapDeferred: CompletableDeferred<Boolean>? = null
    @Volatile
    internal var lastVerifyCookieSyncJob: kotlinx.coroutines.Job? = null
    private val replySessionTrace = ReplySessionTrace()

    internal suspend fun awaitVerifyCompletionCookieSync(timeoutMs: Long = 2_500L) {
        val job = lastVerifyCookieSyncJob ?: return
        if (job.isActive) {
            withTimeoutOrNull(timeoutMs) { job.join() }
        }
    }

    private suspend fun awaitReplySessionSync(request: String, deadline: CallDeadline?): Boolean {
        var job = lastVerifyCookieSyncJob ?: return true
        if (job.isCompleted) return true
        LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "ReplySession", "Waiting for cookie sync (request=$request)")
        val budget = deadline ?: CallDeadline.forRequest(isRead = false, isBackground = false)
        return withTimeoutOrNull(budget.remainingMs()) {
            while (!job.isCompleted) {
                job.join()
                job = lastVerifyCookieSyncJob ?: break
            }
            true
        } ?: false
    }

    // 控制同源 Chromium WebView 并发槽位（对齐真实浏览器节流节奏，防止多路并发 fetch 触发 Cloudflare 瞬时突发挑战或挤占同源连接池）：
    // - 前台交互请求专享 3 路并发槽位，后台静默预取/曝光上报隔离在独立 2 路槽位；
    // - 同源二进制图片桥接收敛为总并发上限 3 路（2+1+2 分车道），杜绝连续快刷多帖时同源 fetch 齐射冲撞 Cloudflare challenge-429。
    private val webViewForegroundHttpSemaphore = kotlinx.coroutines.sync.Semaphore(3)
    private val webViewBackgroundHttpSemaphore = kotlinx.coroutines.sync.Semaphore(2)
    private val webViewTotalBinarySemaphore = kotlinx.coroutines.sync.Semaphore(3)
    private val webViewEmojiSemaphore = kotlinx.coroutines.sync.Semaphore(2)
    private val webViewAvatarSemaphore = kotlinx.coroutines.sync.Semaphore(1)
    private val webViewMediaSemaphore = kotlinx.coroutines.sync.Semaphore(2)
    private val silentTimingReqIds = ConcurrentHashMap.newKeySet<String>()
    /** 用户点开「安全校验中…」胶囊：请求静默轮次立即把同一 WebView 交棒给验证面板 */
    @Volatile
    private var silentPanelRequested: Boolean = false
    /** 首个前台等待者加入当前静默轮次的时间（0 = 当前轮次纯后台预热） */
    private val silentForegroundJoinedAtMs = java.util.concurrent.atomic.AtomicLong(0L)
    /** 是否有主动前台写请求（发帖/回复/助力等）加入当前验证轮次 */
    private val silentForegroundWriteJoined = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun checkIsUserActivelyTypingNow(nowMs: Long = System.currentTimeMillis()): Boolean {
        val owner = UserApiKeyAuthManager.currentUser?.username.orEmpty()
        val latestDraftMs = if (owner.isNotBlank()) {
            runCatching {
                do_.linux.lindo.core.compose.LocalComposerDrafts.all(owner).maxOfOrNull { it.updatedAt } ?: 0L
            }.getOrDefault(0L)
        } else 0L
        return do_.linux.lindo.core.network.NetworkPolicyEngine.isUserActivelyTyping(
            nowMs = nowMs,
            latestDraftUpdatedAtMs = latestDraftMs
        )
    }
    private var silentVerifyHost: android.widget.FrameLayout? = null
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
                    callback(Result.failure(IllegalStateException("Không nhận diện được mã QR hợp lệ trong ảnh")))
                }
            }
        }
    }

    private var connectivityCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile
    private var activeValidatedNetworkHandle: Long = 0L
    @Volatile
    private var activeTransportSignature: String = ""
    @Volatile
    private var hadNetworkInterruption: Boolean = false
    @Volatile
    private var lastNetworkRestoreNotifyAtMs: Long = 0L
    @Volatile
    private var trailingNetworkRestoreJob: Job? = null
    @Volatile
    private var networkChangeDebounceJob: Job? = null
    @Volatile
    private var physicalUplinkDebounceJob: Job? = null
    @Volatile
    private var lastCommittedEffectiveNetSig: String = ""
    @Volatile
    private var lastCommittedPhysicalTransports: String = ""
    @Volatile
    private var pendingVpnRouteFlipped: Boolean = false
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
                else android.widget.Toast.makeText(applicationContext, "Bộ cài không vượt qua kiểm tra. Vui lòng tải lại.", android.widget.Toast.LENGTH_LONG).show()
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
        if (!launched) return Result.failure(IllegalStateException("Không thể mở trình chọn nơi lưu tệp của hệ thống"))
        val targetUri = try {
            withTimeoutOrNull(120_000L) { deferred.await() }
        } finally {
            if (pendingSafImageSaveDeferred === deferred) {
                pendingSafImageSaveDeferred = null
            }
        } ?: return Result.failure(IllegalStateException("Đã hủy lưu ảnh"))
        return withContext(Dispatchers.IO) {
            runCatching {
                contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: error("Không thể ghi vào vị trí đã chọn")
                "Đã lưu ảnh vào vị trí đã chọn"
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
                    cb(true, "Đã xuất tài liệu Markdown")
                } else {
                    cb(false, "Xuất thất bại: ${writeResult.exceptionOrNull()?.message ?: "lỗi ghi tệp"}")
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
                if (truncatedCount > 0) add("Mỗi lần chọn tối đa $maxFileCount tệp, đã bỏ qua $truncatedCount tệp")
                if (oversizeCount > 0) add("Đã bỏ qua $oversizeCount tệp vượt giới hạn 20MB")
                if (batchLimitSkippedCount > 0) add("Đã đạt giới hạn bộ nhớ 36MB mỗi lượt, đã bỏ qua $batchLimitSkippedCount tệp")
                if (oomOccurred) add("Không đủ bộ nhớ, đã dừng tải các ảnh còn lại")
                if (failedCount > 0) add("Không đọc được $failedCount tệp")
            }
            withContext(Dispatchers.Main) {
                if (picked.isNotEmpty()) {
                    callback(picked)
                    if (notices.isNotEmpty()) {
                        android.widget.Toast.makeText(
                            this@MainActivity,
                            notices.joinToString("; "),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                } else {
                    val emptyMsg = notices.joinToString("; ").ifBlank { "Không đọc được tệp đã chọn hoặc tệp vượt giới hạn 20MB" }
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

    private fun observeRuntimeCookie(cm: CookieManager, header: String?, stage: String) {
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

    private fun recordSessionBoundary(
        request: String, generation: Long, webViewGen: Long, probe: String?, status: Int,
        edge: PendingHttpEdgeMeta?, sentT: String?, sentRtTag: String, initial: String, final: String,
        reread: Boolean, loggedOut: Boolean, challenge: Boolean, background: Boolean, concurrent: Int
    ) {
        val afterT = getCookieValue(final, "_t")
        val afterRtTag = LinDoDiagnosticLogger.secretTag("rt", getCookieValue(final, "_rt"))
        val reportedLogout = edge?.loggedOutHeader ?: loggedOut
        if (probe == null && !reportedLogout && !challenge && status !in setOf(401, 403, 429) &&
            !reread && sentT == afterT && sentRtTag == afterRtTag) return
        val ray = edge?.cfRay?.takeIf { it.matches(Regex("[0-9a-fA-F]{12,32}(-[A-Z]{3})?")) }.orEmpty()
        val matched = do_.linux.lindo.ech.EchGatewayManager.recordSessionEvidence(ray)
        val snapshot = CookieSentinel.resolveWinningCookies()["_t"]?.value
        fun tag(t: String?) = LinDoDiagnosticLogger.secretTag("t", t)
        LinDoDiagnosticLogger.info(
            DiagnosticCategory.AUTH, "SessionBoundary",
            "$request status=$status check=${probe ?: "none"} account=${LinDoDiagnosticLogger.accountTag()} " +
                "gen=$generation wv=$webViewGen bg=$background target=${edge?.targetDispatched ?: "unknown"} " +
                "source=${edge?.responseSource ?: "unknown"} cfRay=${ray.ifEmpty { "unknown" }} " +
                "wire=${if (matched) "matched" else "unobserved"}",
            "atDispatch=${tag(sentT)} firstRead=${tag(getCookieValue(initial, "_t"))} reread=$reread " +
                "after=${tag(afterT)} snapshot=${tag(snapshot)} rt=$sentRtTag->$afterRtTag " +
                "emptyHeader=${final.isBlank()} tCount=${getAllCookieValues(final, "_t").size} " +
                "loggedOutHeader=$reportedLogout challenge=$challenge concurrent=$concurrent " +
                "pending=${LinuxDoRepository.isBrowserSessionPending()} proxy=${do_.linux.lindo.ech.EchGatewayManager.proxyOverrideDiagnosticTag()}"
        )
    }

    private fun sampleRuntimeCookie(stage: String) {
        activityScope.launch(cookieIoDispatcher) {
            val cm = currentWebViewCookieManager()
            runCatching { cm.getCookie("https://linux.do") }.onSuccess { observeRuntimeCookie(cm, it, stage) }
        }
    }

    private var lastObservedCookieSnapshot: String = ""
    private var lastCookieFlushEpochMs: Long = 0L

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
            val isTiming = silentTimingReqIds.contains(reqId)
            val reqMeta = pendingHttpMeta[reqId]

            if (status in 200..299 && !isChallengeMitigated) {
                do_.linux.lindo.core.network.NetworkPolicyEngine.timeoutBlackholeDetector.noteHealthyResponse()
                if (!isTiming) {
                    do_.linux.lindo.core.network.NetworkPolicyEngine.apiTokenBucket.onSuccess2xx()
                    // Only the repository can validate the expected API payload and dispatch
                    // epoch together. Clearing here would invalidate that same successful read.
                }
            }
            // Logout headers are also returned with 401/403. The waiting request
            // checks the response source, WebView generation and credential.
            if (isPendingActive && !isChallengeMitigated && loggedOutHeader.trim().equals("true", true)) {
                reqMeta?.loggedOut = true
            }

            // 403 / 429 / 5xx 只要带真实 `cf-mitigated: challenge` 信号且非源站 JSON 响应体一律如实打标，
            // 同时对所有 429（含 Cloudflare 速率挑战型 429）触发 AIMD 令牌桶降速；
            // 仅将前台读取或全局边缘 429 写入全局 serverWaitDeadline，避免后台请求或单动作写限流（如点赞/发帖 30 分钟冷却）毒化首页横幅。
            if (isPendingActive && status == 429 && (isTiming || reqMeta?.isBackground == true)) {
                LinuxDoRepository.recordBackgroundReadRateLimit(retryAfter, if (isChallengeMitigated) null else body)
            }
            if (isPendingActive && !isTiming) {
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
        fun onSessionBootstrapResult(reqId: String, payloadJson: String) {
            pendingBootstrapCallbacks.remove(reqId)?.complete(payloadJson)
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
                runCatching { MainActivity.currentWebViewCookieManager().flush() }
            } else {
                LinuxDoRepository.updateCsrfToken(null)
            }
        }

        @JavascriptInterface
        fun onBootstrapChallengeDetected() {
            apiWebViewBootstrapChallenged = true
            LinuxDoRepository.updateCsrfToken(null)
        }

        @JavascriptInterface
        fun onPreloadedUserDetected(userJson: String) {
            val capturedGeneration = UserApiKeyAuthManager.sessionGeneration
            if (userJson.isBlank() ||
                boundWebViewGeneration != apiWebViewGeneration ||
                SavedAccounts.busy ||
                SavedAccounts.blocked
            ) {
                return
            }
            runCatching {
                val u = JSONObject(userJson)
                val cleanUsername = u.optCleanString("username").trim()
                if (cleanUsername.isNotBlank() && cleanUsername != "linuxdo_user") {
                    val userId = u.optInt("id", 0)
                    val displayName = u.optCleanString("name").trim().ifBlank { cleanUsername }
                    val rawTpl = u.optCleanString("avatar_template")
                    val avatarUrl = LinuxDoSiteRules.resolveStaticAvatarUrl(rawTpl, 120)
                    val rawAnimatedAvatar = LinuxDoSiteRules.resolveAnimatedAvatarUrl(u.optCleanString("animated_avatar"))
                    val trustLevel = u.optInt("trust_level", 1)
                    val title = u.optCleanString("title").trim()
                    activityScope.launch {
                        if (boundWebViewGeneration != apiWebViewGeneration ||
                            capturedGeneration != UserApiKeyAuthManager.sessionGeneration ||
                            SavedAccounts.busy ||
                            SavedAccounts.blocked || !UserApiKeyAuthManager.isAuthorized()
                        ) {
                            return@launch
                        }
                        val rawCookies = runOnCookieIo {
                            MainActivity.currentWebViewCookieManager().getCookie("https://linux.do").orEmpty()
                        }
                        if (!shouldApplyPreloadedWebUser(
                                capturedGeneration = capturedGeneration,
                                currentGeneration = UserApiKeyAuthManager.sessionGeneration,
                                accountSwitchBusy = SavedAccounts.busy,
                                rawCookies = rawCookies,
                                accountTransportBlocked = SavedAccounts.blocked,
                                boundWebViewGeneration = boundWebViewGeneration,
                                currentWebViewGeneration = apiWebViewGeneration
                            )
                        ) {
                            return@launch
                        }
                        val animatedAvatar = rawAnimatedAvatar
                            ?: UserApiKeyAuthManager.currentUser?.takeIf { it.username.equals(cleanUsername, true) }?.animatedAvatar
                        CookieSentinel.syncFromAuthoritativeBrowserCookieString(rawCookies)
                        UserApiKeyAuthManager.recordWebSessionLogin(
                            username = cleanUsername,
                            displayName = displayName,
                            avatarUrl = avatarUrl,
                            trustLevel = trustLevel,
                            userId = userId,
                            animatedAvatar = animatedAvatar,
                            userTitle = title
                        )
                    }
                }
            }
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
        AppUpdateManager.cacheDirProvider = { java.io.File(cacheDir, "updates") }
        activityScope.launch(Dispatchers.IO) {
            AppUpdateManager.cleanupObsoleteCache()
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
                        error("Chữ ký bản thử nghiệm cũ không khớp nên không thể cài đè. Gói cài mới đã được lưu vào thư mục «Tải xuống», hãy gỡ bản cũ rồi cài lại (các bản sau có thể nâng cấp trực tiếp)")
                    } else {
                        error("Chữ ký bản thử nghiệm cũ không khớp, hãy gỡ bản cũ rồi tải và cài bản mới (các bản sau có thể nâng cấp trực tiếp)")
                    }
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                    !packageManager.canRequestPackageInstalls()
                ) {
                    pendingApkInstall = apkFile to expected
                    runOnUiThread {
                        android.widget.Toast.makeText(
                            applicationContext,
                            "Hãy cho phép cài ứng dụng không rõ nguồn, sau khi cấp quyền sẽ tự tiếp tục nâng cấp",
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
        ScreenTrackEngine.ownerUsernameProvider = {
            UserApiKeyAuthManager.currentUser?.username?.trim()?.takeIf { it.isNotEmpty() && it != "linuxdo_user" }
        }
        ScreenTrackEngine.onPersistPendingQueue = { ownerKey, json ->
            runCatching {
                val storageKey = "pending_v1_${ownerKey.lowercase()}"
                val editor = screenTrackPrefs.edit()
                if (json.isNullOrBlank()) editor.remove(storageKey) else editor.putString(storageKey, json)
                editor.apply()
            }
        }
        restoreSessionFromDisk()
        restorePendingTimingsForActiveAccount()
        val prevAuthChangedForTimings = UserApiKeyAuthManager.onAuthStateChanged
        UserApiKeyAuthManager.onAuthStateChanged = {
            prevAuthChangedForTimings?.invoke()
            restorePendingTimingsForActiveAccount()
        }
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

        // Initialize BoringSSL ECH + DoH + physical-socket gateway before booting the shared WebView.
        do_.linux.lindo.ech.EchGatewayManager.initialize(applicationContext) {
            armPendingTransportRecycle("network_changed_recycle")
            runOnUiThread {
                abortPendingHttpRequests("ech_route_changed") { true }
            }
            // Coalesce briefly (800ms) with NetMonitor's 1.5s debounce so a single network/VPN flip
            // does not trigger two separate recovery waves (t≈100ms + t≈2.5s).
            dispatchNetworkRestoreRecycle(coalesceDelayMs = 800L)
        }
        initPersistentApiWebView()

        // 3. 注册系统浏览器 & Chrome Custom Tabs 隔离跳转桥接器（LD-027 防自环 + LD-028 CustomTabs 外链隔离 + LD-025 话题导出）
        UserApiKeyAuthManager.openExternalUrlLauncher = { url: String ->
            launchExternalOrInAppCustomTabUrl(url)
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
                    onResult(false, "Không thể mở hộp thoại lưu của hệ thống: ${err.message ?: "lỗi không xác định"}")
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
                onResult(Result.failure(IllegalStateException(err.message ?: "Không thể mở thư viện ảnh")))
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
            persistSessionToDisk()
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
        do_.linux.lindo.ui.PlatformSessionRecovery.verifySession = {
            verifyInteractiveChallengeSession()
        }
        // Keep PlatformSessionRecovery.checkForumConnection = null in Android production runtime (matching Desktop):
        // once Cloudflare verification confirms a rotated cf_clearance or clean origin pass, release waiters immediately
        // without blocking on a redundant secondary /latest.json GET gate!
        PlatformSessionRecovery.checkForumConnection = null
        do_.linux.lindo.ui.PlatformSessionRecovery.onExpandVerifyPill = {
            do_.linux.lindo.core.network.NetworkPolicyEngine.clearUserDismissedVerify()
            do_.linux.lindo.core.network.NetworkPolicyEngine.verifyCoordinator.clearCooldownForManualVerify()
            if (do_.linux.lindo.core.network.NetworkPolicyEngine.verifyCoordinator.isActive()) {
                // 静默轮次进行中：标记请求升舱，同时启动 verifyInteractiveChallengeSession 合流兜底，
                // 杜绝静默轮次刚退出探测循环尚未 finishFlight 时点击被静默吞掉！
                silentPanelRequested = true
            }
            activityScope.launch { verifyInteractiveChallengeSession() }
        }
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
                verificationPage = null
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

        // 5. 注册内置 WebView 登录器
        PlatformWebLoginHost.webLoginRenderer = { initialUrl, onDismiss, onLoginSuccess, onNoChallenge ->
            val window = remember(initialUrl) { MainActivity.nextModalSessionNonce() }
            val verifying = webPagePurpose(initialUrl) == WebPagePurpose.VERIFICATION
            val pendingPage = remember(window) {
                verificationPage?.takeIf { verifying && it.account == UserApiKeyAuthManager.sessionGeneration }
            }
            val effectiveVerifyPageUrl = remember(window) {
                do_.linux.lindo.ui.PlatformSessionRecovery.preferredVerifyPageUrl ?: pendingPage?.url
            }
            AndroidWebLoginModal(initialUrl, onDismiss = {
                if (verifying) {
                    verificationPage = null
                    do_.linux.lindo.ui.PlatformSessionRecovery.preferredVerifyPageUrl = null
                }
                onDismiss()
            }, onLoginSuccess = { view ->
                if (verifying) {
                    lastCompletedVerificationWindow = window
                    verificationPage = null
                    do_.linux.lindo.ui.PlatformSessionRecovery.preferredVerifyPageUrl = null
                }
                replySessionTrace.windowCompleted(window, view)
                if (!verifying) {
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
                }
                val cm = MainActivity.currentWebViewCookieManager()
                val verifySessionGen = UserApiKeyAuthManager.sessionGeneration
                if (!verifying && view != null) {
                    parkAuthenticatedLoginWebViewForSettle(view, verifySessionGen)
                }
                val syncJob = activityScope.launch(cookieIoDispatcher) {
                    if (verifySessionGen != UserApiKeyAuthManager.sessionGeneration || SavedAccounts.busy) return@launch
                    cm.flush()
                    do_.linux.lindo.ech.EchGatewayManager.recordSessionEvidence()
                    val cookies = cm.getCookie("https://linux.do/").orEmpty()
                    if (cookies.isNotEmpty() && verifySessionGen == UserApiKeyAuthManager.sessionGeneration && !SavedAccounts.busy) {
                        if (verifying && !hasCookieNamed(cookies, "_t")) {
                            val saved = CookieSentinel.resolveWinningCookies()["_t"]?.value
                            if (LinuxDoRepository.noteBrowserSessionLoss(saved, verifySessionGen, sessionDenied = false)) {
                                LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "SessionCheck",
                                    "Browser _t missing at verification completion, checking saved session")
                            }
                        }
                        CookieSentinel.syncFromAuthoritativeBrowserCookieString(
                            cookies,
                            verified = true,
                            allowAuthCookies = !verifying || UserApiKeyAuthManager.isAuthorized()
                        )
                    }
                    if (verifySessionGen == UserApiKeyAuthManager.sessionGeneration && !SavedAccounts.busy) {
                        persistSessionToDisk()
                    }
                }
                lastVerifyCookieSyncJob = syncJob
                if (verifying) {
                    activityScope.launch {
                        withTimeoutOrNull(2_500L) { syncJob.join() }
                        if (verifySessionGen == UserApiKeyAuthManager.sessionGeneration && !SavedAccounts.busy) {
                            do_.linux.lindo.core.network.NetworkPolicyEngine.backgroundChallengeTracker.reset()
                            do_.linux.lindo.core.network.NetworkPolicyEngine.resetReadingSyncChallengeState()
                            do_.linux.lindo.core.connect.ScreenTrackEngine.clearSendBlock()
                            refreshApiWebViewOriginAfterVerify(forceReload = false)
                            if (!NetworkPolicyEngine.verifyCoordinator.isActive()) {
                                LinuxDoRepository.resumePendingSessionCheck(afterVerification = true)
                            }
                            LinuxDoRepository.drainPendingNotificationReadsAsync()
                            LinuxDoRepository.drainPendingChatReadsAsync()
                        }
                    }
                }
                passedWebSession = window
                onLoginSuccess()
            }, onLaunchFileChooser = ::launchWebFileChooser, verifyPageUrl = effectiveVerifyPageUrl,
                pendingPage = pendingPage,
                onOriginReachedWithoutChallenge = {
                    verificationPage = null
                    PlatformSessionRecovery.preferredVerifyPageUrl = null
                    onNoChallenge()
                })
        }

        // 6. 注册异步 Promise 级 WebView HTTP 执行器与 JSON 兜底器 + 媒体文件选择器与 Multipart 上传器
        UserApiKeyAuthManager.webViewHttpExecutor = { url, method, formParams, headers ->
            AccountSessionGate.read { executeHttpViaWebViewBridge(url, method, formParams, headers) }
        }
        UserApiKeyAuthManager.webViewJsonFetcher = { targetUrl ->
            AccountSessionGate.read { executeHttpViaWebViewBridge(targetUrl, "GET", null, emptyMap())?.second }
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
            AccountSessionGate.read { executeMultipartUploadViaWebViewBridge(fileName, mimeType, rawBytes) }
        }
        PlatformMediaPicker.webViewUploadExecutor = { fileName, mimeType, base64Bytes ->
            AccountSessionGate.read { executeMultipartUploadViaWebViewBridge(fileName, mimeType, base64Bytes) }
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
                            addPlatformImageDecoders = {
                                if (android.os.Build.VERSION.SDK_INT >= 28) add(coil3.gif.AnimatedImageDecoder.Factory())
                                else add(coil3.gif.GifDecoder.Factory())
                            }
                        )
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

    private fun attachApiWebViewInTinyHost(wv: WebView) {
        if (wv !== apiWebView) return
        if (isFinishing || isDestroyed) return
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
            host.addView(wv, android.widget.FrameLayout.LayoutParams(viewportW, viewportH))
        }
    }

    private suspend fun recoverFetchTimeoutIfNeeded() {
        if (fetchFailures.shouldRotateProfile(android.os.SystemClock.elapsedRealtime())) {
            rebuildApiWebView("fetch_timeout", force = true, expectedGeneration = apiWebViewGeneration)
        }
    }

    private suspend fun rebuildApiWebView(
        reason: String,
        force: Boolean = false,
        expectedGeneration: Long? = null
    ): Boolean {
        if (isFinishing || isDestroyed) return false
        return rebuildApiWebViewMutex.withLock {
            if (isFinishing || isDestroyed) return@withLock false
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
                        pendingHttpCallbacks.isNotEmpty() || pendingBinaryCallbacks.isNotEmpty() ||
                            pendingBootstrapCallbacks.isNotEmpty() -> "in_flight"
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
                consecutiveBridgeFailures.set(0)
                val pendingHttpCount = pendingHttpCallbacks.size
                android.util.Log.i("LinDoNetwork", "Rebuilding persistent API WebView ($reason)")
                LinDoDiagnosticLogger.warn(
                    DiagnosticCategory.NETWORK,
                    "WebViewBridge",
                    "Rebuild apiWebView (reason=$reason, gen=$apiWebViewGeneration, abortedHttp=$pendingHttpCount, proxyOverride=${do_.linux.lindo.ech.EchGatewayManager.proxyOverrideDiagnosticTag()}, net=${activeTransportSignature.ifBlank { "none" }})"
                )
                runCatching {
                    val cm = MainActivity.currentWebViewCookieManager()
                    cm.flush()
                    val cookies = cm.getCookie("https://linux.do").orEmpty()
                    if (cookies.isNotBlank()) {
                        CookieSentinel.syncFromAuthoritativeBrowserCookieString(cookies,
                            allowAuthCookies = UserApiKeyAuthManager.isAuthorized() && !NetworkRecoveryPolicy.androidSigningIn && !SavedAccounts.busy)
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
                pendingBootstrapCallbacks.values.forEach { it.complete("""{"ok":false,"phase":"aborted","error":"webview_rebuild"}""") }
                pendingBootstrapCallbacks.clear()
                if (old != null) {
                    runCatching { releaseNativeWebView(old) }
                }
                apiWebViewReady = CompletableDeferred()
                initPersistentApiWebView()
                true
            }
            if (!rebuilt) return@withLock false
            withTimeoutOrNull(8_000L) { apiWebViewReady.await() } == true
        }
    }

    /**
     * 进程内无感重置 Chromium NetworkContext / QuicSessionPool / ClientSocketPool：
     * 通过 androidx.webkit ProfileStore 轮换到全新隔离 Profile（同步全部会话与 CF Cookie，并双向回写 Default），
     * 彻底破除 Android WebView 在 VPN 切节点或 WiFi↔5G 切换后的进程级连接池黑洞，同时 100% 保持 Chromium BoringSSL TLS 指纹。
     */
    private suspend fun rotateWebViewNetworkProfile(
        reason: String,
        expectedGeneration: Long
    ): Boolean {
        if (isFinishing || isDestroyed || !isMultiProfileSupported()) return false
        if (do_.linux.lindo.core.network.EchRoutingPolicy.snapshot.active) return false
        if (do_.linux.lindo.core.network.NetworkPolicyEngine.verifyCoordinator.isActive()) return false
        return rebuildApiWebViewMutex.withLock {
            if (isFinishing || isDestroyed) return@withLock false
            if (do_.linux.lindo.core.network.EchRoutingPolicy.snapshot.active ||
                do_.linux.lindo.core.network.NetworkPolicyEngine.verifyCoordinator.isActive()
            ) {
                return@withLock false
            }
            if (apiWebView != null && apiWebViewReady.isCompleted && apiWebViewGeneration != expectedGeneration) {
                return@withLock true
            }
            val now = System.currentTimeMillis()
            if (now - lastProfileRotateAtMs < 300_000L) {
                return@withLock false
            }
            val oldProfileName = activeWebViewProfileName
            val nextProfileName = "$ROTATED_PROFILE_PREFIX${++rotatedProfileSeq}"
            val pendingHttpCount = pendingHttpCallbacks.size
            val prevCm = currentWebViewCookieManager()
            val snapshotCookies = runOnCookieIo {
                runCatching { prevCm.flush() }
                runCatching { prevCm.getCookie("https://linux.do").orEmpty() }.getOrDefault("")
            }
            if (snapshotCookies.isNotBlank()) {
                CookieSentinel.syncFromAuthoritativeBrowserCookieString(snapshotCookies)
                if (oldProfileName != androidx.webkit.Profile.DEFAULT_PROFILE_NAME) {
                    copySessionCookiesInto(snapshotCookies, CookieManager.getInstance())
                }
            }
            val createdPair = withContext(Dispatchers.Main) {
                runCatching {
                    val store = androidx.webkit.ProfileStore.getInstance()
                    val newProfile = store.getOrCreateProfile(nextProfileName)
                    store to newProfile.cookieManager
                }.getOrNull()
            } ?: return@withLock false
            val (store, newCm) = createdPair
            // 严格等待所有会话 Cookie 的 ValueCallback 提交完毕后再激活并初始化新 WebView（绝不回写 cf_clearance）
            copySessionCookiesInto(snapshotCookies, newCm)

            val switched = withContext(Dispatchers.Main) {
                runCatching {
                    releaseParkedLoginWebView("profile_rotate")
                    takeHandoffVerifyWebView()?.let { runCatching { releaseNativeWebView(it) } }
                    clearTempPreVerifyCfBackup()
                    CfClearanceAuthority.reset()
                    CookieSentinel.removeCookieByName("cf_clearance", domain = "linux.do")
                    activeWebViewProfileName = nextProfileName
                    activeProfileCookieManager = newCm
                    lastProfileRotateAtMs = now
                    lastApiWebViewRebuildAtMs = now
                    lastApiWebViewRouteSignature = currentApiWebViewRouteSignature()
                    pendingTransportRecycleOnNextUse = false
                    consecutiveBridgeFailures.set(0)
                    do_.linux.lindo.core.network.NetworkPolicyEngine.timeoutBlackholeDetector.markProfileRotated(now)

                    val old = apiWebView
                    apiWebView = null
                    pendingHttpCallbacks.values.forEach { it.complete(REBUILD_ABORTED_STATUS to REBUILD_ABORTED_BODY) }
                    pendingHttpCallbacks.clear()
                    pendingHttpMeta.clear()
                    pendingBinaryCallbacks.values.forEach { it.complete(Triple(REBUILD_ABORTED_STATUS, "", "")) }
                    pendingBinaryCallbacks.clear()
                    pendingBootstrapCallbacks.values.forEach { it.complete("""{"ok":false,"phase":"aborted","error":"profile_rotate"}""") }
                    pendingBootstrapCallbacks.clear()
                    if (old != null) {
                        runCatching { releaseNativeWebView(old) }
                    }
                    if (oldProfileName.startsWith(ROTATED_PROFILE_PREFIX)) {
                        runCatching { store.deleteProfile(oldProfileName) }
                    }
                    apiWebViewReady = CompletableDeferred()
                    initPersistentApiWebView()
                    true
                }.getOrDefault(false)
            }
            if (switched) {
                LinDoDiagnosticLogger.warn(
                    DiagnosticCategory.NETWORK,
                    "WebViewBridge",
                    "Rotated Chromium network profile ($oldProfileName -> $nextProfileName, reason=$reason, abortedHttp=$pendingHttpCount, net=${activeTransportSignature.ifBlank { "none" }})"
                )
                withTimeoutOrNull(8_000L) { apiWebViewReady.await() } == true
            } else {
                false
            }
        }
    }

    private suspend fun ensureHealthyApiWebView(forceCheck: Boolean = false) {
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
    private fun initPersistentApiWebView() {
        if (apiWebView != null) return
        runCatching {
            val wv = createSafeWebView(this, tag = "WebViewBridge").value
                ?: error("Android WebView provider unavailable")
            bindWebViewToActiveProfile(wv)
            // 统一剥离 Android WebView 身份标记 ("; wv" 与遗留 "Version/4.0")，对齐 FluxDO / CFluxDo 稳定版策略：
            // 应用内所有 WebView（API 桥 + 验证页 + 登录页）严格共享同一清理后 UA，避免站点/OAuth 识别为嵌入式 WebView，
            // 同时通过 androidWebViewClientHintsBrand 保持辅助请求 Client Hints 与 Chromium 真实发送头一致。
            val sanitizedUa = sanitizeAndroidWebViewUserAgent(wv.settings.userAgentString)
            if (sanitizedUa.isNotBlank() && wv.settings.userAgentString != sanitizedUa) {
                wv.settings.userAgentString = sanitizedUa
            }
            UserApiKeyAuthManager.customUserAgent = sanitizedUa.ifBlank { wv.settings.userAgentString }
            UserApiKeyAuthManager.androidWebViewClientHintsBrand = "Android WebView"
            wv.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                @Suppress("DEPRECATION")
                runCatching { databaseEnabled = true }
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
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
                onOriginVerified: (() -> Unit)? = null
            ) {
                val live = target ?: return
                if (live !== apiWebView) return
                live.evaluateJavascript(
                    "(function(){return (window.location && window.location.origin === 'https://linux.do' && window.location.protocol === 'https:') ? 'ok' : 'bad';})();"
                ) { raw ->
                    if (live !== apiWebView) return@evaluateJavascript
                    if (decodeJsStringResult(raw) != "ok") return@evaluateJavascript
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
                    onOriginVerified?.invoke()
                    if (restoreNavigationStarted) apiWebViewCommitSignal?.complete(true)
                    if (!apiWebViewReady.isCompleted) {
                        apiWebViewReady.complete(true)
                    }
                }
            }
            val nextWebViewGeneration = apiWebViewGeneration + 1L
            wv.addJavascriptInterface(LinDoJsBridge(nextWebViewGeneration), "LinDoJsBridge")
            wv.webViewClient = object : WebViewClient() {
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
                    if (apiWebViewCommitSignal != null && url?.startsWith(BRIDGE_BOOTSTRAP_URL, ignoreCase = true) == true) {
                        restoreNavigationStarted = true
                    }
                    apiMainDocumentFailed = false
                    apiMainDocumentCommitted = false
                    apiWebViewOriginHealthy = false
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
                    if (pendingBootstrapCallbacks.isNotEmpty()) {
                        val bootIds = pendingBootstrapCallbacks.keys.toList()
                        for (bootId in bootIds) {
                            pendingBootstrapCallbacks.remove(bootId)?.complete("""{"ok":false,"phase":"aborted","error":"doc_nav"}""")
                        }
                    }
                }

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                    super.onPageCommitVisible(view, url)
                    if (view != null && view !== apiWebView) return
                    if (do_.linux.lindo.core.network.AndroidWebViewBridgeContract.isValidLinuxDoDocumentUrl(url)) {
                        confirmCommittedLinuxDoOrigin(view, neutralizeChallengeDom = false)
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
                        if (status in setOf(403, 429, 503) && cfHdr.equals("challenge", ignoreCase = true)) {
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
                    apiWebViewCommitSignal?.complete(false)
                    pendingHttpCallbacks.values.forEach { it.complete(REBUILD_ABORTED_STATUS to REBUILD_ABORTED_BODY) }
                    pendingHttpCallbacks.clear()
                    pendingHttpMeta.clear()
                    pendingBinaryCallbacks.values.forEach { it.complete(Triple(REBUILD_ABORTED_STATUS, "", "")) }
                    pendingBinaryCallbacks.clear()
                    pendingBootstrapCallbacks.values.forEach { it.complete("""{"ok":false,"phase":"aborted","error":"renderer_gone"}""") }
                    pendingBootstrapCallbacks.clear()
                    releaseNativeWebView(view, rendererGone = true)
                    apiWebViewReady = CompletableDeferred()
                    activityScope.launch {
                        delay(200L)
                        if (apiWebView == null && UserPresenceService.isForeground && !isFinishing && !isDestroyed) {
                            initPersistentApiWebView()
                        }
                    }
                    return true
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (view != null && view !== apiWebView) return
                    val validLinuxDoDoc = do_.linux.lindo.core.network.AndroidWebViewBridgeContract.isValidLinuxDoDocumentUrl(url)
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
                    val cookies = cm.getCookie("https://linux.do").orEmpty()
                    if (cookies.isNotBlank()) {
                        CookieSentinel.syncFromAuthoritativeBrowserCookieString(cookies,
                            allowAuthCookies = UserApiKeyAuthManager.isAuthorized() && !NetworkRecoveryPolicy.androidSigningIn && !SavedAccounts.busy)
                    }
                    confirmCommittedLinuxDoOrigin(view, neutralizeChallengeDom = true) {
                        if (apiWebViewBootstrapChallenged) {
                            if (!CfClearanceAuthority.hasHealthyIncumbent() &&
                                do_.linux.lindo.core.network.SilentVerifyPolicy.shouldAllowProactivePrewarm(
                                    isAuthorized = UserApiKeyAuthManager.isAuthorized(),
                                    reason = "cold_start"
                                )
                            ) {
                                scheduleSilentChallengePrewarmIfNeeded(delayMs = 600L, reason = "cold_start")
                            }
                            return@confirmCommittedLinuxDoOrigin
                        }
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
                        if (apiWebViewBootstrapChallenged &&
                            !hasCookieNamed(cookies, "cf_clearance") &&
                            UserApiKeyAuthManager.isAuthorized()
                        ) {
                            scheduleSilentChallengePrewarmIfNeeded(delayMs = 800L, reason = "cold_start")
                        }
                    }
                }
            }
            apiWebView = wv
            fetchFailures.noteHealthyResponse()
            apiWebViewGeneration = nextWebViewGeneration
            lastApiWebViewRouteSignature = currentApiWebViewRouteSignature()
            attachApiWebViewInTinyHost(wv)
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
            activityScope.launch(Dispatchers.Main.immediate) {
                BrowserEnvironmentReset.awaitStartupCookies()
                if (do_.linux.lindo.ech.EchGatewayManager.hasPendingProxyOverride()) {
                    do_.linux.lindo.ech.EchGatewayManager.awaitPendingProxyOverride(600L)
                }
                if (apiWebView === wv && !isFinishing && !isDestroyed) {
                    loadBridgeOriginDocument(wv)
                }
            }
        }.onFailure {
            apiWebView = null
            apiWebViewOriginHealthy = false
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
                (pendingHttpCallbacks.isNotEmpty() ||
                    pendingBinaryCallbacks.isNotEmpty() ||
                    pendingBootstrapCallbacks.isNotEmpty())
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

    @Volatile
    private var lastPrewarmFinishedAtMs: Long = 0L

    private suspend fun checkVerifiedForumConnection(explicitRetry: Boolean): Boolean = withContext(Dispatchers.Main.immediate) {
        val generation = UserApiKeyAuthManager.sessionGeneration
        val round = do_.linux.lindo.core.network.NetworkPolicyEngine.verifyCoordinator.currentRound()
        val modalSession = passedWebSession
        var bootstrapNeedsVerification = false
        PlatformSessionRecovery.forumConnection.check(
            generation, verificationTarget.get(round, generation), explicitRetry,
            { UserApiKeyAuthManager.sessionGeneration }, { reply -> bootstrapNeedsVerification || isChallengeResponse(reply) }
        ) { request ->
            try {
                // The persistent Android WebView needs a committed forum document to issue a same-origin read.
                when {
                    !refreshApiWebViewOriginAfterVerify() -> {
                        bootstrapNeedsVerification = apiWebViewBootstrapChallenged
                        null
                    }
                    else -> {
                        LinuxDoRepository.clearChallengeCooldown()
                        do_.linux.lindo.core.network.NetworkPolicyEngine.clearCsrfCooldown()
                        executeHttpViaWebViewBridge(request.url, "GET", null, request.headers,
                            allowSilentChallengeRetry = false, allowOriginLostRetry = true)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }.also {
            if (it && passedWebSession == modalSession) passedWebSession = null
            LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "SiteVerify",
                "Forum connection result (session=${modalSession ?: "background"}, round=$round, ready=$it, retry=$explicitRetry, stage=${PlatformSessionRecovery.forumConnection.stage})")
        }
    }

    /**
     * 废除一切主动静默预热（`cold_start` / `resume` / `composer_open` / `background_challenge`），
     * 仅在实际前台请求撞到真实 Cloudflare 挑战或用户主动点击验证时才按需访问 `/challenge`。
     */
    @Suppress("UNUSED_PARAMETER")
    private fun scheduleSilentChallengePrewarmIfNeeded(
        delayMs: Long = 800L,
        reason: String = "prewarm"
    ) = Unit

    @Suppress("UNUSED_PARAMETER")
    private fun requestClearancePrewarmFromCore(reason: String) = Unit

    /**
     * 静默验证专用宿主：保留在屏幕可视坐标 `(0, 0)` 内的 `1x1` 裁剪容器（`alpha = 0.01f`、零触摸拦截），
     * 内部子 `WebView` 仍按真实移动端卡片尺寸 `(viewportW, viewportH)` 测量与排版。
     * 注意：严禁使用 `translationX = -10_000f` / `View.INVISIBLE` / `alpha = 0f` 移出屏幕可视边界，
     * 否则 Android HWUI `RenderNode` 会将其快速剔除（跳过 `AwContents.onDraw` 与帧合成），导致 Turnstile 非交互算力校验停摆！
     */
    private fun ensureSilentVerifyHost(): ViewGroup? {
        val decorGroup = window?.decorView as? ViewGroup ?: return null
        silentVerifyHost?.takeIf { it.parent === decorGroup }?.let { return it }
        val host = object : android.widget.FrameLayout(this@MainActivity) {
            override fun dispatchTouchEvent(ev: android.view.MotionEvent?): Boolean = false
        }.apply {
            alpha = 0.01f
            clipChildren = true
            clipToPadding = true
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            layoutParams = ViewGroup.LayoutParams(1, 1)
        }
        decorGroup.addView(host)
        silentVerifyHost = host
        return host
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

    private fun launchExternalOrInAppCustomTabUrl(url: String) {
        val targetUri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        val scheme = targetUri.scheme?.lowercase()
        val isHttp = scheme == "http" || scheme == "https"
        val isExternalHost = !do_.linux.lindo.core.links.AndroidExternalBrowserPolicy.isLinuxDoHost(targetUri.host)
        if (isHttp && isExternalHost && CommunityCustomization.preferences.openExternalLinksInAppTab) {
            val customTabsPkg = resolveCustomTabsBrowserPackage()
            if (customTabsPkg != null) {
                val launchedTab = runCatching {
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
                        .setUrlBarHidingEnabled(true)
                        .setShareState(CustomTabsIntent.SHARE_STATE_DEFAULT)
                        .build()
                    customTabsIntent.intent.setPackage(customTabsPkg)
                    customTabsIntent.launchUrl(this, targetUri)
                    true
                }.getOrDefault(false)
                if (launchedTab) return
            }
        }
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
                onResult(false, "Trang đã đóng, không thể mở in")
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
                            onResult(false, "Dịch vụ in của hệ thống không khả dụng")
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
                            onResult(true, "Đã mở xem trước bản in (có thể lưu thành PDF)")
                        }.onFailure { err ->
                            onResult(false, "Không thể mở in hệ thống: ${err.message ?: "lỗi không xác định"}")
                        }
                    }
                }
                printWebView.loadDataWithBaseURL("about:blank", printHtml, "text/html", "UTF-8", null)
            }.onFailure { err ->
                destroyIsolatedTopicPrintWebView()
                onResult(false, "Không thể tạo bản xem trước in: ${err.message ?: "lỗi không xác định"}")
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

    private suspend fun awaitEmbeddedVerificationModal(): VerificationDialogResult = withContext(Dispatchers.Main) {
        if (isFinishing || isDestroyed) return@withContext VerificationDialogResult.Unavailable
        val opener = do_.linux.lindo.ui.PlatformSessionRecovery.openEmbeddedVerifyModal
            ?: return@withContext VerificationDialogResult.Unavailable
        // native-ech #8: never start a Turnstile while a ProxyController override is still being applied, so the
        // challenge cannot be solved on the pre-switch route (bounded wait; same pattern as the bridge origin load).
        if (do_.linux.lindo.ech.EchGatewayManager.hasPendingProxyOverride()) {
            do_.linux.lindo.ech.EchGatewayManager.awaitPendingProxyOverride(1_500L)
        }
        val result = CompletableDeferred<VerificationDialogResult>()
        val detach = opener { result.complete(it) }
        try {
            result.await()
        } finally {
            detach()
        }
    }

    /** An explicit tap may reopen the site. A server-triggered prompt respects dismissal and cooldown. */
    private suspend fun verifyInteractiveChallengeSession(
        allowFollowerRetry: Boolean = true,
        presentation: VerifyPresentation = VerifyPresentation.MANUAL
    ): Boolean {
        if (isFinishing || isDestroyed) return false
        if (PlatformSessionRecovery.forumConnection.stage == ForumConnectionStage.Checking) return false
        val manual = presentation == VerifyPresentation.MANUAL
        val serverWait = LinuxDoRepository.getServerWaitRemainingMs()
        if (serverWait > 0 && !NetworkPolicyEngine.verifyCoordinator.isActive()) {
            LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "SiteVerify",
                "Paused before opening reason=server_wait remainingMs=$serverWait manual=$manual")
            if (manual) withContext(Dispatchers.Main.immediate) {
                android.widget.Toast.makeText(applicationContext,
                    "Yêu cầu quá thường xuyên, vui lòng thử lại sau ${(serverWait + 999) / 1000} giây.", android.widget.Toast.LENGTH_SHORT).show()
            }
            return false
        }
        if (manual) {
            PlatformSessionRecovery.forumConnection.clearIfNotChecking()
            NetworkPolicyEngine.clearUserDismissedVerify()
        }
        val callerDeadline = kotlin.coroutines.coroutineContext[do_.linux.lindo.core.network.ActiveCallDeadlineContext]?.deadline
        val coordinator = do_.linux.lindo.core.network.NetworkPolicyEngine.verifyCoordinator
        val modalBeforeJoin = MainActivity.currentModalSessionNonceForTest()
        if (manual) coordinator.clearCooldownForManualVerify()
        if (manual && coordinator.isActive()) {
            silentPanelRequested = true
        }
        callerDeadline?.pause()
        try {
            return when (
                val decision = coordinator.joinOrStart(
                    requested = presentation,
                    nowMs = System.currentTimeMillis()
                )
            ) {
                is do_.linux.lindo.core.network.VerifyJoin.Follower -> {
                    val followerPassed = decision.deferred.await().passed
                    if (followerPassed) {
                        awaitVerifyCompletionCookieSync()
                        true
                    } else if (manual && allowFollowerRetry && MainActivity.currentModalSessionNonceForTest() == modalBeforeJoin) {
                        // 刚合流的后台静默轮次在升舱前已退出/失败且未曾打开交互面板：立即重新作为 MANUAL Leader 弹出面板，杜绝点击无反应！
                        verifyInteractiveChallengeSession(allowFollowerRetry = false)
                    } else {
                        false
                    }
                }
                is do_.linux.lindo.core.network.VerifyJoin.RecentPass -> true
                is do_.linux.lindo.core.network.VerifyJoin.BlockedByCooldown -> false
                is do_.linux.lindo.core.network.VerifyJoin.Leader -> {
                    var passed = false
                    var abandoned = false
                    try {
                        val result = awaitEmbeddedVerificationModal()
                        passed = result == VerificationDialogResult.Passed
                        abandoned = result == VerificationDialogResult.Unavailable || result == VerificationDialogResult.Expired ||
                            result == VerificationDialogResult.Dismissed || result == VerificationDialogResult.OriginReachedWithoutChallenge ||
                            PlatformSessionRecovery.forumConnection.stage != ForumConnectionStage.Idle
                    } catch (ce: CancellationException) {
                        abandoned = true
                        throw ce
                    } finally {
                        // F3: finishFlight is guaranteed (try/finally inside the runner) and each side effect is isolated,
                        // so a throwing step can never leave VerifyCoordinator.active set for the rest of the process.
                        val round = decision.round
                        withContext(kotlinx.coroutines.NonCancellable) {
                            do_.linux.lindo.core.network.runVerifyFlightFinalization(
                                steps = if (passed) postVerifyPassSteps() else postVerifyFailSteps(),
                                onStepFailed = { stepName, error -> logPostVerifyStepFailure(stepName, error) },
                                finishFlight = {
                                    coordinator.finishFlight(
                                        round = round,
                                        passed = passed,
                                        finalPresentation = presentation,
                                        abandoned = abandoned && !passed
                                    )
                                }
                            )
                        }
                    }
                    if (passed) {
                        LinuxDoRepository.resumePendingSessionCheck(afterVerification = true)
                        LinuxDoRepository.drainPendingNotificationReadsAsync()
                        LinuxDoRepository.drainPendingChatReadsAsync()
                    }
                    passed
                }
            }
        } finally {
            callerDeadline?.resume()
        }
    }

    /** F3: post-pass side effects of a verify Leader, in their original order; each runs isolated. */
    private fun postVerifyPassSteps(): List<do_.linux.lindo.core.network.VerifyFlightStep> {
        val engine = do_.linux.lindo.core.network.NetworkPolicyEngine
        fun step(name: String, action: suspend () -> Unit) = do_.linux.lindo.core.network.VerifyFlightStep(name, action)
        return listOf(
            step("cookie_sync") { awaitVerifyCompletionCookieSync() },
            step("clear_attention") { engine.clearVerifyAttentionAndSnooze() },
            step("reset_cf429") { engine.cf429Classifier.reset() },
            step("reset_bg_challenge") { engine.backgroundChallengeTracker.reset() },
            step("reset_reading_sync") { engine.resetReadingSyncChallengeState() },
            step("clear_send_block") { do_.linux.lindo.core.connect.ScreenTrackEngine.clearSendBlock() },
            step("note_pass_loop") { engine.noteVerifyPassedForLoop() },
            step("clear_cooldown") { LinuxDoRepository.clearChallengeCooldown() },
            step("clear_local_429") { LinuxDoRepository.clearLocalChallengeRateLimitCooldown() },
            step("quiet_window") { LinuxDoRepository.armPostVerifyBackgroundQuietWindow() },
            step("reset_forum_conn") { PlatformSessionRecovery.forumConnection.reset() },
            step("refresh_origin") { refreshApiWebViewOriginAfterVerify(forceReload = false) }
        )
    }

    private fun postVerifyFailSteps(): List<do_.linux.lindo.core.network.VerifyFlightStep> = listOf(
        do_.linux.lindo.core.network.VerifyFlightStep("finished_without_pass") {
            do_.linux.lindo.core.network.NetworkPolicyEngine.onVerificationFinishedWithoutPass()
        }
    )

    private fun logPostVerifyStepFailure(stepName: String, error: Throwable) {
        LinDoDiagnosticLogger.warn(
            DiagnosticCategory.NETWORK, "SiteVerify",
            "Post-verify step failed step=$stepName; flight still finished",
            throwable = error
        )
    }

    private class BridgePreparedPayload(
        val reqId: String,
        val reqIdQuoted: String,
        val formBodyEncoded: String,
        val preExecCookies: String,
        val initialCachedCsrf: String,
        val traceRequest: String,
        val preferredReferer: String,
        val sanitizedHeaders: Map<String, String>,
        val currentCsrfOwner: String,
        val timeoutBudget: do_.linux.lindo.core.network.AndroidBridgeTimeoutBudget,
        val jsCode: String
    )

    private class BridgeAttemptState(
        var observedGen: Long
    ) {
        var readyWaitMs: Long = 0L
        var completedFromJs: Boolean = false
        var rawRetryAfter: String? = null
        var edgeMeta: PendingHttpEdgeMeta? = null
        var bridgeResult: Pair<Int, String>? = null
        var verificationWindowAtDispatch: Long = 0L
        var dispatchedWv: WebView? = null
        var dispatchedT: String? = null
        var dispatchedRtTag: String = "none"
        var dispatchedViaVpn: Boolean? = null
        var dispatchedClearances: List<String> = emptyList()
    }

    private fun buildBridgeKotlinDiagContext(
        queueWaitMs: Long,
        isBackground: Boolean,
        state: BridgeAttemptState
    ): String {
        val netSig = activeTransportSignature.ifBlank { "none" }
        return "queueWait=${queueWaitMs}ms readyWait=${state.readyWaitMs}ms bg=$isBackground fg=${UserPresenceService.isForeground} gen=${state.observedGen} inflight=${pendingHttpCallbacks.size} consecFail=${consecutiveBridgeFailures.get()} net=$netSig"
    }

    private fun encodeBridgeFormParams(formParams: Map<String, String>?): String {
        return if (!formParams.isNullOrEmpty()) {
            do_.linux.lindo.core.network.formEntries(formParams).joinToString("&") { (k, v) ->
                "${java.net.URLEncoder.encode(k, "UTF-8")}=${java.net.URLEncoder.encode(v, "UTF-8")}"
            }
        } else {
            ""
        }
    }

    private suspend fun prepareBridgePayload(
        reqId: String,
        url: String,
        method: String,
        formBodyEncoded: String,
        headers: Map<String, String>,
        isRead: Boolean,
        isBackground: Boolean
    ): BridgePreparedPayload {
        val sessionCookieManager = MainActivity.currentWebViewCookieManager()
        val route = url.substringBefore('?').substringBefore('#').substringAfter("://").substringAfter('/', "").substringBefore('/').take(32)
        val traceRequest = "${method.uppercase()} /$route #${reqId.take(8)}"
        val preExecCookies = ensureAuthCookiesInWebKit(sessionCookieManager, "before $traceRequest")
        val hasBrowserSessionCookie = hasCookieNamed(preExecCookies, "_t")
        val preferredReferer = headers.entries.firstOrNull {
            it.key.equals("Referer", ignoreCase = true)
        }?.value?.takeIf { it.startsWith("https://linux.do/") } ?: "https://linux.do/"

        val sanitizedHeaders = do_.linux.lindo.core.network.AndroidWebViewBridgeContract.sanitizeJsHeaders(
            rawHeaders = headers,
            hasBrowserSessionCookie = hasBrowserSessionCookie
        )
        val initialCachedCsrf = LinuxDoRepository.getCachedCsrfToken().orEmpty()
        val currentCsrfOwner = csrfOwnerTag(preExecCookies)
        val reqIdQuoted = JSONObject.quote(reqId)
        val timeoutBudget = do_.linux.lindo.core.network.AndroidWebViewBridgeContract.computeTimeouts(
            isRead = isRead,
            isBackground = isBackground
        )
        val jsCode = do_.linux.lindo.core.network.AndroidWebViewBridgeContract.buildHttpBridgeScript(
            do_.linux.lindo.core.network.AndroidHttpBridgeConfig(
                reqId = reqId,
                url = url,
                method = method,
                headers = sanitizedHeaders,
                formBodyEncoded = formBodyEncoded,
                preferredReferer = preferredReferer,
                csrfOwnerTag = currentCsrfOwner,
                initialCachedCsrf = initialCachedCsrf,
                csrfInCooldown = false,
                csrfFallbackErrorMsg = LinDoNetworkCopy.JS_BRIDGE_VERIFY_SESSION_FAILED.text,
                timeouts = timeoutBudget
            )
        )
        return BridgePreparedPayload(
            reqId = reqId,
            reqIdQuoted = reqIdQuoted,
            formBodyEncoded = formBodyEncoded,
            preExecCookies = preExecCookies,
            initialCachedCsrf = initialCachedCsrf,
            traceRequest = traceRequest,
            preferredReferer = preferredReferer,
            sanitizedHeaders = sanitizedHeaders,
            currentCsrfOwner = currentCsrfOwner,
            timeoutBudget = timeoutBudget,
            jsCode = jsCode
        )
    }

    private fun populateInitialBridgeDiagSink(
        payload: BridgePreparedPayload,
        isBackground: Boolean,
        callerDiagSink: do_.linux.lindo.core.network.BridgeCallDiagSink?
    ) {
        val preCfVal = getCookieValue(payload.preExecCookies, "cf_clearance")
            ?: CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["cf_clearance"]?.value
        val preTVal = getCookieValue(payload.preExecCookies, "_t")?.takeUnless { it == "demo_session_token" }
        val preRtVal = getCookieValue(payload.preExecCookies, "_rt")
        val carriedCfTag = LinDoDiagnosticLogger.secretTag("cf", preCfVal)
        val carriedTTag = LinDoDiagnosticLogger.secretTag("t", preTVal)
        val carriedHasRt = !preRtVal.isNullOrBlank()
        val carriedRtTag = LinDoDiagnosticLogger.secretTag("rt", preRtVal)
        val safeRefererPath = LinDoDiagnosticLogger.normalizePathForTelemetry(payload.preferredReferer)
            .removePrefix("https://linux.do")
            .ifBlank { "/" }
        callerDiagSink?.let { sink ->
            sink.requestTag = payload.reqId.take(8)
            sink.cfTag = carriedCfTag
            sink.tTag = carriedTTag
            sink.hasRt = carriedHasRt
            sink.rtTag = carriedRtTag
            sink.csrfMode = if (payload.initialCachedCsrf.isNotBlank()) "cached" else "none"
            sink.refPath = safeRefererPath
            sink.isBackground = isBackground
        }
    }

    private suspend fun ensureBridgePreSemaphoreReady(
        url: String,
        isBackground: Boolean,
        allowSilentChallengeRetry: Boolean,
        callerDeadline: CallDeadline?
    ): Pair<Int, String>? {
        val coordinator = do_.linux.lindo.core.network.NetworkPolicyEngine.verifyCoordinator
        // 验证进行中时静默后台请求直接放弃，前台请求排队等待当前验证完成
        if (NetworkRecoveryPolicy.verifying || coordinator.isActive()) {
            if (NetworkRecoveryPolicy.androidVerifying || isBackground) {
                return 0 to "[BRIDGE_DIAG:silent_blocked_during_verify]"
            }
            if (allowSilentChallengeRetry && coordinator.isActive()) {
                callerDeadline?.pause()
                try {
                    coordinator.awaitActiveFlightIfAny(upgradeTo = do_.linux.lindo.core.network.VerifyPresentation.BLOCKING)
                    awaitVerifyCompletionCookieSync()
                } finally {
                    callerDeadline?.resume()
                }
            }
        }
        val isPauseFlushAllowed = url.contains("/topics/timings", ignoreCase = true) && pauseWebViewJob?.isActive == true
        // App 已切入后台/Doze 休眠态时，跳过所有非切后台瞬时 flush 的后台请求，杜绝 WebView 冻结导致假超时或唤醒风暴
        if (!UserPresenceService.isForeground && isBackground && !isPauseFlushAllowed) {
            return 0 to "[BRIDGE_DIAG:app_paused] skippedInBg=true bg=true fg=false gen=$apiWebViewGeneration net=${activeTransportSignature.ifBlank { "none" }}"
        }
        if (!isBackground) recoverFetchTimeoutIfNeeded()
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
        if (apiWebView == null) {
            return 0 to "[BRIDGE_DIAG:webview_null_pre] fg=${UserPresenceService.isForeground} gen=$apiWebViewGeneration net=${activeTransportSignature.ifBlank { "none" }}"
        }
        val preWaitGen = apiWebViewGeneration
        val preReadyStartMs = System.currentTimeMillis()
        val isReady = withTimeoutOrNull(8_000L) { apiWebViewReady.await() }
        if (isReady != true || !apiWebViewOriginHealthy) {
            val preReadyWaitMs = System.currentTimeMillis() - preReadyStartMs
            if (!UserPresenceService.isForeground) {
                return 0 to "[BRIDGE_DIAG:app_paused] readyWait=${preReadyWaitMs}ms bg=$isBackground fg=false gen=$preWaitGen net=${activeTransportSignature.ifBlank { "none" }}"
            }
            val recovered = !isFinishing && !isDestroyed &&
                rebuildApiWebView(
                    reason = if (isReady == false) "bootstrap_origin_error" else "ready_await_timeout",
                    force = isReady == false,
                    expectedGeneration = preWaitGen
                ) &&
                apiWebViewOriginHealthy
            if (!recovered) {
                return 0 to "[BRIDGE_DIAG:webview_not_ready_pre] readyWait=${preReadyWaitMs}ms fg=${UserPresenceService.isForeground} gen=$preWaitGen net=${activeTransportSignature.ifBlank { "none" }}"
            }
        }
        return null
    }

    private suspend fun ensureBridgePostSemaphoreReady(
        method: String,
        url: String,
        isBackground: Boolean,
        queueWaitMs: Long,
        state: BridgeAttemptState
    ): Pair<Int, String>? {
        val coordinator = do_.linux.lindo.core.network.NetworkPolicyEngine.verifyCoordinator
        if (apiWebView == null && !isFinishing && !isDestroyed) {
            withContext(Dispatchers.Main) {
                if (apiWebView == null && !isFinishing && !isDestroyed) {
                    initPersistentApiWebView()
                }
            }
        }
        if (!apiWebViewReady.isCompleted || !apiWebViewOriginHealthy) {
            val postAcquireGen = apiWebViewGeneration
            val readyStartMs = System.currentTimeMillis()
            val readyAfterAcquire = withTimeoutOrNull(8_000L) { apiWebViewReady.await() }
            state.readyWaitMs = System.currentTimeMillis() - readyStartMs
            if (readyAfterAcquire != true || !apiWebViewOriginHealthy) {
                if (!UserPresenceService.isForeground) {
                    return 0 to "[BRIDGE_DIAG:app_paused] ${buildBridgeKotlinDiagContext(queueWaitMs, isBackground, state)}"
                }
                val recovered = !isFinishing && !isDestroyed &&
                    rebuildApiWebView(
                        reason = if (readyAfterAcquire == false) "bootstrap_origin_error" else "ready_await_timeout",
                        force = readyAfterAcquire == false,
                        expectedGeneration = postAcquireGen
                    ) &&
                    apiWebViewOriginHealthy
                if (!recovered) {
                    return 0 to "[BRIDGE_DIAG:webview_not_ready] ${buildBridgeKotlinDiagContext(queueWaitMs, isBackground, state)}"
                }
            }
        }
        apiWebViewNavBarrier?.let { if (!it.await()) return 0 to "[BRIDGE_DIAG:origin_not_ready]" }
        if (NetworkRecoveryPolicy.androidVerifying || (isBackground && coordinator.isActive())) {
            return 0 to "[BRIDGE_DIAG:silent_blocked_during_verify]"
        }
        if (isBackground) LinuxDoRepository.backgroundBridgePause(method, url)?.let { return it }
        return null
    }

    private suspend fun prepareAndDispatchBridgeJs(
        url: String,
        method: String,
        headers: Map<String, String>,
        payload: BridgePreparedPayload,
        requestAccount: Long,
        isRead: Boolean,
        isBackground: Boolean,
        isReply: Boolean,
        checkingSavedLogin: Boolean,
        createdWallMs: Long,
        queueWaitMs: Long,
        callerDeadline: CallDeadline?,
        callerDiagSink: do_.linux.lindo.core.network.BridgeCallDiagSink?,
        deferred: CompletableDeferred<Pair<Int, String>>,
        state: BridgeAttemptState
    ): Pair<Int, String>? {
        // 将 CookieManager 读写下沉到专用 HandlerThread（CookieIoThread），主线程零 Binder/SQLite 竞争
        if (isReply && !awaitReplySessionSync(payload.reqId.take(8), callerDeadline)) {
            return 0 to "[BRIDGE_DIAG:reply_session_sync_timeout] request=${payload.reqId.take(8)}"
        }
        val replyBrowser = if (isReply) withContext(Dispatchers.Main) { replySessionTrace.prepareReply(apiWebView) } else null
        val (effectiveJsCode, replyCookies) = runOnCookieIo {
            val preCm = MainActivity.currentWebViewCookieManager()
            val cookieStr = ensureAuthCookiesInWebKit(
                preCm, "dispatch ${payload.traceRequest}", forSessionProbe = checkingSavedLogin
            )
            state.dispatchedT = getCookieValue(cookieStr, "_t")?.takeUnless { it == "demo_session_token" }
            state.dispatchedClearances = getAllCookieValues(cookieStr, "cf_clearance")
            state.dispatchedRtTag = LinDoDiagnosticLogger.secretTag("rt", getCookieValue(cookieStr, "_rt"))
            callerDiagSink?.apply {
                tTag = LinDoDiagnosticLogger.secretTag("t", state.dispatchedT)
                hasRt = hasCookieNamed(cookieStr, "_rt")
                rtTag = state.dispatchedRtTag
            }
            val latestOwner = csrfOwnerTag(cookieStr)
            val resolvedJsCode = if (latestOwner != payload.currentCsrfOwner) {
                val refreshedHeaders = do_.linux.lindo.core.network.AndroidWebViewBridgeContract.sanitizeJsHeaders(
                    rawHeaders = headers,
                    hasBrowserSessionCookie = hasCookieNamed(cookieStr, "_t")
                )
                do_.linux.lindo.core.network.AndroidWebViewBridgeContract.buildHttpBridgeScript(
                    do_.linux.lindo.core.network.AndroidHttpBridgeConfig(
                        reqId = payload.reqId,
                        url = url,
                        method = method,
                        headers = refreshedHeaders,
                        formBodyEncoded = payload.formBodyEncoded,
                        preferredReferer = payload.preferredReferer,
                        csrfOwnerTag = latestOwner,
                        initialCachedCsrf = LinuxDoRepository.getCachedCsrfToken().orEmpty(),
                        csrfInCooldown = false,
                        csrfFallbackErrorMsg = LinDoNetworkCopy.JS_BRIDGE_VERIFY_SESSION_FAILED.text,
                        timeouts = payload.timeoutBudget
                    )
                )
            } else {
                payload.jsCode
            }
            if (cookieStr.isNotBlank() && requestAccount == UserApiKeyAuthManager.sessionGeneration &&
                !SavedAccounts.busy && !NetworkRecoveryPolicy.androidSigningIn) {
                CookieSentinel.syncFromAuthoritativeBrowserCookieString(cookieStr)
            }
            resolvedJsCode to replyBrowser?.let(replySessionTrace::readCookies)
        }
        if (checkingSavedLogin && state.dispatchedT.isNullOrBlank()) {
            val savedT = CookieSentinel.resolveWinningCookies()["_t"]?.value
            if (!savedT.isNullOrBlank() && LinuxDoRepository.sessionReseedGuard.canRestore(
                    savedT, requestAccount, forSessionProbe = true
                )
            ) {
                // No credential reached Chromium. A guest response would tell us nothing about it.
                LinuxDoRepository.noteBrowserSessionLoss(savedT, requestAccount, sessionDenied = false)
                return LinuxDoRepository.localSessionCheck
            }
        }
        if (requestAccount == UserApiKeyAuthManager.sessionGeneration && !isRead &&
            !NetworkPolicyEngine.isLogoutExemptFromSessionRecovery(method, url) &&
            !url.contains("/session/otp/") && !url.contains("/user-api-key")
        ) {
            if (isBackground) LinuxDoRepository.backgroundBridgePause(method, url)?.let { return it }
            LinuxDoRepository.requireBrowserWriteCredential(
                !state.dispatchedT.isNullOrBlank(),
                payload.sanitizedHeaders.any { (key, value) -> key.equals("User-Api-Key", true) && value.isNotBlank() }
            )
        }
        val dispatchFailure = withContext(Dispatchers.Main) {
            // A navigation may have drained this registration while the request was preparing.
            if (pendingHttpCallbacks[payload.reqId] !== deferred) return@withContext "rebuild_aborted"
            if (NetworkRecoveryPolicy.androidVerifying) return@withContext "silent_blocked_during_verify"
            if (NetworkRecoveryPolicy.androidSigningIn || requestAccount != UserApiKeyAuthManager.sessionGeneration) {
                return@withContext "session_changed"
            }
            val liveWv = apiWebView ?: return@withContext "webview_null"
            state.verificationWindowAtDispatch = lastCompletedVerificationWindow
            if (isRead && !isBackground) state.dispatchedViaVpn = AndroidVerificationPage.vpnState(activeTransportSignature)
            state.dispatchedWv = liveWv
            state.observedGen = apiWebViewGeneration
            pendingHttpMeta[payload.reqId] = PendingHttpMeta(
                isBackground = isBackground,
                isRead = isRead,
                createdAtWallMs = createdWallMs,
                docEpoch = apiWebViewDocEpoch.get()
            )
            attachApiWebViewInTinyHost(liveWv)
            if (UserPresenceService.isForeground) {
                liveWv.onResume()
                liveWv.resumeTimers()
            }
            if (isReply) replySessionTrace.beforeDispatch(liveWv, replyBrowser, replyCookies, payload.reqId.take(8), state.observedGen)
            liveWv.evaluateJavascript(effectiveJsCode, null)
            null
        }
        if (dispatchFailure != null) {
            return 0 to "[BRIDGE_DIAG:$dispatchFailure] ${buildBridgeKotlinDiagContext(queueWaitMs, isBackground, state)}"
        }
        return null
    }

    private fun syncBridgeResponseCookies(
        requestAccount: Long,
        dispatchedWv: WebView?,
        observedGen: Long,
        traceRequest: String,
        respStatusAtFinish: Int,
        sessionCheck: String?,
        responseEdge: PendingHttpEdgeMeta?,
        dispatchedT: String?,
        dispatchedRtTag: String,
        loggedOutHint: Boolean,
        respChallengeAtFinish: Boolean,
        isBackground: Boolean,
        concurrent: Int,
        sessionProbe: Boolean,
        handledByProbe: Boolean,
        method: String,
        url: String,
        isRead: Boolean
    ) {
        // 若在途请求返回后发生了登出或切号，严禁把旧会话的 CookieManager 快照回灌进 CookieSentinel 或 SavedAccounts。
        if (requestAccount != UserApiKeyAuthManager.sessionGeneration || SavedAccounts.busy ||
            dispatchedWv !== apiWebView || observedGen != apiWebViewGeneration) {
            return
        }
        val cm = runCatching { MainActivity.currentWebViewCookieManager() }.getOrNull()
        val latestCookies = runCatching { cm?.getCookie("https://linux.do") }
            .onSuccess { if (cm != null) observeRuntimeCookie(cm, it, "after $traceRequest status=$respStatusAtFinish") }
            .getOrNull().orEmpty()
        if (requestAccount == UserApiKeyAuthManager.sessionGeneration && !SavedAccounts.busy) {
            val isAuthNow = UserApiKeyAuthManager.isAuthorized()
            fun trace(final: String, reread: Boolean) = recordSessionBoundary(
                traceRequest, requestAccount, observedGen, sessionCheck, respStatusAtFinish,
                responseEdge, dispatchedT, dispatchedRtTag, latestCookies, final, reread, loggedOutHint,
                respChallengeAtFinish, isBackground, concurrent
            )
            if (latestCookies.isBlank() && !loggedOutHint) trace(latestCookies, false)
            if ((latestCookies.isNotBlank() || loggedOutHint) && !NetworkRecoveryPolicy.androidSigningIn) {
                var rereadAttempted = false
                var effectiveCookies = latestCookies
                var postTVal = getCookieValue(effectiveCookies, "_t")?.takeUnless { it == "demo_session_token" }
                if (!loggedOutHint && isAuthNow && !dispatchedT.isNullOrBlank() &&
                    postTVal == null && respStatusAtFinish in 200..299 && !respChallengeAtFinish
                ) {
                    // Guard against a transient 1-frame Chromium SQLite empty _t read before scheduling a passive probe.
                    rereadAttempted = true
                    runCatching { Thread.sleep(80L) }
                    val reread = runCatching { cm?.getCookie("https://linux.do") }.getOrNull().orEmpty()
                    if (reread.isNotBlank()) {
                        if (cm != null) observeRuntimeCookie(cm, reread, "reread $traceRequest")
                        effectiveCookies = reread
                        postTVal = getCookieValue(effectiveCookies, "_t")?.takeUnless { it == "demo_session_token" }
                    }
                }
                if (requestAccount != UserApiKeyAuthManager.sessionGeneration || SavedAccounts.busy ||
                    dispatchedWv !== apiWebView || observedGen != apiWebViewGeneration ||
                    NetworkRecoveryPolicy.androidSigningIn
                ) return
                if (effectiveCookies.isNotBlank()) {
                    CookieSentinel.syncFromAuthoritativeBrowserCookieString(
                        effectiveCookies,
                        allowAuthCookies = isAuthNow
                    )
                }
                if ((!sessionProbe || (loggedOutHint && !handledByProbe)) &&
                    requestAccount == UserApiKeyAuthManager.sessionGeneration &&
                    AndroidVerificationEnginePolicy.shouldSchedulePassiveAuthCheckAfterResponse(
                        loggedOutHint = loggedOutHint,
                        isAuthorized = isAuthNow,
                        dispatchedT = dispatchedT,
                        postTVal = postTVal,
                        statusCode = respStatusAtFinish,
                        isChallengeMitigated = respChallengeAtFinish,
                        latestCookiesNonBlank = effectiveCookies.isNotBlank()
                    ) && LinuxDoRepository.noteBrowserSessionLoss(dispatchedT, requestAccount, sessionDenied = loggedOutHint)
                ) {
                    LinDoDiagnosticLogger.warn(
                        DiagnosticCategory.AUTH,
                        "LoggedOutHeader",
                        "Observed ${if (loggedOutHint) "Discourse-Logged-Out header" else "missing browser _t after response"} on ${method.uppercase()} ${LinDoDiagnosticLogger.normalizePathForTelemetry(url)} " +
                            "(status=$respStatusAtFinish, t=${LinDoDiagnosticLogger.secretTag("t", dispatchedT)}, " +
                            "tCleared=${postTVal == null}, rt=${hasCookieNamed(effectiveCookies, "_rt")}, bg=$isBackground)"
                    )
                    if (!sessionProbe) LinuxDoRepository.scheduleAuthVerificationIfNeeded()
                }
                trace(effectiveCookies, rereadAttempted)
                val now = System.currentTimeMillis()
                val sessionRotated = isAuthNow && hasCookieNamed(effectiveCookies, "_t") &&
                    getCookieValue(effectiveCookies, "_t") != getCookieValue(lastObservedCookieSnapshot, "_t")
                if (sessionRotated || !isRead || (effectiveCookies != lastObservedCookieSnapshot && now - lastCookieFlushEpochMs > 5_000L)) {
                    lastObservedCookieSnapshot = effectiveCookies
                    lastCookieFlushEpochMs = now
                    runCatching { cm?.flush() }
                }
                if (sessionRotated && UserApiKeyAuthManager.currentUser != null &&
                    requestAccount == UserApiKeyAuthManager.sessionGeneration && !SavedAccounts.busy
                ) {
                    UserApiKeyAuthManager.persistSessionQuietly()
                }
            } else if (!isRead) {
                runCatching { cm?.flush() }
            }
        }
    }

    private suspend fun handleBridgeResponseAndSyncCookies(
        url: String,
        method: String,
        payload: BridgePreparedPayload,
        requestAccount: Long,
        routeTicket: Pair<Long, Boolean>?,
        isRead: Boolean,
        isBackground: Boolean,
        sessionProbe: Boolean,
        sessionCheck: String?,
        callerDiagSink: do_.linux.lindo.core.network.BridgeCallDiagSink?,
        response: Pair<Int, String>?,
        state: BridgeAttemptState
    ) {
        val responseEdge = pendingHttpEdgeMeta[payload.reqId]
        val respStatusAtFinish = response?.first ?: 0
        val respChallengeAtFinish = responseEdge?.challengeHeader == true ||
            (response != null && do_.linux.lindo.core.network.looksLikeCloudflareChallengeResponse(response.first, response.second))
        val loggedOutHint = response != null && AndroidVerificationEnginePolicy.isTargetLogout(
            pendingHttpMeta[payload.reqId]?.loggedOut == true, respChallengeAtFinish,
            responseEdge?.responseSource, responseEdge?.targetDispatched
        )
        if (loggedOutHint) callerDiagSink?.loggedOutHeader = true
        if (response != null && requestAccount == UserApiKeyAuthManager.sessionGeneration && !SavedAccounts.busy) {
            val (status, body) = response
            if (isRead && !isBackground && status in 200..299 &&
                (body.trimStart().startsWith("{") || body.trimStart().startsWith("["))) {
                do_.linux.lindo.ech.EchGatewayManager.noteSuccessfulRead(routeTicket)
            }
            // Session reads are evaluated by loadCurrentUserProfile against the original
            // credential after cookie sync. Do not quarantine a rotated token here.
            if (!sessionProbe && !loggedOutHint && state.dispatchedWv === apiWebView && state.observedGen == apiWebViewGeneration &&
                responseEdge?.targetDispatched != false && !respChallengeAtFinish &&
                LinuxDoRepository.isDiscourseNotLoggedInResponse(status, body) &&
                LinuxDoRepository.noteBrowserSessionLoss(state.dispatchedT, requestAccount, sessionDenied = false)
            ) {
                LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "SessionReseed",
                    "Paused restoring snapshot (status=$status, background=$isBackground)")
            }
        }
        // 认证/写请求回包后的 Cookie 同步必须在返回前完成（避免上层立即读 CookieSentinel 时出现竞态空读）；
        // 普通读 GET 继续走异步 CookieIoThread 投递，保持列表滑动零阻塞。
        // The repository handles a definitive session denial itself. Do not
        // invalidate that very probe twice or start a second verification chain.
        val handledByProbe = sessionProbe && response != null &&
            LinuxDoRepository.isConfirmedDiscourseUnauthenticatedSessionResponse(response.first, response.second)
        val mustAwaitCookieSync = !isRead || loggedOutHint || url.contains("/session/", ignoreCase = true)
        // Capture before finally removes the bridge metadata. GET cookie reads can run later.
        // The callback removes itself before completing the deferred.
        val concurrent = (pendingHttpCallbacks.size - if (pendingHttpCallbacks.containsKey(payload.reqId)) 1 else 0).coerceAtLeast(0)
        val capturedWv = state.dispatchedWv
        val capturedGen = state.observedGen
        val capturedT = state.dispatchedT
        val capturedRtTag = state.dispatchedRtTag
        if (mustAwaitCookieSync) {
            runOnCookieIo {
                syncBridgeResponseCookies(
                    requestAccount = requestAccount,
                    dispatchedWv = capturedWv,
                    observedGen = capturedGen,
                    traceRequest = payload.traceRequest,
                    respStatusAtFinish = respStatusAtFinish,
                    sessionCheck = sessionCheck,
                    responseEdge = responseEdge,
                    dispatchedT = capturedT,
                    dispatchedRtTag = capturedRtTag,
                    loggedOutHint = loggedOutHint,
                    respChallengeAtFinish = respChallengeAtFinish,
                    isBackground = isBackground,
                    concurrent = concurrent,
                    sessionProbe = sessionProbe,
                    handledByProbe = handledByProbe,
                    method = method,
                    url = url,
                    isRead = isRead
                )
            }
        } else {
            postOnCookieIo {
                syncBridgeResponseCookies(
                    requestAccount = requestAccount,
                    dispatchedWv = capturedWv,
                    observedGen = capturedGen,
                    traceRequest = payload.traceRequest,
                    respStatusAtFinish = respStatusAtFinish,
                    sessionCheck = sessionCheck,
                    responseEdge = responseEdge,
                    dispatchedT = capturedT,
                    dispatchedRtTag = capturedRtTag,
                    loggedOutHint = loggedOutHint,
                    respChallengeAtFinish = respChallengeAtFinish,
                    isBackground = isBackground,
                    concurrent = concurrent,
                    sessionProbe = sessionProbe,
                    handledByProbe = handledByProbe,
                    method = method,
                    url = url,
                    isRead = isRead
                )
            }
        }
    }

    private fun finalizeBridgeInFlightCall(
        payload: BridgePreparedPayload,
        isReply: Boolean,
        queueWaitMs: Long,
        callerDiagSink: do_.linux.lindo.core.network.BridgeCallDiagSink?,
        httpSemaphore: kotlinx.coroutines.sync.Semaphore,
        state: BridgeAttemptState
    ) {
        try {
            silentTimingReqIds.remove(payload.reqId)
            pendingHttpCallbacks.remove(payload.reqId)
            pendingHttpMeta.remove(payload.reqId)
            val rawRetryAfter = pendingHttpRetryAfter.remove(payload.reqId)
            val edgeMeta = pendingHttpEdgeMeta.remove(payload.reqId)
            state.rawRetryAfter = rawRetryAfter
            state.edgeMeta = edgeMeta
            if (isReply) {
                LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "PostSubmit",
                    "Reply transport result (request=${payload.reqId.take(8)}, targetDispatched=${edgeMeta?.targetDispatched}, source=${edgeMeta?.responseSource ?: "unknown"}, status=${state.bridgeResult?.first ?: 0}, effectiveRetryAfter=${rawRetryAfter?.take(64) ?: "none"})")
            }
            callerDiagSink?.let { sink ->
                sink.targetDispatched = edgeMeta?.targetDispatched
                sink.responseSource = edgeMeta?.responseSource
                sink.queueWaitMs = queueWaitMs.coerceAtLeast(0)
                sink.readyWaitMs = state.readyWaitMs.coerceAtLeast(0)
                sink.challengeHeader = edgeMeta?.challengeHeader == true
                sink.cfRay = edgeMeta?.cfRay
                sink.server = edgeMeta?.server
                edgeMeta?.csrfSource?.takeIf { it.isNotBlank() }?.let { sink.csrfMode = it }
                // The policy value may have been derived from an absolute reset timestamp.
                sink.retryAfter = if (edgeMeta == null) rawRetryAfter else edgeMeta.retryAfterHeader
                sink.rateLimitReset = edgeMeta?.rateLimitReset
            }
            val targetWv = state.dispatchedWv
            if (!state.completedFromJs && targetWv != null) {
                runOnUiThread {
                    if (targetWv === apiWebView) {
                        runCatching {
                            targetWv.evaluateJavascript(
                                "if(window.__lindoCancelHttp)window.__lindoCancelHttp(${payload.reqIdQuoted});",
                                null
                            )
                        }
                    }
                }
            }
        } finally {
            httpSemaphore.release()
        }
    }

    private suspend fun handleBridgeTransportAndTimeoutOutcome(
        url: String,
        isBackground: Boolean,
        bridgeTimeoutMs: Long,
        queueWaitMs: Long,
        requestAccount: Long,
        state: BridgeAttemptState
    ): Pair<Int, String>? {
        val bridgeResult = state.bridgeResult
        val isLocalGateway502 = bridgeResult != null &&
            do_.linux.lindo.core.network.isLocalGatewayTransportFailure502(bridgeResult.first, bridgeResult.second)
        if (isLocalGateway502) {
            val result = bridgeResult!!
            val needsExternalRotate = do_.linux.lindo.core.network.requiresExternalStickyRotateForLocal502(
                result.first,
                result.second
            )
            if (needsExternalRotate &&
                do_.linux.lindo.core.network.EchRoutingPolicy.snapshot.active &&
                !NetworkRecoveryPolicy.androidVerifying &&
                !NetworkPolicyEngine.verifyCoordinator.isActive()
            ) {
                do_.linux.lindo.ech.EchGatewayManager.rotateStickyIpAsync()
            }
            LinDoDiagnosticLogger.warn(
                DiagnosticCategory.NETWORK,
                "WebViewBridge",
                "Local ECH gateway returned 502 transport failure (externalRotate=$needsExternalRotate, body=${result.second.take(120)})"
            )
        } else if (bridgeResult != null && bridgeResult.first > 0) {
            consecutiveBridgeFailures.set(0)
            withContext(Dispatchers.Main.immediate) {
                if (requestAccount != UserApiKeyAuthManager.sessionGeneration ||
                    state.dispatchedWv !== apiWebView || state.observedGen != apiWebViewGeneration
                ) return@withContext
                fetchFailures.noteHealthyResponse()
                val status = bridgeResult.first
                if (status == 429 && isBackground && url.substringBefore('?') == "https://linux.do/topics/timings") {
                    LinuxDoRepository.deferReadingTimings(if (isChallengeResponse(bridgeResult)) "timings_challenge_429" else "timings_429")
                }
                if (status in 200..299 && !isChallengeResponse(bridgeResult)) {
                    recoveryStartedMs?.let { start ->
                        LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "TransportRecovery",
                            "firstHttpSuccess status=$status gen=${state.observedGen} elapsedMs=${android.os.SystemClock.elapsedRealtime() - start} bg=$isBackground")
                        recoveryStartedMs = null
                    }
                }
            }
            if (bridgeResult.first in 200..299 && !isChallengeResponse(bridgeResult)) {
                unconfirmedRestoredTempCf = null
            }
        } else if (!state.completedFromJs) {
            // 仅在 JS 硬上限（jsHardCapMs）之后再过 6s 仍彻底无回调（Blink/渲染进程真挂死）时才重建 WebView；
            // 若当前为后台请求超时且存在在途前台请求（尤其写操作），严禁立即 rebuildApiWebView 腰斩在途前台请求！
            if (UserPresenceService.isForeground) {
                val bridgeFailures = consecutiveBridgeFailures.incrementAndGet()
                if (!isBackground && bridgeFailures >= 2 &&
                    !NetworkRecoveryPolicy.androidVerifying &&
                    !NetworkPolicyEngine.verifyCoordinator.isActive()
                ) {
                    do_.linux.lindo.ech.EchGatewayManager.rotateStickyIpAsync()
                }
                val hasInFlightForeground = pendingHttpMeta.values.any { !it.isBackground }
                if (isBackground && hasInFlightForeground) {
                    armPendingTransportRecycle("bg_timeout_recycle")
                    LinDoDiagnosticLogger.warn(
                        DiagnosticCategory.NETWORK,
                        "WebViewBridge",
                        "Deferred apiWebView rebuild on background timeout to protect in-flight foreground request (gen=${state.observedGen})"
                    )
                } else {
                    activityScope.launch {
                        rebuildApiWebView(reason = "js_bridge_no_callback", expectedGeneration = state.observedGen)
                    }
                }
            }
            return 0 to "[BRIDGE_DIAG:kotlin_timeout] timeout=${bridgeTimeoutMs}ms ${buildBridgeKotlinDiagContext(queueWaitMs, isBackground, state)}"
        }
        return null
    }

    private suspend fun handleBridgeStatusZeroOutcome(
        url: String,
        method: String,
        formParams: Map<String, String>?,
        headers: Map<String, String>,
        allowSilentChallengeRetry: Boolean,
        allowOriginLostRetry: Boolean,
        isRead: Boolean,
        isBackground: Boolean,
        reqId: String,
        queueWaitMs: Long,
        requestAccount: Long,
        routeTicket: Pair<Long, Boolean>?,
        rawZero: String,
        state: BridgeAttemptState
    ): Pair<Int, String>? {
        if (rawZero.startsWith("[BRIDGE_DIAG:origin_lost]")) {
            apiWebViewOriginHealthy = false
            if (allowOriginLostRetry && UserPresenceService.isForeground && !isFinishing && !isDestroyed) {
                val restored = refreshApiWebViewOriginAfterVerify(forceReload = true)
                if (restored && isRead && !url.contains("/session/otp/", ignoreCase = true)) {
                    return executeHttpViaWebViewBridge(
                        url = url,
                        method = method,
                        formParams = formParams,
                        headers = headers,
                        allowSilentChallengeRetry = allowSilentChallengeRetry,
                        allowOriginLostRetry = false
                    )
                }
            }
        }
        val edgeMeta = state.edgeMeta
        val failurePhase = do_.linux.lindo.core.network.bridgeConnectionFailurePhase(rawZero)
        if (failurePhase != null && !isBackground && edgeMeta?.csrfSource != "shared") {
            withContext(Dispatchers.Main.immediate) {
                if (state.observedGen != apiWebViewGeneration || state.dispatchedWv !== apiWebView ||
                    requestAccount != UserApiKeyAuthManager.sessionGeneration || pendingTransportRecycleOnNextUse ||
                    routeTicket != do_.linux.lindo.ech.EchGatewayManager.routeTicket()
                ) return@withContext
                if (failureAccount != requestAccount) fetchFailures.noteHealthyResponse()
                failureAccount = requestAccount
                val armed = fetchFailures.recordConnectTimeout(failurePhase, android.os.SystemClock.elapsedRealtime())
                LinDoDiagnosticLogger.warn(DiagnosticCategory.NETWORK, "TransportRecovery",
                    "request=${reqId.take(8)} gen=${state.observedGen} phase=$failurePhase targetDispatched=${edgeMeta?.targetDispatched} " +
                        "waves=${fetchFailures.waveCount()} armed=$armed pendingHttp=${pendingHttpCallbacks.size}")
                if (armed) activityScope.launch { recoverFetchTimeoutIfNeeded() }
            }
        }
        val isRealNetTimeoutOrDrop = rawZero.startsWith("[BRIDGE_DIAG:js_timeout]") ||
            rawZero.startsWith("[BRIDGE_DIAG:csrf_timeout]") ||
            rawZero.startsWith("[BRIDGE_DIAG:js_fetch_err]") ||
            rawZero.startsWith("[BRIDGE_DIAG:csrf_net_err]")
        if (isRealNetTimeoutOrDrop &&
            !isBackground &&
            fetchFailures.waveCount() >= 2 &&
            do_.linux.lindo.core.network.EchRoutingPolicy.snapshot.active &&
            !NetworkRecoveryPolicy.androidVerifying &&
            !NetworkPolicyEngine.verifyCoordinator.isActive()
        ) {
            do_.linux.lindo.ech.EchGatewayManager.rotateStickyIpAsync()
        }
        val enriched = if (rawZero.startsWith("[BRIDGE_DIAG:")) {
            "$rawZero ${buildBridgeKotlinDiagContext(queueWaitMs, isBackground, state)} profile=$activeWebViewProfileName"
        } else {
            "[BRIDGE_DIAG:js_status_zero] ${buildBridgeKotlinDiagContext(queueWaitMs, isBackground, state)} profile=$activeWebViewProfileName" + (if (rawZero.isNotBlank()) " raw=$rawZero" else "")
        }
        return 0 to enriched
    }

    private suspend fun handleBridgeForegroundChallengeOutcome(
        url: String,
        method: String,
        formParams: Map<String, String>?,
        headers: Map<String, String>,
        isRead: Boolean,
        isReply: Boolean,
        reqId: String,
        requestAccount: Long,
        readKey: String?,
        manualRetry: Boolean,
        state: BridgeAttemptState
    ) {
        val bridgeResult = state.bridgeResult
        val rawRetryAfter = state.rawRetryAfter
        if (bridgeResult != null && bridgeResult.first == 429) {
            withContext(Dispatchers.Main.immediate) {
                if (requestAccount != UserApiKeyAuthManager.sessionGeneration || NetworkRecoveryPolicy.androidVerifying) return@withContext
                if (state.verificationWindowAtDispatch != lastCompletedVerificationWindow) {
                    LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "SiteVerify",
                        "Challenge-429 response arrived after verification completed (method=$method, status=429)")
                    return@withContext
                }
                when (
                    val action = NetworkPolicyEngine.handleForegroundChallenge429(
                        status = 429,
                        rawBody = bridgeResult.second,
                        retryAfterHeader = rawRetryAfter,
                        operation = readKey,
                        manualRetry = manualRetry
                    )
                ) {
                    ForegroundChallenge429Action.Ignore -> Unit
                    is ForegroundChallenge429Action.Backoff -> {
                        // If CF challenge-429 has repeated in this unverified session (including retries
                        // inside the backoff window or across endpoints), mark dispatched cf_clearance
                        // challenged so interactive verification purges and rotates cleanly.
                        val sessionHits = NetworkPolicyEngine.cf429Classifier.totalHitsSinceReset()
                        if (sessionHits >= 2) {
                            state.dispatchedClearances.forEach { CfClearanceAuthority.noteChallenged(it, soft429 = true) }
                        }
                        val missingClearanceColdChallenge =
                            state.dispatchedClearances.isEmpty() &&
                                !CfClearanceAuthority.hasHealthyIncumbent() &&
                                rawRetryAfter.isNullOrBlank()
                        val read = AndroidForumRead.fromRequest(url, method, headers)
                        val topic = if (isReply) formParams?.get("topic_id")?.toLongOrNull()?.takeIf { it > 0 } else null
                        val page = topic?.let { "https://linux.do/t/$it" } ?: read?.pageUrl()
                        if (page != null && (topic != null || read?.topic != null || verificationPage?.account != requestAccount)) {
                            verificationPage = AndroidVerificationPage(requestAccount, page)
                        }
                        val globalCooldownMs = NetworkPolicyEngine.effectiveGlobalChallenge429CooldownMs(
                            classifierRemainingMs = action.remainingMs,
                            sessionHits = sessionHits,
                            missingClearanceColdChallenge = missingClearanceColdChallenge
                        )
                        LinuxDoRepository.noteForegroundChallenge429Cooldown(globalCooldownMs)
                        val echSnap = do_.linux.lindo.core.network.EchRoutingPolicy.snapshot
                        val rotatedStickyOnChl429 = do_.linux.lindo.core.network.NetworkPolicyEngine.challengeLoopDetector
                            .shouldRotateEchStickyIpOnChallenge429(
                                echActive = echSnap.active,
                                verifying = NetworkRecoveryPolicy.androidVerifying
                            )
                        if (rotatedStickyOnChl429) {
                            val passAge = do_.linux.lindo.core.network.NetworkPolicyEngine.challengeLoopDetector.lastPassAgeSecs()
                            val chlCount = do_.linux.lindo.core.network.NetworkPolicyEngine.challengeLoopDetector.recentChallenge429Count()
                            LinDoDiagnosticLogger.info(
                                DiagnosticCategory.NETWORK,
                                "EchGateway",
                                "Rotating sticky IP (30m penalty) after short-interval challenge-429 (stickyIp=${echSnap.stickyIp.ifBlank { "auto" }}, lastPassAge=${passAge ?: -1}s, chl429=$chlCount)"
                            )
                            do_.linux.lindo.ech.EchGatewayManager.rotateStickyIpForChallengeAsync()
                        }
                        if (missingClearanceColdChallenge) {
                            ScreenTrackEngine.pauseAndDropForSiteVerification()
                            NetworkPolicyEngine.updateVerifyAttentionNeeded(true)
                        }
                        LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "SiteVerify",
                            "Foreground API challenge-429 (request=${reqId.take(8)}, method=$method, backoffMs=${action.remainingMs}, globalCoolMs=$globalCooldownMs, hits=${NetworkPolicyEngine.cf429Classifier.currentConsecutiveHits()}/$sessionHits, markedChallenged=${sessionHits >= 2}, missingCf=$missingClearanceColdChallenge, stickyRotated=$rotatedStickyOnChl429, autoPopup=false)")
                    }
                }
            }
        } else {
            withContext(Dispatchers.Main.immediate) {
                if (requestAccount != UserApiKeyAuthManager.sessionGeneration || NetworkRecoveryPolicy.androidVerifying) return@withContext
                if (state.verificationWindowAtDispatch != lastCompletedVerificationWindow) {
                    LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "SiteVerify",
                        "Challenge response arrived after verification completed (method=$method, status=${bridgeResult?.first})")
                    return@withContext
                }
                state.dispatchedClearances.forEach { CfClearanceAuthority.noteChallenged(it) }
                if (!isRead) {
                    NetworkPolicyEngine.noteForegroundWriteChallenge()
                }
                val echSnap = do_.linux.lindo.core.network.EchRoutingPolicy.snapshot
                val rotatedStickyOnFgChl = do_.linux.lindo.core.network.NetworkPolicyEngine.challengeLoopDetector
                    .shouldRotateEchStickyIpOnChallenge429(
                        echActive = echSnap.active,
                        verifying = NetworkRecoveryPolicy.androidVerifying
                    )
                if (rotatedStickyOnFgChl) {
                    val passAge = do_.linux.lindo.core.network.NetworkPolicyEngine.challengeLoopDetector.lastPassAgeSecs()
                    val chlCount = do_.linux.lindo.core.network.NetworkPolicyEngine.challengeLoopDetector.recentChallenge429Count()
                    LinDoDiagnosticLogger.info(
                        DiagnosticCategory.NETWORK,
                        "EchGateway",
                        "Rotating sticky IP (30m penalty) after short-interval foreground challenge (stickyIp=${echSnap.stickyIp.ifBlank { "auto" }}, status=${bridgeResult?.first}, lastPassAge=${passAge ?: -1}s, chl429=$chlCount)"
                    )
                    do_.linux.lindo.ech.EchGatewayManager.rotateStickyIpForChallengeAsync()
                }
                ScreenTrackEngine.pauseAndDropForSiteVerification()
                val read = AndroidForumRead.fromRequest(url, method, headers)
                val topic = if (isReply) formParams?.get("topic_id")?.toLongOrNull()?.takeIf { it > 0 } else null
                val page = topic?.let { "https://linux.do/t/$it" } ?: read?.pageUrl() ?: if (!isRead) "https://linux.do/" else null
                if (page != null && (topic != null || read?.topic != null || !isRead ||
                        verificationPage?.account != requestAccount || verificationPage?.url == page)) {
                    val readRoute = state.dispatchedViaVpn.takeIf { read != null && bridgeResult?.first == 403 }
                    verificationPage = AndroidVerificationPage(requestAccount, page, readRoute)
                }
                NetworkPolicyEngine.updateVerifyAttentionNeeded(true)
                LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "SiteVerify",
                    "Site requested verification (request=${reqId.take(8)}, method=$method, status=${bridgeResult?.first}, replay=false)")
            }
        }
    }

    private suspend fun executeHttpViaWebViewBridge(
        url: String,
        method: String,
        formParams: Map<String, String>?,
        headers: Map<String, String>,
        allowSilentChallengeRetry: Boolean = true,
        allowOriginLostRetry: Boolean = true,
        allowRebuildRetry: Boolean = true,
        allow429BurstRetry: Boolean = true
    ): Pair<Int, String>? {
        val requestAccount = UserApiKeyAuthManager.sessionGeneration
        if (NetworkRecoveryPolicy.androidSigningIn) return null
        val routeTicket = do_.linux.lindo.ech.EchGatewayManager.routeTicket()
        val isRead = method.equals("GET", true) || method.equals("HEAD", true)
        val isBackground = headers.entries.any {
            it.key.equals("Discourse-Background", ignoreCase = true) && it.value.equals("true", ignoreCase = true)
        }
        val callContext = kotlin.coroutines.coroutineContext[do_.linux.lindo.core.network.ActiveCallDeadlineContext]
        val sessionProbe = method.equals("GET", true) &&
            url.substringBefore('?') == "https://linux.do/session/current.json"
        val checkingSavedLogin = sessionProbe && callContext?.sessionCheck in
            setOf("home", "profile-bg", "profile", "auth-denial", "confirm", "fallback")
        val callerDeadline = callContext?.deadline
        val readKey = if (isRead && !isBackground) do_.linux.lindo.core.network.challengeReadKey(requestAccount, method, url) else null
        val manualRetry = readKey != null && callContext?.manualRetryKey == readKey

        ensureBridgePreSemaphoreReady(
            url = url,
            isBackground = isBackground,
            allowSilentChallengeRetry = allowSilentChallengeRetry,
            callerDeadline = callerDeadline
        )?.let { return it }

        val reqId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<Pair<Int, String>>()
        val formBodyEncoded = encodeBridgeFormParams(formParams)
        val isReply = method.equals("POST", true) && url.substringBefore('?') == "https://linux.do/posts.json" &&
            formParams?.containsKey("topic_id") == true
        // The UI can close before its account-cookie persistence job finishes.
        if (isReply && !awaitReplySessionSync(reqId.take(8), callerDeadline)) {
            return 0 to "[BRIDGE_DIAG:reply_session_sync_timeout] request=${reqId.take(8)}"
        }
        val payload = prepareBridgePayload(
            reqId = reqId,
            url = url,
            method = method,
            formBodyEncoded = formBodyEncoded,
            headers = headers,
            isRead = isRead,
            isBackground = isBackground
        )

        val httpSemaphore = if (isBackground) {
            webViewBackgroundHttpSemaphore
        } else {
            webViewForegroundHttpSemaphore
        }
        val bridgeTimeoutMs = payload.timeoutBudget.kotlinTimeoutMs
        val queueStartMs = System.currentTimeMillis()
        httpSemaphore.acquire()
        val queueWaitMs = System.currentTimeMillis() - queueStartMs
        val state = BridgeAttemptState(observedGen = apiWebViewGeneration)
        val callerDiagSink = kotlin.coroutines.coroutineContext[do_.linux.lindo.core.network.BridgeCallDiagSink]
        populateInitialBridgeDiagSink(payload, isBackground, callerDiagSink)
        try {
            ensureBridgePostSemaphoreReady(
                method = method,
                url = url,
                isBackground = isBackground,
                queueWaitMs = queueWaitMs,
                state = state
            )?.let { return it }

            val isSilentTimingUrl = url.contains("/topics/timings", ignoreCase = true)
            if (isSilentTimingUrl) silentTimingReqIds.add(reqId)
            val createdWallMs = System.currentTimeMillis()
            pendingHttpCallbacks[reqId] = deferred
            pendingHttpMeta[reqId] = PendingHttpMeta(
                isBackground = isBackground,
                isRead = isRead,
                createdAtWallMs = createdWallMs,
                docEpoch = apiWebViewDocEpoch.get()
            )
            prepareAndDispatchBridgeJs(
                url = url,
                method = method,
                headers = headers,
                payload = payload,
                requestAccount = requestAccount,
                isRead = isRead,
                isBackground = isBackground,
                isReply = isReply,
                checkingSavedLogin = checkingSavedLogin,
                createdWallMs = createdWallMs,
                queueWaitMs = queueWaitMs,
                callerDeadline = callerDeadline,
                callerDiagSink = callerDiagSink,
                deferred = deferred,
                state = state
            )?.let { return it }

            val response = withTimeoutOrNull(bridgeTimeoutMs) {
                deferred.await()
            }
            if (response != null) {
                state.completedFromJs = true
            }
            state.bridgeResult = response
            handleBridgeResponseAndSyncCookies(
                url = url,
                method = method,
                payload = payload,
                requestAccount = requestAccount,
                routeTicket = routeTicket,
                isRead = isRead,
                isBackground = isBackground,
                sessionProbe = sessionProbe,
                sessionCheck = callContext?.sessionCheck,
                callerDiagSink = callerDiagSink,
                response = response,
                state = state
            )
        } finally {
            finalizeBridgeInFlightCall(
                payload = payload,
                isReply = isReply,
                queueWaitMs = queueWaitMs,
                callerDiagSink = callerDiagSink,
                httpSemaphore = httpSemaphore,
                state = state
            )
        }

        val bridgeResult = state.bridgeResult
        if (bridgeResult?.first == REBUILD_ABORTED_STATUS) {
            if (allowRebuildRetry &&
                isRead &&
                !isFinishing &&
                !isDestroyed &&
                !url.contains("/session/otp/", ignoreCase = true)
            ) {
                return executeHttpViaWebViewBridge(
                    url = url,
                    method = method,
                    formParams = formParams,
                    headers = headers,
                    allowSilentChallengeRetry = allowSilentChallengeRetry,
                    allowOriginLostRetry = allowOriginLostRetry,
                    allowRebuildRetry = false
                )
            }
            return 0 to "[BRIDGE_DIAG:rebuild_aborted] ${buildBridgeKotlinDiagContext(queueWaitMs, isBackground, state)}"
        }

        handleBridgeTransportAndTimeoutOutcome(
            url = url,
            isBackground = isBackground,
            bridgeTimeoutMs = bridgeTimeoutMs,
            queueWaitMs = queueWaitMs,
            requestAccount = requestAccount,
            state = state
        )?.let { return it }

        if (bridgeResult != null && bridgeResult.first == 0) {
            return handleBridgeStatusZeroOutcome(
                url = url,
                method = method,
                formParams = formParams,
                headers = headers,
                allowSilentChallengeRetry = allowSilentChallengeRetry,
                allowOriginLostRetry = allowOriginLostRetry,
                isRead = isRead,
                isBackground = isBackground,
                reqId = reqId,
                queueWaitMs = queueWaitMs,
                requestAccount = requestAccount,
                routeTicket = routeTicket,
                rawZero = bridgeResult.second,
                state = state
            )
        }

        if (isChallengeResponse(bridgeResult) && !isBackground) {
            handleBridgeForegroundChallengeOutcome(
                url = url,
                method = method,
                formParams = formParams,
                headers = headers,
                isRead = isRead,
                isReply = isReply,
                reqId = reqId,
                requestAccount = requestAccount,
                readKey = readKey,
                manualRetry = manualRetry,
                state = state
            )
        }
        return bridgeResult
    }

    private val installBinaryBridgeHelperJs = """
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

    private suspend fun fetchBinaryViaWebViewBridge(
        url: String
    ): UserApiKeyAuthManager.BinaryHttpPayload? {
        if (LinuxDoRepository.shouldPauseForSiteVerification(url) ||
            LinuxDoRepository.isRateLimitedNow() ||
            LinuxDoRepository.isBackgroundChallengeCooldownActive() ||
            do_.linux.lindo.core.network.NetworkPolicyEngine.isMediaInCooldown()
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

    fun isChallengeResponse(candidate: Pair<Int, String>?): Boolean {
        if (candidate == null) return false
        return candidate.first in setOf(403, 429, 503) &&
            !LinuxDoRepository.isLocalPausedVerificationResponse(candidate.second) &&
            (candidate.second.startsWith(CF_MITIGATED_CHALLENGE_PREFIX) ||
                do_.linux.lindo.core.network.looksLikeCloudflareChallenge(candidate.second))
    }

    private suspend fun executeMultipartUploadViaWebViewBridge(
        fileName: String,
        mimeType: String,
        base64Bytes: String
    ): Pair<Int, String>? {
        val rawBytes = withContext(Dispatchers.Default) {
            runCatching { android.util.Base64.decode(base64Bytes, android.util.Base64.DEFAULT) }.getOrNull()
        } ?: return null
        return executeMultipartUploadViaWebViewBridge(fileName, mimeType, rawBytes)
    }

    private suspend fun executeMultipartUploadViaWebViewBridge(
        fileName: String,
        mimeType: String,
        rawBytes: ByteArray
    ): Pair<Int, String>? {
        val coordinator = do_.linux.lindo.core.network.NetworkPolicyEngine.verifyCoordinator
        val callerDeadline = kotlin.coroutines.coroutineContext[do_.linux.lindo.core.network.ActiveCallDeadlineContext]?.deadline
        if (coordinator.isActive()) {
            callerDeadline?.pause()
            try {
                coordinator.awaitActiveFlightIfAny(upgradeTo = do_.linux.lindo.core.network.VerifyPresentation.BLOCKING)
            } finally {
                callerDeadline?.resume()
            }
        }
        return uploadOnce(fileName, mimeType, rawBytes)
    }

    private suspend fun uploadOnce(fileName: String, mimeType: String, rawBytes: ByteArray): Pair<Int, String>? {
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
        val preWaitGen = apiWebViewGeneration
        val isReady = withTimeoutOrNull(8_000L) { apiWebViewReady.await() }
        if (isReady != true || !apiWebViewOriginHealthy) {
            val recovered = UserPresenceService.isForeground &&
                !isFinishing &&
                !isDestroyed &&
                rebuildApiWebView(
                    reason = if (isReady == false) "bootstrap_origin_error" else "ready_await_timeout",
                    force = isReady == false,
                    expectedGeneration = preWaitGen
                ) &&
                apiWebViewOriginHealthy
            if (!recovered) {
                return null
            }
        }

        val uploadType = kotlin.coroutines.coroutineContext[do_.linux.lindo.core.network.ActiveUploadTypeContext]
            ?.uploadType?.takeIf { it.isNotBlank() } ?: "composer"
        val uploadTypeQuoted = JSONObject.quote(uploadType)
        val reqId = UUID.randomUUID().toString()
        val reqIdQuoted = JSONObject.quote(reqId)
        val deferred = CompletableDeferred<Pair<Int, String>>()
        val requestAccount = UserApiKeyAuthManager.sessionGeneration
        val createdWallMs = System.currentTimeMillis()

        webViewForegroundHttpSemaphore.acquire()
        var completedFromJs = false
        var dispatchedWv: WebView? = null
        var verificationWindowAtDispatch = 0L
        var dispatchedClearances: List<String> = emptyList()
        var rawRetryAfter: String? = null
        var uploadResult: Pair<Int, String>? = null
        val uploadRoute = do_.linux.lindo.core.network.EchRoutingPolicy.snapshot
        var uploadMeta: PendingHttpEdgeMeta? = null
        try {
            if (LinuxDoRepository.isRateLimitedNow()) {
                return LinuxDoRepository.localRateLimitResponse()
            }
            LinuxDoRepository.requireConfirmedWriteSession()
            pendingUploadPayloads[reqId] = rawBytes
            pendingHttpCallbacks[reqId] = deferred
            pendingHttpMeta[reqId] = PendingHttpMeta(
                isBackground = false,
                isRead = false,
                createdAtWallMs = createdWallMs,
                docEpoch = apiWebViewDocEpoch.get()
            )
            if (apiWebView == null && !isFinishing && !isDestroyed) {
                withContext(Dispatchers.Main) {
                    if (apiWebView == null && !isFinishing && !isDestroyed) {
                        initPersistentApiWebView()
                    }
                }
            }
            if (!apiWebViewReady.isCompleted || !apiWebViewOriginHealthy) {
                val postAcquireGen = apiWebViewGeneration
                val readyAfterAcquire = withTimeoutOrNull(8_000L) { apiWebViewReady.await() }
                if (readyAfterAcquire != true || !apiWebViewOriginHealthy) {
                    val recovered = UserPresenceService.isForeground &&
                        !isFinishing &&
                        !isDestroyed &&
                        rebuildApiWebView(
                            reason = if (readyAfterAcquire == false) "bootstrap_origin_error" else "ready_await_timeout",
                            force = readyAfterAcquire == false,
                            expectedGeneration = postAcquireGen
                        ) &&
                        apiWebViewOriginHealthy
                    if (!recovered) {
                        return null
                    }
                }
            }

            apiWebViewNavBarrier?.let { if (!it.await()) return null }
            if (NetworkRecoveryPolicy.androidVerifying) return null
            val preCookieStr = runOnCookieIo {
                val cm = MainActivity.currentWebViewCookieManager()
                val cookieStr = ensureAuthCookiesInWebKit(cm, "before POST /uploads.json #${reqId.take(8)}")
                dispatchedClearances = getAllCookieValues(cookieStr, "cf_clearance")
                if (cookieStr.isNotBlank() && requestAccount == UserApiKeyAuthManager.sessionGeneration && !SavedAccounts.busy) {
                    CookieSentinel.syncFromAuthoritativeBrowserCookieString(
                        cookieStr,
                        allowAuthCookies = UserApiKeyAuthManager.isAuthorized()
                    )
                }
                cookieStr
            }
            LinuxDoRepository.requireBrowserWriteCredential(hasCookieNamed(preCookieStr, "_t"), false)
            val launched = withContext(Dispatchers.Main) {
                if (NetworkRecoveryPolicy.androidVerifying || NetworkRecoveryPolicy.androidSigningIn ||
                    requestAccount != UserApiKeyAuthManager.sessionGeneration) return@withContext false
                val liveWv = apiWebView ?: return@withContext false
                verificationWindowAtDispatch = lastCompletedVerificationWindow
                dispatchedWv = liveWv
                pendingHttpMeta[reqId] = PendingHttpMeta(
                    isBackground = false,
                    isRead = false,
                    createdAtWallMs = createdWallMs,
                    docEpoch = apiWebViewDocEpoch.get()
                )
                attachApiWebViewInTinyHost(liveWv)
                if (UserPresenceService.isForeground) {
                    liveWv.onResume()
                    liveWv.resumeTimers()
                }
                val initialCachedCsrf = LinuxDoRepository.getCachedCsrfToken().orEmpty()
                val currentCsrfOwner = csrfOwnerTag(preCookieStr)
                val hasBrowserSessionCookie = hasCookieNamed(preCookieStr, "_t")

                val jsCode = """
                    (async function() {
                        window.__lindoActiveHttp = window.__lindoActiveHttp || {};
                        window.__lindoCancelHttp = window.__lindoCancelHttp || function(id) {
                            const cancelFn = window.__lindoActiveHttp && window.__lindoActiveHttp[id];
                            if (cancelFn) {
                                delete window.__lindoActiveHttp[id];
                                try { cancelFn(); } catch (_) {}
                            }
                        };
                        const reqKey = $reqIdQuoted;
                        let cancelledByKotlin = false;
                        const controller = new AbortController();
                        window.__lindoActiveHttp[reqKey] = function() {
                            cancelledByKotlin = true;
                            try { controller.abort(); } catch (_) {}
                        };
                        const timer = setTimeout(() => {
                            try { controller.abort(); } catch (_) {}
                        }, 90000);
                        let csrfLastStatus = 0;
                        let csrfLastBody = '';
                        let csrfLastMitigated = '';
                        let csrfLastRetryAfter = '';
                        let targetDispatched = false;
                        let csrfHeaders;
                        function reportUpload(status, body, cfMitigated, retryAfter, source = 'local', headers) {
                            if (cancelledByKotlin) return;
                            if (window.LinDoJsBridge && window.LinDoJsBridge.onHttpResultDiag) {
                                const reset = headers && (headers.get('x-ratelimit-reset') || headers.get('ratelimit-reset') || headers.get('x-rate-limit-reset'));
                                window.LinDoJsBridge.onHttpResultDiag(reqKey, status, body || '', cfMitigated || '',
                                    retryAfter || '', '', (headers && headers.get('cf-ray')) || '',
                                    (headers && headers.get('server')) || '', '', source, targetDispatched, reset || '');
                            } else if (window.LinDoJsBridge && window.LinDoJsBridge.onHttpResultWithRetryAfter) {
                                window.LinDoJsBridge.onHttpResultWithRetryAfter(reqKey, status, body || '', cfMitigated || '', retryAfter || '');
                            } else if (window.LinDoJsBridge && window.LinDoJsBridge.onHttpResultWithMeta) {
                                window.LinDoJsBridge.onHttpResultWithMeta(reqKey, status, body || '', cfMitigated || '');
                            } else if (window.LinDoJsBridge) {
                                window.LinDoJsBridge.onHttpResult(reqKey, status, body || '');
                            }
                        }
                        async function refreshCsrfToken(forceFresh) {
                            if (!forceFresh) {
                                const metaCsrf = document.querySelector('meta[name="csrf-token"]');
                                const cached = window.__lindoCsrf || (metaCsrf && metaCsrf.content);
                                if (cached) return cached;
                            }
                            try {
                                const csrfOpts = {
                                    headers: { 'Accept': 'application/json, text/javascript, */*; q=0.01', 'X-Requested-With': 'XMLHttpRequest' },
                                    credentials: 'include',
                                    cache: 'no-cache',
                                    referrerPolicy: 'strict-origin-when-cross-origin',
                                    signal: controller.signal
                                };
                                if (window.location.origin === 'https://linux.do') {
                                    csrfOpts.referrer = 'https://linux.do/';
                                }
                                const csrfResp = await fetch('https://linux.do/session/csrf.json', csrfOpts);
                                csrfHeaders = csrfResp.headers;
                                csrfLastStatus = csrfResp.status || 0;
                                csrfLastMitigated = csrfResp.headers.get('cf-mitigated') || '';
                                csrfLastRetryAfter = csrfResp.headers.get('Retry-After') || '';
                                if (csrfResp.ok && !csrfLastMitigated) {
                                    const csrfData = await csrfResp.json();
                                    if (csrfData && csrfData.csrf) {
                                        window.__lindoCsrf = csrfData.csrf;
                                        if (window.LinDoJsBridge && window.LinDoJsBridge.onCsrfTokenUpdated) {
                                            window.LinDoJsBridge.onCsrfTokenUpdated(csrfData.csrf);
                                        }
                                        return csrfData.csrf;
                                    }
                                } else {
                                    csrfLastBody = await csrfResp.text();
                                }
                            } catch (_) {}
                            return '';
                        }
                        try {
                            const hdrs = {
                                'Accept': 'application/json, text/javascript, */*; q=0.01',
                                'X-Requested-With': 'XMLHttpRequest',
                                'Discourse-Present': 'true'
                            };
                            if ($hasBrowserSessionCookie) {
                                hdrs['Discourse-Logged-In'] = 'true';
                            }
                            const currentOwner = ${JSONObject.quote(currentCsrfOwner)};
                            let ownerChanged = false;
                            if (window.__lindoCsrfCookieOwner !== currentOwner) {
                                ownerChanged = true;
                                window.__lindoCsrf = null;
                                window.__lindoCsrfPromise = null;
                                window.__lindoCsrfCookieOwner = currentOwner;
                            }
                            const kotlinCsrf = ${JSONObject.quote(initialCachedCsrf)};
                            if (!kotlinCsrf) {
                                window.__lindoCsrf = null;
                            } else if (!ownerChanged) {
                                window.__lindoCsrf = kotlinCsrf;
                            }
                            const csrf = await refreshCsrfToken(false);
                            if (!csrf) {
                                reportUpload(csrfLastStatus || 0, csrfLastBody, csrfLastMitigated, csrfLastRetryAfter, 'csrf', csrfHeaders);
                                return;
                            }
                            hdrs['X-CSRF-Token'] = csrf;
                            const totalLen = (window.LinDoJsBridge && window.LinDoJsBridge.getUploadByteLength)
                                ? window.LinDoJsBridge.getUploadByteLength(reqKey)
                                : -1;
                            if (totalLen < 0) {
                                reportUpload(0, '', '');
                                return;
                            }
                            const chunkBytes = 196608;
                            const chunks = [];
                            for (let offset = 0; offset < totalLen; offset += chunkBytes) {
                                if (cancelledByKotlin) return;
                                const chunkB64 = window.LinDoJsBridge.readUploadChunkBase64(reqKey, offset, chunkBytes);
                                if (!chunkB64) {
                                    reportUpload(0, '', '');
                                    return;
                                }
                                const binStr = atob(chunkB64);
                                const len = binStr.length;
                                const part = new Uint8Array(len);
                                for (let i = 0; i < len; i++) {
                                    part[i] = binStr.charCodeAt(i);
                                }
                                chunks.push(part);
                            }
                            const blob = new Blob(chunks, { type: ${JSONObject.quote(mimeType)} });
                            function buildFormData() {
                                const fd = new FormData();
                                fd.append('upload_type', $uploadTypeQuoted);
                                fd.append('type', $uploadTypeQuoted);
                                fd.append('synchronous', 'true');
                                fd.append('files[]', blob, ${JSONObject.quote(fileName)});
                                return fd;
                            }
                            function buildUploadOpts() {
                                const uo = {
                                    method: 'POST',
                                    headers: hdrs,
                                    body: buildFormData(),
                                    credentials: 'include',
                                    referrerPolicy: 'strict-origin-when-cross-origin',
                                    signal: controller.signal
                                };
                                if (window.location.origin === 'https://linux.do') {
                                    uo.referrer = 'https://linux.do/';
                                }
                                return uo;
                            }
                            const uploadOptions = buildUploadOpts();
                            targetDispatched = true;
                            let resp = await fetch('https://linux.do/uploads.json', uploadOptions);
                            let text = await resp.text();
                            let cfMitigated = (resp && resp.headers && resp.headers.get('cf-mitigated')) || '';
                            if (!cfMitigated && (resp.status === 403 || resp.status === 422) && /csrf|invalid authenticity token|bad csrf/i.test(text)) {
                                window.__lindoCsrf = null;
                                if (window.LinDoJsBridge && window.LinDoJsBridge.onCsrfTokenUpdated) {
                                    window.LinDoJsBridge.onCsrfTokenUpdated('');
                                }
                            }
                            reportUpload(resp.status, text, cfMitigated, resp.headers.get('Retry-After'), 'target', resp.headers);
                        } catch (err) {
                            reportUpload(0, '', '');
                        } finally {
                            clearTimeout(timer);
                            if (window.__lindoActiveHttp) {
                                delete window.__lindoActiveHttp[reqKey];
                            }
                        }
                    })();
                """.trimIndent()

                liveWv.evaluateJavascript(jsCode, null)
                true
            }
            if (!launched) return null

            val response = withTimeoutOrNull(92_000L) {
                deferred.await()
            }
            uploadResult = response
            if (response != null) {
                completedFromJs = true
            }
            runOnCookieIo {
                val cm = runCatching { MainActivity.currentWebViewCookieManager() }.getOrNull()
                val latestCookies = runCatching { cm?.getCookie("https://linux.do") }.getOrNull().orEmpty()
                if (requestAccount == UserApiKeyAuthManager.sessionGeneration && !SavedAccounts.busy) {
                    if (latestCookies.isNotBlank()) {
                        CookieSentinel.syncFromAuthoritativeBrowserCookieString(
                            latestCookies,
                            allowAuthCookies = UserApiKeyAuthManager.isAuthorized()
                        )
                        lastObservedCookieSnapshot = latestCookies
                        lastCookieFlushEpochMs = System.currentTimeMillis()
                    }
                    runCatching { cm?.flush() }
                }
            }
        } finally {
            pendingUploadPayloads.remove(reqId)
            pendingHttpCallbacks.remove(reqId)
            pendingHttpMeta.remove(reqId)
            rawRetryAfter = pendingHttpRetryAfter.remove(reqId)
            uploadMeta = pendingHttpEdgeMeta.remove(reqId)
            val targetWv = dispatchedWv
            if (!completedFromJs && targetWv != null) {
                runOnUiThread {
                    if (targetWv === apiWebView) {
                        runCatching {
                            targetWv.evaluateJavascript(
                                "if(window.__lindoCancelHttp)window.__lindoCancelHttp($reqIdQuoted);",
                                null
                            )
                        }
                    }
                }
            }
            webViewForegroundHttpSemaphore.release()
        }

        if (uploadResult?.first == REBUILD_ABORTED_STATUS) return null

        // Report the actual failing step, never a file name, upload body or CSRF token.
        val meta = uploadMeta
        val status = uploadResult?.first ?: 0
        if (meta != null && status >= 400 && meta.responseSource in setOf("csrf", "target")) {
            val preflight = meta.responseSource == "csrf"
            LinDoDiagnosticLogger.recordHttpFailure(
                method = if (preflight) "GET" else "POST",
                url = if (preflight) "https://linux.do/session/csrf.json" else "https://linux.do/uploads.json",
                statusCode = status, transport = "WebViewUpload",
                elapsedMs = (System.currentTimeMillis() - createdWallMs).coerceAtLeast(0L),
                cfMitigated = if (meta.challengeHeader) "challenge" else null,
                cfRay = meta.cfRay, retryAfter = meta.retryAfterHeader, server = meta.server,
                rateLimitReset = meta.rateLimitReset, routeAtStart = uploadRoute,
                inferredChallenge = isChallengeResponse(uploadResult),
                responseSnippet = uploadResult?.second?.takeIf { status == 429 },
                diagnosticMeta = "bg=false request=${reqId.take(8)} source=${meta.responseSource} " +
                    "operation=upload targetDispatched=${meta.targetDispatched}"
            )
        }

        if (isChallengeResponse(uploadResult)) {
            if (uploadResult?.first == 429) {
                withContext(Dispatchers.Main.immediate) {
                    if (requestAccount != UserApiKeyAuthManager.sessionGeneration || NetworkRecoveryPolicy.androidVerifying) return@withContext
                    if (verificationWindowAtDispatch != lastCompletedVerificationWindow) return@withContext
                    when (
                        val action = NetworkPolicyEngine.handleForegroundChallenge429(
                            status = 429,
                            rawBody = uploadResult.second,
                            retryAfterHeader = rawRetryAfter
                        )
                    ) {
                        ForegroundChallenge429Action.Ignore -> Unit
                        is ForegroundChallenge429Action.Backoff -> {
                            val sessionHits = NetworkPolicyEngine.cf429Classifier.totalHitsSinceReset()
                            if (sessionHits >= 2) {
                                dispatchedClearances.forEach { CfClearanceAuthority.noteChallenged(it, soft429 = true) }
                            }
                            if (verificationPage?.account != requestAccount) {
                                verificationPage = AndroidVerificationPage(requestAccount, "https://linux.do/")
                            }
                            val missingClearanceColdChallenge =
                                dispatchedClearances.isEmpty() &&
                                    !CfClearanceAuthority.hasHealthyIncumbent() &&
                                    rawRetryAfter.isNullOrBlank()
                            val globalCooldownMs = NetworkPolicyEngine.effectiveGlobalChallenge429CooldownMs(
                                classifierRemainingMs = action.remainingMs,
                                sessionHits = sessionHits,
                                missingClearanceColdChallenge = missingClearanceColdChallenge
                            )
                            LinuxDoRepository.noteForegroundChallenge429Cooldown(globalCooldownMs)
                            val echSnap = do_.linux.lindo.core.network.EchRoutingPolicy.snapshot
                            if (do_.linux.lindo.core.network.NetworkPolicyEngine.challengeLoopDetector
                                    .shouldRotateEchStickyIpOnChallenge429(
                                        echActive = echSnap.active,
                                        verifying = NetworkRecoveryPolicy.androidVerifying
                                    )
                            ) {
                                do_.linux.lindo.ech.EchGatewayManager.rotateStickyIpForChallengeAsync()
                            }
                            LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "SiteVerify",
                                "Foreground upload challenge-429 (request=${reqId.take(8)}, backoffMs=${action.remainingMs}, globalCoolMs=$globalCooldownMs, hits=${NetworkPolicyEngine.cf429Classifier.currentConsecutiveHits()}/$sessionHits, markedChallenged=${sessionHits >= 2})")
                        }
                    }
                }
            } else {
                withContext(Dispatchers.Main.immediate) {
                    if (requestAccount != UserApiKeyAuthManager.sessionGeneration || NetworkRecoveryPolicy.androidVerifying) return@withContext
                    if (verificationWindowAtDispatch != lastCompletedVerificationWindow) return@withContext
                    dispatchedClearances.forEach { CfClearanceAuthority.noteChallenged(it) }
                    NetworkPolicyEngine.noteForegroundWriteChallenge()
                    ScreenTrackEngine.pauseAndDropForSiteVerification()
                    if (verificationPage?.account != requestAccount) {
                        verificationPage = AndroidVerificationPage(requestAccount, "https://linux.do/")
                    }
                    NetworkPolicyEngine.updateVerifyAttentionNeeded(true)
                    LinDoDiagnosticLogger.info(
                        DiagnosticCategory.NETWORK,
                        "SiteVerify",
                        "Site requested verification during media upload (request=${reqId.take(8)}, status=${uploadResult?.first})"
                    )

                }
            }
        }
        return uploadResult
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        debugPreviewGeneration++
        setIntent(intent)
        handleIncomingAuthIntent(intent)
    }

    private fun handleIncomingAuthIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
            // Consume once so rotation / recreation never replays the shared link.
            intent.removeExtra(Intent.EXTRA_TEXT)
            intent.clipData = null
            intent.action = Intent.ACTION_MAIN
            val inAppRoute = do_.linux.lindo.core.links.AndroidDeepLinkPolicy.extractFirstSharedInAppRouteUrl(sharedText)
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
                    "Không nhận diện được liên kết bài viết hoặc trang LINUX DO để truy cập trực tiếp",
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
                android.widget.Toast.makeText(this, "Không nhận được mã đăng nhập một lần hợp lệ. Hãy cấp quyền lại.", android.widget.Toast.LENGTH_LONG).show()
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
        } else if (QrLoginManager.isQrLoginUri(dataUri)) {
            val accepted = QrLoginManager.acceptScannedQrPayload(dataUri)
            intent.data = null
            if (accepted.isSuccess) {
                finalizeIncomingAuthDeepLink(
                    clearPendingRsa = false,
                    isAuthorized = UserApiKeyAuthManager.isAuthorized(),
                    prefs = prefs,
                    persistSession = ::persistSessionToDisk
                )
            } else {
                LinDoDiagnosticLogger.warn(
                    DiagnosticCategory.AUTH,
                    "QrLogin",
                    "Rejected incoming QR deep link: ${accepted.exceptionOrNull()?.message ?: "invalid"}"
                )
            }
        } else {
            val inAppRoute = do_.linux.lindo.core.links.AndroidDeepLinkPolicy.extractInAppRouteUrl(intent.dataString)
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

    private suspend fun replaceAccountCookies(raw: String) {
        withContext(Dispatchers.Main) {
            releaseParkedLoginWebView("switch_account")
            prefs.clearTransientUnreadable(
                "raw_cookies",
                "api_key",
                "pending_rsa_priv_b64",
                "pending_rsa_nonce",
                "composer_drafts"
            )
            composerDraftsDeferredForKeystore = false
            passedWebSession = null
            clearTempPreVerifyCfBackup()
            PlatformSessionRecovery.forumConnection.reset()
        }
        runOnCookieIo {
            val cm = MainActivity.currentWebViewCookieManager()
            clearBrowserSessionCookies(cm, "switch_account")
            suspend fun setWithTimeout(origin: String, value: String, timeoutMs: Long) {
                withTimeoutOrNull(timeoutMs) {
                    suspendCancellableCoroutine<Unit> { continuation ->
                        cm.setCookie(origin, value) { if (continuation.isActive) continuation.resume(Unit) }
                    }
                }
            }
            for (host in listOf("linux.do", "connect.linux.do", "credit.linux.do", "cdk.linux.do", "hub.linux.do", "lottery.linux.do")) {
                val origin = "https://$host"
                val names = cm.getCookie(origin).orEmpty().split(';').map { it.trim().substringBefore('=') }.toSet() + setOf("_t", "_forum_session")
                for (name in names.filter { it.isNotBlank() && it !in CookieSentinel.cfTrustCookieNames }) {
                    setWithTimeout(origin, "$name=; Max-Age=0; Path=/; Secure; HttpOnly", 3_000L)
                    setWithTimeout(origin, "$name=; Max-Age=0; Domain=$host; Path=/; Secure; HttpOnly", 3_000L)
                    setWithTimeout(origin, "$name=; Max-Age=0; Domain=.$host; Path=/; Secure; HttpOnly", 3_000L)
                }
            }
            raw.split(';').map { it.trim() }.filter { it.substringBefore('=') in setOf("_t", "_forum_session") }.forEach {
                val attr = if (it.startsWith("_t=")) {
                    "Path=/; Max-Age=5184000; Secure; HttpOnly; SameSite=Lax"
                } else {
                    "Path=/; Secure; HttpOnly; SameSite=Lax"
                }
                setWithTimeout("https://linux.do", "$it; $attr", 5_000L)
            }
            cm.flush()
            val expected = getCookieValue(raw, "_t").orEmpty()
            check(getCookieValue(cm.getCookie("https://linux.do"), "_t").orEmpty() == expected) { "Account cookie replacement failed" }
        }
        withContext(Dispatchers.Main) {
            check(rebuildApiWebView(reason = "account_changed", force = true)) { "Account transport did not become ready" }
        }
    }

    // Optional settings and WebView initialization must not abort account restoration.
    // Do not log exception messages here. They may contain preference values.
    private inline fun <T> restorePart(part: String, read: () -> T): T? = try {
        read()
    } catch (e: Exception) {
        LinDoDiagnosticLogger.warn(DiagnosticCategory.AUTH, "SessionRestore",
            "Could not read $part (${e.javaClass.simpleName})")
        null
    }

    private fun restoredProfile(username: String): AuthenticatedUserProfile = restorePart("profile metadata") {
        val displayName = prefs.getString("display_name", null)
        val avatarTemplate = prefs.getString("avatar_template", null)
        val trustLevel = prefs.getInt("trust_level", 1)
        val userId = prefs.getInt("user_id", 0)
        val userTitle = prefs.getString("user_title", null)

        AuthenticatedUserProfile(
            userId = userId,
            username = username,
            displayName = displayName ?: username,
            avatarTemplate = avatarTemplate.orEmpty(),
            animatedAvatar = prefs.getString("animated_avatar", null),
            userTitle = userTitle,
            canUseTemplates = if (prefs.contains("can_use_templates")) prefs.getBoolean("can_use_templates", false) else null,
            trustLevel = trustLevel
        ).sanitized()
    } ?: AuthenticatedUserProfile(userId = 0, username = username, displayName = username)

    private fun restorePendingTimingsForActiveAccount() {
        val owner = UserApiKeyAuthManager.currentUser?.username?.trim()
            ?.takeIf { it.isNotEmpty() && it != "linuxdo_user" }
            ?: run {
                lastRestoredTimingsOwnerKey = null
                return
            }
        val genKey = "${UserApiKeyAuthManager.sessionGeneration}:${owner.lowercase()}"
        if (lastRestoredTimingsOwnerKey == genKey) return
        lastRestoredTimingsOwnerKey = genKey
        val raw = runCatching { screenTrackPrefs.getString("pending_v1_${owner.lowercase()}", null) }.getOrNull()
        val restored = ScreenTrackEngine.restorePendingQueueJson(raw, owner)
        if (restored > 0) {
            LinDoDiagnosticLogger.info(
                DiagnosticCategory.NETWORK,
                "ScreenTrack",
                "Restored $restored pending Connect timing batch(es) for $owner"
            )
        }
    }

    private fun restoreSessionFromDisk() {
        val userAgent = restorePart("WebView user agent") {
            val sanitizedUa = sanitizeAndroidWebViewUserAgent(WebSettings.getDefaultUserAgent(this))
            UserApiKeyAuthManager.customUserAgent = sanitizedUa
            UserApiKeyAuthManager.androidWebViewClientHintsBrand = "Android WebView"
            sanitizedUa
        }
        restorePart("client IDs") {
            val savedClientId = prefs.getString("client_id", null)
            if (!savedClientId.isNullOrBlank()) {
                UserApiKeyAuthManager.restoreClientId(savedClientId)
            } else {
                prefs.edit().putString("client_id", UserApiKeyAuthManager.getClientId()).apply()
            }
            val savedQrClientId = prefs.getString("qr_client_id", null)
            if (!savedQrClientId.isNullOrBlank()) {
                UserApiKeyAuthManager.restoreQrClientId(savedQrClientId)
            } else {
                prefs.edit().putString("qr_client_id", UserApiKeyAuthManager.getOrCreateQrClientId()).apply()
            }
        }
        restorePart("pending authorization") {
            // 恢复跳转到系统浏览器前生成的 RSA 私钥与 nonce
            val savedPendingPrivKey = prefs.getString("pending_rsa_priv_b64", null)
            val savedPendingNonce = prefs.getString("pending_rsa_nonce", null)
            UserApiKeyAuthManager.restorePendingPrivateKeyBase64(savedPendingPrivKey, savedPendingNonce, prefs.getLong("pending_rsa_created_at", 0L))
        }
        val browserCookies = restorePart("browser cookies") {
            val cookieManager = MainActivity.currentWebViewCookieManager()
            cookieManager.setAcceptCookie(true)
            cookieManager.getCookie("https://linux.do").orEmpty()
        }.orEmpty()
        val webKitCookies = restorePart("browser upgrade") {
            userAgent?.let {
                BrowserEnvironmentReset.prepareStartupCookies(
                    applicationContext, browserCookies, it, prefs.getString("user_agent", null)
                ) {
                    // Only read metadata on an environment change. The cleanup job rechecks strictly.
                    clearanceInfos(currentWebViewCookieManager(), strict = false)
                }
            }
        } ?: browserCookies
        clearTempPreVerifyCfBackup()
        sessionRestoreIncomplete = restorePart("active session") {
            val savedApiKey = prefs.getString("api_key", null)
            val savedCookies = prefs.getString("raw_cookies", "").orEmpty()
            // Restore identity in memory even if the browser currently holds only non-login cookies.
            val authoritativeCookies = do_.linux.lindo.core.network.sessionCookiesForRestore(webKitCookies, savedCookies)

            val hasLiveCredentials = hasCookieNamed(authoritativeCookies, "_t") || !savedApiKey.isNullOrBlank()
            val username = restorePart("profile name") { prefs.getString("username", null) }
            val userProfile = when {
                !username.isNullOrBlank() && username != "linuxdo_user" -> restoredProfile(username)
                hasLiveCredentials -> SavedAccounts.profileForActiveLogin(
                    prefs.getString("saved_accounts", null), savedCookies, authoritativeCookies, savedApiKey
                )
                else -> null
            }
            val effectiveProfile = if (
                shouldRestoreProfileDuringKeystoreTransient(
                    hasLiveCredentials = hasLiveCredentials,
                    hasTransientSessionSecretError = prefs.hasAnyTransientlyUnreadable("raw_cookies", "api_key")
                )
            ) {
                userProfile
            } else {
                LinDoDiagnosticLogger.warn(
                    DiagnosticCategory.AUTH,
                    "Keystore",
                    "Deferring profile restoration while session secrets are transiently unreadable and no live credentials exist"
                )
                null
            }

            UserApiKeyAuthManager.restorePersistedSession(
                profile = effectiveProfile,
                apiKey = savedApiKey,
                rawCookies = authoritativeCookies
            )
            fun tTag(header: String) = LinDoDiagnosticLogger.secretTag("t", getCookieValue(header, "_t"))
            LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "SessionRestore",
                "process=${LinDoDiagnosticLogger.processTag} account=${LinDoDiagnosticLogger.accountTag()} gen=${UserApiKeyAuthManager.sessionGeneration} " +
                    "diskT=${tTag(savedCookies)} browserT=${tTag(webKitCookies)} resolvedT=${tTag(authoritativeCookies)} " +
                    "secretsDeferred=${prefs.hasAnyTransientlyUnreadable("raw_cookies", "api_key")} apiKeyPresent=${!savedApiKey.isNullOrBlank()}")
            // A disk-only token must first reach the session endpoint. Do not let a
            // public feed or an unread poll race to restore it on the first screen.
            if (effectiveProfile != null && !hasCookieNamed(webKitCookies, "_t")) {
                LinuxDoRepository.noteBrowserSessionLoss(
                    getCookieValue(authoritativeCookies, "_t"), UserApiKeyAuthManager.sessionGeneration, sessionDenied = false
                )
            }
            true
        } != true
        restorePart("appearance") {
            // 恢复用户的阅读密度/字号、深色模式、动效与主题色偏好（默认官方黑白黄，标准字号默认 0.92f）
            UserApiKeyAuthManager.uiFontScale = AppAppearance.restoreFontScale(
                if (prefs.contains("ui_font_scale_v4")) prefs.getFloat("ui_font_scale_v4", 1f) else null,
                if (prefs.contains("ui_font_scale_v3")) prefs.getFloat("ui_font_scale_v3", 1f) else null,
                prefs.getFloat("ui_font_scale_v2", 0.92f)
            )
            UserApiKeyAuthManager.uiDarkTheme = prefs.getBoolean("ui_dark_theme", false)
            UserApiKeyAuthManager.uiEnableAnimations = prefs.getBoolean("ui_enable_animations", false)
            UserApiKeyAuthManager.uiThemeAccent = prefs.getString("ui_theme_accent", "WARM_ORANGE") ?: "WARM_ORANGE"
            UserApiKeyAuthManager.uiThemeStyle = prefs.getString("ui_theme_style", "STANDARD") ?: "STANDARD"
            restoreAndroidCommunityCustomization(prefs)
            UserApiKeyAuthManager.uiCompactFeed = prefs.getBoolean("ui_compact_feed", true)
            UserApiKeyAuthManager.uiHomeSearchExpanded = prefs.getBoolean("ui_home_search_expanded", true)
            // 移动端默认对半分栏：分隔线与折叠屏铰链对齐，仍可拖拽调整
            UserApiKeyAuthManager.uiSplitFraction = prefs.getFloat("ui_split_fraction", 0.5f).coerceIn(0.28f, 0.62f)
            UserApiKeyAuthManager.uiWideSplitEnabled = prefs.getBoolean("ui_wide_split", true)
        }
        restorePart("reading state") {
            LinuxDoRepository.restoreReadTopics(prefs.getString("read_topic_posts", null))
            do_.linux.lindo.core.site.TopicLastViewedFloorStore.restore(
                prefs.getString("topic_last_viewed_floors", null)
            )
            do_.linux.lindo.core.site.PinnedTopicsStore.restore(
                prefs.getString("pinned_topics", null)
            )
            do_.linux.lindo.core.network.NotificationReadCoordinator.restore(
                prefs.getString("notification_read_ledger", null)
            )
            do_.linux.lindo.core.network.ChatReadCoordinator.restore(
                prefs.getString("chat_read_ledger", null)
            )
            prefs.edit().remove("discourse_fp_plugin_url").apply()
        }
        restorePart("notification count") {
            if (UserApiKeyAuthManager.isAuthorized()) {
                prefs.getInt("unread_notifications", 0)
                    .takeIf { it > 0 }
                    ?.let { UserApiKeyAuthManager.updateCachedUnreadNotifications(it) }
            }
        }
    }

    private suspend fun clearBrowserSessionCookies(
        cookieManager: CookieManager,
        reason: String,
        names: List<String> = listOf("_t", "_forum_session", "authentication_data", "_rt"),
        stillValid: () -> Boolean = { true }
    ) =
        withContext(cookieIoDispatcher) {
            logSessionCookieClear(reason)
            suspend fun expire(origin: String, cookieStr: String) = withTimeoutOrNull(3_000L) {
                if (!stillValid()) throw CancellationException("Session changed during cookie cleanup")
                suspendCancellableCoroutine<Unit> { cont ->
                    cookieManager.setCookie(origin, cookieStr) {
                        if (cont.isActive) cont.resume(Unit)
                    }
                }
            }
            for (origin in listOf("https://linux.do", "https://www.linux.do")) {
                for (name in names) {
                    expire(origin, "$name=; Max-Age=0; Path=/; Secure; HttpOnly")
                    expire(origin, "$name=; Max-Age=0; Path=/; Secure")
                    expire(origin, "$name=; Max-Age=0; Domain=linux.do; Path=/; Secure; HttpOnly")
                    expire(origin, "$name=; Max-Age=0; Domain=.linux.do; Path=/; Secure; HttpOnly")
                    expire(origin, "$name=; Max-Age=0; Domain=.linux.do; Path=/; Secure")
                }
            }
            cookieManager.flush()
        }

    private suspend fun ensureAuthCookiesInWebKit(
        cookieManager: CookieManager, stage: String = "session_read", forSessionProbe: Boolean = false
    ): String {
        val generation = UserApiKeyAuthManager.sessionGeneration
        return authCookieRestoreMutex.withLock {
            ensureAuthCookiesLocked(cookieManager, stage, forSessionProbe, generation)
        }
    }

    private suspend fun ensureAuthCookiesLocked(
        cookieManager: CookieManager, stage: String, forSessionProbe: Boolean, generation: Long
    ): String =
        withContext(cookieIoDispatcher) {
            fun stillCurrent() = activeInstance === this@MainActivity && generation == UserApiKeyAuthManager.sessionGeneration &&
                cookieManager === currentWebViewCookieManager() && !NetworkRecoveryPolicy.androidSigningIn &&
                !NetworkRecoveryPolicy.androidVerifying && !SavedAccounts.busy
            if (!stillCurrent()) return@withContext ""
            // 始终在专用 LindoCookieIo HandlerThread 上操作 CookieManager（零主线程 Binder/SQLite 竞争），
            // 并保持 Chromium CookieManager 原生管理 cf_clearance / __cf_bm / _cfuvid（保留真实 Partitioned / Expires 属性），严禁手动删改或合成重插。
            suspend fun setCanonicalHostCookie(value: String) {
                if (!stillCurrent()) throw CancellationException("Session changed before cookie restore")
                val ok = kotlinx.coroutines.withTimeoutOrNull(5_000L) {
                    suspendCancellableCoroutine<Boolean> { continuation ->
                        cookieManager.setCookie("https://linux.do", value) { accepted ->
                            if (continuation.isActive) {
                                continuation.resume(accepted)
                            }
                        }
                    }
                }
                if (ok != true) {
                    throw IllegalStateException("Session cookie restore failed or timed out")
                }
            }
            var latestCookies = cookieManager.getCookie("https://linux.do").orEmpty()
            var tValues = getAllCookieValues(latestCookies, "_t").filter { it != "demo_session_token" }

            // 对齐桌面端 WKHTTPCookieStore 防覆盖保护：当账号已登录但单次 getCookie 未读到 _t 时，
            // 先短暂等待 120ms 重读一次，防止 Chromium CookieManager 在旋转写入新 _t 瞬间的瞬态空读把刚轮换的新 _t 误覆盖回旧快照！
            if (UserApiKeyAuthManager.isAuthorized() && tValues.isEmpty() && !NetworkRecoveryPolicy.androidSigningIn) {
                val snapshot = CookieSentinel.resolveWinningCookies()["_t"]?.value
                if (snapshot != null && !LinuxDoRepository.sessionReseedGuard.canRestore(snapshot, generation, forSessionProbe)) {
                    return@withContext latestCookies
                }
                kotlinx.coroutines.delay(120L)
                if (!stillCurrent()) return@withContext ""
                latestCookies = cookieManager.getCookie("https://linux.do").orEmpty()
                tValues = getAllCookieValues(latestCookies, "_t").filter { it != "demo_session_token" }
            }
            observeRuntimeCookie(cookieManager, latestCookies, stage)

            // 1. 未登录 / 已过期状态下若 Chromium CookieManager 仍残留失效 _t，立即彻底清除，杜绝回流至 CookieSentinel 造成无限「登录已过期」
            if (!UserApiKeyAuthManager.isAuthorized()) {
                if (tValues.isNotEmpty()) {
                    clearBrowserSessionCookies(cookieManager, "signed_out_cookie") { stillCurrent() && !UserApiKeyAuthManager.isAuthorized() }
                    return@withContext cookieManager.getCookie("https://linux.do").orEmpty()
                }
                return@withContext latestCookies
            }

            // 2. 正常单条 _t 快路径（零额外写开销）
            if (tValues.size == 1) {
                return@withContext latestCookies
            }

            // 3. 检测到多条重复 _t（如旧 Domain=.linux.do 与新 Host-Only linux.do 并存）：优先选择 Host-Only 变体，清除全部重复并仅重写唯一胜出 _t！
            if (tValues.size > 1) {
                val hostOnlyCandidate = runCatching {
                    if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.GET_COOKIE_INFO)) {
                        androidx.webkit.CookieManagerCompat.getCookieInfo(cookieManager, "https://linux.do")
                            .lastOrNull { spec ->
                                val first = spec.substringBefore(';').trim()
                                val name = first.substringBefore('=').trim()
                                val value = first.substringAfter('=', "").trim()
                                name == "_t" && value.isNotEmpty() && value != "demo_session_token" &&
                                    !spec.contains("domain=", ignoreCase = true)
                            }
                            ?.substringBefore(';')
                            ?.substringAfter('=', "")
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                    } else null
                }.getOrNull()
                val winning = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")
                val winnerT = hostOnlyCandidate
                    ?: winning["_t"]?.value?.takeIf { it in tValues }
                    ?: tValues.last()
                val variantTags = tValues.joinToString(",") { LinDoDiagnosticLogger.secretTag("t", it) }
                LinDoDiagnosticLogger.warn(
                    DiagnosticCategory.AUTH,
                    "CookieSweep",
                    "Collapsed ${tValues.size} duplicate _t variants in Chromium CookieManager (variants=[$variantTags], winner=${LinDoDiagnosticLogger.secretTag("t", winnerT)}, hostOnlyHit=${hostOnlyCandidate != null})"
                )
                if (!LinuxDoRepository.sessionReseedGuard.canRestore(winnerT, generation, forSessionProbe)) {
                    return@withContext latestCookies
                }
                clearBrowserSessionCookies(cookieManager, "duplicate_login_cookie", listOf("_t"), ::stillCurrent)
                setCanonicalHostCookie("_t=$winnerT; Path=/; Max-Age=5184000; Secure; HttpOnly; SameSite=Lax")
                cookieManager.flush()
                return@withContext cookieManager.getCookie("https://linux.do").orEmpty()
            }

            // 4. 已登录但 WebKit 经二次确认仍丢失 _t：从加密持久化快照恢复规范 Host-Only _t（仅在浏览器缺失 _forum_session 时才补写，绝不覆盖在位新会话）
            val winning = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")
            val savedT = winning["_t"]?.value?.takeIf { it.isNotBlank() && it != "demo_session_token" }
                ?: return@withContext latestCookies
            if (!LinuxDoRepository.sessionReseedGuard.canRestore(savedT, generation, forSessionProbe)) {
                return@withContext latestCookies
            }
            // A live rotation can finish independently of the cookie dispatcher.
            val current = cookieManager.getCookie("https://linux.do").orEmpty()
            if (hasCookieNamed(current, "_t")) return@withContext current
            setCanonicalHostCookie("_t=$savedT; Path=/; Max-Age=5184000; Secure; HttpOnly; SameSite=Lax")
            if (!stillCurrent()) return@withContext ""
            val hadLiveForumSession = hasCookieNamed(cookieManager.getCookie("https://linux.do"), "_forum_session")
            var restoredForumSession = false
            if (!hadLiveForumSession) {
                winning["_forum_session"]?.value?.takeIf { it.isNotBlank() }?.let { fs ->
                    setCanonicalHostCookie("_forum_session=$fs; Path=/; Secure; HttpOnly; SameSite=Lax")
                    restoredForumSession = true
                }
            }

            cookieManager.flush()
            val restored = cookieManager.getCookie("https://linux.do").orEmpty()
            observeRuntimeCookie(cookieManager, restored, "restore $stage")
            LinDoDiagnosticLogger.info(
                DiagnosticCategory.AUTH,
                "CookieReseed",
                "Browser restore (stage=$stage, gen=$generation, probe=$forSessionProbe, requested=${LinDoDiagnosticLogger.secretTag("t", savedT)}, " +
                    "observed=${LinDoDiagnosticLogger.secretTag("t", getCookieValue(restored, "_t"))}, fsRestored=$restoredForumSession, hadLiveFs=$hadLiveForumSession)"
            )
            check(hasCookieNamed(restored, "_t")) { "Session cookie is not ready" }
            restored
        }

    private fun configureSavedAccountsIfReadable(): Boolean {
        val appPrefs = prefs
        val raw = appPrefs.getString("saved_accounts", null)
        if (appPrefs.isTransientlyUnreadable("saved_accounts")) {
            savedAccountsDeferredForKeystore = true
            LinDoDiagnosticLogger.warn(
                DiagnosticCategory.AUTH,
                "SavedAccounts",
                "Deferring SavedAccounts initialization while saved_accounts is transiently unreadable"
            )
            return false
        }
        savedAccountsDeferredForKeystore = false
        SavedAccounts.configure(raw) { encoded ->
            if (appPrefs.isTransientlyUnreadable("saved_accounts")) {
                LinDoDiagnosticLogger.warn(
                    DiagnosticCategory.AUTH,
                    "SavedAccounts",
                    "Skipping SavedAccounts persistence while saved_accounts is transiently unreadable"
                )
                return@configure
            }
            check(appPrefs.edit().putString("saved_accounts", encoded).commit()) { "Could not save account list" }
        }
        return true
    }

    @Volatile private var lastPersistedSessionTag: String? = null

    private fun persistSessionToDisk() {
        if (sessionRestoreIncomplete || activeInstance !== this || LinuxDoRepository.hasAccountMismatch()) return
        runCatching {
            val generation = UserApiKeyAuthManager.sessionGeneration
            // A temporarily unavailable WebView must not prevent saving the confirmed in-memory login.
            val latestWebKitCookies = restorePart("browser snapshot") {
                val manager = MainActivity.currentWebViewCookieManager()
                manager.flush()
                manager.getCookie("https://linux.do").orEmpty()
            }.orEmpty()
            if (generation != UserApiKeyAuthManager.sessionGeneration || activeInstance !== this ||
                LinuxDoRepository.hasAccountMismatch()) return
            if (latestWebKitCookies.isNotBlank()) {
                CookieSentinel.syncFromAuthoritativeBrowserCookieString(
                    latestWebKitCookies,
                    allowAuthCookies = UserApiKeyAuthManager.isAuthorized()
                )
            }

            val rawCookiesUnreadable = prefs.isTransientlyUnreadable("raw_cookies")
            val apiKeyUnreadable = prefs.isTransientlyUnreadable("api_key")
            val pendingPrivUnreadable = prefs.isTransientlyUnreadable("pending_rsa_priv_b64")
            val sessionSecretsUnreadable = rawCookiesUnreadable || apiKeyUnreadable
            if (sessionSecretsUnreadable || pendingPrivUnreadable) {
                LinDoDiagnosticLogger.warn(
                    DiagnosticCategory.AUTH,
                    "Keystore",
                    "Preserving transiently unreadable session secrets during persistSessionToDisk (keys=${prefs.transientlyUnreadableKeysSnapshot().joinToString(",")})"
                )
            }

            val editor = prefs.edit()
            val user = UserApiKeyAuthManager.currentUser?.takeIf { it.username != "linuxdo_user" }
            val apiKey = UserApiKeyAuthManager.getApiKey()
            val mergedCookieHeader = accountCookieSnapshot(CookieSentinel.buildCookieHeader(targetHost = "linux.do"))
            if (!rawCookiesUnreadable) {
                if (mergedCookieHeader.isNotBlank() &&
                    (user != null || !apiKey.isNullOrBlank() || hasCookieNamed(mergedCookieHeader, "_t"))
                ) {
                    editor.putString("raw_cookies", mergedCookieHeader)
                } else {
                    editor.remove("raw_cookies")
                }
            }
            if (!apiKeyUnreadable) {
                editor.putString("api_key", apiKey)
            }
            val pendingPrivKey = UserApiKeyAuthManager.exportPendingPrivateKeyBase64()
            if (!pendingPrivUnreadable) {
                editor.putString("pending_rsa_priv_b64", pendingPrivKey)
            }
            editor.putString("client_id", UserApiKeyAuthManager.getClientId())
            editor.putString("user_agent", UserApiKeyAuthManager.customUserAgent)
            if (user != null) {
                editor.putInt("user_id", user.userId)
                editor.putString("username", user.username)
                editor.putString("display_name", user.displayName)
                editor.putString("avatar_template", user.avatarTemplate)
                editor.putString("animated_avatar", user.animatedAvatar)
                editor.putString("user_title", user.userTitle)
                if (user.canUseTemplates == null) editor.remove("can_use_templates")
                else editor.putBoolean("can_use_templates", user.canUseTemplates)
                editor.putInt("trust_level", user.trustLevel)
                editor.putInt("unread_notifications", UserApiKeyAuthManager.cachedUnreadNotificationCount)
            } else if (!sessionSecretsUnreadable) {
                editor.remove("user_id")
                editor.remove("username")
                editor.remove("display_name")
                editor.remove("avatar_template")
                editor.remove("animated_avatar")
                editor.remove("user_title")
                editor.remove("can_use_templates")
                editor.remove("trust_level")
                if (UserApiKeyAuthManager.isAuthorized()) {
                    editor.putInt("unread_notifications", UserApiKeyAuthManager.cachedUnreadNotificationCount)
                } else {
                    editor.remove("unread_notifications")
                }
            }
            if (generation != UserApiKeyAuthManager.sessionGeneration || activeInstance !== this) return
            check(editor.commit()) { "Could not persist account session" }
            val savedT = if (rawCookiesUnreadable) "preserved" else
                LinDoDiagnosticLogger.secretTag("t", getCookieValue(mergedCookieHeader, "_t"))
            val state = "gen=$generation account=${LinDoDiagnosticLogger.accountTag(user?.username)} " +
                "t=$savedT deferred=$sessionSecretsUnreadable"
            if (lastPersistedSessionTag != state) {
                lastPersistedSessionTag = state
                LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "SessionPersist", "Committed $state")
            }
        }.onFailure { error ->
            LinDoDiagnosticLogger.warn(DiagnosticCategory.AUTH, "SessionPersist",
                "Account snapshot write failed (${error.javaClass.simpleName})")
        }
    }

    private suspend fun importPrivateDebugCookies() {
        val source = java.io.File(filesDir, "lindo-session-import.json")
        if (!source.isFile) return
        try {
            val entries = withContext(Dispatchers.IO) { JSONArray(source.readText()) }
            val manager = MainActivity.currentWebViewCookieManager()
            manager.setAcceptCookie(true)
            suspend fun set(value: String) = suspendCancellableCoroutine<Unit> { continuation ->
                manager.setCookie("https://linux.do/", value) {
                    if (continuation.isActive) continuation.resume(Unit)
                }
            }
            val accepted = mutableListOf<String>()
            for (index in 0 until entries.length()) {
                val cookie = entries.getJSONObject(index)
                if (cookie.optCleanString("domain").removePrefix(".") != "linux.do") continue
                if (cookie.has("expirationDate") && cookie.optDouble("expirationDate") * 1000 < System.currentTimeMillis()) continue
                val name = cookie.optCleanString("name")
                val value = cookie.optCleanString("value")
                if (name.isBlank() || value.isBlank() || name.any { it in "\r\n;=" } || value.any { it in "\r\n;" }) continue
                set("$name=; Max-Age=0; Path=/; Secure")
                set("$name=; Max-Age=0; Domain=.linux.do; Path=/; Secure")
                val domain = if (cookie.optBoolean("hostOnly", true)) "" else "; Domain=.linux.do"
                val httpOnly = if (cookie.optBoolean("httpOnly")) "; HttpOnly" else ""
                set("$name=$value; Path=/${domain}; Secure$httpOnly")
                accepted += "$name=$value"
            }
            manager.flush()
            CookieSentinel.clear()
            CookieSentinel.ingestRawCookieString(accepted.joinToString("; "))
            prefs.clearTransientUnreadable("raw_cookies")
            prefs.edit().putString("raw_cookies", accountCookieSnapshot(accepted.joinToString("; "))).apply()
            rebuildApiWebView(reason = "debug_cookie_import", force = true)
            withContext(Dispatchers.IO) { LinuxDoRepository.fetchCurrentUserProfile() }
            persistSessionToDisk()
            UserApiKeyAuthManager.onAuthStateChanged?.invoke()
        } finally {
            withContext(Dispatchers.IO) { source.delete() }
        }
    }

    private fun computeTransportSignature(
        cm: ConnectivityManager,
        network: Network?,
        caps: NetworkCapabilities?
    ): String {
        if (network == null || caps == null) return ""
        val transports = buildList {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("wifi")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("cell")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("vpn")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("eth")
        }.joinToString(",")
        val lp = runCatching { cm.getLinkProperties(network) }.getOrNull()
        val iface = lp?.interfaceName.orEmpty()
        val rawDnsServers = lp?.dnsServers.orEmpty()
        val stableDns = rawDnsServers
            .filterNot { it.isLinkLocalAddress }
            .mapNotNull { it.hostAddress?.substringBefore('%')?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
            .sorted()
        val dns = when {
            stableDns.isNotEmpty() -> stableDns.joinToString(",")
            rawDnsServers.isNotEmpty() -> "linklocal"
            else -> ""
        }
        return "$transports|$iface|$dns"
    }

    @Volatile
    private var unconfirmedRestoredTempCf: String? = null

    internal fun clearTempPreVerifyCfBackup() {
        unconfirmedRestoredTempCf = null
        runCatching {
            if (prefs.contains("pre_verify_temp_cf_value") ||
                prefs.contains("pre_verify_temp_cf_spec") ||
                prefs.contains("pre_verify_temp_cf_saved_at_ms")
            ) {
                prefs.edit()
                    .remove("pre_verify_temp_cf_value")
                    .remove("pre_verify_temp_cf_spec")
                    .remove("pre_verify_temp_cf_saved_at_ms")
                    .commit()
            }
        }
    }

    private suspend fun handleNetworkRestoreRecycle() {
        do_.linux.lindo.ech.EchGatewayManager.awaitReconcileAndProxyReady()
        val routeFlipped = do_.linux.lindo.ech.EchGatewayManager.consumeRouteStackFlip() || pendingVpnRouteFlipped
        pendingVpnRouteFlipped = false
        // Flush stale OkHttp connection pools & DoH cache on real network/VPN flips.
        LinuxDoRepository.evictHttpConnectionPools()
        do_.linux.lindo.core.network.SmartDohDns.clearCache()
        if (routeFlipped) {
            discardHandoffVerifyWebView()
            armPendingTransportRecycle("network_changed_recycle")
        }
        ensureHealthyApiWebView(forceCheck = false)
        withContext(Dispatchers.Main) {
            UserApiKeyAuthManager.notifyNetworkRestored()
        }
    }

    private fun dispatchNetworkRestoreRecycle(coalesceDelayMs: Long = 0L) {
        do_.linux.lindo.ech.EchGatewayManager.refreshStatusAsync()
        val now = System.currentTimeMillis()
        val elapsed = now - lastNetworkRestoreNotifyAtMs
        if (coalesceDelayMs > 0L) {
            trailingNetworkRestoreJob?.cancel()
            trailingNetworkRestoreJob = activityScope.launch {
                delay(coalesceDelayMs)
                lastNetworkRestoreNotifyAtMs = System.currentTimeMillis()
                handleNetworkRestoreRecycle()
            }
        } else if (elapsed >= 2_500L) {
            trailingNetworkRestoreJob?.cancel()
            trailingNetworkRestoreJob = null
            lastNetworkRestoreNotifyAtMs = now
            activityScope.launch {
                handleNetworkRestoreRecycle()
            }
        } else {
            val waitMs = (2_500L - elapsed).coerceAtLeast(600L)
            trailingNetworkRestoreJob?.cancel()
            trailingNetworkRestoreJob = activityScope.launch {
                delay(waitMs)
                lastNetworkRestoreNotifyAtMs = System.currentTimeMillis()
                handleNetworkRestoreRecycle()
            }
        }
    }

    private fun registerNetworkRecoveryMonitor() {
        if (connectivityCallback != null) return
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                PlatformSessionRecovery.networkAvailable = cm.activeNetwork != null
                if (network.networkHandle == activeValidatedNetworkHandle) {
                    val prevSig = activeTransportSignature.ifBlank { "none" }
                    activeValidatedNetworkHandle = 0L
                    activeTransportSignature = ""
                    hadNetworkInterruption = true
                    LinDoDiagnosticLogger.warn(
                        DiagnosticCategory.NETWORK,
                        "NetMonitor",
                        "Active network lost (prev=$prevSig)"
                    )
                }
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val hasValidatedInternet =
                    networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                PlatformSessionRecovery.networkAvailable = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                if (!hasValidatedInternet) {
                    if (network.networkHandle == activeValidatedNetworkHandle) {
                        hadNetworkInterruption = true
                    }
                    return
                }
                val handle = network.networkHandle
                val rawSig = computeTransportSignature(cm, network, networkCapabilities)
                val effectiveSig = do_.linux.lindo.core.network.NetworkPolicyEngine.normalizeEffectiveNetworkSignature(rawSig)
                val physNow = do_.linux.lindo.core.network.NetworkPolicyEngine.extractPhysicalTransportSet(rawSig)
                if (activeValidatedNetworkHandle == 0L && !hadNetworkInterruption) {
                    activeValidatedNetworkHandle = handle
                    activeTransportSignature = rawSig
                    lastCommittedEffectiveNetSig = effectiveSig
                    lastCommittedPhysicalTransports = physNow
                    return
                }
                val wasInterrupted = hadNetworkInterruption
                activeValidatedNetworkHandle = handle
                activeTransportSignature = rawSig
                hadNetworkInterruption = false
                // VPN 活跃且 tun 接口与 DNS 不变时：
                // 1) 三星 77ms 内的 wifi,vpn <-> cell,vpn 瞬态抖动不立即触发切网；
                // 2) 若物理承载真正发生持续迁移（如走出门从 Wi-Fi 切换到 5G 并保持 >= 2.0s），执行无感连接池回收与票据轮换放行！
                if (!wasInterrupted && effectiveSig == lastCommittedEffectiveNetSig) {
                    if (physNow.isNotEmpty() &&
                        lastCommittedPhysicalTransports.isNotEmpty() &&
                        physNow != lastCommittedPhysicalTransports
                    ) {
                        physicalUplinkDebounceJob?.cancel()
                        physicalUplinkDebounceJob = activityScope.launch {
                            delay(2_000L)
                            val settledRaw = activeTransportSignature
                            val settledPhys = do_.linux.lindo.core.network.NetworkPolicyEngine.extractPhysicalTransportSet(settledRaw)
                            if (settledPhys.isEmpty() || settledPhys == lastCommittedPhysicalTransports) return@launch
                            val prevPhys = lastCommittedPhysicalTransports
                            lastCommittedPhysicalTransports = settledPhys
                            discardHandoffVerifyWebView()
                            armPendingTransportRecycle("network_changed_recycle")
                            do_.linux.lindo.core.network.NetworkPolicyEngine.resetOnNetworkChange()
                            PlatformSessionRecovery.forumConnection.clearIfNotChecking()
                            LinDoDiagnosticLogger.info(
                                DiagnosticCategory.NETWORK,
                                "NetMonitor",
                                "Physical uplink changed under VPN ($prevPhys -> $settledPhys, raw=$settledRaw)"
                            )
                            dispatchNetworkRestoreRecycle()
                        }
                    } else if (physNow == lastCommittedPhysicalTransports) {
                        physicalUplinkDebounceJob?.cancel()
                    }
                    return
                }
                physicalUplinkDebounceJob?.cancel()
                networkChangeDebounceJob?.cancel()
                networkChangeDebounceJob = activityScope.launch {
                    delay(NETWORK_CHANGE_DEBOUNCE_MS)
                    val settledRaw = activeTransportSignature.ifBlank { rawSig }
                    val settledEffective = do_.linux.lindo.core.network.NetworkPolicyEngine.normalizeEffectiveNetworkSignature(settledRaw)
                    if (!wasInterrupted && settledEffective == lastCommittedEffectiveNetSig) return@launch
                    val prevSig = lastCommittedEffectiveNetSig.ifBlank { "none" }
                    lastCommittedEffectiveNetSig = settledEffective
                    lastCommittedPhysicalTransports = do_.linux.lindo.core.network.NetworkPolicyEngine.extractPhysicalTransportSet(settledRaw)
                    if (prevSig != "none" && prevSig.contains("vpn") != settledEffective.contains("vpn")) {
                        pendingVpnRouteFlipped = true
                    }
                    do_.linux.lindo.core.network.NetworkPolicyEngine.resetOnNetworkChange()
                    PlatformSessionRecovery.forumConnection.clearIfNotChecking()
                    val healthLine = do_.linux.lindo.core.network.NetworkPolicyEngine.buildHealthSnapshot(
                        profileName = activeWebViewProfileName,
                        webViewGeneration = apiWebViewGeneration.toInt(),
                        networkSignature = settledRaw
                    ).toDiagnosticLine()
                    LinDoDiagnosticLogger.info(
                        DiagnosticCategory.NETWORK,
                        "NetMonitor",
                        "Network changed ($prevSig -> $settledEffective, raw=$settledRaw, interrupted=$wasInterrupted) [$healthLine]"
                    )
                    dispatchNetworkRestoreRecycle()
                }
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: android.net.LinkProperties) {
                if (network.networkHandle != activeValidatedNetworkHandle || activeValidatedNetworkHandle == 0L) return
                val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull() ?: return
                val hasValidatedInternet =
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                if (!hasValidatedInternet) return
                val rawSig = computeTransportSignature(cm, network, caps)
                val effectiveSig = do_.linux.lindo.core.network.NetworkPolicyEngine.normalizeEffectiveNetworkSignature(rawSig)
                activeTransportSignature = rawSig
                if (lastCommittedEffectiveNetSig.isNotEmpty() && effectiveSig != lastCommittedEffectiveNetSig) {
                    networkChangeDebounceJob?.cancel()
                    networkChangeDebounceJob = activityScope.launch {
                        delay(NETWORK_CHANGE_DEBOUNCE_MS)
                        val settledRaw = activeTransportSignature.ifBlank { rawSig }
                        val settledEffective = do_.linux.lindo.core.network.NetworkPolicyEngine.normalizeEffectiveNetworkSignature(settledRaw)
                        if (settledEffective == lastCommittedEffectiveNetSig) return@launch
                        val prevSig = lastCommittedEffectiveNetSig
                        lastCommittedEffectiveNetSig = settledEffective
                        if (prevSig.contains("vpn") != settledEffective.contains("vpn")) {
                            pendingVpnRouteFlipped = true
                        }
                        LinDoDiagnosticLogger.info(
                            DiagnosticCategory.NETWORK,
                            "NetMonitor",
                            "Link properties changed ($prevSig -> $settledEffective, raw=$settledRaw)"
                        )
                        dispatchNetworkRestoreRecycle()
                    }
                }
            }
        }
        val initialNet = runCatching { cm.activeNetwork }.getOrNull()
        val initialCaps = runCatching { initialNet?.let { cm.getNetworkCapabilities(it) } }.getOrNull()
        val initiallyValidated = initialCaps != null &&
            initialCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            initialCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        PlatformSessionRecovery.networkAvailable = initialCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        if (initiallyValidated && initialNet != null) {
            activeValidatedNetworkHandle = initialNet.networkHandle
            activeTransportSignature = computeTransportSignature(cm, initialNet, initialCaps)
            lastCommittedEffectiveNetSig = do_.linux.lindo.core.network.NetworkPolicyEngine.normalizeEffectiveNetworkSignature(activeTransportSignature)
            lastCommittedPhysicalTransports = do_.linux.lindo.core.network.NetworkPolicyEngine.extractPhysicalTransportSet(activeTransportSignature)
            hadNetworkInterruption = false
        } else {
            activeValidatedNetworkHandle = 0L
            activeTransportSignature = ""
            lastCommittedEffectiveNetSig = ""
            lastCommittedPhysicalTransports = ""
            hadNetworkInterruption = true
        }
        runCatching {
            cm.registerDefaultNetworkCallback(callback)
            connectivityCallback = callback
        }
    }

    private fun unregisterNetworkRecoveryMonitor() {
        networkChangeDebounceJob?.cancel()
        networkChangeDebounceJob = null
        physicalUplinkDebounceJob?.cancel()
        physicalUplinkDebounceJob = null
        trailingNetworkRestoreJob?.cancel()
        trailingNetworkRestoreJob = null
        val cb = connectivityCallback ?: return
        connectivityCallback = null
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching { cm.unregisterNetworkCallback(cb) }
    }

    override fun onDestroy() {
        unregisterNetworkRecoveryMonitor()
        releaseParkedLoginWebView("activity_destroy")
        takeHandoffVerifyWebView()?.let { runCatching { releaseNativeWebView(it) } }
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
            AppUpdateManager.cacheDirProvider = null
            AppUpdateManager.apkInstaller = null
            LinuxDoSiteRules.onPersistTrustedHosts = null
            LinDoDiagnosticLogger.exportSaveHandler = null
            do_.linux.lindo.ech.EchGatewayManager.clearRouteChangedListener()
            do_.linux.lindo.core.network.NetworkPolicyEngine.liveRuntimeMetaProvider = null
            do_.linux.lindo.ui.PlatformSessionRecovery.verifySession = null
            PlatformSessionRecovery.checkForumConnection = null
            PlatformSessionRecovery.forumConnection.reset()
            do_.linux.lindo.ui.PlatformSessionRecovery.onExpandVerifyPill = null
        }
        apiWebView?.let { releaseNativeWebView(it) }
        apiWebView = null
        apiWebViewHost?.let { host ->
            (host.parent as? ViewGroup)?.removeView(host)
        }
        apiWebViewHost = null
        silentVerifyHost?.let { host ->
            (host.parent as? ViewGroup)?.removeView(host)
        }
        silentVerifyHost = null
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
        val bootIds = pendingBootstrapCallbacks.keys.toList()
        for (bootId in bootIds) {
            pendingBootstrapCallbacks.remove(bootId)?.complete("""{"ok":false,"phase":"aborted","error":"$tag"}""")
        }
        runCatching { apiWebView?.stopLoading() }
    }

    private fun abortPendingHttpRequests(
        tag: String,
        extraInfo: String = "",
        predicate: (PendingHttpMeta) -> Boolean
    ): Int {
        val toAbort = mutableListOf<String>()
        for ((reqId, meta) in pendingHttpMeta.entries) {
            if (predicate(meta)) {
                toAbort += reqId
            }
        }
        if (toAbort.isEmpty()) return 0
        val nowWall = System.currentTimeMillis()
        var aborted = 0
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
        UserPresenceService.setAppForeground(true)
        do_.linux.lindo.ech.EchGatewayManager.refreshStatusAsync()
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
            // 休眠满 60s（如通勤切网解锁）：清理休眠前暂存的旧网络 WebView 与挂起验证窗，杜绝拿着旧网络态反复卡盾
            releaseParkedLoginWebView("long_resume")
            discardHandoffVerifyWebView()
            if (!NetworkRecoveryPolicy.androidVerifying) {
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
        restorePendingTimingsForActiveAccount()
        LinuxDoRepository.resumePendingSessionCheck()
        val hadPendingInteractive = do_.linux.lindo.core.network.NetworkPolicyEngine.consumePendingInteractiveVerify()
        // 空闲临期（>= 10.5h）无感静默续期：即使当前票据仍“健康”也强制换新
        if (do_.linux.lindo.core.network.NetworkPolicyEngine.shouldTriggerNearExpirySilentRefresh(
                ageSecs = CfClearanceAuthority.ageSecs(),
                activeFgRequests = LinuxDoRepository.inFlightForegroundCount(),
                isVerifying = NetworkRecoveryPolicy.verifying
            )
        ) {
            scheduleSilentChallengePrewarmIfNeeded(delayMs = 2_000L, reason = "near_expiry")
        } else if (hadPendingInteractive) {
            scheduleSilentChallengePrewarmIfNeeded(delayMs = 450L, reason = "resume_pending_interactive")
        } else if (pausedMs >= 5_000L && UserApiKeyAuthManager.isAuthorized()) {
            scheduleSilentChallengePrewarmIfNeeded(delayMs = 1_200L, reason = "resume")
        }
    }

    override fun onPause() {
        LinDoDiagnosticLogger.recordBreadcrumb("Lifecycle", "onPause")
        sampleRuntimeCookie("pause")
        lastPausedAtEpochMs = System.currentTimeMillis()
        ScreenTrackEngine.enqueueCurrentTopic()
        UserPresenceService.setAppForeground(false)
        postOnCookieIo {
            runCatching {
                do_.linux.lindo.ech.EchGatewayManager.recordSessionEvidence()
                do_.linux.lindo.core.compose.LocalComposerDrafts.flushPendingPersist()
                do_.linux.lindo.core.site.TopicLastViewedFloorStore.flushPendingPersist()
                ScreenTrackEngine.flushPendingPersist()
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

private fun applyModalWebViewTheme(view: WebView, backgroundArgb: Int, isDark: Boolean) {
    runCatching { view.setBackgroundColor(backgroundArgb) }
    runCatching {
        if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.ALGORITHMIC_DARKENING)) {
            androidx.webkit.WebSettingsCompat.setAlgorithmicDarkeningAllowed(view.settings, isDark)
        } else if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.FORCE_DARK)) {
            if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.FORCE_DARK_STRATEGY)) {
                @Suppress("DEPRECATION")
                androidx.webkit.WebSettingsCompat.setForceDarkStrategy(
                    view.settings,
                    androidx.webkit.WebSettingsCompat.DARK_STRATEGY_WEB_THEME_DARKENING_ONLY
                )
            }
            @Suppress("DEPRECATION")
            androidx.webkit.WebSettingsCompat.setForceDark(
                view.settings,
                if (isDark) androidx.webkit.WebSettingsCompat.FORCE_DARK_ON else androidx.webkit.WebSettingsCompat.FORCE_DARK_OFF
            )
        }
    }
}

private data class VerifyOriginApiProbeResult(
    val status: Int,
    val challenged: Boolean,
    val csrf: String
)

private suspend fun evaluateJsSuspendOnMain(view: WebView, script: String): String =
    withContext(Dispatchers.Main.immediate) {
        if (NativeWebViewReleaseGuard.isReleased(view)) return@withContext ""
        val deferred = CompletableDeferred<String>()
        runCatching {
            view.evaluateJavascript(script) { raw ->
                deferred.complete(decodeJsStringResult(raw).orEmpty())
            }
        }.onFailure {
            deferred.complete("")
        }
        withTimeoutOrNull(1_200L) { deferred.await() }.orEmpty()
    }

private suspend fun harvestAuthenticatedDomCsrfFromWebView(view: WebView) {
    if (!LinuxDoRepository.getCachedCsrfToken().isNullOrBlank()) return
    val requireAuth = UserApiKeyAuthManager.isAuthorized()
    val token = evaluateJsSuspendOnMain(
        view,
        """
        (function() {
            try {
                if (!window.location || window.location.origin !== 'https://linux.do') return '';
                if ($requireAuth) {
                    var pre = document.getElementById('data-preloaded');
                    var preAttr = pre ? (pre.getAttribute('data-preloaded') || '') : '';
                    if (pre && preAttr.indexOf('currentUser') < 0) return '';
                }
                var m = document.querySelector('meta[name="csrf-token"]');
                return (m && m.content) ? String(m.content).trim() : '';
            } catch (_) {
                return '';
            }
        })();
        """.trimIndent()
    )
    if (token.isNotBlank()) {
        LinuxDoRepository.updateCsrfToken(token)
    }
}

private suspend fun probeOriginApiHealthInVerifyWebView(
    view: WebView, afterVpnChange: Boolean
): VerifyOriginApiProbeResult {
    val owner = UserApiKeyAuthManager.sessionGeneration
    val started = android.os.SystemClock.elapsedRealtime()
    val slotId = java.util.UUID.randomUUID().toString().replace("-", "")
    val launchRes = evaluateJsSuspendOnMain(
        view,
        """
        (function() {
            try {
                if (!window.location || window.location.origin !== 'https://linux.do') return 'bad_origin';
                window.__lindoVerifyProbes = window.__lindoVerifyProbes || {};
                var slot = { done: false, status: 0, challenged: false, csrf: '' };
                window.__lindoVerifyProbes['$slotId'] = slot;
                var ctrl = new AbortController();
                var timer = setTimeout(function() { try { ctrl.abort(); } catch (_) {} }, 3000);
                fetch('https://linux.do/session/csrf.json', {
                    method: 'GET',
                    credentials: 'include',
                    cache: 'no-store',
                    headers: { 'Accept': 'application/json', 'X-Requested-With': 'XMLHttpRequest' },
                    signal: ctrl.signal
                }).then(function(r) {
                    var cf = (r.headers.get('cf-mitigated') || '').toLowerCase();
                    var ct = (r.headers.get('content-type') || '').toLowerCase();
                    return r.text().then(function(txt) {
                        var csrf = '';
                        if (txt && txt.trim().indexOf('{') === 0) {
                            try { csrf = String((JSON.parse(txt) || {}).csrf || ''); } catch (_) {}
                        }
                        var bodyChl = /cf-turnstile|challenges\.cloudflare\.com|_cf_chl_opt|Just a moment/i.test(txt || '');
                        slot.status = r.status || 0;
                        // After a route change, a generic HTML error is insufficient to invalidate the ticket.
                        var challengeBody = bodyChl || (r.status !== 429 && !$afterVpnChange && ct.indexOf('text/html') >= 0);
                        if (r.status === 429) {
                            slot.retryAfter = r.headers.get('retry-after') || '';
                            slot.reset = r.headers.get('x-ratelimit-reset') || r.headers.get('ratelimit-reset') || r.headers.get('x-rate-limit-reset') || '';
                            if (txt.trim().startsWith('{')) slot.waitBody = txt.slice(0, 4096);
                        }
                        slot.challenged = cf.indexOf('challenge') >= 0 || ((r.status === 403 || r.status === 429 || r.status === 503) && challengeBody);
                        slot.csrf = (!slot.challenged && r.status >= 200 && r.status < 300) ? csrf : '';
                        slot.done = true;
                    });
                }).catch(function() {
                    slot.done = true;
                }).finally(function() {
                    clearTimeout(timer);
                });
                return 'started';
            } catch (_) {
                return 'err';
            }
        })();
        """.trimIndent()
    )
    if (launchRes != "started") return VerifyOriginApiProbeResult(0, false, "")
    val deadline = android.os.SystemClock.elapsedRealtime() + 3_300L
    while (android.os.SystemClock.elapsedRealtime() < deadline) {
        delay(95L)
        val raw = evaluateJsSuspendOnMain(
            view,
            """
            (function() {
                try {
                    var p = window.__lindoVerifyProbes && window.__lindoVerifyProbes['$slotId'];
                    if (!p || !p.done) return '';
                    delete window.__lindoVerifyProbes['$slotId'];
                    return JSON.stringify(p);
                } catch (_) {
                    return 'err';
                }
            })();
            """.trimIndent()
        )
        if (raw.isBlank()) continue
        if (raw == "err") break
        return runCatching {
            val obj = JSONObject(raw)
            val status = obj.optInt("status", 0)
            val challenged = obj.optBoolean("challenged", false)
            val retry = obj.optCleanString("retryAfter")
            val reset = obj.optCleanString("reset")
            val waitBody = obj.optCleanString("waitBody")
            val waitMs = if (status == 429) NetworkPolicyEngine.serverRetryAfterMillis(retry, reset, waitBody) else null
            if (owner == UserApiKeyAuthManager.sessionGeneration && status == 429 && (!challenged || waitMs != null)) {
                LinuxDoRepository.recordServerRateLimit(retry, waitBody, reset)
            }
            LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "SiteVerify",
                "Origin probe status=$status challenged=$challenged waitMs=$waitMs elapsedMs=${android.os.SystemClock.elapsedRealtime() - started}")
            VerifyOriginApiProbeResult(
                status = status,
                challenged = challenged && waitMs == null,
                csrf = obj.optCleanString("csrf")
            )
        }.getOrDefault(VerifyOriginApiProbeResult(0, false, ""))
    }
    LinDoDiagnosticLogger.warn(DiagnosticCategory.NETWORK, "SiteVerify",
        "Origin probe missing callback elapsedMs=${android.os.SystemClock.elapsedRealtime() - started}")
    return VerifyOriginApiProbeResult(0, false, "")
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun AndroidWebLoginModal(
    initialUrl: String,
    onDismiss: (WebView?) -> Unit,
    onLoginSuccess: (WebView?) -> Unit,
    onLaunchFileChooser: ((ValueCallback<Array<Uri>>?, WebChromeClient.FileChooserParams?) -> Boolean)? = null,
    verifyPageUrl: String? = null,
    downloadClient: () -> okhttp3.OkHttpClient = { attachmentClient(MainActivity.currentWebViewCookieManager()::getCookie) },
    pendingPage: AndroidVerificationPage? = null,
    onOriginReachedWithoutChallenge: (WebView?) -> Unit = onDismiss
) {
    val purpose = remember(initialUrl) { webPagePurpose(initialUrl) }
    val verifying = purpose == WebPagePurpose.VERIFICATION
    val login = purpose == WebPagePurpose.LOGIN
    val compactSheet = remember(initialUrl) { isCompactBrowseWebUrl(initialUrl) }
    val forumUrl = remember(initialUrl, verifyPageUrl) {
        AndroidVerificationEnginePolicy.resolveVerificationStartUrl(verifyPageUrl)
    }
    val startUrl = if (verifying) forumUrl else initialUrl
    val context = LocalContext.current
    val palette = LocalPalette.current
    val surfaceColorArgb = verificationModalSurfaceColor(palette, verifying).toArgb()
    val isDark = palette.isDark
    val density = androidx.compose.ui.platform.LocalDensity.current
    val imeVisible = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(density) > 0
    val imeVisibleLatest by androidx.compose.runtime.rememberUpdatedState(imeVisible)

    fun dismissSoftKeyboard(targetView: android.view.View?) {
        val v = targetView ?: return
        runCatching {
            val imm = v.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
            imm?.hideSoftInputFromWindow(v.windowToken, 0)
        }
    }

    var webViewRecreationKey by remember(initialUrl) { androidx.compose.runtime.mutableIntStateOf(0) }
    var loadTrigger by remember(initialUrl) { androidx.compose.runtime.mutableIntStateOf(0) }
    var challengeResponses by remember(initialUrl) { androidx.compose.runtime.mutableIntStateOf(0) }
    var firstChallengeAtMs by remember(initialUrl) { androidx.compose.runtime.mutableLongStateOf(0L) }
    var challengeLooping by remember(initialUrl) { mutableStateOf(false) }
    var sawChallenge by remember(initialUrl) { mutableStateOf(false) }
    val verifyAccount = remember(initialUrl) { UserApiKeyAuthManager.sessionGeneration }
    var reloadedAfterChallenge by remember(initialUrl) { mutableStateOf(false) }
    var sessionRequiresFreshClearance by remember(initialUrl) { mutableStateOf(false) }
    var progress by remember(initialUrl) { androidx.compose.runtime.mutableIntStateOf(15) }
    var isLoading by remember(initialUrl) { mutableStateOf(true) }
    var pageError by remember(initialUrl) { mutableStateOf<String?>(null) }
    // Chromium may report the main-frame HTTP failure just before onPageStarted.
    val pendingGatewayFailure = remember(initialUrl) { java.util.concurrent.atomic.AtomicReference<String?>(null) }
    var currentUrl by remember(initialUrl) { mutableStateOf(startUrl) }
    var host by remember(initialUrl) { mutableStateOf(runCatching { Uri.parse(startUrl).host.orEmpty() }.getOrDefault("")) }
    var pageTitle by remember(initialUrl) { mutableStateOf<String?>(null) }
    var canGoBack by remember(initialUrl) { mutableStateOf(false) }
    var webViewRef by remember(initialUrl) { mutableStateOf<WebView?>(null) }
    var completed by remember(initialUrl) { mutableStateOf(false) }
    var dismissed by remember(initialUrl) { mutableStateOf(false) }
    val loginFrameLayout = remember(login, context) {
        if (login) runCatching {
            context.assets.open("login-frame-layout.js").bufferedReader().use { it.readText() }
        }.getOrNull() else null
    }
    var fitLoginPage by remember(initialUrl) { mutableStateOf(false) }
    // Monotonic durations only. Never include the login URL, account, OTP or cookie.
    val loginOwner = remember(initialUrl) { Any() }
    val loginNavigation = remember(initialUrl) { java.util.concurrent.atomic.AtomicLong() }
    val loginPageReadyMs = remember(initialUrl) { java.util.concurrent.atomic.AtomicLong(-1L) }
    val loggedMissingLoginCookie = remember(initialUrl) { java.util.concurrent.atomic.AtomicBoolean(false) }
    var loginRetry by remember(initialUrl) { androidx.compose.runtime.mutableIntStateOf(0) }
    var canRetryLookup by remember(initialUrl) { mutableStateOf(false) }
    var loginHint by remember(initialUrl) { mutableStateOf<String?>(null) }
    var challengeWidgetBlocked by remember(initialUrl) { mutableStateOf(false) }
    var turnstileWidgetObserved by remember(initialUrl) { mutableStateOf(false) }
    var challengeWidgetSlow by remember(initialUrl) { mutableStateOf(false) }
    val criticalWidgetSubresFailCount = remember(initialUrl) { java.util.concurrent.atomic.AtomicInteger(0) }
    var downloadListener by remember(initialUrl) { mutableStateOf<android.webkit.DownloadListener?>(null) }

    val epochGate = remember(initialUrl) { AndroidVerificationEnginePolicy.VerificationEpochGate() }
    val rejectionTracker = remember(initialUrl) { AndroidVerificationEnginePolicy.ClearanceRejectionTracker() }
    val probeEvents = remember(initialUrl) { Channel<Long>(Channel.CONFLATED) }
    val modalScope = androidx.compose.runtime.rememberCoroutineScope()
    val challengeCheckMutex = remember(initialUrl) { kotlinx.coroutines.sync.Mutex() }
    val factoryCreateCount = remember(initialUrl) { java.util.concurrent.atomic.AtomicInteger(0) }
    val lastLoadedKeyRef = remember(initialUrl) { java.util.concurrent.atomic.AtomicReference<Pair<Int, Int>?>(null) }
    val openedAtMs = remember(initialUrl) { android.os.SystemClock.elapsedRealtime() }
    val lastReportedPageState = remember(initialUrl) { java.util.concurrent.atomic.AtomicReference("") }
    val modalSubresourceNetErrCount = remember(initialUrl) { java.util.concurrent.atomic.AtomicInteger(0) }
    val modalSubresourceHttpErrCount = remember(initialUrl) { java.util.concurrent.atomic.AtomicInteger(0) }
    val cfTagAtOpen = remember(initialUrl) {
        LinDoDiagnosticLogger.secretTag(
            "cf",
            CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["cf_clearance"]?.value
                ?: do_.linux.lindo.core.network.CfClearanceAuthority.incumbent
        )
    }
    var circuitBroken by remember(initialUrl) { mutableStateOf(false) }
    var fallbackToRootAttempted by remember(initialUrl) { mutableStateOf(false) }
    var challengeFallbackAttempted by remember(initialUrl) { mutableStateOf(false) }
    var noChallengePrompted by remember(initialUrl) { mutableStateOf(false) }
    var preVerifyClearanceValues by remember(initialUrl) { mutableStateOf<Set<String>>(emptySet()) }
    var settlingToComplete by remember(initialUrl) { mutableStateOf(false) }
    // This is presentation only, after an explicit request. No extra navigation
    // or probe. Authentication and browsing are always visible immediately.
    var presentCard by remember(initialUrl) { mutableStateOf(!verifying) }
    LaunchedEffect(initialUrl, presentCard, pageError, sawChallenge, settlingToComplete, challengeWidgetBlocked) {
        if (!verifying || presentCard || completed || dismissed) return@LaunchedEffect
        if (pageError != null || challengeWidgetBlocked) {
            presentCard = true
            return@LaunchedEffect
        }
        if (settlingToComplete) return@LaunchedEffect
        val waitMs = if (sawChallenge) 1_200L else AndroidVerificationEnginePolicy.UNKNOWN_PAGE_WAIT_MS
        delay((waitMs - (android.os.SystemClock.elapsedRealtime() - openedAtMs)).coerceAtLeast(0L))
        if (!completed && !dismissed && AndroidVerificationEnginePolicy.shouldExpandVerification(
                android.os.SystemClock.elapsedRealtime() - openedAtMs, sawChallenge, settlingToComplete
            )) presentCard = true
    }
    LaunchedEffect(presentCard) {
        if (verifying && presentCard) {
            LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "SiteVerify",
                "Verification card presented (challenge=$sawChallenge widget=$turnstileWidgetObserved error=${pageError != null} sinceOpenMs=${android.os.SystemClock.elapsedRealtime() - openedAtMs})")
        }
    }
    var activeSettleToken by remember(initialUrl) { mutableLongStateOf(0L) }
    val onClose by androidx.compose.runtime.rememberUpdatedState(onDismiss)
    val onSuccess by androidx.compose.runtime.rememberUpdatedState(onLoginSuccess)
    val onNoChallenge by androidx.compose.runtime.rememberUpdatedState(onOriginReachedWithoutChallenge)

    fun dismissNow() {
        if (completed || dismissed) return
        dismissed = true
        if (verifying) NetworkRecoveryPolicy.androidVerifying = false
        if (noChallengePrompted) onNoChallenge(webViewRef) else onClose(webViewRef)
    }

    fun showNoChallengePrompt(view: WebView?, urlForLog: String) {
        if (completed || dismissed || circuitBroken) return
        noChallengePrompted = true
        isLoading = false
        progress = 100
        runCatching { view?.stopLoading() }
        LinDoDiagnosticLogger.warn(
            DiagnosticCategory.NETWORK,
            "SiteVerify",
            "Verification reached origin without a completed challenge; closing automatically (url=${LinDoDiagnosticLogger.sanitizeUrl(urlForLog)})"
        )
        dismissNow()
    }

    fun reportPageState(state: String, view: WebView?) {
        if (lastReportedPageState.getAndSet(state) != state) {
            LinDoDiagnosticLogger.info(
                DiagnosticCategory.NETWORK,
                "SiteVerify",
                "Visible page state (state=$state, sinceOpenMs=${android.os.SystemClock.elapsedRealtime() - openedAtMs}, viewportPx=${view?.width ?: 0}x${view?.height ?: 0})"
            )
        }
    }

    fun tripVerificationCircuitBreaker(view: WebView?, tag: String?) {
        circuitBroken = true
        activeSettleToken++
        settlingToComplete = false
        isLoading = false
        progress = 100
        runCatching { view?.stopLoading() }
        val echSnap = do_.linux.lindo.core.network.EchRoutingPolicy.snapshot
        pageError = AndroidVerificationEnginePolicy.describeCircuitBreakerRecovery(
            echActive = echSnap.active,
            vpnActive = echSnap.vpnActive
        )
        LinDoDiagnosticLogger.warn(
            DiagnosticCategory.NETWORK,
            "SiteVerify",
            "Verification circuit breaker tripped (tag=${tag ?: "none"}, echActive=${echSnap.active}, vpnActive=${echSnap.vpnActive})"
        )
    }

    fun completeWithUserObject(u: JSONObject) {
        if (completed || dismissed) return
        val username = u.optCleanString("username").trim()
        if (username.isBlank() || username == "linuxdo_user") return
        val userId = u.optInt("id", 0)
        if (userId <= 0) return
        val displayName = u.optCleanString("name").trim().ifBlank { username }
        val rawTpl = u.optCleanString("avatar_template").ifBlank { u.optCleanString("avatar") }
        val avatarUrl = LinuxDoSiteRules.resolveStaticAvatarUrl(rawTpl, 144)
        val title = u.optCleanString("title").trim()
        val trust = if (u.has("trust_level")) u.optInt("trust_level", 1) else u.optInt("trust", 1)

        val cookieManager = MainActivity.currentWebViewCookieManager()
        val rawCookies = cookieManager.getCookie("https://linux.do/").orEmpty()
        if (!hasCookieNamed(rawCookies, "_t")) {
            if (loggedMissingLoginCookie.compareAndSet(false, true)) {
                LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "WebLogin",
                    "Profile visible, awaiting browser cookie account=${LinDoDiagnosticLogger.accountTag(username)} " +
                        "rt=${hasCookieNamed(rawCookies, "_rt")} emptyHeader=${rawCookies.isBlank()}")
                do_.linux.lindo.ech.EchGatewayManager.recordSessionEvidence()
            }
            return
        }
        completed = true
        do_.linux.lindo.ech.EchGatewayManager.recordSessionEvidence()
        cookieManager.flush()
        CookieSentinel.syncFromAuthoritativeBrowserCookieString(rawCookies, verified = true)
        val sessionReadyMs = android.os.SystemClock.elapsedRealtime() - openedAtMs
        val loginTTag = LinDoDiagnosticLogger.secretTag("t", getCookieValue(rawCookies, "_t"))
        val loginRtTag = LinDoDiagnosticLogger.secretTag("rt", getCookieValue(rawCookies, "_rt"))
        val loginCfTag = LinDoDiagnosticLogger.secretTag("cf", getCookieValue(rawCookies, "cf_clearance"))
        val loginTAttrs = runCatching {
            if (!androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.GET_COOKIE_INFO)) {
                "unavailable"
            } else {
                androidx.webkit.CookieManagerCompat.getCookieInfo(cookieManager, "https://linux.do")
                    .filter { it.substringBefore(';').substringBefore('=').trim() == "_t" }
                    .joinToString("|") { spec ->
                        val fields = spec.split(';').drop(1).associate {
                            it.substringBefore('=').trim().lowercase() to it.substringAfter('=', "").trim()
                        }
                        val domainAttr = fields["domain"]?.takeIf { it.isNotBlank() } ?: "hostOnly"
                        val sameSiteAttr = fields["samesite"]?.takeIf { it.isNotBlank() } ?: "default"
                        val maxAgeAttr = fields["max-age"]?.toLongOrNull()?.toString() ?: "none"
                        val rawExp = fields["expires"]
                        val hasExpires = rawExp?.isNotBlank() == true
                        val expTtl = AndroidVerificationEnginePolicy.formatCookieExpiresTtlTag(rawExp)
                        "d=$domainAttr,ss=$sameSiteAttr,maxAge=$maxAgeAttr,hasExp=$hasExpires,exp=$expTtl"
                    }
                    .ifEmpty { "none" }
            }
        }.getOrDefault("unavailable")
        LinDoDiagnosticLogger.info(
            DiagnosticCategory.AUTH,
            "WebLogin",
            "Session authenticated via in-app WebView (account=${LinDoDiagnosticLogger.accountTag(username)}, pageReadyMs=${loginPageReadyMs.get()}, sessionReadyMs=$sessionReadyMs, t=$loginTTag, rt=$loginRtTag, cf=$loginCfTag, tAttrs=[$loginTAttrs])"
        )
        UserApiKeyAuthManager.onSessionAuthenticated(
            profile = AuthenticatedUserProfile(
                userId = userId,
                username = username,
                displayName = displayName,
                avatarTemplate = avatarUrl,
                animatedAvatar = LinuxDoSiteRules.resolveAnimatedAvatarUrl(u.optCleanString("animated_avatar")),
                userTitle = title.ifBlank { null },
                trustLevel = trust
            ),
            rawCookies = rawCookies
        )
        NetworkRecoveryPolicy.endAndroidLogin(loginOwner)
        onSuccess(webViewRef)
    }

    fun finishVerification() {
        if (completed || dismissed) return
        completed = true
        settlingToComplete = false
        rejectionTracker.onForumReached()
        NetworkRecoveryPolicy.androidVerifying = false
        runCatching { webViewRef?.stopLoading() }
        onSuccess(webViewRef)
    }

    // 对齐 CFluxDo CfVerificationRound：观察到真实 Cloudflare 挑战后，等待新 cf_clearance 短暂稳定并落盘 flush，
    // 防止在重定向最后一跳尚未写入/刷盘前抢先销毁验证 WebView；无挑战直通场景 0ms 额外等待，仅做 flush。
    // 若等待期间页面重弹挑战、触发重载/重置或 epoch 切到失败页，立即中止而不误收口。
    suspend fun settleAndFinishVerification(
        view: WebView,
        expectedEpoch: Long = epochGate.currentEpoch(),
        challengeRoute404: Boolean = false,
        freshClearanceObserved: Boolean = false,
        fastTrackBeforeForumDom: Boolean = false
    ): Boolean {
        if (completed || dismissed || circuitBroken || noChallengePrompted || settlingToComplete || webViewRef !== view) {
            return false
        }
        val expectedLoadTrigger = loadTrigger
        val expectedChallenges = challengeResponses
        val requireFresh = challengeRoute404 || reloadedAfterChallenge || fastTrackBeforeForumDom
        val pinExpectedEpoch = reloadedAfterChallenge || fastTrackBeforeForumDom
        val myToken = activeSettleToken + 1L
        activeSettleToken = myToken
        settlingToComplete = true

        fun canStillFinish(): Boolean {
            val currentEp = epochGate.currentEpoch()
            return !completed &&
                !dismissed &&
                !circuitBroken &&
                !noChallengePrompted &&
                webViewRef === view &&
                activeSettleToken == myToken &&
                (!pinExpectedEpoch || (verifyAccount == UserApiKeyAuthManager.sessionGeneration &&
                    currentEp == expectedEpoch)) &&
                loadTrigger == expectedLoadTrigger &&
                challengeResponses == expectedChallenges &&
                !epochGate.isEpochChallenged(currentEp) &&
                (if (challengeRoute404) epochGate.isChallengeRoute404(expectedEpoch)
                 else !epochGate.isEpochFailed(currentEp))
        }

        try {
            var settledClearance: String? = null
            if (sawChallenge || reloadedAfterChallenge || freshClearanceObserved) {
                val settleStartMs = android.os.SystemClock.elapsedRealtime()
                val tracker = AndroidVerificationEnginePolicy.ClearanceSettleTracker(
                    initialClearances = preVerifyClearanceValues,
                    startedAtMs = settleStartMs,
                    maxBudgetMs = if (challengeRoute404 || reloadedAfterChallenge)
                        AndroidVerificationEnginePolicy.POST_CHALLENGE_SETTLE_404_BUDGET_MS
                        else AndroidVerificationEnginePolicy.POST_CHALLENGE_SETTLE_MAX_BUDGET_MS
                )
                while (canStillFinish()) {
                    val currentValues = MainActivity.readCurrentClearanceValues()
                    if (!canStillFinish()) return false
                    val nowMs = android.os.SystemClock.elapsedRealtime()
                    val candidates = if (requireFresh) currentValues.filterNot(CfClearanceAuthority::isChallenged)
                        else currentValues
                    if (tracker.evaluateAll(candidates, nowMs)) {
                        settledClearance = tracker.settledClearance
                        break
                    }
                    delay(AndroidVerificationEnginePolicy.POST_CHALLENGE_SETTLE_POLL_MS)
                }
                if (!canStillFinish()) return false
                LinDoDiagnosticLogger.info(
                    DiagnosticCategory.NETWORK,
                    "SiteVerify",
                    "Post-challenge clearance observation ended (stable=${settledClearance != null}, fastTrack=$fastTrackBeforeForumDom, settleMs=${android.os.SystemClock.elapsedRealtime() - settleStartMs})"
                )
            }
            MainActivity.flushWebViewCookies()
            if (!canStillFinish()) return false
            if (requireFresh) {
                // A settle timeout only ends the wait. An incumbent cookie cannot prove a pass.
                val fresh = settledClearance?.let { stable ->
                    stable in MainActivity.readCurrentClearanceValues() && !CfClearanceAuthority.isChallenged(stable)
                } == true
                if (!canStillFinish()) return false
                if (!fresh) {
                    if (!fastTrackBeforeForumDom) {
                        showNoChallengePrompt(view, if (challengeRoute404) AndroidVerificationEnginePolicy.CHALLENGE_FALLBACK_URL else startUrl)
                    }
                    return false
                }
            }
            harvestAuthenticatedDomCsrfFromWebView(view)
            finishVerification()
            return true
        } finally {
            if (activeSettleToken == myToken && !completed && !dismissed) {
                settlingToComplete = false
            }
        }
    }

    fun handleChallengeRoute404(view: WebView) {
        if (completed || dismissed || circuitBroken || noChallengePrompted || webViewRef !== view) return
        val epoch = epochGate.claimChallengeRoute404() ?: return
        // Chromium may report the HTTP error before onPageStarted. Only its navigation owns it.
        activeSettleToken++
        settlingToComplete = false
        val trigger = loadTrigger
        if (!sawChallenge && !reloadedAfterChallenge) {
            modalScope.launch {
                if (trigger != loadTrigger || completed || dismissed || circuitBroken || noChallengePrompted || webViewRef !== view) {
                    return@launch
                }
                // Wait briefly for the 404 main frame on https://linux.do/challenge to commit so same-origin
                // /session/csrf.json probing can confirm whether Cloudflare already cleared API/write access.
                withTimeoutOrNull(1_500L) {
                    while (!completed && !dismissed && webViewRef === view &&
                        trigger == loadTrigger && epochGate.currentEpoch() == epoch &&
                        !epochGate.isEpochFinished(epoch)
                    ) {
                        delay(60L)
                    }
                }
                if (trigger != loadTrigger || completed || dismissed || circuitBroken || noChallengePrompted || webViewRef !== view) {
                    return@launch
                }
                val apiProbe = probeOriginApiHealthInVerifyWebView(view, afterVpnChange = false)
                if (trigger != loadTrigger || completed || dismissed || circuitBroken || noChallengePrompted || webViewRef !== view) {
                    return@launch
                }
                if (!apiProbe.challenged && apiProbe.status in 200..299 && apiProbe.csrf.isNotBlank()) {
                    LinuxDoRepository.updateCsrfToken(apiProbe.csrf)
                    LinDoDiagnosticLogger.info(
                        DiagnosticCategory.NETWORK,
                        "SiteVerify",
                        "Direct /challenge returned unchallenged 404 and /session/csrf.json is healthy (status=${apiProbe.status}); completing verification"
                    )
                    finishVerification()
                } else {
                    showNoChallengePrompt(view, AndroidVerificationEnginePolicy.CHALLENGE_FALLBACK_URL)
                }
            }
            return
        }
        modalScope.launch {
            if (trigger == loadTrigger && epochGate.isChallengeRoute404(epoch)) {
                settleAndFinishVerification(view, expectedEpoch = epoch, challengeRoute404 = true)
            }
        }
    }

    var closingSalvageCheck by remember(initialUrl) { mutableStateOf(false) }

    fun closePage() {
        if (completed || dismissed || closingSalvageCheck) return
        val canTrySalvage = verifying &&
            !circuitBroken &&
            !noChallengePrompted &&
            pageError == null &&
            verifyAccount == UserApiKeyAuthManager.sessionGeneration &&
            (sawChallenge || reloadedAfterChallenge) &&
            host.equals("linux.do", ignoreCase = true) &&
            epochGate.canSalvagePostChallengeDismiss()
        if (!canTrySalvage) {
            dismissNow()
            return
        }
        closingSalvageCheck = true
        modalScope.launch {
            try {
                val hasFresh = withTimeoutOrNull(600L) {
                    MainActivity.hasHealthyUnchallengedClearanceInWebView(excluding = preVerifyClearanceValues)
                } == true
                if (completed || dismissed) return@launch
                if (AndroidVerificationEnginePolicy.shouldSalvageManualDismissAsVerified(
                        verifying = verifying,
                        circuitBroken = circuitBroken,
                        noChallengePrompted = noChallengePrompted,
                        hasPageError = pageError != null,
                        sameAccountSession = verifyAccount == UserApiKeyAuthManager.sessionGeneration,
                        challengeObserved = sawChallenge,
                        reloadedAfterChallenge = reloadedAfterChallenge,
                        host = host,
                        epochEligible = epochGate.canSalvagePostChallengeDismiss(),
                        freshClearanceRotated = hasFresh
                    )
                ) {
                    withTimeoutOrNull(400L) { MainActivity.flushWebViewCookies() }
                    if (!completed && !dismissed) {
                        LinDoDiagnosticLogger.info(
                            DiagnosticCategory.NETWORK,
                            "SiteVerify",
                            "Salvaged manual verification close after fresh cf_clearance rotation (page=${epochGate.currentEpoch()})"
                        )
                        finishVerification()
                    }
                } else {
                    dismissNow()
                }
            } finally {
                closingSalvageCheck = false
            }
        }
    }

    fun triggerReload(forceStartUrl: Boolean = false) {
        if (noChallengePrompted || settlingToComplete) return
        val wasCircuitBroken = circuitBroken
        challengeWidgetSlow = false
        challengeResponses = 0
        firstChallengeAtMs = 0L
        challengeLooping = false
        circuitBroken = false
        activeSettleToken++
        settlingToComplete = false
        fallbackToRootAttempted = false
        noChallengePrompted = false
        reloadedAfterChallenge = if (wasCircuitBroken) {
            false
        } else {
            verifying && verifyAccount == UserApiKeyAuthManager.sessionGeneration &&
                (sawChallenge || reloadedAfterChallenge)
        }
        sawChallenge = false
        challengeFallbackAttempted = false
        challengeWidgetBlocked = false
        turnstileWidgetObserved = false
        criticalWidgetSubresFailCount.set(0)
        rejectionTracker.onManualReload()
        pendingGatewayFailure.set(null)
        pageError = null
        isLoading = true
        progress = 15
        val live = webViewRef?.takeUnless(NativeWebViewReleaseGuard::isReleased)
        if (live == null) {
            webViewRef = null
            webViewRecreationKey++
            return
        }
        if (verifying) {
            LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "SiteVerify", "User reloaded the verification page")
            loadTrigger++
        } else {
            val reloaded = runCatching {
                val activeUrl = live.url?.trim().orEmpty()
                val onChallengeHost = runCatching {
                    Uri.parse(activeUrl).host.orEmpty().contains("cloudflare.com", ignoreCase = true)
                }.getOrDefault(false)
                if (forceStartUrl || activeUrl.isBlank() || activeUrl.equals("about:blank", ignoreCase = true) || onChallengeHost) {
                    live.loadUrl(startUrl)
                } else {
                    live.reload()
                }
                true
            }.getOrDefault(false)
            if (!reloaded) {
                webViewRef = null
                webViewRecreationKey++
            }
        }
    }

    fun handleModalBack() {
        val live = webViewRef?.takeUnless(NativeWebViewReleaseGuard::isReleased)
        val navigatedBack = if (!verifying && live != null) {
            runCatching {
                if (live.canGoBack()) {
                    live.goBack()
                    true
                } else {
                    false
                }
            }.getOrDefault(false)
        } else {
            false
        }
        if (!navigatedBack) {
            closePage()
        }
    }

    BackHandler(onBack = ::handleModalBack)
    do_.linux.lindo.ui.BackNavigationBridge.Handler(onBack = ::handleModalBack)

    DisposableEffect(initialUrl) {
        if (verifying) {
            NetworkRecoveryPolicy.androidVerifying = true
            val webViewPkg = runCatching { androidx.webkit.WebViewCompat.getCurrentWebViewPackage(context) }.getOrNull()
            LinDoDiagnosticLogger.info(
                DiagnosticCategory.NETWORK,
                "SiteVerify",
                "Visible verification page opened (webViewPkg=${webViewPkg?.packageName}, webViewVer=${webViewPkg?.versionName}, profile=${MainActivity.currentProfileName()}, suffix=${BrowserEnvironmentReset.activeDataDirectorySuffix}, proxyOverride=${do_.linux.lindo.ech.EchGatewayManager.proxyOverrideDiagnosticTag()}, cf429Hits=${NetworkPolicyEngine.cf429Classifier.currentConsecutiveHits()}/${NetworkPolicyEngine.cf429Classifier.totalHitsSinceReset()}, cfBefore=$cfTagAtOpen, target=${LinDoDiagnosticLogger.sanitizeUrl(startUrl)})"
            )
        } else if (login) {
            MainActivity.discardParkedLoginWebView("new_login_modal")
            NetworkRecoveryPolicy.beginAndroidLogin(loginOwner)
            val webViewPkg = runCatching { androidx.webkit.WebViewCompat.getCurrentWebViewPackage(context) }.getOrNull()
            LinDoDiagnosticLogger.info(
                DiagnosticCategory.AUTH,
                "WebLogin",
                "Visible login page opened (host=$host, webViewPkg=${webViewPkg?.packageName}, webViewVer=${webViewPkg?.versionName}, sdk=${android.os.Build.VERSION.SDK_INT}, proxyOverride=${do_.linux.lindo.ech.EchGatewayManager.proxyOverrideDiagnosticTag()})"
            )
        }
        onDispose {
            probeEvents.close()
            if (login) NetworkRecoveryPolicy.endAndroidLogin(loginOwner)
            if (verifying) {
                NetworkRecoveryPolicy.androidVerifying = false
                val cfAfter = LinDoDiagnosticLogger.secretTag(
                    "cf",
                    CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["cf_clearance"]?.value
                        ?: do_.linux.lindo.core.network.CfClearanceAuthority.incumbent
                )
                LinDoDiagnosticLogger.info(
                    DiagnosticCategory.NETWORK,
                    "SiteVerify",
                    "Visible verification page closed (visibleMs=${android.os.SystemClock.elapsedRealtime() - openedAtMs}, forumReached=$completed, closeRequested=$dismissed, challengeObserved=$sawChallenge, reloadedAfterChallenge=$reloadedAfterChallenge, circuitBroken=$circuitBroken, challengeEscalated=$challengeFallbackAttempted, noChallengePrompted=$noChallengePrompted, lastState=${lastReportedPageState.get().ifBlank { "none" }}, subresNetErr=${modalSubresourceNetErrCount.get()}, subresHttpErr=${modalSubresourceHttpErrCount.get()}, proxyOverride=${do_.linux.lindo.ech.EchGatewayManager.proxyOverrideDiagnosticTag()}, cf=$cfTagAtOpen->$cfAfter)"
                )
            } else if (login) {
                LinDoDiagnosticLogger.info(
                    DiagnosticCategory.AUTH,
                    "WebLogin",
                    "Visible login page closed (visibleMs=${android.os.SystemClock.elapsedRealtime() - openedAtMs}, authenticated=$completed, closeRequested=$dismissed, host=$host, subresNetErr=${modalSubresourceNetErrCount.get()}, subresHttpErr=${modalSubresourceHttpErrCount.get()}, proxyOverride=${do_.linux.lindo.ech.EchGatewayManager.proxyOverrideDiagnosticTag()}, viewportPx=${webViewRef?.width ?: 0}x${webViewRef?.height ?: 0}, imeVisible=$imeVisibleLatest)"
                )
            }
        }
    }

    LaunchedEffect(verifying, login, sawChallenge, turnstileWidgetObserved, loadTrigger) {
        challengeWidgetSlow = false
        if ((verifying || login) && sawChallenge && !turnstileWidgetObserved) {
            delay(4_000L)
            if (!turnstileWidgetObserved) {
                challengeWidgetSlow = true
            }
        }
    }

    LaunchedEffect(verifying, login, challengeResponses, firstChallengeAtMs) {
        if (!(verifying || login) ||
            challengeResponses < AndroidVerificationEnginePolicy.CHALLENGE_LOOP_MIN_RESPONSES ||
            firstChallengeAtMs <= 0L
        ) {
            challengeLooping = false
            return@LaunchedEffect
        }
        val elapsed = android.os.SystemClock.elapsedRealtime() - firstChallengeAtMs
        if (AndroidVerificationEnginePolicy.isChallengeLooping(challengeResponses, elapsed)) {
            challengeLooping = true
        } else {
            challengeLooping = false
            val remain = (AndroidVerificationEnginePolicy.CHALLENGE_LOOP_MIN_ELAPSED_MS - elapsed).coerceAtLeast(0L)
            delay(remain)
            if (challengeResponses >= AndroidVerificationEnginePolicy.CHALLENGE_LOOP_MIN_RESPONSES &&
                firstChallengeAtMs > 0L
            ) {
                challengeLooping = true
            }
        }
    }

    // Load initial page strictly once per (WebView instance, loadTrigger) after off-main-thread cf_clearance hygiene.
    // Guarded with `webViewRef?.let` so Frame 1 (where webViewRef == null during composition before AndroidView.factory
    // sets it during layout) never launches a doomed coroutine that gets cancelled on Frame 2 before loadUrl runs.
    webViewRef?.let { view ->
        LaunchedEffect(view, initialUrl, webViewRecreationKey, loadTrigger) {
            BrowserEnvironmentReset.awaitStartupCookies()
            if (completed || dismissed || circuitBroken) return@LaunchedEffect
            if (NativeWebViewReleaseGuard.isReleased(view)) return@LaunchedEffect
            val loadKey = System.identityHashCode(view) to loadTrigger
            if (lastLoadedKeyRef.get() == loadKey) return@LaunchedEffect
            if (verifying) {
                val initialClearances = MainActivity.readCurrentClearanceValues().toSet()
                if (!reloadedAfterChallenge) {
                    preVerifyClearanceValues = initialClearances
                }
                val consumedForceRefresh = NetworkPolicyEngine.consumeForceRefreshClearanceOnNextManualVerify()
                val timingsChallengePending = NetworkPolicyEngine.hasUnresolvedTimingsChallenge()
                if (consumedForceRefresh) {
                    initialClearances.forEach { CfClearanceAuthority.noteChallenged(it, soft429 = false) }
                }
                val writePendingAtStart = NetworkPolicyEngine.hasUnresolvedForegroundWriteChallenge() ||
                    NetworkPolicyEngine.backgroundChallengeTracker.hasUnresolvedWriteChallenges()
                val recheckReadAtStart = pendingPage?.shouldRecheckRead(
                    UserApiKeyAuthManager.sessionGeneration,
                    forumUrl,
                    NetworkPolicyEngine.currentEffectiveNetworkSignature(),
                    writePending = writePendingAtStart,
                    rateLimited = LinuxDoRepository.isRateLimitedNow() ||
                        LinuxDoRepository.hasActiveServerRateLimitWait() ||
                        NetworkPolicyEngine.cf429Classifier.isBackingOff() ||
                        NetworkPolicyEngine.cf429Classifier.hasPendingRead()
                ) == true
                if (consumedForceRefresh || (timingsChallengePending && forumUrl == AndroidVerificationEnginePolicy.DEFAULT_FORUM_URL && !recheckReadAtStart)) {
                    sessionRequiresFreshClearance = true
                }
                val alreadyRotatedFresh = AndroidVerificationEnginePolicy.hasUsableClearance(
                    initialClearances,
                    excluding = preVerifyClearanceValues,
                    isChallenged = CfClearanceAuthority::isChallenged
                )
                val keepDirectChallenge = sessionRequiresFreshClearance &&
                    !alreadyRotatedFresh &&
                    forumUrl == AndroidVerificationEnginePolicy.DEFAULT_FORUM_URL &&
                    !recheckReadAtStart
                val startDirectAtChallenge = keepDirectChallenge || (!reloadedAfterChallenge &&
                    (consumedForceRefresh || AndroidVerificationEnginePolicy.shouldStartDirectlyAtChallengeRoute(
                        forumUrl = forumUrl,
                        currentClearances = initialClearances,
                        isHardChallenged = CfClearanceAuthority::isHardChallenged,
                        hasUnresolvedWriteChallenge = writePendingAtStart,
                        shouldRecheckReadAfterVpnChange = recheckReadAtStart,
                        hasUnresolvedTimingsChallenge = timingsChallengePending
                    )))
                MainActivity.sanitizeStaleClearanceCookiesBeforeVerify(
                    purgeIfOnlyChallenged = startDirectAtChallenge
                )
                val targetVerifyUrl = if (startDirectAtChallenge) {
                    challengeFallbackAttempted = true
                    AndroidVerificationEnginePolicy.CHALLENGE_FALLBACK_URL
                } else {
                    forumUrl
                }
                val preSnap = BrowserEnvironmentReset.readCloudflareCookieSnapshot()
                rejectionTracker.seedInitialClearance(preSnap.clearanceTag)
                if (completed || dismissed || circuitBroken || webViewRef !== view || NativeWebViewReleaseGuard.isReleased(view)) return@LaunchedEffect
                if (lastLoadedKeyRef.getAndSet(loadKey) == loadKey) return@LaunchedEffect
                runCatching {
                    withContext(Dispatchers.Main.immediate) {
                        if (webViewRef === view && !completed && !dismissed && !NativeWebViewReleaseGuard.isReleased(view)) {
                            view.loadUrl(targetVerifyUrl)
                        }
                    }
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    isLoading = false
                    progress = 100
                    pageError = "Tải trang thất bại, hãy nhấn Tải lại."
                    LinDoDiagnosticLogger.warn(DiagnosticCategory.NETWORK, "SiteVerify",
                        "Modal verify loadUrl failed: ${err.javaClass.simpleName}", throwable = err)
                }
            } else if (loadTrigger == 0) {
                if (lastLoadedKeyRef.getAndSet(loadKey) == loadKey) return@LaunchedEffect
                runCatching {
                    withContext(Dispatchers.Main.immediate) {
                        if (webViewRef === view && !completed && !dismissed && !NativeWebViewReleaseGuard.isReleased(view)) {
                            view.loadUrl(startUrl)
                        }
                    }
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    isLoading = false
                    progress = 100
                    pageError = "Tải trang thất bại, hãy nhấn Tải lại hoặc nhấn góc trên bên phải để mở bằng trình duyệt hệ thống."
                    LinDoDiagnosticLogger.warn(DiagnosticCategory.SYSTEM, "WebModal", "Modal browse loadUrl failed: ${err.javaClass.simpleName}")
                }
            }
        }
    }

    var showFaqSheet by remember(initialUrl) { mutableStateOf(false) }
    val toolbarTitle = if (verifying) "Xác nhận bảo mật" else webPageToolbarLabel(initialUrl, currentUrl.ifBlank { startUrl }, pageTitle)
    val echSnap = do_.linux.lindo.core.network.EchRoutingPolicy.snapshot
    val hasSystemTunnel = echSnap.vpnActive || echSnap.upstreamFakeIpDetected
    val proxyOrVpnPresent = hasSystemTunnel || do_.linux.lindo.ech.EchGatewayManager.isSystemHttpProxySet()
    val canOfferForceDirectSwitch = AndroidVerificationEnginePolicy.canOfferForceDirectRecovery(
        echSnap,
        do_.linux.lindo.core.network.EchRoutingPolicy.mode
    )
    fun switchToForceDirectAndReload() {
        // Wait for EchGatewayManager to finish updating ProxyController asynchronously
        // before reloading the WebView so the fresh navigation never hits the old route.
        modalScope.launch {
            do_.linux.lindo.core.network.EchRoutingPolicy.selectMode(
                do_.linux.lindo.core.network.EchRoutingMode.FORCE_DIRECT
            )
            do_.linux.lindo.ech.EchGatewayManager.awaitReconcileAndProxyReady(timeoutMs = 2_500L)
            sawChallenge = false
            challengeResponses = 0
            firstChallengeAtMs = 0L
            challengeLooping = false
            reloadedAfterChallenge = false
            challengeWidgetBlocked = false
            turnstileWidgetObserved = false
            challengeWidgetSlow = false
            criticalWidgetSubresFailCount.set(0)
            triggerReload(forceStartUrl = login)
        }
    }
    val effectiveErrorPrimaryLabel = when {
        circuitBroken -> "Tải lại"
        pageError == LinDoNetworkCopy.CONNECTION_FAILED.text -> LinDoCommonCopy.RETRY.text
        else -> "Tải lại"
    }
    val effectiveErrorPrimaryAction: (() -> Unit)? = if (circuitBroken) ::triggerReload else null
    val effectiveErrorSecondaryLabel = if (circuitBroken) "Đóng" else null
    val effectiveErrorSecondaryAction: (() -> Unit)? = if (circuitBroken) ::closePage else null

    VerificationModalScaffold(
        purpose = purpose,
        host = host,
        toolbarTitle = toolbarTitle,
        progress = progress,
        isLoading = isLoading,
        expanded = false,
        compactSheet = compactSheet,
        canGoBack = !verifying && !login && canGoBack,
        onGoBack = if (!verifying && !login) ({
            webViewRef?.takeUnless(NativeWebViewReleaseGuard::isReleased)?.let { live ->
                runCatching { live.goBack() }
            }
        }) else null,
        onOpenExternal = if (!verifying && !login) ({
            val target = currentUrl.ifBlank { startUrl }
            UserApiKeyAuthManager.openExternalUrlLauncher?.invoke(target)
        }) else null,
        expandPending = if (verifying && !presentCard && pageError == null) ({ presentCard = true }) else null,
        onOpenFaq = if (verifying || login) ({ showFaqSheet = true }) else null,
        errorMessage = pageError,
        errorPrimaryLabel = effectiveErrorPrimaryLabel,
        onErrorPrimaryAction = effectiveErrorPrimaryAction,
        errorSecondaryLabel = effectiveErrorSecondaryLabel,
        onErrorSecondaryAction = effectiveErrorSecondaryAction,
        reloadEnabled = !noChallengePrompted && !settlingToComplete,
        onReload = ::triggerReload,
        onDismiss = ::closePage,
        topBarAction = if (login && imeVisible) {
            {
                androidx.compose.material3.TextButton(
                    onClick = {
                        webViewRef?.let { v ->
                            dismissSoftKeyboard(v)
                            runCatching { v.clearFocus() }
                        }
                    },
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .testTag(do_.linux.lindo.ui.VerificationModalTestTags.HIDE_KEYBOARD_BUTTON),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    androidx.compose.material3.Text(
                        text = "Ẩn bàn phím",
                        fontSize = 12.5.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                        color = palette.brandGold,
                        maxLines = 1
                    )
                }
            }
        } else if (login) {
            {
                androidx.compose.material3.TextButton(
                    onClick = { fitLoginPage = !fitLoginPage },
                    modifier = Modifier.heightIn(min = 40.dp).testTag("login_fit_viewport"),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    androidx.compose.material3.Text(if (fitLoginPage) "Khôi phục kích thước" else "Vừa màn hình",
                        fontSize = 12.5.sp, color = palette.activeChipText, maxLines = 1)
                }
            }
        } else null,
        headerExtraContent = {
            val slowProxyChallengeStuck = (login || verifying) &&
                sawChallenge && !turnstileWidgetObserved && challengeWidgetSlow &&
                proxyOrVpnPresent && !echSnap.active
            val showWidgetBlocked = (login || verifying) && (challengeWidgetBlocked || slowProxyChallengeStuck)
            val showChallengeLoop = (login || verifying) && challengeLooping
            val widgetBlockedHint = if ((showWidgetBlocked || showChallengeLoop) &&
                pageError == null && !circuitBroken && !noChallengePrompted
            ) {
                if (showWidgetBlocked) {
                    AndroidVerificationEnginePolicy.describeChallengeWidgetSubresourceBlocked(
                        vpnOrProxyActive = proxyOrVpnPresent,
                        canForceDirectEch = canOfferForceDirectSwitch,
                        vpnLockdownYielded = echSnap.vpnLockdownYielded
                    )
                } else {
                    AndroidVerificationEnginePolicy.describeChallengeLooping(
                        canSwitchForceDirect = proxyOrVpnPresent && canOfferForceDirectSwitch,
                        vpnLockdownYielded = echSnap.vpnLockdownYielded
                    )
                }
            } else null
            (widgetBlockedHint ?: loginHint)?.let { hint ->
                val useForceDirect = widgetBlockedHint != null && proxyOrVpnPresent && canOfferForceDirectSwitch
                val useReload = widgetBlockedHint != null && !useForceDirect
                val bannerAction: (() -> Unit)? = when {
                    useForceDirect -> ::switchToForceDirectAndReload
                    useReload -> ::triggerReload
                    canRetryLookup -> ({
                        canRetryLookup = false
                        loginHint = null
                        loginRetry += 1
                    })
                    else -> null
                }
                WebModalInlineBanner(
                    message = hint,
                    actionLabel = when {
                        useForceDirect -> "Chuyển sang kết nối trực tiếp tích hợp"
                        useReload -> "Tải lại"
                        canRetryLookup -> "Xác nhận lại đăng nhập"
                        else -> null
                    },
                    onAction = bannerAction
                )
            }
            if (!verifying && !login) {
                val listener = SiteAttachmentDownloadControl(downloadClient) {
                    // A direct attachment navigation leaves no document behind the save controls.
                    val currentItem = runCatching {
                        webViewRef?.takeUnless(NativeWebViewReleaseGuard::isReleased)?.copyBackForwardList()?.currentItem
                    }.getOrNull()
                    if (currentItem == null) closePage()
                }
                androidx.compose.runtime.SideEffect {
                    if (downloadListener !== listener) downloadListener = listener
                }
            }
        }
    ) {
        androidx.compose.runtime.key(webViewRecreationKey) {
            val jsDialogPresenter = remember(initialUrl, webViewRecreationKey) {
                SafeModalJsDialogPresenter(hostContextProvider = { context })
            }
            DisposableEffect(jsDialogPresenter) {
                onDispose { jsDialogPresenter.dismissActive() }
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewContext ->
                    val hostContainer = ModalWebViewHostContainer(viewContext)
                    runCatching { hostContainer.setBackgroundColor(surfaceColorArgb) }
                    val createOutcome = createSafeWebView(
                        context = viewContext,
                        tag = if (verifying) "SiteVerify" else "WebModal"
                    )
                    val view = createOutcome.value
                    if (view == null) {
                        isLoading = false
                        progress = 100
                        pageError = if (verifying) {
                            "Thành phần kiểm tra bảo mật tích hợp khởi tạo lỗi, hãy nhấn Tải lại."
                        } else {
                            "Thành phần trình duyệt tích hợp khởi tạo lỗi, hãy nhấn góc trên bên phải để mở bằng trình duyệt hệ thống, hoặc nhấn Tải lại."
                        }
                    } else {
                        val createSeq = factoryCreateCount.incrementAndGet()
                        view.layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        // VerificationPageSurface already applies Compose WindowInsets.safeDrawing
                        // (statusBars + navigationBars + displayCutout + ime). Consume raw platform
                        // WindowInsets on the embedded WebView so Android 15/16/17 (SDK 35/36/37) Chromium
                        // WebView does not apply a second inset pass that double-squishes the viewport.
                        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(view) { _, _ ->
                            androidx.core.view.WindowInsetsCompat.CONSUMED
                        }
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                            runCatching {
                                view.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
                            }
                        }
                        MainActivity.bindWebViewToActiveProfile(view)
                        var xrwSupported = false
                        var xrwApplied = false
                        runCatching {
                            view.settings.apply {
                                val sanitizedUa = sanitizeAndroidWebViewUserAgent(userAgentString)
                                if (sanitizedUa.isNotBlank() && userAgentString != sanitizedUa) {
                                    userAgentString = sanitizedUa
                                }
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                @Suppress("DEPRECATION")
                                runCatching { databaseEnabled = true }
                                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                javaScriptCanOpenWindowsAutomatically = true
                                setSupportMultipleWindows(false)
                                allowFileAccess = false
                                allowContentAccess = false
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                val xrwResult = MainActivity.applyRequestedWithHeaderPolicy(this)
                                xrwSupported = xrwResult.first
                                xrwApplied = xrwResult.second
                                if (verifying) {
                                    setSupportZoom(false)
                                    builtInZoomControls = false
                                    displayZoomControls = false
                                } else {
                                    // Enable pinch-to-zoom without legacy zoom buttons on login/general web
                                    // modals so oversized third-party verification/OAuth dialogs remain reachable.
                                    setSupportZoom(true)
                                    builtInZoomControls = true
                                    displayZoomControls = false
                                }
                            }
                        }
                        runCatching {
                            val cm = MainActivity.currentWebViewCookieManager()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(view, true)
                        }
                        val darkeningEnabled = isDark && !verifying
                        applyModalWebViewTheme(view, surfaceColorArgb, darkeningEnabled)
                        if (verifying) {
                            val webViewPkg = runCatching { androidx.webkit.WebViewCompat.getCurrentWebViewPackage(viewContext) }.getOrNull()
                            LinDoDiagnosticLogger.info(
                                DiagnosticCategory.NETWORK,
                                "SiteVerify",
                                "Visible verification WebView created (seq=$createSeq, viewId=${System.identityHashCode(view)}, webViewPkg=${webViewPkg?.packageName}, webViewVer=${webViewPkg?.versionName}, xrwSupported=$xrwSupported, xrwApplied=$xrwApplied, darkening=$darkeningEnabled, fallbackCtx=${createOutcome.usedApplicationContextFallback}, profile=${MainActivity.currentProfileName()}, suffix=${BrowserEnvironmentReset.activeDataDirectorySuffix})"
                            )
                        }
                        val modalConsoleErrorCount = java.util.concurrent.atomic.AtomicInteger(0)
                        val seenModalConsoleErrors = java.util.Collections.synchronizedSet(HashSet<String>())
                        downloadListener?.let { listener -> runCatching { view.setDownloadListener(listener) } }
                        view.webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(v: WebView?, newProgress: Int) {
                                if (webViewRef === v && !circuitBroken && !noChallengePrompted) {
                                    progress = newProgress.coerceIn(0, 100)
                                    if (newProgress >= 100) isLoading = false
                                }
                            }

                            override fun onReceivedTitle(v: WebView?, title: String?) {
                                if (webViewRef === v && !verifying) {
                                    val clean = title?.trim().orEmpty()
                                    if (clean.isNotBlank() && !clean.equals("about:blank", ignoreCase = true)) {
                                        pageTitle = clean
                                    }
                                }
                            }

                            override fun onConsoleMessage(consoleMessage: android.webkit.ConsoleMessage?): Boolean {
                                if (consoleMessage != null &&
                                    consoleMessage.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR
                                ) {
                                    val srcHost = runCatching { Uri.parse(consoleMessage.sourceId().orEmpty()).host.orEmpty() }
                                        .getOrDefault("")
                                        .ifBlank { "inline" }
                                    val rawMsg = consoleMessage.message().orEmpty()
                                    if ((verifying || login) && !completed && !dismissed &&
                                        AndroidVerificationEnginePolicy.isChallengeFramePageLoopingConsoleMessage(rawMsg)
                                    ) {
                                        challengeWidgetBlocked = true
                                    }
                                    val safeMsg = LinDoDiagnosticLogger.redactSecrets(
                                        rawMsg
                                            .replace('\n', ' ')
                                            .replace('\r', ' ')
                                    ).take(200)
                                    val dedupeKey = "$srcHost:${consoleMessage.lineNumber()}:$safeMsg"
                                    if (!LinDoDiagnosticLogger.isNoisyWebViewConsoleError(srcHost, safeMsg) &&
                                        seenModalConsoleErrors.add(dedupeKey) &&
                                        modalConsoleErrorCount.incrementAndGet() <= 12
                                    ) {
                                        LinDoDiagnosticLogger.warn(
                                            if (verifying) DiagnosticCategory.NETWORK else DiagnosticCategory.AUTH,
                                            if (verifying) "SiteVerifyConsole" else "WebLoginConsole",
                                            if (safeMsg.startsWith("[Report Only]", ignoreCase = true))
                                                "CSP report-only ($srcHost:${consoleMessage.lineNumber()})"
                                            else "JS ERROR ($srcHost:${consoleMessage.lineNumber()}): $safeMsg"
                                        )
                                    }
                                }
                                return super.onConsoleMessage(consoleMessage)
                            }

                            override fun onShowFileChooser(
                                v: WebView?,
                                callback: ValueCallback<Array<Uri>>?,
                                params: FileChooserParams?
                            ): Boolean = runCatching {
                                onLaunchFileChooser?.invoke(callback, params) ?: false
                            }.getOrDefault(false)

                            override fun onJsAlert(
                                v: WebView?,
                                url: String?,
                                message: String?,
                                result: android.webkit.JsResult?
                            ): Boolean = jsDialogPresenter.showAlert(message, result)

                            override fun onJsConfirm(
                                v: WebView?,
                                url: String?,
                                message: String?,
                                result: android.webkit.JsResult?
                            ): Boolean = jsDialogPresenter.showConfirm(message, result)

                            override fun onJsPrompt(
                                v: WebView?,
                                url: String?,
                                message: String?,
                                defaultValue: String?,
                                result: android.webkit.JsPromptResult?
                            ): Boolean = jsDialogPresenter.showPrompt(message, defaultValue, result)

                            override fun onJsBeforeUnload(
                                v: WebView?,
                                url: String?,
                                message: String?,
                                result: android.webkit.JsResult?
                            ): Boolean = jsDialogPresenter.handleBeforeUnload(result)

                            override fun onPermissionRequest(request: android.webkit.PermissionRequest?) {
                                runCatching { request?.deny() }
                            }

                            override fun onGeolocationPermissionsShowPrompt(
                                origin: String?,
                                callback: android.webkit.GeolocationPermissions.Callback?
                            ) {
                                runCatching { callback?.invoke(origin, false, false) }
                            }

                            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                runCatching { callback?.onCustomViewHidden() }
                            }

                            override fun onCreateWindow(
                                view: WebView?,
                                isDialog: Boolean,
                                isUserGesture: Boolean,
                                resultMsg: android.os.Message?
                            ): Boolean = false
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

                            override fun onPageStarted(v: WebView?, url: String?, icon: Bitmap?) {
                                if (v != null && webViewRef !== v) return
                                if (circuitBroken || noChallengePrompted) {
                                    runCatching { v?.stopLoading() }
                                    return
                                }
                                val target = url.orEmpty()
                                currentUrl = target
                                host = runCatching { Uri.parse(target).host.orEmpty() }.getOrDefault(host)
                                canGoBack = runCatching { v?.canGoBack() == true }.getOrDefault(false)
                                isLoading = true
                                progress = progress.coerceAtLeast(10)
                                pageError = if (pendingGatewayFailure.getAndSet(null) == target.substringBefore('#')) {
                                    LinDoNetworkCopy.CONNECTION_FAILED.text
                                } else null
                                if (verifying) {
                                    val epoch = epochGate.onPageStarted(target)
                                    LinDoDiagnosticLogger.info(
                                        DiagnosticCategory.NETWORK,
                                        "SiteVerify",
                                        "Visible page navigation (page=$epoch, forumHost=${host == "linux.do"})"
                                    )
                                    if (v != null) handleChallengeRoute404(v)
                                    if (epochGate.isEpochChallenged(epoch)) {
                                        reportPageState("challenge", v)
                                    }
                                } else if (login) {
                                    loginNavigation.incrementAndGet()
                                    // Dismiss lingering IME across login/OAuth page transitions so any
                                    // newly loaded modal/verification page lays out against full viewport height.
                                    dismissSoftKeyboard(v)
                                    LinDoDiagnosticLogger.info(
                                        DiagnosticCategory.AUTH,
                                        "WebLogin",
                                        "Login navigation started (host=$host, viewportPx=${v?.width ?: 0}x${v?.height ?: 0}, imeVisible=$imeVisibleLatest)"
                                    )
                                }
                            }

                            override fun onPageCommitVisible(v: WebView?, url: String?) {
                                super.onPageCommitVisible(v, url)
                                if (!verifying || v == null || webViewRef !== v || circuitBroken || noChallengePrompted) return
                                val epoch = epochGate.currentEpoch()
                                epochGate.onMainFrameCommitted(epoch)
                                if (epochGate.shouldEvaluateCommittedForum(epoch)) {
                                    probeEvents.trySend(epoch)
                                }
                            }

                            override fun onPageFinished(v: WebView, url: String) {
                                if (webViewRef !== v) return
                                if (pendingGatewayFailure.get() == url.substringBefore('#')) pendingGatewayFailure.set(null)
                                if (circuitBroken || noChallengePrompted) {
                                    runCatching { v.stopLoading() }
                                    return
                                }
                                currentUrl = url
                                host = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault(host)
                                canGoBack = runCatching { v.canGoBack() }.getOrDefault(false)
                                if (!verifying) {
                                    val finishedTitle = runCatching { v.title?.trim().orEmpty() }.getOrDefault("")
                                    if (finishedTitle.isNotBlank() && !finishedTitle.equals("about:blank", ignoreCase = true)) {
                                        pageTitle = finishedTitle
                                    }
                                }
                                isLoading = false
                                progress = 100
                                if (verifying) {
                                    val epoch = epochGate.currentEpoch()
                                    epochGate.onMainFrameFinished(epoch)
                                    if (epochGate.shouldEvaluateCommittedForum(epoch)) {
                                        probeEvents.trySend(epoch)
                                        if (host == "linux.do") {
                                            modalScope.launch {
                                                val snap = BrowserEnvironmentReset.readCloudflareCookieSnapshot()
                                                LinDoDiagnosticLogger.info(
                                                    DiagnosticCategory.NETWORK,
                                                    "SiteVerify",
                                                    "Navigation cookie snapshot (page=$epoch, challenged=false, ${snap.diagnosticSummary})"
                                                )
                                            }
                                        }
                                    } else if (epochGate.isEpochChallenged(epoch)) {
                                        reportPageState("challenge", v)
                                    }
                                } else if (login) {
                                    val pageMs = android.os.SystemClock.elapsedRealtime() - openedAtMs
                                    loginPageReadyMs.compareAndSet(-1L, pageMs)
                                    if (host == "linux.do") {
                                        loginFrameLayout?.let { script -> runCatching { v.evaluateJavascript(script, null) } }
                                        probeEvents.trySend(pageMs)
                                    }
                                    LinDoDiagnosticLogger.info(
                                        DiagnosticCategory.AUTH,
                                        "WebLogin",
                                        "Login page finished (pageReadyMs=$pageMs, host=$host, viewportPx=${v.width}x${v.height}, imeVisible=$imeVisibleLatest)"
                                    )
                                }
                            }

                            override fun doUpdateVisitedHistory(v: WebView?, url: String?, isReload: Boolean) {
                                super.doUpdateVisitedHistory(v, url, isReload)
                                if (v != null && webViewRef === v) {
                                    canGoBack = runCatching { v.canGoBack() }.getOrDefault(false)
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                        host = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault(host)
                                        if (login && host == "linux.do") probeEvents.trySend(0L)
                                    }
                                }
                            }

                            override fun onReceivedHttpError(
                                v: WebView,
                                request: WebResourceRequest,
                                response: android.webkit.WebResourceResponse
                            ) {
                                if (webViewRef === v && response.statusCode >= 400 && (login || verifying)) {
                                    val reqHost = request.url.host.orEmpty().lowercase()
                                    val isRelevantHost = request.isForMainFrame ||
                                        reqHost.contains("cloudflare.com") ||
                                        reqHost.contains("hcaptcha.com") ||
                                        reqHost.contains("recaptcha.net") ||
                                        reqHost.contains("google.com") ||
                                        reqHost.contains("github.com") ||
                                        reqHost.endsWith("linux.do")
                                    if (isRelevantHost &&
                                        (!verifying || !request.isForMainFrame || reqHost != "linux.do") &&
                                        !LinDoDiagnosticLogger.isBenignModalHttpError(
                                            host = reqHost,
                                            path = request.url.path.orEmpty(),
                                            statusCode = response.statusCode,
                                            isMainFrame = request.isForMainFrame
                                        )
                                    ) {
                                        if (modalSubresourceHttpErrCount.incrementAndGet() <= 12) {
                                            val ray = response.responseHeaders.orEmpty().entries
                                                .firstOrNull { it.key.equals("cf-ray", true) }?.value
                                                ?.takeIf { it.matches(Regex("[a-fA-F0-9]{12,24}(?:-[A-Za-z0-9]{2,8})?")) }
                                            val normPath = LinDoDiagnosticLogger.normalizePathForTelemetry(request.url.toString())
                                            LinDoDiagnosticLogger.warn(
                                                if (verifying) DiagnosticCategory.NETWORK else DiagnosticCategory.AUTH,
                                                if (verifying) "SiteVerify" else "WebLogin",
                                                "Modal HTTP ${response.statusCode} (main=${request.isForMainFrame}, path=$normPath, ray=${ray ?: "none"}) " +
                                                    LinDoDiagnosticLogger.modalHttpEvidence(response.responseHeaders.orEmpty())
                                            )
                                        }
                                    }
                                }
                                if (webViewRef !== v || !request.isForMainFrame || completed || dismissed ||
                                    circuitBroken || noChallengePrompted) return
                                val challenged = response.responseHeaders.orEmpty().any { (name, value) ->
                                    name.equals("cf-mitigated", true) && value.trim().equals("challenge", true)
                                }
                                // The local gateway surfaces upstream DNS/connect failures as a
                                // plain-text 502, not onReceivedError. Leave HTML and challenges visible.
                                if (!challenged && request.method == "GET" &&
                                    response.statusCode in 502..504 &&
                                    response.mimeType?.substringBefore(';')?.trim().equals("text/plain", true)
                                ) {
                                    pendingGatewayFailure.set(request.url.toString().substringBefore('#'))
                                    pageError = LinDoNetworkCopy.CONNECTION_FAILED.text
                                    isLoading = false
                                    progress = 100
                                    LinDoDiagnosticLogger.warn(DiagnosticCategory.NETWORK, "WebGateway",
                                        "Main document unavailable (status=${response.statusCode}, verifying=$verifying, login=$login)")
                                }
                                val isForumMainChallenge = (verifying || login) &&
                                    request.url.scheme == "https" &&
                                    request.url.host.equals("linux.do", ignoreCase = true) &&
                                    challenged &&
                                    (response.statusCode == 403 || response.statusCode == 429)
                                if (isForumMainChallenge) {
                                    sawChallenge = true
                                    if (firstChallengeAtMs == 0L) {
                                        firstChallengeAtMs = android.os.SystemClock.elapsedRealtime()
                                    }
                                    challengeResponses++
                                }
                                if (!verifying || request.url.scheme != "https" || request.url.host != "linux.do") return
                                epochGate.onMainFrameHttpError(request.url.toString(), response.statusCode, challenged)
                                val ray = response.responseHeaders.orEmpty().entries.firstOrNull { it.key.equals("cf-ray", true) }?.value
                                    ?.takeIf { it.matches(Regex("[a-fA-F0-9]{12,24}(?:-[A-Za-z0-9]{2,8})?")) }
                                if (!challenged) {
                                    presentCard = true
                                } else if (response.statusCode == 403 || response.statusCode == 429) {
                                    // A repeated challenge needs a visible page and its recovery controls.
                                    if (challengeResponses >= 2) presentCard = true
                                }
                                val responseCountSnapshot = challengeResponses
                                LinDoDiagnosticLogger.info(
                                    DiagnosticCategory.NETWORK,
                                    "SiteVerify",
                                    "Visible page HTTP error (status=${response.statusCode}, challenge=$challenged, responses=$responseCountSnapshot, ray=${ray ?: "none"}) " +
                                        LinDoDiagnosticLogger.modalHttpEvidence(response.responseHeaders.orEmpty())
                                )
                                val reqUrl = request.url.toString()
                                handleChallengeRoute404(v)
                                if (!completed && !dismissed && !circuitBroken && !noChallengePrompted &&
                                    AndroidVerificationEnginePolicy.shouldFallbackSubpathHttpErrorToForumRoot(
                                        url = reqUrl,
                                        statusCode = response.statusCode,
                                        challenged = challenged,
                                        alreadyFallbackAttempted = fallbackToRootAttempted
                                    )
                                ) {
                                    fallbackToRootAttempted = true
                                    LinDoDiagnosticLogger.info(
                                        DiagnosticCategory.NETWORK,
                                        "SiteVerify",
                                        "Sub-path returned non-challenge HTTP ${response.statusCode}; redirecting verification to forum root"
                                    )
                                    v.post {
                                        if (webViewRef === v && !completed && !dismissed && !circuitBroken && !noChallengePrompted &&
                                            !NativeWebViewReleaseGuard.isReleased(v)
                                        ) {
                                            runCatching { v.loadUrl(AndroidVerificationEnginePolicy.DEFAULT_FORUM_URL) }
                                        }
                                    }
                                }
                                if (challenged && (response.statusCode == 403 || response.statusCode == 429) &&
                                    !completed && !dismissed && !circuitBroken
                                ) {
                                    modalScope.launch {
                                        challengeCheckMutex.withLock {
                                            if (completed || dismissed || circuitBroken || webViewRef !== v) {
                                                return@withLock
                                            }
                                            val cfSnap = BrowserEnvironmentReset.readCloudflareCookieSnapshot()
                                            LinDoDiagnosticLogger.info(
                                                DiagnosticCategory.NETWORK,
                                                "SiteVerify",
                                                "Challenge cookie snapshot (status=${response.statusCode}, responses=$responseCountSnapshot, ray=${ray ?: "none"}, ${cfSnap.diagnosticSummary})"
                                            )
                                            if (completed || dismissed || circuitBroken || webViewRef !== v) {
                                                return@withLock
                                            }
                                            val outcome = rejectionTracker.onChallengedMainFrame(
                                                observedClearanceTag = cfSnap.clearanceTag
                                            )
                                            if (outcome.rejectedFreshTicket) {
                                                LinDoDiagnosticLogger.warn(
                                                    DiagnosticCategory.NETWORK,
                                                    "SiteVerify",
                                                    "Fresh cf_clearance rejected (tag=${outcome.observedClearanceTag ?: "none"}, rejections=${outcome.freshRejectionsInPhase}, action=${outcome.action})"
                                                )
                                            }
                                            when (outcome.action) {
                                                AndroidVerificationEnginePolicy.ClearanceRejectionAction.NONE -> Unit
                                                AndroidVerificationEnginePolicy.ClearanceRejectionAction.CIRCUIT_BREAK -> {
                                                    tripVerificationCircuitBreaker(v, outcome.observedClearanceTag)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            override fun onReceivedError(
                                v: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                super.onReceivedError(v, request, error)
                                if (v == null || webViewRef !== v || request == null) return
                                if (!request.isForMainFrame) {
                                    if ((verifying || login) && !completed && !dismissed) {
                                        logModalSubresourceNetworkError(
                                            request = request,
                                            error = error,
                                            verifying = verifying,
                                            openedAtMs = openedAtMs,
                                            counter = modalSubresourceNetErrCount
                                        )
                                        val errCode = error?.errorCode ?: ERROR_UNKNOWN
                                        val errDesc = runCatching { error?.description?.toString() }.getOrNull()
                                        if (errCode != ERROR_UNSUPPORTED_SCHEME &&
                                            AndroidVerificationEnginePolicy.isCriticalChallengeWidgetSubresourceFailure(
                                                host = request.url?.host,
                                                description = errDesc,
                                                path = request.url?.encodedPath,
                                                errorCode = errCode
                                            )
                                        ) {
                                            if (!turnstileWidgetObserved && criticalWidgetSubresFailCount.incrementAndGet() >= 2) {
                                                challengeWidgetBlocked = true
                                            }
                                        }
                                    }
                                    return
                                }
                                if (completed || dismissed || circuitBroken || noChallengePrompted) return
                                val failedUrl = request.url?.toString().orEmpty()
                                if (failedUrl.startsWith("chrome://", ignoreCase = true)) return
                                val code = error?.errorCode ?: ERROR_UNKNOWN
                                if (code == ERROR_UNSUPPORTED_SCHEME) return
                                epochGate.onMainFrameNetworkError(epochGate.currentEpoch())
                                isLoading = false
                                progress = 100
                                pageError = if (code == ERROR_HOST_LOOKUP || code == ERROR_CONNECT || code == ERROR_TIMEOUT) {
                                    LinDoNetworkCopy.CONNECTION_FAILED.text
                                } else if (verifying) {
                                    "Tải trang thất bại, hãy kiểm tra mạng rồi tải lại."
                                } else {
                                    "Tải trang thất bại, hãy kiểm tra mạng rồi tải lại, hoặc nhấn góc trên bên phải để mở bằng trình duyệt hệ thống."
                                }
                                LinDoDiagnosticLogger.warn(
                                    DiagnosticCategory.NETWORK,
                                    "SiteVerify",
                                    "Visible page network error (code=$code, verifying=$verifying, host=${request.url?.host.orEmpty()})"
                                )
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
                                    LinDoDiagnosticLogger.warn(
                                        if (verifying) DiagnosticCategory.NETWORK else DiagnosticCategory.AUTH,
                                        if (verifying) "SiteVerify" else "WebLogin",
                                        "Modal SSL error cancelled (host=${sslHost ?: "unknown"}, primaryError=${error?.primaryError ?: -1}, proxyOverride=${do_.linux.lindo.ech.EchGatewayManager.proxyOverrideDiagnosticTag()})"
                                    )
                                    handler?.cancel()
                                }
                            }

                            override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
                                val prio = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                    runCatching { detail.rendererPriorityAtExit() }.getOrDefault(-1)
                                } else {
                                    -1
                                }
                                LinDoDiagnosticLogger.error(
                                    DiagnosticCategory.SYSTEM,
                                    if (verifying) "SiteVerify" else "WebModal",
                                    "Modal WebView renderer process gone (didCrash=${detail.didCrash()}, priority=$prio, verifying=$verifying, compactSheet=$compactSheet, host=$host)"
                                )
                                jsDialogPresenter.dismissActive()
                                hostContainer.detachAndClearWebView(v)
                                MainActivity.clearActiveModalWebView(v)
                                if (webViewRef === v) {
                                    webViewRef = null
                                    isLoading = false
                                    progress = 100
                                    pageError = if (verifying) {
                                        "Hiển thị trang bị gián đoạn, hãy nhấn Tải lại."
                                    } else {
                                        "Hiển thị trang bị gián đoạn, hãy nhấn Tải lại hoặc nhấn góc trên bên phải để mở bằng trình duyệt hệ thống."
                                    }
                                }
                                runCatching { releaseNativeWebView(v, rendererGone = true) }
                                return true
                            }

                            override fun shouldInterceptRequest(v: WebView?, req: WebResourceRequest?): android.webkit.WebResourceResponse? =
                                req?.let { MainActivity.webViewTestInterceptor?.intercept(MainActivity.WebViewHostRole.INTERACTIVE_MODAL, it) }
                                    ?: super.shouldInterceptRequest(v, req)
                        }
                        if (UserPresenceService.isForeground) {
                            runCatching {
                                view.onResume()
                                view.resumeTimers()
                            }
                        }
                        hostContainer.attachWebView(
                            view = view,
                            backgroundArgb = surfaceColorArgb,
                            darkeningEnabled = darkeningEnabled,
                            downloadListener = downloadListener
                        )
                        MainActivity.activeModalWebView = view
                        webViewRef = view
                    }
                    hostContainer
                },
                onRelease = { hostContainer ->
                    jsDialogPresenter.dismissActive()
                    hostContainer.detachAndClearWebView()?.let { view ->
                        MainActivity.clearActiveModalWebView(view)
                        if (webViewRef === view) webViewRef = null
                        if (!MainActivity.isParkedLoginWebView(view)) {
                            releaseNativeWebView(view)
                        }
                    }
                },
                update = { hostContainer ->
                    hostContainer.fitLoginPage = login && fitLoginPage
                    hostContainer.syncIfNeeded(
                        backgroundArgb = surfaceColorArgb,
                        darkeningEnabled = isDark && !verifying,
                        downloadListener = downloadListener,
                        applyTheme = ::applyModalWebViewTheme
                    )
                }
            )
            if (verifying && settlingToComplete) {
                Box(Modifier.fillMaxSize().background(palette.cardSurface), contentAlignment = Alignment.Center) {
                    Text("Đang xác nhận kết quả xác minh…", color = palette.inkSecondary)
                }
            }
        }
    }

    webViewRef?.let { view ->
        LaunchedEffect(view, initialUrl, webViewRecreationKey) {
            if (!login && !verifying) return@LaunchedEffect
            fun asset(name: String) = view.context.assets.open(name).bufferedReader().use { it.readText() }
            val forumDocument = asset("visible-forum-page.js")
            if (verifying) {
                val verifyScript = "JSON.stringify(($forumDocument)(document, true, true, true))"
                var forumReadyEpoch = -1L
                var forumReadyAtMs = 0L
                var consecutiveEvalTimeouts = 0
                while (!completed && !dismissed && webViewRef === view) {
                    var observedEpoch = runCatching { probeEvents.receive() }.getOrNull() ?: break
                    consecutiveEvalTimeouts = 0
                    while (!completed && !dismissed && webViewRef === view) {
                        if (observedEpoch != epochGate.currentEpoch()) break
                        if (circuitBroken || noChallengePrompted || !epochGate.shouldEvaluateCommittedForum(observedEpoch)) break
                        val result = CompletableDeferred<String?>()
                        withContext(Dispatchers.Main.immediate) {
                            if (webViewRef === view && !NativeWebViewReleaseGuard.isReleased(view)) {
                                view.evaluateJavascript(verifyScript) { result.complete(it) }
                            }
                        }
                        val raw = withTimeoutOrNull(1_500L) { result.await() }
                        if (completed || dismissed || webViewRef !== view) return@LaunchedEffect
                        if (observedEpoch != epochGate.currentEpoch()) break
                        if (raw == null) {
                            consecutiveEvalTimeouts++
                        } else {
                            consecutiveEvalTimeouts = 0
                        }
                        val obj = decodeJsStringResult(raw)?.let { runCatching { JSONObject(it) }.getOrNull() }
                        val isChallenge = obj?.optBoolean("challenge") == true
                        val isForum = obj?.optBoolean("forum") == true
                        val pageState = when {
                            isChallenge -> "challenge"
                            isForum -> "forum"
                            else -> "waiting"
                        }
                        if (isChallenge) {
                            sawChallenge = true
                            epochGate.onJsChallengeObserved(observedEpoch)
                        } else if (isForum && challengeWidgetBlocked) {
                            challengeWidgetBlocked = false
                        }
                        if (obj?.optBoolean("widgetVisible") == true) {
                            presentCard = true
                            turnstileWidgetObserved = true
                            if (challengeWidgetBlocked) challengeWidgetBlocked = false
                        }
                        reportPageState(pageState, view)
                        if (epochGate.canCompleteVerification(observedEpoch, isForumDocument = isForum, isChallengeDocument = isChallenge)) {
                            val nowMs = android.os.SystemClock.elapsedRealtime()
                            if (forumReadyEpoch != observedEpoch) {
                                forumReadyEpoch = observedEpoch
                                forumReadyAtMs = nowMs
                            }
                            val effectivePageFinished = AndroidVerificationEnginePolicy.isForumDomSettledForCompletion(
                                pageFinished = epochGate.isEpochFinished(observedEpoch),
                                forumObservedDurationMs = nowMs - forumReadyAtMs
                            )
                            val currentClearances = MainActivity.readCurrentClearanceValues()
                            val hasFreshRotatedCf = AndroidVerificationEnginePolicy.hasUsableClearance(
                                currentClearances,
                                excluding = preVerifyClearanceValues,
                                isChallenged = CfClearanceAuthority::isChallenged
                            )
                            val hasHealthyCf = if (!sawChallenge && effectivePageFinished) {
                                AndroidVerificationEnginePolicy.hasUsableClearance(
                                    currentClearances,
                                    excluding = emptySet(),
                                    isChallenged = CfClearanceAuthority::isChallenged
                                )
                            } else {
                                false
                            }
                            if (completed || dismissed || webViewRef !== view) {
                                return@LaunchedEffect
                            }
                            if (circuitBroken || noChallengePrompted) break
                            if (observedEpoch != epochGate.currentEpoch()) break
                            val recheckRead = effectivePageFinished && !sawChallenge && !hasHealthyCf &&
                                !challengeFallbackAttempted && pendingPage?.shouldRecheckRead(
                                    UserApiKeyAuthManager.sessionGeneration, forumUrl,
                                    NetworkPolicyEngine.currentEffectiveNetworkSignature(),
                                    writePending = NetworkPolicyEngine.hasUnresolvedForegroundWriteChallenge() ||
                                        NetworkPolicyEngine.backgroundChallengeTracker.hasUnresolvedWriteChallenges(),
                                    rateLimited = LinuxDoRepository.isRateLimitedNow() ||
                                        LinuxDoRepository.hasActiveServerRateLimitWait() ||
                                        NetworkPolicyEngine.cf429Classifier.isBackingOff() ||
                                        NetworkPolicyEngine.cf429Classifier.hasPendingRead()
                                ) == true
                            when (
                                AndroidVerificationEnginePolicy.evaluateForumDocumentCompletion(
                                    challengeObserved = sawChallenge,
                                    pageFinished = effectivePageFinished,
                                    hasHealthyClearance = hasHealthyCf,
                                    challengeFallbackAttempted = challengeFallbackAttempted,
                                    reloadedAfterChallenge = reloadedAfterChallenge,
                                    freshClearanceRotated = hasFreshRotatedCf,
                                    recheckReadAfterVpnChange = recheckRead,
                                    requireFreshClearance = sessionRequiresFreshClearance
                                )
                            ) {
                                AndroidVerificationEnginePolicy.ForumDocumentVerificationDecision.COMPLETE -> {
                                    if (settleAndFinishVerification(
                                            view,
                                            expectedEpoch = observedEpoch,
                                            freshClearanceObserved = hasFreshRotatedCf
                                        )
                                    ) {
                                        return@LaunchedEffect
                                    }
                                    break
                                }
                                AndroidVerificationEnginePolicy.ForumDocumentVerificationDecision.WAIT_FOR_PAGE_FINISH -> Unit
                                AndroidVerificationEnginePolicy.ForumDocumentVerificationDecision.ESCALATE_TO_CHALLENGE_ROUTE -> {
                                    challengeFallbackAttempted = true
                                    isLoading = true
                                    progress = 15
                                    // If only a proven-rejected cf_clearance exists, expire cf_clearance alone
                                    // (keeping __cf_bm, _cfuvid, _t, and WebStorage intact) so /challenge triggers a solve.
                                    MainActivity.sanitizeStaleClearanceCookiesBeforeVerify(purgeIfOnlyChallenged = true)
                                    LinDoDiagnosticLogger.info(
                                        DiagnosticCategory.NETWORK,
                                        "SiteVerify",
                                        "Forum page loaded without challenge or cf_clearance; escalating once to /challenge"
                                    )
                                    withContext(Dispatchers.Main.immediate) {
                                        if (webViewRef === view && !NativeWebViewReleaseGuard.isReleased(view)) {
                                            view.loadUrl(AndroidVerificationEnginePolicy.CHALLENGE_FALLBACK_URL)
                                        }
                                    }
                                    break
                                }
                                AndroidVerificationEnginePolicy.ForumDocumentVerificationDecision.ORIGIN_REACHED_WITHOUT_CHALLENGE -> {
                                    val apiProbe = probeOriginApiHealthInVerifyWebView(view, afterVpnChange = recheckRead)
                                    if (completed || dismissed || webViewRef !== view) return@LaunchedEffect
                                    if (circuitBroken || noChallengePrompted || observedEpoch != epochGate.currentEpoch() ||
                                        verifyAccount != UserApiKeyAuthManager.sessionGeneration || epochGate.isEpochChallenged(observedEpoch)) break
                                    if (recheckRead) {
                                        LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "SiteVerify",
                                            "Read recovery after VPN change (status=${apiProbe.status}, challenged=${apiProbe.challenged}, hasCsrf=${apiProbe.csrf.isNotBlank()})")
                                    }
                                    when (
                                        AndroidVerificationEnginePolicy.decideUnchallengedOriginProbeAction(
                                            probeStatus = apiProbe.status,
                                            probeChallenged = apiProbe.challenged,
                                            probeHasCsrf = apiProbe.csrf.isNotBlank(),
                                            challengeFallbackAttempted = challengeFallbackAttempted
                                        )
                                    ) {
                                        AndroidVerificationEnginePolicy.UnchallengedOriginProbeDecision.COMPLETE_AS_HEALTHY_API -> {
                                            LinuxDoRepository.updateCsrfToken(apiProbe.csrf)
                                            LinDoDiagnosticLogger.info(
                                                DiagnosticCategory.NETWORK,
                                                "SiteVerify",
                                                "Origin HTML unchallenged and /session/csrf.json healthy (status=${apiProbe.status}); completing verification recovery"
                                            )
                                            if (settleAndFinishVerification(view, expectedEpoch = observedEpoch)) {
                                                return@LaunchedEffect
                                            }
                                        }
                                        AndroidVerificationEnginePolicy.UnchallengedOriginProbeDecision.ESCALATE_TO_CHALLENGE_ROUTE -> {
                                            challengeFallbackAttempted = true
                                            isLoading = true
                                            progress = 15
                                            currentClearances.forEach { CfClearanceAuthority.noteChallenged(it) }
                                            MainActivity.sanitizeStaleClearanceCookiesBeforeVerify(purgeIfOnlyChallenged = true)
                                            LinDoDiagnosticLogger.info(
                                                DiagnosticCategory.NETWORK,
                                                "SiteVerify",
                                                "Origin HTML unchallenged but /session/csrf.json challenged (status=${apiProbe.status}); escalating once to /challenge"
                                            )
                                            withContext(Dispatchers.Main.immediate) {
                                                if (webViewRef === view && !NativeWebViewReleaseGuard.isReleased(view)) {
                                                    view.loadUrl(AndroidVerificationEnginePolicy.CHALLENGE_FALLBACK_URL)
                                                }
                                            }
                                        }
                                        AndroidVerificationEnginePolicy.UnchallengedOriginProbeDecision.ORIGIN_REACHED_WITHOUT_CHALLENGE -> {
                                            showNoChallengePrompt(view, currentUrl)
                                        }
                                    }
                                    break
                                }
                            }
                        } else {
                            forumReadyEpoch = -1L
                            if (epochGate.canFastTrackCommittedPostChallenge(observedEpoch, isChallengeDocument = isChallenge) &&
                                host.equals("linux.do", ignoreCase = true) &&
                                (sawChallenge || reloadedAfterChallenge)
                            ) {
                                val hasFreshRotatedCf = MainActivity.hasHealthyUnchallengedClearanceInWebView(
                                    excluding = preVerifyClearanceValues
                                )
                                if (completed || dismissed || webViewRef !== view) {
                                    return@LaunchedEffect
                                }
                                if (circuitBroken || noChallengePrompted) break
                                if (observedEpoch != epochGate.currentEpoch()) break
                                if (AndroidVerificationEnginePolicy.canFastTrackPostChallengeClearance(
                                        host = host,
                                        challengeObserved = sawChallenge,
                                        reloadedAfterChallenge = reloadedAfterChallenge,
                                        epochEligible = epochGate.canFastTrackCommittedPostChallenge(
                                            observedEpoch,
                                            isChallengeDocument = isChallenge
                                        ),
                                        freshClearanceRotated = hasFreshRotatedCf
                                    )
                                ) {
                                    if (settleAndFinishVerification(
                                            view,
                                            expectedEpoch = observedEpoch,
                                            freshClearanceObserved = true,
                                            fastTrackBeforeForumDom = true
                                        )
                                    ) {
                                        return@LaunchedEffect
                                    }
                                    break
                                }
                            }
                            if (!isChallenge &&
                                !isForum &&
                                epochGate.isEpochFinished(observedEpoch) &&
                                AndroidVerificationEnginePolicy.isChallengeFallbackUrl(currentUrl)
                            ) {
                                val hasHealthyCf = MainActivity.hasHealthyUnchallengedClearanceInWebView()
                                if (completed || dismissed || webViewRef !== view) {
                                    return@LaunchedEffect
                                }
                                if (circuitBroken || noChallengePrompted) break
                                if (observedEpoch != epochGate.currentEpoch()) break
                                when (
                                    AndroidVerificationEnginePolicy.evaluateChallengeRouteOriginResponse(
                                        url = currentUrl,
                                        statusCode = 200,
                                        challenged = false,
                                        challengeObserved = sawChallenge,
                                        hasHealthyClearance = hasHealthyCf
                                    )
                                ) {
                                    AndroidVerificationEnginePolicy.ChallengeRouteResponseDecision.COMPLETE -> {
                                        LinDoDiagnosticLogger.info(
                                            DiagnosticCategory.NETWORK,
                                            "SiteVerify",
                                            "Challenge route settled cleanly (status=200, challengeObserved=$sawChallenge, hasHealthyCf=$hasHealthyCf)"
                                        )
                                        if (settleAndFinishVerification(view, expectedEpoch = observedEpoch)) {
                                            return@LaunchedEffect
                                        }
                                        break
                                    }
                                    AndroidVerificationEnginePolicy.ChallengeRouteResponseDecision.ORIGIN_REACHED_WITHOUT_CHALLENGE -> {
                                        showNoChallengePrompt(view, currentUrl)
                                        break
                                    }
                                    AndroidVerificationEnginePolicy.ChallengeRouteResponseDecision.IGNORE -> Unit
                                }
                            }
                        }
                        // Never poll while a challenge page is active, EXCEPT keep polling at 500ms when:
                        // 1) the document is still streaming HTML markers (`isLoading`), OR
                        // 2) a forum DOM is already mounted while waiting for `onPageFinished` / 2.5s settle
                        //    fallback (`onProgressChanged(100)` may flip `isLoading=false` early!), OR
                        // 3) `evaluateJavascript` briefly timed out during Ember boot (up to 6 retries).
                        val waitingForDomSettle = isForum && !epochGate.isEpochFinished(observedEpoch)
                        val retryEvalTimeout = raw == null && consecutiveEvalTimeouts <= 6
                        if (isChallenge || (!isLoading && !waitingForDomSettle && !retryEvalTimeout) || host != "linux.do" || !epochGate.shouldEvaluateCommittedForum(observedEpoch)) {
                            break
                        }
                        val nextEvent = withTimeoutOrNull(500L) { probeEvents.receive() }
                        if (nextEvent != null) {
                            observedEpoch = nextEvent
                        }
                    }
                }
                return@LaunchedEffect
            }

            val loginProbe = asset("visible-login-session.js")
            var owner = JSONObject.quote(UUID.randomUUID().toString())
            fun probeScript(localOnly: Boolean) = "($loginProbe)($owner, $forumDocument, $localOnly, true)"
            // Navigation may expose a preloaded user before the next regular session poll.
            // Read that document immediately without advancing the network lookup schedule.
            var nextRegularCheck = 0L
            var handledRetry = loginRetry
            var identityReadySince = 0L
            while (!completed && !dismissed && webViewRef === view) {
                val result = CompletableDeferred<String?>()
                if (handledRetry != loginRetry) {
                    handledRetry = loginRetry
                    owner = JSONObject.quote(UUID.randomUUID().toString())
                    nextRegularCheck = 0L
                }
                val navigation = loginNavigation.get()
                val localOnly = android.os.SystemClock.elapsedRealtime() < nextRegularCheck
                withContext(Dispatchers.Main.immediate) {
                    if (webViewRef === view && !NativeWebViewReleaseGuard.isReleased(view)) {
                        view.evaluateJavascript(probeScript(localOnly)) { result.complete(it) }
                    }
                }
                val raw = withTimeoutOrNull(1_500L) { result.await() }
                if (dismissed || view !== webViewRef) return@LaunchedEffect
                if (navigation != loginNavigation.get() || handledRetry != loginRetry) {
                    identityReadySince = 0L
                    continue
                }
                val obj = decodeJsStringResult(raw)?.let { runCatching { JSONObject(it) }.getOrNull() }
                if (obj != null && (challengeWidgetBlocked || challengeLooping || challengeResponses > 0)) {
                    val observedState = obj.optCleanString("state")
                    if ((observedState == "login" && !obj.optBoolean("challengePage", true)) ||
                        observedState in setOf("settling", "ready", "guest")
                    ) {
                        challengeWidgetBlocked = false
                        challengeResponses = 0
                        firstChallengeAtMs = 0L
                        challengeLooping = false
                        sawChallenge = false
                    }
                }
                if (obj != null && (!localOnly || obj.optCleanString("state") == "ready")) {
                    val state = obj.optCleanString("state")
                    canRetryLookup = state in setOf("guest", "lookupChallenge", "denied") || (state == "error" && !obj.has("rateLimitAttempt"))
                    loginHint = when (state) {
                        "guest" -> "Trang chưa xác nhận tài khoản đăng nhập. Hoàn tất đăng nhập web rồi xác nhận lại."
                        "lookupChallenge" -> "Trang yêu cầu xác nhận thêm. Hãy làm theo hướng dẫn trên trang rồi xác nhận lại."
                        "denied" -> "Trang từ chối truy vấn trạng thái đăng nhập, có thể xác nhận lại."
                        "error" -> if (obj.has("rateLimitAttempt")) "Trang tạm giới hạn truy vấn trạng thái đăng nhập, hãy thử lại sau."
                            else "Chưa xác định được trạng thái đăng nhập. Bạn có thể kiểm tra lại."
                        else -> null
                    }
                    if (state == "ready") {
                        obj.optJSONObject("user")?.let(::completeWithUserObject)
                        if (!completed) {
                            val now = android.os.SystemClock.elapsedRealtime()
                            if (identityReadySince == 0L) identityReadySince = now
                            if (now - identityReadySince >= 3_000) {
                                loginHint = "Trang đã nhận diện tài khoản nhưng trình duyệt chưa lưu phiên đăng nhập. Có thể tiếp tục chờ ở trang này hoặc đóng lại rồi đăng nhập lại."
                            }
                        }
                    } else identityReadySince = 0L
                }
                if (completed || dismissed) break
                if (!localOnly) nextRegularCheck = android.os.SystemClock.elapsedRealtime() + 250L
                val remaining = nextRegularCheck - android.os.SystemClock.elapsedRealtime()
                if (remaining > 0 && withTimeoutOrNull(remaining) { probeEvents.receiveCatching().isClosed } == true) break
            }
        }
    }
    if (showFaqSheet) {
        do_.linux.lindo.ui.VerificationFaqSheetDialog(onDismiss = { showFaqSheet = false })
    }
}

private fun logModalSubresourceNetworkError(
    request: WebResourceRequest,
    error: WebResourceError?,
    verifying: Boolean,
    openedAtMs: Long,
    counter: java.util.concurrent.atomic.AtomicInteger
) {
    val reqHost = request.url?.host.orEmpty().lowercase()
    val relevant = reqHost.contains("cloudflare.com") ||
        reqHost.contains("hcaptcha.com") ||
        reqHost.contains("recaptcha.net") ||
        reqHost.endsWith("linux.do")
    if (!relevant) return
    val code = error?.errorCode ?: WebViewClient.ERROR_UNKNOWN
    if (code == WebViewClient.ERROR_UNSUPPORTED_SCHEME) return
    val count = counter.incrementAndGet()
    if (count > 12) return
    val normPath = LinDoDiagnosticLogger.normalizePathForTelemetry(request.url?.toString().orEmpty())
    val desc = runCatching { error?.description?.toString().orEmpty() }.getOrDefault("").take(80)
    val sinceOpenMs = (android.os.SystemClock.elapsedRealtime() - openedAtMs).coerceAtLeast(0L)
    LinDoDiagnosticLogger.warn(
        if (verifying) DiagnosticCategory.NETWORK else DiagnosticCategory.AUTH,
        if (verifying) "SiteVerify" else "WebLogin",
        "Subresource network error (host=$reqHost, path=$normPath, code=$code, desc=${desc.ifBlank { "none" }}, sinceOpenMs=$sinceOpenMs, proxyOverride=${do_.linux.lindo.ech.EchGatewayManager.proxyOverrideDiagnosticTag()})"
    )
}

/**
 * Safe replacement for Android `org.json.JSONObject.optString`: returns [fallback] instead of literal `"null"`
 * whenever [key] is absent or mapped to `JSONObject.NULL`.
 */
internal fun JSONObject.optCleanString(key: String, fallback: String = ""): String =
    if (!has(key) || isNull(key)) fallback else optString(key, fallback)

private fun decodeJsStringResult(raw: String?): String? {
    if (raw.isNullOrBlank() || raw == "null") return null
    return runCatching {
        val obj = JSONObject("{\"v\":$raw}")
        if (obj.isNull("v")) null else obj.optString("v")
    }.getOrNull()
}
