// @contract
// Owned state:    UserApiKeyAuthManager (RSA keypair, OTP redeem, AuthenticatedUserProfile)
// Inputs/Events:  auth exchange, OTP session finalization, API key validation
// Forbidden:      logging raw API keys, private keys, or OTP tokens
// Log tag:        [session.user_api_key]
// Targeted test:  scripts/fast-verify.sh --compose-only --ui-tests CoreDomainBddContractTest

package do_.linux.lindo.core.session
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.core.cf.*
import do_.linux.lindo.core.network.*
import do_.linux.lindo.core.diagnostics.DiagnosticCategory
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import do_.linux.lindo.core.connect.ScreenTrackEngine
import do_.linux.lindo.core.model.UserFullProfileSummary
import do_.linux.lindo.core.site.LinuxDoSiteRules
import java.security.KeyPairGenerator
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.*

/**
 * 已登录的 Linux.do 账号资料快照
 */
@kotlinx.serialization.Serializable
data class AuthenticatedUserProfile(
    val userId: Int = 0,
    val username: String,
    val displayName: String,
    val avatarTemplate: String = "",
    val animatedAvatar: String? = null,
    val trustLevel: Int = 1,
    val userTitle: String? = null,
    val canUseTemplates: Boolean? = null
) {
    /**
     * 自愈清洗历史版本因 `JSONObject.optString` 在 `JSONObject.NULL` 上落盘的 `"null"` 昵称、头衔与 `"/null"` 动画头像。
     */
    fun sanitized(): AuthenticatedUserProfile {
        val cleanUsername = username.trim()
        val cleanDisplay = LinuxDoSiteRules.sanitizeNullableJsonText(displayName)
            ?.takeIf { it.isNotBlank() }
            ?: cleanUsername
        val cleanAvatar = LinuxDoSiteRules.sanitizeNullableJsonText(avatarTemplate)
            ?.takeUnless { it.endsWith("/null", ignoreCase = true) || it.endsWith("/undefined", ignoreCase = true) }
            .orEmpty()
        val cleanAnimated = LinuxDoSiteRules.resolveAnimatedAvatarUrl(animatedAvatar)
        val cleanTitle = LinuxDoSiteRules.sanitizeNullableJsonText(userTitle)
        return copy(
            username = cleanUsername,
            displayName = cleanDisplay,
            avatarTemplate = cleanAvatar,
            animatedAvatar = cleanAnimated,
            userTitle = cleanTitle
        )
    }
}

/**
 * 双引擎登录与会话认证管理器 (`UserApiKeyAuthManager`)：
 * 1. 支持内置 WebView 登录（密码 / GitHub / 2FA）并自动捕获 `_t`、`_forum_session`、`cf_clearance` 与用户资料
 * 2. 支持系统浏览器一键授权回跳 (`discourse://auth_redirect` + `scopes=one_time_password` + RSA PKCS1 解密与 OTP 兑换)
 */
object UserApiKeyAuthManager {
    private val _authStateTick = MutableStateFlow(0L)
    val authStateTick: StateFlow<Long> = _authStateTick

    internal fun bumpAuthStateTick() {
        _authStateTick.update { it + 1L }
    }

    private val sessionGenerationCounter = java.util.concurrent.atomic.AtomicLong(0L)
    val sessionGeneration: Long
        get() = sessionGenerationCounter.get()
    private val authTransitionLock = Any()
    @Volatile
    internal var authTransitionInProgress: Boolean = false

    private inline fun <T> runAuthCredentialTransition(
        bumpGeneration: Boolean = true,
        block: () -> T
    ): T = synchronized(authTransitionLock) {
        authTransitionInProgress = true
        if (bumpGeneration) {
            sessionGenerationCounter.incrementAndGet()
        }
        try {
            block()
        } finally {
            if (bumpGeneration) {
                sessionGenerationCounter.incrementAndGet()
            }
            authTransitionInProgress = false
        }
    }
    private var activeUserApiKey: String? = null
    private var clientId: String = "lindo-kmp-${UUID.randomUUID()}"
    private var qrClientId: String = "lindo-qr-${UUID.randomUUID()}"
    private var pendingPrivateKey: java.security.PrivateKey? = null
    private var pendingNonce: String? = null
    private var pendingAuthCreatedAt: Long = 0L
    @Volatile
    private var pendingRequestedScopes: String = "one_time_password"
    fun pendingAuthorizationCreatedAt(): Long = pendingAuthCreatedAt

