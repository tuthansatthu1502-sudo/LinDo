// @contract
// Owned state:    none (MainActivity extension functions / modal composable; state remains on MainActivity)
// Inputs/Events:  applyModalWebViewTheme, AndroidWebLoginModal, logModalSubresourceNetworkError
// Forbidden:      changing lock/mutex acquisition order or lifecycle callback sequence
// Log tag:        [login.modal]
// Targeted test:  scripts/fast-verify.sh --compose-only

package do_.linux.lindo.login
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.*

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceError
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import do_.linux.lindo.core.cf.AndroidVerificationEnginePolicy
import do_.linux.lindo.core.cf.CookieSentinel
import do_.linux.lindo.core.network.CfClearanceAuthority
import do_.linux.lindo.core.session.AuthenticatedUserProfile
import do_.linux.lindo.core.network.WebPagePurpose
import do_.linux.lindo.core.network.isCompactBrowseWebUrl
import do_.linux.lindo.core.network.webPagePurpose
import do_.linux.lindo.core.network.webPageToolbarLabel
import do_.linux.lindo.core.network.NetworkRecoveryPolicy
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import do_.linux.lindo.core.network.resolveAndroidWebViewUserAgentForHost
import do_.linux.lindo.core.site.LinuxDoSiteRules
import do_.linux.lindo.ui.navigation.BackNavigationBridge
import do_.linux.lindo.ui.theme.LocalPalette
import do_.linux.lindo.ui.VerificationModalScaffold
import do_.linux.lindo.ui.WebModalInlineBanner
import do_.linux.lindo.ui.verificationModalSurfaceColor
import do_.linux.lindo.core.connect.UserPresenceService
import do_.linux.lindo.core.copy.LinDoCommonCopy
import do_.linux.lindo.core.copy.LinDoNetworkCopy
import do_.linux.lindo.core.diagnostics.DiagnosticCategory
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlinx.coroutines.cancel