    @Volatile
    var currentUser: AuthenticatedUserProfile? = null
        private set

    @Volatile
    var fullProfileCache: UserFullProfileSummary? = null

    @Volatile
    var cachedUnreadNotificationCount: Int = 0

    @Volatile
    var pendingOtpToken: String? = null

    @Volatile
    var customUserAgent: String? = null

    /**
     * Android System WebView 即使在 `userAgentString` 剥离 `; wv` 后，Chromium 内核实际发出的
     * `sec-ch-ua` 品牌仍为 `"Android WebView"`（对齐 CFluxDo v1.3.4 实测）。
     * 在 Android 上设为 `"Android WebView"`，确保辅助原生请求与 WebView 通道的 Client Hints 逐字一致。
     */
    @Volatile
    var androidWebViewClientHintsBrand: String? = null

    @Volatile
    var uiFontScale: Float = 1f

    @Volatile
    var uiDarkTheme: Boolean = false

    @Volatile
    var uiEnableAnimations: Boolean = false

    @Volatile
    var uiThemeAccent: String = "WARM_ORANGE"

    @Volatile
    var uiThemeStyle: String = "STANDARD"

    @Volatile
    var uiCompactFeed: Boolean = true

    @Volatile
    var uiHomeSearchExpanded: Boolean = true

    @Volatile
    var uiSplitFraction: Float = 0.42f
    /** 移动端宽屏（折叠屏内屏 / 平板）是否使用左右分栏；关闭时按直板布局放宽 */
    var uiWideSplitEnabled: Boolean = true

    var onAuthStateChanged: (() -> Unit)? = null
    var onUnreadCountChanged: ((Int) -> Unit)? = null
    var onNetworkRestored: (() -> Unit)? = null
    var onPrepareManualRecovery: (suspend () -> Unit)? = null
    /**
     * Optional platform check for 404 self-heal: returns `true` ONLY when browser `_t` cookie was genuinely
     * missing or out-of-sync and has now been restored into WebKit/Chromium CookieManager. Prevents firing
     * duplicate back-to-back `GET /t/:id.json -> 404` requests on deleted/restricted topics when `_t` was already intact.
     */
    var canRecoverMissingBrowserSession: (suspend () -> Boolean)? = null
    var onPrepareFreshAuthExchange: (suspend () -> Unit)? = null
    /** 请求平台在后台零 UI 预热一次 `cf_clearance`（若当前已持有健康票据，平台侧自动 no-op）。 */
    var onRequestClearancePrewarm: ((reason: String) -> Unit)? = null
    @Volatile
    var lastAuthenticatedAtEpochMs: Long = 0L
    var openExternalUrlLauncher: ((String) -> Unit)? = null
    var openAuthTabLauncher: ((String) -> Unit)? = null
    var onLogoutPlatformClear: (() -> Unit)? = null
    var onPersistSession: ((AuthenticatedUserProfile?, String?) -> Unit)? = null
    var onPersistPendingKey: ((String?, String?) -> Unit)? = null
    var onPersistQrClientId: ((String) -> Unit)? = null
    var onPersistUiPrefs: ((Float, Boolean, Boolean) -> Unit)? = null
    var onPersistHomeSearchExpanded: ((Boolean) -> Unit)? = null
    var onPersistThemeAndDensity: ((String, Boolean) -> Unit)? = null
    var onPersistThemeStyle: ((String) -> Unit)? = null
    var onPersistSplitFraction: ((Float) -> Unit)? = null
    var onPersistWideSplit: ((Boolean) -> Unit)? = null
    var onPersistReadTopics: ((String) -> Unit)? = null
    var onSyncCookieToPlatform: ((String) -> Unit)? = null
    /** C1: Synchronously write cookie pairs to platform WebView + flush + sync Rust host session before probing. */
    var onSyncCookieHeaderToPlatformSuspend: (suspend (cookieHeader: String, pendingImport: Boolean) -> Unit)? = null
    /** M6: Report healthy direct `discourse_call` foreground reads to host ECH route learner. */
    var onDirectDiscourseReadSuccess: (() -> Unit)? = null

    fun updateHomeSearchExpanded(expanded: Boolean) {
        uiHomeSearchExpanded = expanded
        onPersistHomeSearchExpanded?.invoke(expanded)
    }

    fun updateUiPrefs(fontScale: Float, darkTheme: Boolean, enableAnimations: Boolean) {
        uiFontScale = fontScale
        uiDarkTheme = darkTheme
        uiEnableAnimations = enableAnimations
        onPersistUiPrefs?.invoke(fontScale, darkTheme, enableAnimations)
    }

    fun updateThemeAndDensityPrefs(themeAccent: String, compactFeed: Boolean) {
        uiThemeAccent = themeAccent
        uiCompactFeed = compactFeed
        onPersistThemeAndDensity?.invoke(themeAccent, compactFeed)
    }

    fun updateThemeStylePref(themeStyle: String) {
        val normalized = if (themeStyle.trim().equals("LIGHTWEIGHT", ignoreCase = true)) "LIGHTWEIGHT" else "STANDARD"
        uiThemeStyle = normalized
        onPersistThemeStyle?.invoke(normalized)
    }

    fun updateWideSplitPref(enabled: Boolean) {
        uiWideSplitEnabled = enabled
        onPersistWideSplit?.invoke(enabled)
    }

    fun updateSplitFractionPref(fraction: Float) {
        val safe = if (fraction.isNaN() || fraction.isInfinite()) 0.42f else fraction.coerceIn(0.28f, 0.62f)
        uiSplitFraction = safe
        onPersistSplitFraction?.invoke(safe)
    }

    fun notifyNetworkRestored() {
        if (!NetworkRecoveryPolicy.enabled) LinuxDoRepository.clearTransientRateLimit()
        onNetworkRestored?.invoke()
    }
    data class BinaryHttpPayload(
        val status: Int,
        val contentType: String,
        val bytes: ByteArray
    )

    @Volatile
    var requireBrowserTransportOnly: Boolean = false

    /**
     * 当真实平台宿主（Android `MainActivity`）自行执行单飞过盾、单次重放与 60s 冷却时置为 `true`，
     * 共享层不再制造本地假 429（「请求较频繁」）或 12s 全局 `challengeBlockedUntilMs` 短路，一律透传真实响应。
     */
    @Volatile
    var platformHandlesChallengeAndRateLimit: Boolean = false

    var webViewJsonFetcher: (suspend (String) -> String?)? = null
    var webViewBinaryFetcher: (suspend (String) -> BinaryHttpPayload?)? = null
    /** 顶层浏览器导航读取 `https://connect.linux.do/` 真实 DOM（自动跟随主站 `/session/sso_provider` 与登录跳转）。 */
    var webViewConnectHtmlFetcher: (suspend (allowInteractiveEscalation: Boolean) -> String?)? = null
    var webViewHttpExecutor: (suspend (
        url: String,
        method: String,
        formParams: Map<String, String>?,
        headers: Map<String, String>
    ) -> Pair<Int, String>?)? = null

    fun getClientId(): String = clientId

    fun restoreClientId(saved: String?) {
        if (!saved.isNullOrBlank()) {
            clientId = saved.trim()
        }
    }

    fun getOrCreateQrClientId(): String {
        val clean = qrClientId.trim()
        if (clean.isEmpty()) {
            qrClientId = "lindo-qr-${UUID.randomUUID()}"
        }
        onPersistQrClientId?.invoke(qrClientId)
        return qrClientId
    }

    fun restoreQrClientId(saved: String?) {
        if (!saved.isNullOrBlank()) {
            qrClientId = saved.trim()
        }
    }

    fun acceptExternalOtpLogin(otp: String) {
        val clean = otp.trim()
        if (clean.isEmpty()) return
        pendingOtpToken = clean
        onAuthStateChanged?.invoke()
        bumpAuthStateTick()
    }

    fun exportPendingPrivateKeyBase64(): String? {
        val pk = pendingPrivateKey?.encoded ?: return null
        return Base64.getEncoder().encodeToString(pk)
    }

    fun restorePendingPrivateKeyBase64(pkcs8B64: String?, nonce: String?, createdAt: Long = System.currentTimeMillis()) {
        if (pkcs8B64.isNullOrBlank() || nonce.isNullOrBlank() || System.currentTimeMillis() - createdAt !in 0..900_000L) return
        pendingAuthCreatedAt = createdAt
        runCatching {
            val bytes = Base64.getMimeDecoder().decode(pkcs8B64.trim())
            val spec = java.security.spec.PKCS8EncodedKeySpec(bytes)
            val kf = java.security.KeyFactory.getInstance("RSA")
            pendingPrivateKey = kf.generatePrivate(spec)
            if (!nonce.isNullOrBlank()) {
                pendingNonce = nonce
            }
            println("LinDoAuth: Restored pendingPrivateKey from disk")
        }.onFailure {
            println("LinDoAuth: Failed to restore pendingPrivateKey: ${it.message}")
        }
    }