internal fun applyModalWebViewTheme(view: WebView, backgroundArgb: Int, isDark: Boolean) {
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

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun AndroidWebLoginModal(
    initialUrl: String,
    onDismiss: (WebView?) -> Unit,
    onLoginSuccess: (WebView?) -> Unit,
    onLaunchFileChooser: ((ValueCallback<Array<Uri>>?, WebChromeClient.FileChooserParams?) -> Boolean)? = null,
    downloadClient: () -> okhttp3.OkHttpClient = { attachmentClient(MainActivity.currentWebViewCookieManager()::getCookie) }
) {
    val purpose = remember(initialUrl) { webPagePurpose(initialUrl) }
    val login = purpose == WebPagePurpose.LOGIN
    val compactSheet = remember(initialUrl) { isCompactBrowseWebUrl(initialUrl) }
    val startUrl = initialUrl
    val context = LocalContext.current
    val palette = LocalPalette.current
    val surfaceColorArgb = verificationModalSurfaceColor(palette, false).toArgb()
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
    var challengeResponses by remember(initialUrl) { androidx.compose.runtime.mutableIntStateOf(0) }
    var firstChallengeAtMs by remember(initialUrl) { androidx.compose.runtime.mutableLongStateOf(0L) }
    var challengeLooping by remember(initialUrl) { mutableStateOf(false) }
    var sawChallenge by remember(initialUrl) { mutableStateOf(false) }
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
    var transitionMaskMessage by remember(initialUrl) { mutableStateOf<String?>(null) }
    val alreadyPivotedToChallenge = remember(initialUrl) { java.util.concurrent.atomic.AtomicBoolean(false) }
    val returningFromChallenge = remember(initialUrl) { java.util.concurrent.atomic.AtomicBoolean(false) }
    val criticalWidgetSubresFailCount = remember(initialUrl) { java.util.concurrent.atomic.AtomicInteger(0) }
    var downloadListener by remember(initialUrl) { mutableStateOf<android.webkit.DownloadListener?>(null) }

    val probeEvents = remember(initialUrl) { Channel<Long>(Channel.CONFLATED) }
    val modalScope = androidx.compose.runtime.rememberCoroutineScope()
    val lastLoadedKeyRef = remember(initialUrl) { java.util.concurrent.atomic.AtomicReference<Int?>(null) }
    val openedAtMs = remember(initialUrl) { android.os.SystemClock.elapsedRealtime() }
    val modalSubresourceNetErrCount = remember(initialUrl) { java.util.concurrent.atomic.AtomicInteger(0) }
    val modalSubresourceHttpErrCount = remember(initialUrl) { java.util.concurrent.atomic.AtomicInteger(0) }
    val onClose by androidx.compose.runtime.rememberUpdatedState(onDismiss)
    val onSuccess by androidx.compose.runtime.rememberUpdatedState(onLoginSuccess)

    fun dismissNow() {
        if (completed || dismissed) return
        dismissed = true
        onClose(webViewRef)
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
        MainActivity.postOnCookieIo { runCatching { cookieManager.flush() } }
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

    fun triggerReload(forceStartUrl: Boolean = false) {
        val hadChallengeOrLoop = sawChallenge || challengeLooping || alreadyPivotedToChallenge.get()
        challengeResponses = 0
        firstChallengeAtMs = 0L
        challengeLooping = false
        sawChallenge = false
        challengeWidgetBlocked = false
        transitionMaskMessage = null
        alreadyPivotedToChallenge.set(false)
        returningFromChallenge.set(false)
        criticalWidgetSubresFailCount.set(0)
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
        if (login && hadChallengeOrLoop) {
            modalScope.launch {
                runCatching {
                    MainActivity.sanitizeStaleClearanceCookiesBeforeVerify(forcePurgeAll = true)
                }
                withContext(Dispatchers.Main.immediate) {
                    if (webViewRef === live && !completed && !dismissed && !NativeWebViewReleaseGuard.isReleased(live)) {
                        currentUrl = startUrl
                        runCatching { live.loadUrl(startUrl) }
                    }
                }
            }
            return
        }
        val reloaded = runCatching {
            val activeUrl = live.url?.trim().orEmpty()
            val onChallengeHost = runCatching {
                Uri.parse(activeUrl).host.orEmpty().contains("cloudflare.com", ignoreCase = true)
            }.getOrDefault(false)
            val onChallengeRoute = activeUrl.startsWith("https://linux.do/challenge", ignoreCase = true)
            if (forceStartUrl || activeUrl.isBlank() || activeUrl.equals("about:blank", ignoreCase = true) || onChallengeHost || onChallengeRoute) {
                currentUrl = startUrl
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

    fun completeTier2ChallengeAndReturnToStartUrl(v: WebView) {
        if (!returningFromChallenge.compareAndSet(false, true)) return
        transitionMaskMessage = platformCopy("正在确认验证结果…", "Không thể khởi tạo trình duyệt tích hợp. Nhấn góc trên bên phải để mở bằng trình duyệt mặc định hoặc tải lại.")
        sawChallenge = false
        challengeResponses = 0
        firstChallengeAtMs = 0L
        challengeLooping = false
        challengeWidgetBlocked = false
        criticalWidgetSubresFailCount.set(0)
        runCatching { v.stopLoading() }
        modalScope.launch {
            val freshCf = MainActivity.runOnCookieIo {
                val cm = MainActivity.currentWebViewCookieManager()
                var found: String? = null
                for (attempt in 0 until 10) {
                    runCatching { cm.flush() }
                    val raw = runCatching { cm.getCookie("https://linux.do").orEmpty() }.getOrDefault("")
                    val cf = getAllCookieValues(raw, "cf_clearance").lastOrNull()?.takeIf { it.isNotBlank() }
                    if (cf != null && !CfClearanceAuthority.isChallenged(cf)) {
                        val nowMs = System.currentTimeMillis()
                        CfClearanceAuthority.noteVerifyRotated(value = cf, nowMs = nowMs, issueUpdatedAtMs = nowMs)
                        CookieSentinel.syncFromAuthoritativeBrowserCookieString(
                            raw,
                            verified = true,
                            allowAuthCookies = UserApiKeyAuthManager.isAuthorized(),
                            verifiedIssueAtMs = nowMs
                        )
                        found = cf
                        break
                    }
                    if (attempt < 9) delay(120L)
                }
                found
            }
            LinDoDiagnosticLogger.info(
                DiagnosticCategory.AUTH,
                "WebLogin",
                "Tier-2 /challenge completed (cfTag=${LinDoDiagnosticLogger.secretTag("cf", freshCf)}); returning to login/OTP page"
            )
            withContext(Dispatchers.Main.immediate) {
                if (webViewRef === v && !completed && !dismissed && !NativeWebViewReleaseGuard.isReleased(v)) {
                    currentUrl = startUrl
                    v.loadUrl(startUrl)
                }
            }
        }
    }

    fun handleModalBack() {
        val live = webViewRef?.takeUnless(NativeWebViewReleaseGuard::isReleased)
        val navigatedBack = if (live != null) {
            runCatching {
                val activeUrl = live.url?.takeIf { it.isNotBlank() } ?: currentUrl
                if (AndroidVerificationEnginePolicy.shouldNavigateBackInsideModal(
                        login = login,
                        canGoBack = live.canGoBack(),
                        currentUrl = activeUrl
                    )
                ) {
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
            dismissNow()
        }
    }

    BackHandler(onBack = ::handleModalBack)
    do_.linux.lindo.ui.navigation.BackNavigationBridge.Handler(onBack = ::handleModalBack)

    DisposableEffect(initialUrl) {
        if (login) {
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
            if (login) {
                NetworkRecoveryPolicy.endAndroidLogin(loginOwner)
                LinDoDiagnosticLogger.info(
                    DiagnosticCategory.AUTH,
                    "WebLogin",
                    "Visible login page closed (visibleMs=${android.os.SystemClock.elapsedRealtime() - openedAtMs}, authenticated=$completed, closeRequested=$dismissed, host=$host, subresNetErr=${modalSubresourceNetErrCount.get()}, subresHttpErr=${modalSubresourceHttpErrCount.get()}, proxyOverride=${do_.linux.lindo.ech.EchGatewayManager.proxyOverrideDiagnosticTag()}, viewportPx=${webViewRef?.width ?: 0}x${webViewRef?.height ?: 0}, imeVisible=$imeVisibleLatest)"
                )
            }
        }
    }

    LaunchedEffect(login, challengeResponses, firstChallengeAtMs) {
        if (!login ||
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

    webViewRef?.let { view ->
        LaunchedEffect(view, initialUrl, webViewRecreationKey) {
            BrowserEnvironmentReset.awaitStartupCookies()
            if (login) {
                runCatching {
                    MainActivity.sanitizeStaleClearanceCookiesBeforeVerify(purgeIfOnlyChallenged = true)
                }
            }
            if (completed || dismissed || NativeWebViewReleaseGuard.isReleased(view)) return@LaunchedEffect
            val loadKey = System.identityHashCode(view)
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
                pageError = platformCopy("页面加载失败，请点击重新加载，或点击右上角在系统浏览器中打开。", "Trang không tải được, vui lòng nhấp để tải lại hoặc nhấp vào góc trên bên phải để mở trang trong trình duyệt hệ thống.")
                LinDoDiagnosticLogger.warn(DiagnosticCategory.SYSTEM, "WebModal", "Modal browse loadUrl failed: ${err.javaClass.simpleName}")
            }
        }
    }

    var showFaqSheet by remember(initialUrl) { mutableStateOf(false) }
    val toolbarTitle = webPageToolbarLabel(initialUrl, currentUrl.ifBlank { startUrl }, pageTitle)
    val echSnap = do_.linux.lindo.core.network.EchRoutingPolicy.snapshot
    val hasSystemTunnel = echSnap.vpnActive || echSnap.upstreamFakeIpDetected
    val proxyOrVpnPresent = hasSystemTunnel || do_.linux.lindo.ech.EchGatewayManager.isSystemHttpProxySet()
    fun switchNetworkModeAndReload(targetMode: do_.linux.lindo.core.network.EchRoutingMode) {
        modalScope.launch {
            do_.linux.lindo.core.network.EchRoutingPolicy.selectMode(targetMode)
            do_.linux.lindo.ech.EchGatewayManager.awaitReconcileAndProxyReady(timeoutMs = 2_500L)
            sawChallenge = false
            challengeResponses = 0
            firstChallengeAtMs = 0L
            challengeLooping = false
            challengeWidgetBlocked = false
            transitionMaskMessage = null
            alreadyPivotedToChallenge.set(false)
            returningFromChallenge.set(false)
            criticalWidgetSubresFailCount.set(0)
            triggerReload(forceStartUrl = login)
        }
    }
    val effectiveErrorPrimaryLabel = if (pageError == LinDoNetworkCopy.CONNECTION_FAILED.text) {
        LinDoCommonCopy.RETRY.text
    } else {
        platformCopy("重新加载", "Tải lại")
    }

    VerificationModalScaffold(
        purpose = purpose,
        host = host,
        toolbarTitle = toolbarTitle,
        progress = progress,
        isLoading = isLoading,
        expanded = false,
        compactSheet = compactSheet,
        canGoBack = !login && canGoBack,
        onGoBack = if (!login) ({
            webViewRef?.takeUnless(NativeWebViewReleaseGuard::isReleased)?.let { live ->
                runCatching { live.goBack() }
            }
        }) else null,
        onOpenExternal = if (!login) ({
            val target = currentUrl.ifBlank { startUrl }
            UserApiKeyAuthManager.openExternalUrlLauncher?.invoke(target)
        }) else null,
        expandPending = null,
        onOpenFaq = if (login) ({ showFaqSheet = true }) else null,
        errorMessage = pageError,
        errorPrimaryLabel = effectiveErrorPrimaryLabel,
        onErrorPrimaryAction = null,
        errorSecondaryLabel = null,
        onErrorSecondaryAction = null,
        reloadEnabled = true,
        onReload = ::triggerReload,
        onDismiss = ::dismissNow,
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
                        text = platformCopy("收起键盘", "Ẩn bàn phím"),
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
                    androidx.compose.material3.Text(if (fitLoginPage) platformCopy("还原大小", "khôi phục kích thước") else platformCopy("适应屏幕", "Thích ứng với màn hình"),
                        fontSize = 12.5.sp, color = palette.activeChipText, maxLines = 1)
                }
            }
        } else null,
        headerExtraContent = {
            val isVerificationOrLogin = login || purpose == WebPagePurpose.VERIFICATION
            val showWidgetBlocked = isVerificationOrLogin && challengeWidgetBlocked
            val showChallengeLoop = isVerificationOrLogin && challengeLooping
            val curEchMode = do_.linux.lindo.core.network.EchRoutingPolicy.mode
            val coreRescue = if ((showWidgetBlocked || showChallengeLoop) && pageError == null) {
                do_.linux.lindo.core.network.decideRescueBannerFromCore(
                    reason = if (showChallengeLoop && !showWidgetBlocked) "challenge_loop" else "widget_blocked",
                    echSupported = echSnap.supported,
                    echActive = echSnap.active,
                    echMode = curEchMode,
                    vpnYielded = echSnap.vpnLockdownYielded,
                    proxyOrVpnActive = proxyOrVpnPresent
                )
            } else null
            val reverseTargetMode: do_.linux.lindo.core.network.EchRoutingMode? =
                coreRescue?.recommendedMode?.takeIf { !coreRescue.canForceDirect && it != do_.linux.lindo.core.network.EchRoutingMode.FORCE_DIRECT }
            val widgetBlockedHint = if ((showWidgetBlocked || showChallengeLoop) && pageError == null) {
                if (reverseTargetMode != null) {
                    if (reverseTargetMode == do_.linux.lindo.core.network.EchRoutingMode.SMART_AUTO) {
                        if (showChallengeLoop) platformCopy("直连验证反复跳转，可一键切换代理优先重试", "Xác minh kết nối trực tiếp nhảy liên tục và bạn có thể chuyển đổi nhân viên chỉ bằng một cú nhấp chuột để thử lại trước.")
                        else platformCopy("直连验证码受阻，可一键切换代理优先重试", "Nếu mã xác minh kết nối trực tiếp bị chặn, bạn có thể chuyển proxy bằng một cú nhấp chuột và thử lại trước.")
                    } else {
                        if (showChallengeLoop) platformCopy("直连验证反复跳转，可一键切换跟随系统网络重试", "Xác minh kết nối trực tiếp nhảy liên tục và bạn có thể chuyển đổi bằng một cú nhấp chuột để theo dõi mạng hệ thống và thử lại.")
                        else platformCopy("直连验证码受阻，可一键切换跟随系统网络重试", "Nếu mã xác minh kết nối trực tiếp bị chặn, bạn có thể chuyển sang theo dõi mạng hệ thống và thử lại bằng một cú nhấp chuột.")
                    }
                } else if (showWidgetBlocked) {
                    AndroidVerificationEnginePolicy.describeChallengeWidgetSubresourceBlocked(
                        vpnOrProxyActive = proxyOrVpnPresent,
                        canForceDirectEch = false,
                        vpnLockdownYielded = echSnap.vpnLockdownYielded
                    )
                } else {
                    AndroidVerificationEnginePolicy.describeChallengeLooping(
                        canSwitchForceDirect = false,
                        vpnLockdownYielded = echSnap.vpnLockdownYielded
                    )
                }
            } else null
            (widgetBlockedHint ?: loginHint)?.let { hint ->
                val useReverseMode = widgetBlockedHint != null && reverseTargetMode != null
                val useReload = widgetBlockedHint != null && !useReverseMode
                val bannerAction: (() -> Unit)? = when {
                    useReverseMode && reverseTargetMode != null -> ({ switchNetworkModeAndReload(reverseTargetMode) })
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
                        useReverseMode && reverseTargetMode == do_.linux.lindo.core.network.EchRoutingMode.SMART_AUTO -> platformCopy("切换代理优先", "Chuyển mức độ ưu tiên của proxy")
                        useReverseMode -> platformCopy("跟随系统网络", "Theo mạng hệ thống")
                        useReload -> platformCopy("重新加载", "Tải lại")
                        canRetryLookup -> platformCopy("重新确认登录", "Xác nhận lại đăng nhập")
                        else -> null
                    },
                    onAction = bannerAction
                )
            }
            if (!login) {
                val listener = SiteAttachmentDownloadControl(downloadClient) {
                    // A direct attachment navigation leaves no document behind the save controls.
                    val currentItem = runCatching {
                        webViewRef?.takeUnless(NativeWebViewReleaseGuard::isReleased)?.copyBackForwardList()?.currentItem
                    }.getOrNull()
                    if (currentItem == null) dismissNow()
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
            Box(modifier = Modifier.fillMaxSize()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewContext ->
                    val hostContainer = ModalWebViewHostContainer(viewContext)
                    runCatching { hostContainer.setBackgroundColor(surfaceColorArgb) }
                    val createOutcome = createSafeWebView(context = viewContext, tag = "WebModal")
                    val view = createOutcome.value
                    if (view == null) {
                        isLoading = false
                        progress = 100
                        pageError = platformCopy("内置浏览器组件初始化异常，请点击右上角在默认浏览器中打开，或点击重新加载。", "Không tải được trang. Kiểm tra mạng và tải lại hoặc nhấn góc trên bên phải để mở bằng trình duyệt mặc định.")
                    } else {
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
                        val nativeModalUa = runCatching { view.settings.userAgentString.orEmpty().trim() }.getOrDefault("")
                        runCatching {
                            view.settings.apply {
                                val initialHost = runCatching { Uri.parse(initialUrl).host }.getOrNull()
                                val desiredUa = resolveAndroidWebViewUserAgentForHost(nativeModalUa, initialHost)
                                if (desiredUa.isNotBlank() && userAgentString != desiredUa) {
                                    userAgentString = desiredUa
                                }
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                @Suppress("DEPRECATION")
                                runCatching { databaseEnabled = true }
                                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                javaScriptCanOpenWindowsAutomatically = true
                                setSupportMultipleWindows(!login && purpose == WebPagePurpose.BROWSE)
                                allowFileAccess = false
                                allowContentAccess = false
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                MainActivity.applyRequestedWithHeaderPolicy(this)
                                // Enable pinch-to-zoom without legacy zoom buttons on login/general web
                                // modals so oversized third-party verification/OAuth dialogs remain reachable.
                                setSupportZoom(true)
                                builtInZoomControls = true
                                displayZoomControls = false
                                if (login || purpose == WebPagePurpose.VERIFICATION) {
                                    textZoom = 100
                                }
                            }
                        }
                        runCatching {
                            val cm = MainActivity.currentWebViewCookieManager()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(view, true)
                        }
                        // Never enable Chromium algorithmic darkening on login/verification modals
                        // where Cloudflare Turnstile renders (prevents white-dot/square SVG corruption).
                        val darkeningEnabled = isDark && !login && purpose != WebPagePurpose.VERIFICATION
                        applyModalWebViewTheme(view, surfaceColorArgb, darkeningEnabled)
                        val modalConsoleErrorCount = java.util.concurrent.atomic.AtomicInteger(0)
                        val seenModalConsoleErrors = java.util.Collections.synchronizedSet(HashSet<String>())
                        downloadListener?.let { listener -> runCatching { view.setDownloadListener(listener) } }
                        view.webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(v: WebView?, newProgress: Int) {
                                if (webViewRef === v) {
                                    progress = newProgress.coerceIn(0, 100)
                                    if (newProgress >= 100) isLoading = false
                                }
                            }

                            override fun onReceivedTitle(v: WebView?, title: String?) {
                                if (webViewRef === v) {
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
                                    if (login && !completed && !dismissed &&
                                        AndroidVerificationEnginePolicy.isChallengeFramePageLoopingConsoleMessage(rawMsg)
                                    ) {
                                        challengeWidgetBlocked = true
                                    }
                                    val safeMsg = LinDoDiagnosticLogger.redactSecrets(
                                        rawMsg.replace('\n', ' ').replace('\r', ' ')
                                    ).take(200)
                                    val dedupeKey = "$srcHost:${consoleMessage.lineNumber()}:$safeMsg"
                                    if (!LinDoDiagnosticLogger.isNoisyWebViewConsoleError(srcHost, safeMsg) &&
                                        seenModalConsoleErrors.add(dedupeKey) &&
                                        modalConsoleErrorCount.incrementAndGet() <= 12
                                    ) {
                                        LinDoDiagnosticLogger.warn(
                                            DiagnosticCategory.AUTH,
                                            "WebLoginConsole",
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
                            ): Boolean = if (!login && purpose == WebPagePurpose.BROWSE) {
                                handleBrowseModalPopupWindow(view, resultMsg)
                            } else {
                                false
                            }
                        }
                        view.webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean {
                                val allowed = runCatching {
                                    AndroidVerificationEnginePolicy.shouldAllowModalNavigation(
                                        isForMainFrame = request?.isForMainFrame == true,
                                        scheme = request?.url?.scheme,
                                        fullUrl = request?.url?.toString(),
                                        allowHttp = !login && purpose == WebPagePurpose.BROWSE
                                    )
                                }.getOrDefault(false)
                                if (allowed && request?.isForMainFrame == true && v != null && nativeModalUa.isNotBlank()) {
                                    val desiredUa = resolveAndroidWebViewUserAgentForHost(nativeModalUa, request.url?.host)
                                    if (desiredUa.isNotBlank() && v.settings.userAgentString != desiredUa) {
                                        runCatching { v.settings.userAgentString = desiredUa }
                                    }
                                }
                                return !allowed
                            }

                            override fun onPageStarted(v: WebView?, url: String?, icon: Bitmap?) {
                                if (v != null && webViewRef !== v) return
                                val target = url.orEmpty()
                                currentUrl = target
                                host = runCatching { Uri.parse(target).host.orEmpty() }.getOrDefault(host)
                                if (v != null && nativeModalUa.isNotBlank()) {
                                    val desiredUa = resolveAndroidWebViewUserAgentForHost(nativeModalUa, host)
                                    if (desiredUa.isNotBlank() && v.settings.userAgentString != desiredUa) {
                                        runCatching { v.settings.userAgentString = desiredUa }
                                    }
                                }
                                canGoBack = runCatching { v?.canGoBack() == true }.getOrDefault(false)
                                isLoading = true
                                progress = progress.coerceAtLeast(10)
                                pageError = if (pendingGatewayFailure.getAndSet(null) == target.substringBefore('#')) {
                                    LinDoNetworkCopy.CONNECTION_FAILED.text
                                } else null
                                if (login) {
                                    // Never reset HTTP error / challenge observations inside `onPageStarted`:
                                    // on Android SDK 37 (Chromium WebView 159+), `onReceivedHttpError` fires
                                    // ~7-110ms BEFORE `onPageStarted` for the same main-frame navigation.
                                    loginNavigation.incrementAndGet()
                                    dismissSoftKeyboard(v)
                                    LinDoDiagnosticLogger.info(
                                        DiagnosticCategory.AUTH,
                                        "WebLogin",
                                        "Login navigation started (host=$host, viewportPx=${v?.width ?: 0}x${v?.height ?: 0}, imeVisible=$imeVisibleLatest)"
                                    )
                                }
                            }

                            override fun onPageFinished(v: WebView, url: String) {
                                if (webViewRef !== v) return
                                if (pendingGatewayFailure.get() == url.substringBefore('#')) pendingGatewayFailure.set(null)
                                currentUrl = url
                                host = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault(host)
                                canGoBack = runCatching { v.canGoBack() }.getOrDefault(false)
                                val finishedTitle = runCatching { v.title?.trim().orEmpty() }.getOrDefault("")
                                if (finishedTitle.isNotBlank() && !finishedTitle.equals("about:blank", ignoreCase = true)) {
                                    pageTitle = finishedTitle
                                }
                                isLoading = false
                                progress = 100
                                if (login) {
                                    val onChallengeDoc = url.startsWith("https://linux.do/challenge", ignoreCase = true)
                                    val pageMs = android.os.SystemClock.elapsedRealtime() - openedAtMs
                                    loginPageReadyMs.compareAndSet(-1L, pageMs)
                                    if (onChallengeDoc) {
                                        if (alreadyPivotedToChallenge.get() && !returningFromChallenge.get()) {
                                            transitionMaskMessage = null
                                            // Primary completion is `onReceivedHttpError(404, !challenged)` on `/challenge`.
                                            // Only complete from `onPageFinished` if the settled DOM explicitly proves
                                            // Discourse origin markers with zero Cloudflare challenge elements (e.g. if
                                            // `/challenge` ever served HTTP 200), preventing SDK 37 pre-start 403 races.
                                            runCatching {
                                                v.evaluateJavascript(
                                                    "(function(){try{var d=document;if(!d||d.readyState==='loading')return 'loading';" +
                                                        "if(d.getElementById('challenge-form')||d.querySelector('[id^=\"cf-chl-widget-\"],script[src*=\"/cdn-cgi/challenge-platform/\"],iframe[src*=\"challenges.cloudflare.com\"]'))return 'cf';" +
                                                        "return (d.getElementById('data-preloaded')||d.getElementById('d-splash')||d.querySelector('.page-not-found'))?'origin':'other';" +
                                                        "}catch(_){return 'err';}})()"
                                                ) { rawDomState ->
                                                    if (webViewRef === v && !completed && !dismissed &&
                                                        AndroidVerificationEnginePolicy.shouldCompleteTier2ChallengeOnSettledDom(
                                                            alreadyPivotedToChallenge = alreadyPivotedToChallenge.get(),
                                                            returningFromChallenge = returningFromChallenge.get(),
                                                            settledDomKind = decodeJsStringResult(rawDomState)
                                                        )
                                                    ) {
                                                        completeTier2ChallengeAndReturnToStartUrl(v)
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        if (returningFromChallenge.compareAndSet(true, false)) {
                                            transitionMaskMessage = null
                                            runCatching { v.clearHistory() }
                                            canGoBack = false
                                        } else if (transitionMaskMessage != null) {
                                            transitionMaskMessage = null
                                        }
                                        if (host == "linux.do") {
                                            if (!sawChallenge) {
                                                loginFrameLayout?.let { script -> runCatching { v.evaluateJavascript(script, null) } }
                                            }
                                            probeEvents.trySend(pageMs)
                                        }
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
                                        if (login && host == "linux.do" && !url.startsWith("https://linux.do/challenge", ignoreCase = true)) {
                                            probeEvents.trySend(0L)
                                        }
                                    }
                                }
                            }

                            override fun onReceivedHttpError(
                                v: WebView,
                                request: WebResourceRequest,
                                response: android.webkit.WebResourceResponse
                            ) {
                                val challenged = (response.statusCode in setOf(403, 429, 503)) &&
                                    response.responseHeaders.orEmpty().any { (name, value) ->
                                        name.equals("cf-mitigated", true) && value.trim().equals("challenge", true)
                                    }
                                if (webViewRef === v && response.statusCode >= 400 && login) {
                                    val reqHost = request.url.host.orEmpty().lowercase()
                                    val isRelevantHost = request.isForMainFrame ||
                                        reqHost.contains("cloudflare.com") ||
                                        reqHost.contains("hcaptcha.com") ||
                                        reqHost.contains("recaptcha.net") ||
                                        reqHost.contains("google.com") ||
                                        reqHost.contains("github.com") ||
                                        reqHost.endsWith("linux.do")
                                    if (isRelevantHost &&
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
                                                DiagnosticCategory.AUTH,
                                                "WebLogin",
                                                "Modal HTTP ${response.statusCode} (main=${request.isForMainFrame}, path=$normPath, ray=${ray ?: "none"}) " +
                                                    LinDoDiagnosticLogger.modalHttpEvidence(response.responseHeaders.orEmpty())
                                            )
                                        }
                                    }
                                }
                                if (webViewRef === v && login && !completed && !dismissed) {
                                    val pivotAction = AndroidVerificationEnginePolicy.decideLoginChallengePivot(
                                        currentUrl = currentUrl.ifBlank { startUrl },
                                        requestUrl = request.url.toString(),
                                        isMainFrame = request.isForMainFrame,
                                        statusCode = response.statusCode,
                                        isCfChallenge = challenged,
                                        alreadyPivotedToChallenge = alreadyPivotedToChallenge.get()
                                    )
                                    if (pivotAction == "pivot_to_tier2_challenge" &&
                                        alreadyPivotedToChallenge.compareAndSet(false, true)
                                    ) {
                                        returningFromChallenge.set(false)
                                        transitionMaskMessage = platformCopy("正在准备安全确认…", "Xác minh chuyển hướng liên tục. Hãy cố định một nút proxy, tắt tự động đổi IP rồi thử lại.")
                                        challengeResponses = 0
                                        firstChallengeAtMs = 0L
                                        challengeLooping = false
                                        runCatching { v.stopLoading() }
                                        LinDoDiagnosticLogger.info(
                                            DiagnosticCategory.AUTH,
                                            "WebLogin",
                                            "Pivoting challenged login/OTP flow to /challenge for Tier-2 clearance"
                                        )
                                        modalScope.launch {
                                            runCatching {
                                                MainActivity.sanitizeStaleClearanceCookiesBeforeVerify(forcePurgeAll = true)
                                            }
                                            withContext(Dispatchers.Main.immediate) {
                                                if (webViewRef === v && !completed && !dismissed && !NativeWebViewReleaseGuard.isReleased(v)) {
                                                    currentUrl = "https://linux.do/challenge"
                                                    v.loadUrl("https://linux.do/challenge")
                                                }
                                            }
                                        }
                                        return
                                    }
                                    if (pivotAction == "return_from_tier2_challenge_to_login") {
                                        completeTier2ChallengeAndReturnToStartUrl(v)
                                        return
                                    }
                                }
                                if (webViewRef !== v || !request.isForMainFrame || completed || dismissed) return
                                if (!challenged && request.method == "GET" &&
                                    response.statusCode in 502..504 &&
                                    response.mimeType?.substringBefore(';')?.trim().equals("text/plain", true)
                                ) {
                                    returningFromChallenge.set(false)
                                    transitionMaskMessage = null
                                    pendingGatewayFailure.set(request.url.toString().substringBefore('#'))
                                    pageError = LinDoNetworkCopy.CONNECTION_FAILED.text
                                    isLoading = false
                                    progress = 100
                                    LinDoDiagnosticLogger.warn(DiagnosticCategory.NETWORK, "WebGateway",
                                        "Main document unavailable (status=${response.statusCode}, login=$login)")
                                }
                                if (login &&
                                    request.url.scheme == "https" &&
                                    request.url.host.equals("linux.do", ignoreCase = true) &&
                                    challenged &&
                                    (response.statusCode == 403 || response.statusCode == 429)
                                ) {
                                    transitionMaskMessage = null
                                    sawChallenge = true
                                    if (firstChallengeAtMs == 0L) {
                                        firstChallengeAtMs = android.os.SystemClock.elapsedRealtime()
                                    }
                                    challengeResponses++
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
                                    if (login && !completed && !dismissed) {
                                        logModalSubresourceNetworkError(
                                            request = request,
                                            error = error,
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
                                            if (criticalWidgetSubresFailCount.incrementAndGet() >= 2) {
                                                challengeWidgetBlocked = true
                                            }
                                        }
                                    }
                                    return
                                }
                                if (completed || dismissed) return
                                val failedUrl = request.url?.toString().orEmpty()
                                if (failedUrl.startsWith("chrome://", ignoreCase = true)) return
                                val code = error?.errorCode ?: ERROR_UNKNOWN
                                if (code == ERROR_UNSUPPORTED_SCHEME) return
                                returningFromChallenge.set(false)
                                transitionMaskMessage = null
                                isLoading = false
                                progress = 100
                                pageError = if (code == ERROR_HOST_LOOKUP || code == ERROR_CONNECT || code == ERROR_TIMEOUT) {
                                    LinDoNetworkCopy.CONNECTION_FAILED.text
                                } else {
                                    platformCopy("页面加载失败，请检查网络后重新加载，或点击右上角在默认浏览器中打开。", "@{0} · Lv.{1} · Phiên đăng nhập hoạt động bình thường")
                                }
                                LinDoDiagnosticLogger.warn(
                                    DiagnosticCategory.NETWORK,
                                    "WebModal",
                                    "Visible page network error (code=$code, login=$login, host=${request.url?.host.orEmpty()})"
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
                                        DiagnosticCategory.AUTH,
                                        "WebLogin",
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
                                    "WebModal",
                                    "Modal WebView renderer process gone (didCrash=${detail.didCrash()}, priority=$prio, compactSheet=$compactSheet, host=$host)"
                                )
                                jsDialogPresenter.dismissActive()
                                hostContainer.detachAndClearWebView(v)
                                MainActivity.clearActiveModalWebView(v)
                                if (webViewRef === v) {
                                    webViewRef = null
                                    isLoading = false
                                    progress = 100
                                    pageError = platformCopy("页面渲染异常中断，请点击重新加载，或点击右上角在系统浏览器中打开。", "Việc hiển thị trang bị gián đoạn bất thường, vui lòng nhấp vào để tải lại hoặc nhấp vào góc trên bên phải để mở nó trong trình duyệt hệ thống.")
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
                            darkeningEnabled = isDark,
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
                        darkeningEnabled = isDark && !login && purpose != WebPagePurpose.VERIFICATION,
                        downloadListener = downloadListener,
                        applyTheme = ::applyModalWebViewTheme
                    )
                }
            )
            transitionMaskMessage?.let { maskMsg ->
                LoginChallengeTransitionMask(message = maskMsg)
            }
            }
        }
    }

    webViewRef?.let { view ->
        LaunchedEffect(view, initialUrl, webViewRecreationKey) {
            if (!login) return@LaunchedEffect
            fun asset(name: String) = view.context.assets.open(name).bufferedReader().use { it.readText() }
            val forumDocument = asset("visible-forum-page.js")
            val loginProbe = asset("visible-login-session.js")
            var owner = JSONObject.quote(UUID.randomUUID().toString())
            fun probeScript(localOnly: Boolean) = "($loginProbe)($owner, $forumDocument, $localOnly, true)"
            var nextRegularCheck = 0L
            var handledRetry = loginRetry
            var identityReadySince = 0L
            while (!completed && !dismissed && webViewRef === view) {
                if (returningFromChallenge.get() || currentUrl.startsWith("https://linux.do/challenge", ignoreCase = true)) {
                    if (withTimeoutOrNull(500L) { probeEvents.receiveCatching().isClosed } == true) break
                    continue
                }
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
                        "guest" -> platformCopy("站点尚未确认登录账号，完成网页登录后可重新确认。", "Trang web vẫn chưa xác nhận tài khoản đăng nhập. Bạn có thể xác nhận lại sau khi hoàn tất đăng nhập web.")
                        "lookupChallenge" -> platformCopy("站点要求进一步确认，请按站点页面提示操作，完成后重新确认。", "Trang web yêu cầu xác nhận thêm. Vui lòng làm theo lời nhắc trên trang web và xác nhận lại sau khi hoàn thành.")
                        "denied" -> platformCopy("站点拒绝了登录状态查询，可重新确认。", "Trang web đã từ chối truy vấn trạng thái đăng nhập và có thể được xác nhận lại.")
                        "error" -> if (obj.has("rateLimitAttempt")) platformCopy("站点暂时限制了登录状态查询，请稍后重试。", "Trang web đã tạm thời hạn chế truy vấn trạng thái đăng nhập, vui lòng thử lại sau.")
                            else platformCopy("暂时无法确认登录状态，可重新确认。", "Trạng thái đăng nhập không thể được xác nhận vào lúc này. Vui lòng xác nhận lại.")
                        else -> null
                    }
                    if (state == "ready") {
                        obj.optJSONObject("user")?.let(::completeWithUserObject)
                        if (!completed) {
                            val now = android.os.SystemClock.elapsedRealtime()
                            if (identityReadySince == 0L) identityReadySince = now
                            if (now - identityReadySince >= 3_000) {
                                loginHint = platformCopy("站点已识别账号，浏览器尚未保存登录会话。可在此页继续等待或关闭后重新登录。", "Trang web đã nhận dạng được tài khoản nhưng trình duyệt chưa lưu phiên đăng nhập. Bạn có thể tiếp tục chờ đợi trên trang này hoặc đóng nó lại và đăng nhập lại.")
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

@Composable
private fun LoginChallengeTransitionMask(message: String) {
    val palette = LocalPalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(verificationModalSurfaceColor(palette, false)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.2.dp,
                color = palette.brandGold
            )
            Text(
                text = message,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = palette.inkSecondary
            )
        }
    }
}

internal fun logModalSubresourceNetworkError(
    request: WebResourceRequest,
    error: WebResourceError?,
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
        DiagnosticCategory.AUTH,
        "WebLogin",
        "Subresource network error (host=$reqHost, path=$normPath, code=$code, desc=${desc.ifBlank { "none" }}, sinceOpenMs=$sinceOpenMs, proxyOverride=${do_.linux.lindo.ech.EchGatewayManager.proxyOverrideDiagnosticTag()})"
    )
}

private fun handleBrowseModalPopupWindow(
    parentView: WebView?,
    resultMsg: android.os.Message?
): Boolean {
    val hostView = parentView ?: return false
    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
    val tempWebView = runCatching { WebView(hostView.context) }.getOrNull() ?: return false
    val cleanedUp = java.util.concurrent.atomic.AtomicBoolean(false)
    val destroyTemp: () -> Unit = {
        if (cleanedUp.compareAndSet(false, true)) {
            tempWebView.post {
                runCatching {
                    tempWebView.stopLoading()
                    tempWebView.webViewClient = WebViewClient()
                    tempWebView.destroy()
                }
            }
        }
    }
    tempWebView.webViewClient = object : WebViewClient() {
        private fun forwardAndCleanup(url: String?): Boolean {
            val target = url?.trim().orEmpty()
            val parsedScheme = runCatching { Uri.parse(target).scheme }.getOrNull()
            if (AndroidVerificationEnginePolicy.shouldAllowModalNavigation(
                    isForMainFrame = true,
                    scheme = parsedScheme,
                    fullUrl = target,
                    allowHttp = true
                ) && !target.equals("about:blank", ignoreCase = true)
            ) {
                hostView.post {
                    if (!NativeWebViewReleaseGuard.isReleased(hostView)) {
                        runCatching { hostView.loadUrl(target) }
                    }
                }
            }
            destroyTemp()
            return true
        }

        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean =
            forwardAndCleanup(request?.url?.toString())

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            if (!url.isNullOrBlank() && !url.equals("about:blank", ignoreCase = true)) {
                forwardAndCleanup(url)
            }
        }
    }
    tempWebView.postDelayed({ destroyTemp() }, 8_000L)
    transport.webView = tempWebView
    resultMsg.sendToTarget()
    return true
}