    @Synchronized
    fun consumePendingOtpToken(): String? {
        val token = pendingOtpToken
        pendingOtpToken = null
        return token
    }

    private val invalidatingServerAuth = java.util.concurrent.atomic.AtomicBoolean(false)

    fun setApiKey(apiKey: String?) {
        activeUserApiKey = apiKey?.trim()?.takeIf { it.isNotEmpty() }
        onPersistSession?.invoke(currentUser, activeUserApiKey)
        SavedAccounts.captureCurrent()
        onAuthStateChanged?.invoke()
        bumpAuthStateTick()
    }

    @Volatile
    internal var authStateNotifyEpoch: Long = 0L

    internal fun clearApiKeyQuietly() {
        activeUserApiKey = null
    }

    internal fun restoreApiKeyQuietly(apiKey: String?) {
        activeUserApiKey = apiKey?.trim()?.takeIf { it.isNotEmpty() }
    }

    internal fun persistSessionQuietly() {
        if (LinuxDoRepository.hasAccountMismatch()) return
        onPersistSession?.invoke(currentUser, activeUserApiKey)
        SavedAccounts.captureCurrent()
    }

    fun getApiKey(): String? = activeUserApiKey

    fun updateCachedUnreadNotifications(count: Int) {
        val safeCount = count.coerceAtLeast(0)
        cachedUnreadNotificationCount = safeCount
        fullProfileCache = fullProfileCache?.copy(unreadNotifications = safeCount)
        onUnreadCountChanged?.invoke(safeCount)
    }

    internal suspend fun <T> withServerAuthInvalidationSuppressed(block: suspend () -> T): T {
        val acquired = invalidatingServerAuth.compareAndSet(false, true)
        return try {
            block()
        } finally {
            if (acquired) {
                invalidatingServerAuth.set(false)
            }
        }
    }

    @Volatile
    var expiredSessionUsername: String? = null

    fun clearExpiredSessionNotice() {
        expiredSessionUsername = null
    }

    fun handleServerAuthInvalidated(
        expectedGeneration: Long = sessionGeneration,
        reason: String = "confirmed_guest"
    ) {
        if (expectedGeneration != sessionGeneration || NetworkRecoveryPolicy.androidSigningIn ||
            SavedAccounts.busy || authTransitionInProgress || !isAuthorized()) return
        if (!invalidatingServerAuth.compareAndSet(false, true)) return
        try {
            val expiredName = currentUser?.username?.takeIf { it.isNotBlank() && it != "linuxdo_user" }
            val currentTTag = LinDoDiagnosticLogger.secretTag(
                "t",
                CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["_t"]?.value?.takeUnless { it == "demo_session_token" }
            )
            LinDoDiagnosticLogger.warn(
                DiagnosticCategory.AUTH,
                "Session",
                "Server confirmed session expired, switching to guest (reason=$reason, t=$currentTTag, gen=$expectedGeneration, account=${LinDoDiagnosticLogger.accountTag(expiredName)})"
            )
            SavedAccounts.markExpired(currentUser)
            // null means deliberate logout. Confirmed expiry may precede profile loading.
            expiredSessionUsername = expiredName.orEmpty()
            logout(removeSavedAccount = false)
        } finally {
            invalidatingServerAuth.set(false)
        }
    }

    internal fun hasValidWebSessionCookie(): Boolean {
        val rawT = CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["_t"]?.value.orEmpty()
        return rawT.isNotBlank() && rawT != "demo_session_token"
    }

    fun onSessionAuthenticated(
        profile: AuthenticatedUserProfile,
        rawCookies: String? = null
    ) {
        val cleanProfile = profile.sanitized()
        expiredSessionUsername = null
        lastAuthenticatedAtEpochMs = System.currentTimeMillis()
        var accountChanged = false
        runAuthCredentialTransition {
            val prevUsername = currentUser?.username
            if (!rawCookies.isNullOrBlank()) {
                CookieSentinel.ingestRawCookieString(rawCookies, domain = "linux.do", hostOnly = false)
            }
            // The browser can sync _t before this callback. An explicit sign-in is a
            // new session even for the same account and the same observed cookie.
            val previousId = currentUser?.userId ?: 0
            accountChanged = prevUsername.isNullOrBlank() || !prevUsername.equals(cleanProfile.username, ignoreCase = true) ||
                (previousId > 0 && cleanProfile.userId > 0 && previousId != cleanProfile.userId)
            if (accountChanged) {
                fullProfileCache = null
                cachedUnreadNotificationCount = 0
                LinuxDoRepository.clearUserSessionCaches()
            }
            if (hasValidWebSessionCookie()) {
                activeUserApiKey = null
            }
            currentUser = cleanProfile
        }
        if (accountChanged) {
            onUnreadCountChanged?.invoke(0)
        }
        if (cleanProfile.userId > 0 && hasValidWebSessionCookie()) LinuxDoRepository.noteConfirmedLogin(explicit = true)
        SavedAccounts.restoreExpiredDrafts(cleanProfile)
        onPersistSession?.invoke(cleanProfile, activeUserApiKey)
        SavedAccounts.captureCurrent()
        onAuthStateChanged?.invoke()
        bumpAuthStateTick()
    }

    fun recordWebSessionLogin(
        username: String,
        displayName: String,
        avatarUrl: String,
        trustLevel: Int,
        userId: Int = 0,
        animatedAvatar: String? = null,
        userTitle: String? = null,
        canUseTemplates: Boolean? = null
    ) {
        if (username.isBlank() || username == "linuxdo_user") return
        expiredSessionUsername = null
        lastAuthenticatedAtEpochMs = System.currentTimeMillis()
        var accountChanged = false
        val updated = runAuthCredentialTransition(bumpGeneration = false) {
            val prevUsername = currentUser?.username
            val previousId = currentUser?.userId ?: 0
            accountChanged = prevUsername.isNullOrBlank() || !prevUsername.equals(username, ignoreCase = true) ||
                (previousId > 0 && userId > 0 && previousId != userId)
            if (accountChanged) {
                sessionGenerationCounter.incrementAndGet()
                fullProfileCache = null
                cachedUnreadNotificationCount = 0
                LinuxDoRepository.clearUserSessionCaches()
            }
            if (hasValidWebSessionCookie()) {
                activeUserApiKey = null
            }
            val next = AuthenticatedUserProfile(
                userId = userId,
                username = username,
                displayName = displayName.ifBlank { username },
                avatarTemplate = avatarUrl,
                animatedAvatar = animatedAvatar,
                trustLevel = trustLevel,
                userTitle = userTitle,
                canUseTemplates = canUseTemplates ?: currentUser?.takeUnless { accountChanged }?.canUseTemplates
            ).sanitized()
            currentUser = next
            if (accountChanged) {
                sessionGenerationCounter.incrementAndGet()
            }
            next
        }
        if (accountChanged) {
            onUnreadCountChanged?.invoke(0)
        }
        onPersistSession?.invoke(updated, activeUserApiKey)
        SavedAccounts.captureCurrent()
        if (accountChanged) {
            authStateNotifyEpoch++
            onAuthStateChanged?.invoke()
        }
        bumpAuthStateTick()
    }

    fun restorePersistedSession(
        profile: AuthenticatedUserProfile?,
        apiKey: String?,
        rawCookies: String?,
        cfClearanceUpdatedAtMs: Long? = null
    ) {
        if (!rawCookies.isNullOrBlank()) {
            CookieSentinel.ingestRawCookieString(rawCookies, domain = "linux.do", hostOnly = false)
            if (cfClearanceUpdatedAtMs != null && cfClearanceUpdatedAtMs > 0L) {
                CookieSentinel.resolveWinningCookies(targetHost = "linux.do")["cf_clearance"]
                    ?.value?.takeIf { it.isNotBlank() }
                    ?.let { CookieSentinel.restoreCfClearanceTimestamp(it, cfClearanceUpdatedAtMs) }
            }
        }
        val hasWebCookie = hasValidWebSessionCookie()
        activeUserApiKey = if (hasWebCookie) null else apiKey?.trim()?.takeIf { it.isNotEmpty() }
        // Android may still have the display name after losing both encrypted secrets.
        // Keep the saved account available for re-login, but do not authorize from a name.
        currentUser = profile?.sanitized()?.takeIf {
            it.username != "linuxdo_user" && (!NetworkRecoveryPolicy.androidEnabled || hasWebCookie || activeUserApiKey != null)
        }
        onAuthStateChanged?.invoke()
        bumpAuthStateTick()
    }

    internal fun replaceActiveSession(
        profile: AuthenticatedUserProfile?,
        apiKey: String?,
        cookies: String?,
        reads: String?,
        drafts: String?,
        lastViewedFloors: String? = null,
        pinnedTopics: String? = null,
        notificationReads: String? = null,
        chatReads: String? = null
    ) {
        // Persist any un-flushed in-topic reading dwell for the outgoing account before clearing session state.
        ScreenTrackEngine.enqueueCurrentTopic()
        ScreenTrackEngine.flushPendingPersist()
        val cleanProfile = profile?.sanitized()
        runAuthCredentialTransition {
            lastAuthenticatedAtEpochMs = 0L
            activeUserApiKey = null
            currentUser = null
            fullProfileCache = null
            cachedUnreadNotificationCount = 0
            pendingOtpToken = null
            pendingPrivateKey = null
            pendingNonce = null
            pendingAuthCreatedAt = 0L
            LinuxDoRepository.clearUserSessionCaches()
            do_.linux.lindo.core.compose.LocalComposerDrafts.clearAll()
            CookieSentinel.clearAuthCookiesOnly()
            if (!cookies.isNullOrBlank()) CookieSentinel.ingestRawCookieString(cookies, domain = "linux.do", hostOnly = true)
            activeUserApiKey = apiKey
            currentUser = cleanProfile
        }
        onPersistPendingKey?.invoke(null, null)
        LinuxDoRepository.restoreReadTopics(reads)
        onPersistReadTopics?.invoke(reads.orEmpty())
        do_.linux.lindo.core.site.TopicLastViewedFloorStore.restore(lastViewedFloors, persistNow = true)
        do_.linux.lindo.core.site.PinnedTopicsStore.restore(pinnedTopics, persistNow = true)
        NotificationReadCoordinator.restore(notificationReads, persistNow = true)
        ChatReadCoordinator.restore(chatReads, persistNow = true)
        do_.linux.lindo.core.compose.LocalComposerDrafts.restore(drafts)
        do_.linux.lindo.core.compose.LocalComposerDrafts.onPersist?.invoke(drafts)
        onPersistSession?.invoke(cleanProfile, activeUserApiKey)
        onUnreadCountChanged?.invoke(0)
        onAuthStateChanged?.invoke()
        bumpAuthStateTick()
    }

    fun isAuthorized(): Boolean {
        val realUser = currentUser?.takeIf { it.username != "linuxdo_user" }
        return realUser != null ||
            hasValidWebSessionCookie() ||
            !activeUserApiKey.isNullOrBlank()
    }

    fun logout(removeSavedAccount: Boolean = true) {
        if (removeSavedAccount) {
            expiredSessionUsername = null
            currentUser?.let {
                SavedAccounts.forget(it.username)
                do_.linux.lindo.core.connect.ConnectReportCache.remove(it.username)
                do_.linux.lindo.core.discourse.UserBadgeDiskCache.remove(it.username)
                ScreenTrackEngine.clearPersistedQueueForAccount(it.username)
            }
        } else {
            ScreenTrackEngine.enqueueCurrentTopic()
            ScreenTrackEngine.flushPendingPersist()
        }
        runAuthCredentialTransition {
            lastAuthenticatedAtEpochMs = 0L
            activeUserApiKey = null
            currentUser = null
            fullProfileCache = null
            cachedUnreadNotificationCount = 0
            pendingOtpToken = null
            pendingPrivateKey = null
            pendingNonce = null
            pendingAuthCreatedAt = 0L
            pendingRequestedScopes = "one_time_password"
            LinuxDoRepository.clearUserSessionCaches()
            LinuxDoRepository.updateCsrfToken(null)
            CookieSentinel.clearAuthCookiesOnly()
        }
        if (removeSavedAccount) do_.linux.lindo.core.compose.LocalComposerDrafts.clearAll()
        else do_.linux.lindo.core.compose.LocalComposerDrafts.flushPendingPersist()
        do_.linux.lindo.core.site.TopicLastViewedFloorStore.clear(persist = true)
        do_.linux.lindo.core.site.PinnedTopicsStore.clear(persist = true)
        NotificationReadCoordinator.clear(persist = true)
        ChatReadCoordinator.clear(persist = true)
        onPersistPendingKey?.invoke(null, null)
        val platformClear = onLogoutPlatformClear
        if (platformClear != null) platformClear.invoke() else onPersistSession?.invoke(null, null)
        onUnreadCountChanged?.invoke(0)
        onAuthStateChanged?.invoke()
        bumpAuthStateTick()
    }

    /**
     * 生成对齐 Linux.do 服务端白名单的浏览器一键授权链接：
     * - `scopes=one_time_password`（Linux.do 站点管理员禁用了第三方 `read,write` User-Api-Key 签发，仅开放 `one_time_password` 一次性兑换令牌）
     * - `auth_redirect=discourse://auth_redirect`（Discourse 官方白名单回跳协议）
     * - `otp=true`（随回调返回一次性登录兑换令牌，兑换后获得真实 `_t` 会话 Cookie）
     */
    fun generateAuthorizationUrl(
        applicationName: String = "Lindo",
        scopes: String = "one_time_password"
    ): Pair<String, String> {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        pendingPrivateKey = kp.private
        pendingRequestedScopes = scopes
        val publicPem = buildString {
            appendLine("-----BEGIN PUBLIC KEY-----")
            appendLine(Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(kp.public.encoded))
            append("-----END PUBLIC KEY-----")
        }
        val nonce = UUID.randomUUID().toString().replace("-", "")
        pendingNonce = nonce
        pendingAuthCreatedAt = System.currentTimeMillis()
        // 立即持久化待回调 RSA 私钥与 nonce，防止切换到 Chrome 期间进程或 Activity 被系统回收
        onPersistPendingKey?.invoke(exportPendingPrivateKeyBase64(), nonce)
        val encodedPub = java.net.URLEncoder.encode(publicPem, "UTF-8")
        val encodedApp = java.net.URLEncoder.encode(applicationName, "UTF-8")
        val encodedRedirect = java.net.URLEncoder.encode("discourse://auth_redirect", "UTF-8")
        val url = "https://linux.do/user-api-key/new" +
            "?application_name=$encodedApp" +
            "&client_id=$clientId" +
            "&scopes=$scopes" +
            "&public_key=$encodedPub" +
            "&nonce=$nonce" +
            "&auth_redirect=$encodedRedirect" +
            "&otp=true"
        return url to nonce
    }

    /** An explicit change of login method supersedes a browser handoff with no callback. */
    @Synchronized
    internal fun cancelPendingBrowserAuthorization() {
        if (pendingNonce == null && pendingPrivateKey == null) return
        pendingPrivateKey = null
        pendingNonce = null
        pendingAuthCreatedAt = 0L
        onPersistPendingKey?.invoke(null, null)
    }

    /**
     * 启动系统浏览器进行一键授权
     */
    fun startBrowserOneClickAuth(): String {
        val (url, nonce) = generateAuthorizationUrl(scopes = "one_time_password")
        try {
            (openAuthTabLauncher ?: openExternalUrlLauncher)?.invoke(url)
        } catch (e: Exception) {
            if (pendingNonce == nonce) {
                pendingPrivateKey = null
                pendingNonce = null
                pendingAuthCreatedAt = 0L
                onPersistPendingKey?.invoke(null, null)
            }
            LinDoDiagnosticLogger.warn(DiagnosticCategory.AUTH, "BrowserAuth", platformCopy("无法打开系统浏览器授权页", "Không thể mở trang ủy quyền trình duyệt hệ thống"))
            throw e
        }
        return url
    }

    internal fun decryptRsaBase64(rawB64: String, privKey: java.security.PrivateKey): String? {
        return try {
            val normalized = rawB64
                .trim()
                .replace(" ", "+")
                .replace("-", "+")
                .replace("_", "/")
            val encryptedBytes = Base64.getMimeDecoder().decode(normalized)
            val cipher = javax.crypto.Cipher.getInstance("RSA/ECB/PKCS1Padding")
            cipher.init(javax.crypto.Cipher.DECRYPT_MODE, privKey)
            String(cipher.doFinal(encryptedBytes), Charsets.UTF_8)
        } catch (t: Throwable) {
            println("LinDoAuth: decryptRsaBase64 failed: ${t.message}")
            null
        }
    }

    /**
     * 处理 `discourse://auth_redirect?payload=...&oneTimePassword=...` 深链回调，RSA/ECB/PKCS1Padding 解密
     */
    @Synchronized
    fun handleAuthRedirectUri(
        uriString: String,
        onInvalidOtp: (() -> Unit)? = null
    ): Boolean = handleAuthRedirectUriInternal(
        uriString = uriString,
        publishPendingOtp = true,
        onExtractedOtp = null,
        onInvalidOtp = onInvalidOtp
    )

    @Synchronized
    internal fun consumeAuthRedirectUriForManualImport(
        uriString: String,
        onExtractedOtp: (String) -> Unit
    ): Boolean = handleAuthRedirectUriInternal(
        uriString = uriString,
        publishPendingOtp = false,
        onExtractedOtp = onExtractedOtp,
        onInvalidOtp = null
    )

    @Synchronized
    private fun handleAuthRedirectUriInternal(
        uriString: String,
        publishPendingOtp: Boolean,
        onExtractedOtp: ((String) -> Unit)? = null,
        onInvalidOtp: (() -> Unit)? = null
    ): Boolean {
        val privateKey = pendingPrivateKey ?: return false
        val expectedNonce = pendingNonce ?: return false
        if (System.currentTimeMillis() - pendingAuthCreatedAt !in 0..900_000L) return false
        return runCatching {
            val uri = java.net.URI(uriString)
            if (uri.scheme !in setOf("discourse", "lindo") || uri.rawAuthority != "auth_redirect" ||
                uri.rawPath.orEmpty() !in setOf("", "/") || uri.userInfo != null) return false
            val entries = uri.rawQuery.orEmpty().split('&').filter { it.contains('=') }
                .map { it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8") }
            if (entries.map { it.first }.distinct().size != entries.size) return false
            val params = entries.toMap()
            val payload = params["payload"]?.let { decryptRsaBase64(it, privateKey) } ?: return false
            val obj = Json.parseToJsonElement(payload).jsonObject
            val nonce = obj["nonce"]?.jsonPrimitive?.contentOrNull ?: return false
            if (!java.security.MessageDigest.isEqual(nonce.toByteArray(), expectedNonce.toByteArray())) return false
            val key = obj["key"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            val encryptedOtp = (params["oneTimePassword"] ?: params["one_time_password"])?.takeIf { it.isNotBlank() }
            val otp = if (encryptedOtp != null) {
                decryptRsaBase64(encryptedOtp, privateKey)?.trim()?.takeIf { it.isNotEmpty() }
            } else {
                obj["one_time_password"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            }
            val keyHasApiRoutePermissions = pendingRequestedScopes
                .split(',')
                .map { it.trim().lowercase() }
                .any { it == "read" || it == "write" }
            if (otp.isNullOrBlank() && (key == null || !keyHasApiRoutePermissions)) {
                LinDoDiagnosticLogger.warn(DiagnosticCategory.AUTH, "BrowserAuth", platformCopy("授权回调缺少有效的一次性登录码", "Lệnh gọi lại ủy quyền thiếu mã đăng nhập một lần hợp lệ"))
                onInvalidOtp?.invoke()
                return false
            }
            // Consume before notifying observers so a duplicate deep link cannot replay the grant.
            pendingPrivateKey = null
            pendingNonce = null
            pendingAuthCreatedAt = 0L
            pendingRequestedScopes = "one_time_password"
            onPersistPendingKey?.invoke(null, null)
            val grantedApiKey = key != null && keyHasApiRoutePermissions
            if (grantedApiKey) {
                activeUserApiKey = key
            }
            if (!otp.isNullOrBlank()) {
                if (publishPendingOtp) {
                    pendingOtpToken = otp
                } else {
                    onExtractedOtp?.invoke(otp)
                }
            }
            if (grantedApiKey) {
                onPersistSession?.invoke(currentUser, activeUserApiKey)
                SavedAccounts.captureCurrent()
            }
            LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "BrowserAuth", "Callback accepted; OTP present=${!otp.isNullOrBlank()}")
            if (publishPendingOtp || grantedApiKey) {
                onAuthStateChanged?.invoke()
                bumpAuthStateTick()
            }
            true
        }.getOrDefault(false)
    }

}

/**
 * Linux.do 板块元数据定义（支持一级主版块与 Lv1/Lv2/Lv3 二级子版块）
 */
