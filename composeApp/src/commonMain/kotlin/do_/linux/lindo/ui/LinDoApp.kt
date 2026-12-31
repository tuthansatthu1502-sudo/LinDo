// LinDoApp root coordinator: shared app state, navigation, and feed/reader wiring; screens split to ui/{theme,navigation,state,home,reader,discover,messages,profile,auth,composer,search,dialogs,overlays}/*.kt.
package do_.linux.lindo.ui
import do_.linux.lindo.core.copy.platformCopy

import do_.linux.lindo.ui.auth.*
import do_.linux.lindo.ui.components.*
import do_.linux.lindo.ui.composer.*
import do_.linux.lindo.ui.dialogs.*
import do_.linux.lindo.ui.discover.*
import do_.linux.lindo.ui.home.*
import do_.linux.lindo.ui.messages.*
import do_.linux.lindo.ui.navigation.*
import do_.linux.lindo.ui.overlays.*
import do_.linux.lindo.ui.profile.*
import do_.linux.lindo.ui.reader.*
import do_.linux.lindo.ui.search.*
import do_.linux.lindo.ui.state.*
import do_.linux.lindo.ui.theme.*
import do_.linux.lindo.core.links.NativeFeature
import do_.linux.lindo.core.links.resolveFeature
import do_.linux.lindo.core.update.AppUpdateManager
import do_.linux.lindo.core.network.QrLoginManager
import do_.linux.lindo.core.network.ForumConnectionStage
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveable
import coil3.disk.directory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import kotlinx.coroutines.async
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import do_.linux.lindo.core.connect.ScreenTrackEngine
import do_.linux.lindo.core.connect.UserPresenceService
import do_.linux.lindo.core.copy.*
import do_.linux.lindo.core.model.ReaderScrollAnchor
import do_.linux.lindo.core.model.BadgeInjector
import do_.linux.lindo.core.model.BadgeType
import do_.linux.lindo.core.model.BoostInputStats
import do_.linux.lindo.core.model.CommunitySearchResult
import do_.linux.lindo.core.model.FlairInfo
import do_.linux.lindo.core.model.GrantedBadge
import do_.linux.lindo.core.model.afterTailUnloadedStreamIds
import do_.linux.lindo.core.model.decodeDiscourseHtmlSnippet
import do_.linux.lindo.core.model.mergeTopicPosts
import do_.linux.lindo.core.model.middleGapStreamIdsBetween
import do_.linux.lindo.core.model.previousUnloadedStreamIds
import do_.linux.lindo.core.model.remainingUnloadedStreamIds
import do_.linux.lindo.core.model.resolveContiguousJumpWindowPosts
import do_.linux.lindo.core.model.resolveJumpPostIndex
import do_.linux.lindo.core.model.PendingFeedApplyDecision
import do_.linux.lindo.core.model.PendingFeedSnapshot
import do_.linux.lindo.core.model.PostBoostItem
import do_.linux.lindo.core.model.PostItemModel
import do_.linux.lindo.core.model.PostReactionItem
import do_.linux.lindo.core.model.PrivateMessageSendOutcome
import do_.linux.lindo.core.model.TopicDetailModel
import do_.linux.lindo.core.model.TopicSummary
import do_.linux.lindo.core.model.TopicUser
import do_.linux.lindo.core.model.PendingPostItem
import do_.linux.lindo.core.model.UserActivityItem
import do_.linux.lindo.core.model.UserFullProfileSummary
import do_.linux.lindo.core.model.UserNotificationItem
import do_.linux.lindo.core.model.countEffectivePendingTopics
import do_.linux.lindo.core.model.evaluatePendingFeedPoll
import do_.linux.lindo.core.model.formatPendingNewCount
import do_.linux.lindo.core.model.resolvePendingFeedApply
import do_.linux.lindo.core.network.ApiFailureKind
import do_.linux.lindo.core.network.ApiReadException
import do_.linux.lindo.core.session.AuthenticatedUserProfile
import do_.linux.lindo.core.discourse.BrowseTagOption
import do_.linux.lindo.core.discourse.CloudDraftItem
import do_.linux.lindo.core.discourse.FollowUserEntry
import do_.linux.lindo.core.discourse.LinuxDoCategoryMeta
import do_.linux.lindo.core.network.LinuxDoRepository
import do_.linux.lindo.core.discourse.MentionCandidate
import do_.linux.lindo.core.network.NetworkRecoveryPolicy
import do_.linux.lindo.core.network.NotificationReadCoordinator
import do_.linux.lindo.core.network.forumUnread
import do_.linux.lindo.core.discourse.PlatformMediaPicker
import do_.linux.lindo.core.discourse.UploadedMediaResult
import do_.linux.lindo.core.discourse.UserAccountPreferencesSnapshot
import do_.linux.lindo.core.network.SavedAccounts
import do_.linux.lindo.core.session.UserApiKeyAuthManager
import do_.linux.lindo.core.network.WebPagePurpose
import do_.linux.lindo.core.network.webPagePurpose
import do_.linux.lindo.core.compose.*
import do_.linux.lindo.core.diagnostics.DiagnosticCategory
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import do_.linux.lindo.core.badge.UniversalBadgeEngine
import do_.linux.lindo.core.render.postPreviewText
import do_.linux.lindo.core.render.InlineReplyPreview
import do_.linux.lindo.core.render.inlineReplyPreview
import do_.linux.lindo.core.render.postQuoteMarkup
import do_.linux.lindo.core.render.DiscourseAstParser
import do_.linux.lindo.core.render.PostBlockNode
import do_.linux.lindo.core.site.LinuxDoEmojiCatalog
import do_.linux.lindo.core.site.LinuxDoSiteRules
import do_.linux.lindo.core.site.AuthorFeedbackSpec
import do_.linux.lindo.core.site.AdvancedSearchFilter
import do_.linux.lindo.core.site.PinnedTopicEntry
import do_.linux.lindo.core.site.PinnedTopicsStore
import do_.linux.lindo.core.site.buildAdvancedSearchQuery
import do_.linux.lindo.core.site.parseShortPostPermalink
import do_.linux.lindo.core.model.TopicFilterTransition
import do_.linux.lindo.core.model.TopicRepliesFilterMode
import do_.linux.lindo.core.model.CommunitySearchUserHit
import do_.linux.lindo.core.model.CommunitySearchTagHit
import do_.linux.lindo.ui.components.LinDoIcons
import do_.linux.lindo.ui.components.LocalIsWebModalActive
import do_.linux.lindo.ui.components.LocalLinDoListScrolling
import do_.linux.lindo.ui.components.LocalLinDoNetworkRestoreVersion
import do_.linux.lindo.ui.components.LocalOpenInAppWebUrl
import do_.linux.lindo.ui.components.LocalRequestGuestLogin
import do_.linux.lindo.ui.components.LocalSiteVerificationRestoreVersion
import do_.linux.lindo.ui.components.OfficialBadgeArtwork
import do_.linux.lindo.ui.components.PostGrantedBadgeIcon
import lindo.composeapp.generated.resources.*
import org.jetbrains.compose.resources.painterResource
import do_.linux.lindo.ui.components.SmartAvatar
import do_.linux.lindo.ui.components.UniversalBadgeChip
import do_.linux.lindo.ui.components.UserTitleTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
internal fun LinDoApp(
    onThemeChanged: (Boolean) -> Unit = {},
    systemAnimationsEnabled: Boolean = true,
    appIcon: LinDoAppIcon? = null,
    onApplyAppIcon: ((LinDoAppIcon) -> Boolean)? = null,
    imageCacheDir: java.io.File? = null,
    onUnreadStateChanged: (Int, String?) -> Unit = { _, _ -> },
    onMessageBadgeChanged: (Int, String?) -> Unit = { _, _ -> },
    addPlatformImageDecoders: coil3.ComponentRegistry.Builder.() -> Unit = {}
) {
    remember {
        if (lindoSingletonImageLoaderConfigured.compareAndSet(false, true)) {
            runCatching {
                coil3.SingletonImageLoader.setSafe { context ->
                    val diskDir = imageCacheDir
                        ?: java.io.File(System.getProperty("java.io.tmpdir"), "lindo_image_cache")
                    coil3.ImageLoader.Builder(context)
                        .memoryCache {
                            coil3.memory.MemoryCache.Builder()
                                .maxSizePercent(context, 0.22)
                                .build()
                        }
                        .diskCache {
                            coil3.disk.DiskCache.Builder()
                                .directory(diskDir)
                                .maxSizeBytes(128L * 1024L * 1024L)
                                .build()
                        }
                        .components {
                            add(coil3.network.ktor3.KtorNetworkFetcherFactory(httpClient = { LinuxDoRepository.imageHttpClient }))
                            add(coil3.svg.SvgDecoder.Factory())
                            addPlatformImageDecoders()
                        }
                        .build()
                }
            }
        }
        do_.linux.lindo.core.network.EchRoutingPolicy.mode
        do_.linux.lindo.core.network.EchRoutingPolicy.snapshot
        CommunityCustomization.preferences
        AppUpdateManager.checking
        true
    }
    var isDarkTheme by remember { mutableStateOf(UserApiKeyAuthManager.uiDarkTheme) }
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    LaunchedEffect(systemDark) { AppAppearance.systemDark = systemDark; AppAppearance.onSystemAppearanceChanged?.invoke() }
    LaunchedEffect(AppAppearance.dark) {
        isDarkTheme = AppAppearance.dark
        UserApiKeyAuthManager.uiDarkTheme = isDarkTheme
    }
    LaunchedEffect(isDarkTheme) { onThemeChanged(isDarkTheme) }
    var fontScale by remember { mutableStateOf(UserApiKeyAuthManager.uiFontScale) }
    var enableAnimations by remember { mutableStateOf(UserApiKeyAuthManager.uiEnableAnimations) }
    var themeOption by remember { mutableStateOf(BrandThemeOption.fromKey(UserApiKeyAuthManager.uiThemeAccent)) }
    var themeStyle by remember { mutableStateOf(LinDoVisualStyle.fromKey(UserApiKeyAuthManager.uiThemeStyle)) }
    var isCompactFeed by remember { mutableStateOf(UserApiKeyAuthManager.uiCompactFeed) }
    var defaultSearchExpanded by remember { mutableStateOf(UserApiKeyAuthManager.uiHomeSearchExpanded) }
    val colorSchemePreset = CommunityCustomization.preferences.colorSchemePreset
    val palette = remember(isDarkTheme, themeOption, themeStyle, colorSchemePreset) {
        buildLinDoPalette(
            isDark = isDarkTheme,
            option = themeOption,
            visualStyle = themeStyle,
            colorSchemePreset = colorSchemePreset
        )
    }
    val effectiveHideMascot = palette.isLightweight

    fun updateThemePref(dark: Boolean) {
        AppAppearance.selectAppearance(if (dark) "dark" else "light")
        isDarkTheme = dark
        UserApiKeyAuthManager.updateUiPrefs(
            fontScale = fontScale,
            darkTheme = dark,
            enableAnimations = enableAnimations
        )
    }

    fun updateFontScalePref(scale: Float) {
        fontScale = scale
        UserApiKeyAuthManager.updateUiPrefs(
            fontScale = scale,
            darkTheme = isDarkTheme,
            enableAnimations = enableAnimations
        )
    }

    fun updateAnimationsPref(enabled: Boolean) {
        enableAnimations = enabled
        UserApiKeyAuthManager.updateUiPrefs(
            fontScale = fontScale,
            darkTheme = isDarkTheme,
            enableAnimations = enabled
        )
    }

    fun updateBrandThemeOption(newOption: BrandThemeOption) {
        themeOption = newOption
        UserApiKeyAuthManager.updateThemeAndDensityPrefs(
            themeAccent = newOption.key,
            compactFeed = isCompactFeed
        )
    }

    fun updateThemeStyle(newStyle: LinDoVisualStyle) {
        themeStyle = newStyle
        UserApiKeyAuthManager.updateThemeStylePref(newStyle.key)
    }

    fun updateCompactFeedMode(compact: Boolean) {
        isCompactFeed = compact
        UserApiKeyAuthManager.updateThemeAndDensityPrefs(
            themeAccent = themeOption.key,
            compactFeed = compact
        )
    }

    var splitFraction by remember {
        mutableFloatStateOf(clampSplitPaneFraction(UserApiKeyAuthManager.uiSplitFraction))
    }
    fun updateSplitFraction(newFraction: Float, persist: Boolean = true) {
        val clamped = clampSplitPaneFraction(newFraction)
        splitFraction = clamped
        if (persist) {
            UserApiKeyAuthManager.updateSplitFractionPref(clamped)
        }
    }
    var isWideLayout by remember { mutableStateOf(false) }
    var compactWideRail by remember { mutableStateOf(false) }
    val feed = remember {
        LinDoFeedAndReaderState(
            initialWideSplitEnabled = UserApiKeyAuthManager.uiWideSplitEnabled,
            initialAuthorized = UserApiKeyAuthManager.isAuthorized()
        )
    }


    var topics by remember { mutableStateOf<List<TopicSummary>>(emptyList()) }
    val pendingNewCount by remember {
        derivedStateOf { countEffectivePendingTopics(feed.pendingFeedSnapshot, topics) }
    }

    val overlays = remember { LinDoOverlayState() }
    val readerComposerExitInterceptor = remember { ComposerExitInterceptor() }

    // 全局官方功能抽屉状态
    val openAppIconPage: (() -> Unit)? = onApplyAppIcon?.let { { overlays.showAppIconPage = true } }
    val hasEmbeddedWebLogin = PlatformWebLoginHost.webLoginRenderer != null
    var otpExchangeInProgress by remember { mutableStateOf(UserApiKeyAuthManager.pendingOtpToken != null) }
    LaunchedEffect(overlays.verificationFeedbackNotice, overlays.verificationFeedbackNonce) {
        val notice = overlays.verificationFeedbackNotice
        if (notice != null) {
            val durationMs = if (notice.startsWith(platformCopy("已复制", "Đã sao chép")) || notice.startsWith(platformCopy("已保存", "đã lưu"))) 2_200L else 3_200L
            kotlinx.coroutines.delay(durationMs)
            overlays.verificationFeedbackNotice = null
        }
    }
    var primaryLoginRunning by remember { mutableStateOf(false) }

    // 认证状态与真实个人资料状态
    var authVersion by remember { mutableStateOf(0) }
    var networkRestoreVersion by remember { mutableIntStateOf(0) }
    var siteVerificationRestoreVersion by remember { mutableIntStateOf(0) }
    var wasAuthorized by remember { mutableStateOf(UserApiKeyAuthManager.isAuthorized()) }
    var lastAuthenticatedUsername by remember {
        mutableStateOf(
            UserApiKeyAuthManager.currentUser?.username?.takeIf { it.isNotBlank() && it != "linuxdo_user" }
        )
    }
    val guestReturn = remember { GuestReturn() }
    var isGuestMode by remember {
        mutableStateOf(guestBoot(GuestStartup.choice, wasAuthorized, GuestStartup.deferred || SavedAccounts.busy || otpExchangeInProgress))
    }
    var sessionExpiredBannerUser by remember {
        mutableStateOf(UserApiKeyAuthManager.expiredSessionUsername ?: "".takeIf { GuestStartup.choice == GuestChoice.EXPIRED })
    }
    val loginPageOpen = remember(overlays.activeWebLoginUrl) { overlays.activeWebLoginUrl?.let(::webPagePurpose) == WebPagePurpose.LOGIN }
    val authCompleting = otpExchangeInProgress || loginPageOpen
    var fullUserProfile by remember { mutableStateOf<UserFullProfileSummary?>(UserApiKeyAuthManager.fullProfileCache) }
    var isSyncingUserProfile by remember { mutableStateOf(false) }
    var profileEarnedBadges by remember {
        mutableStateOf(
            UserApiKeyAuthManager.currentUser?.username
                ?.let { LinuxDoRepository.getCachedUserBadges(it) }
                .orEmpty()
        )
    }
    var isLoadingProfileBadges by remember { mutableStateOf(false) }
    var liveUnreadNotificationCount by remember {
        mutableIntStateOf(UserApiKeyAuthManager.cachedUnreadNotificationCount)
    }

    val globalAuthTick by UserApiKeyAuthManager.authStateTick.collectAsState()
    val isAuthorized = remember(authVersion, globalAuthTick) { UserApiKeyAuthManager.isAuthorized() }
    val currentUser = remember(authVersion, globalAuthTick, fullUserProfile) { UserApiKeyAuthManager.currentUser }
    LaunchedEffect(isAuthorized, currentUser?.username) {
        profileEarnedBadges = if (isAuthorized && !currentUser?.username.isNullOrBlank()) {
            LinuxDoRepository.getCachedUserBadges(currentUser.username).orEmpty()
        } else {
            emptyList()
        }
    }

    val community = remember(isAuthorized, currentUser?.username) {
        CommunityPanelState(if (isAuthorized) currentUser?.username.orEmpty() else "").also { state ->
            if (isAuthorized && state.owner.isNotBlank()) {
                state.bindPersistentCoordinator()
            }
        }
    }
    LaunchedEffect(community) { overlays.resetCommunityOverlays() }
    val searchOwner = if (isAuthorized) "user:" + currentUser?.username.orEmpty().lowercase() else "guest"
    var savedGlobalSearchState by remember(searchOwner) { mutableStateOf<GlobalSearchSessionState?>(null) }
    // 移动端已拥有独立的固定帖子（Pin）浮窗胶囊模式，彻底移除顶部占地拥挤的多标签帖子条模式
    val keepOpenTopics = false
    val autoOpenFirstTopic = CommunityCustomization.preferences.autoOpenFirstTopic
    var readerClosed by remember(currentUser?.username, isAuthorized, autoOpenFirstTopic) { mutableStateOf(false) }
    val openTabs: OpenTopicTabs? = null
    val backStackPositionTracker = remember(currentUser?.username, isAuthorized) { OpenTopicTabs() }
    val activePositionStore = openTabs ?: backStackPositionTracker
    val topicBackStack = remember(currentUser?.username, isAuthorized) {
        TopicReaderBackStack<MobileDetailReturnSheet>()
    }
    var resumedTabView by remember(openTabs, backStackPositionTracker) { mutableStateOf<OpenTopicView?>(null) }
    LaunchedEffect(keepOpenTopics) {
        feed.activeTopicSummary?.let { openTabs?.open(it) }
    }
    val feedListState = rememberLazyListState()
    val listSession = UserApiKeyAuthManager.sessionGeneration
    val messageLists = remember(listSession, searchOwner) { MessageLists(community.owner) }
    val discoverList = remember(listSession, searchOwner) { DiscoverList() }
    val profileList = remember(listSession, searchOwner) { LazyListState() }
    val homePinnedExpanded = remember(listSession, searchOwner) { mutableStateOf(false) }
    val attemptedPinnedOpHealIds = remember(listSession, searchOwner) { HashSet<Int>() }
    LaunchedEffect(topics, feed.currentSort, PinnedTopicsStore.entries) {
        if (feed.currentSort == FeedSortFilter.FOLLOW || topics.isEmpty() || PinnedTopicsStore.entries.isEmpty()) {
            return@LaunchedEffect
        }
        val byId = topics.associateBy { it.id }
        for (entry in PinnedTopicsStore.entries) {
            if (entry.opVerified) continue
            val live = byId[entry.topicId] ?: continue
            val opUser = live.originalPoster.username.trim()
            val opAvatar = live.originalPoster.avatarTemplate.trim()
            if (opUser.isNotEmpty() && opUser != "linuxdo" && opAvatar.isNotEmpty()) {
                PinnedTopicsStore.updateMetadataIfPinned(
                    topicId = entry.topicId,
                    title = "",
                    categoryName = live.categoryName,
                    categoryColorHex = live.categoryColorHex,
                    tags = live.tags,
                    authorUsername = opUser,
                    authorAvatarTemplate = opAvatar,
                    opVerified = true
                )
            }
        }
    }
    LaunchedEffect(listSession, searchOwner, PinnedTopicsStore.entries) {
        val pending = PinnedTopicsStore.entries.filter {
            !it.opVerified &&
                (it.authorUsername.isNotBlank() || it.authorAvatarTemplate.isNotBlank()) &&
                attemptedPinnedOpHealIds.add(it.topicId)
        }
        for (entry in pending) {
            val detail = runCatching {
                LinuxDoRepository.fetchTopicDetail(
                    topicId = entry.topicId,
                    trackVisit = false,
                    background = true
                )
            }.getOrNull() ?: continue
            val opPost = detail.posts.firstOrNull { it.postNumber == 1 }
                ?: detail.posts.firstOrNull { it.isTopicOwner }
            val opUser = detail.originalPosterUsername?.trim()?.takeIf { it.isNotEmpty() }
                ?: opPost?.username?.trim()?.takeIf { it.isNotEmpty() }
                ?: continue
            val opAvatar = detail.originalPosterAvatarTemplate?.trim()?.takeIf { it.isNotEmpty() }
                ?: opPost?.avatarTemplate?.trim()?.takeIf {
                    it.isNotEmpty() && opPost.username.equals(opUser, ignoreCase = true)
                }.orEmpty()
            PinnedTopicsStore.updateMetadataIfPinned(
                topicId = entry.topicId,
                title = "",
                categoryName = detail.categoryName,
                categoryColorHex = detail.categoryColorHex,
                tags = detail.tags,
                authorUsername = opUser,
                authorAvatarTemplate = opAvatar,
                opVerified = opAvatar.isNotEmpty()
            )
        }
    }
    val scope = rememberCoroutineScope()
    val rootKeyboardController = LocalSoftwareKeyboardController.current
    val rootFocusManager = LocalFocusManager.current
    val serverConfirmedTopicFloors = remember {
        androidx.compose.runtime.mutableStateMapOf<Int, Int>().apply {
            putAll(LinuxDoRepository.getReadTopicSnapshot())
        }
    }
    val topicDetailUiCache = remember {
        LinkedHashMap<Int, Pair<Long, TopicDetailModel>>(32, 0.75f, true)
    }
    var lastTopicOpenDispatchedAtMs by remember { mutableStateOf(0L) }
    var lastTopicVisitTrackedAtMs by remember { mutableStateOf(0L) }
    var lastTopicsSyncedAtMs by remember { mutableStateOf(System.currentTimeMillis()) }
    var homeReadySession by remember { mutableStateOf<Long?>(null) }
    val homeReady = homeReadySession == UserApiKeyAuthManager.sessionGeneration
    var lastHomeTabTapAtMs by remember { mutableStateOf(0L) }
    var lastHomeDoubleRefreshAtMs by remember { mutableStateOf(0L) }
    var isFeedPaneCollapsed by remember { mutableStateOf(false) }
    // 宽屏右侧阅读栏：无打开帖子时默认收起（可手动展开）；打开任意帖子时自动展开
    var isReaderPaneCollapsed by remember { mutableStateOf(true) }
    var readerManuallyCollapsed by remember { mutableStateOf(false) }
    var readerManuallyExpanded by remember { mutableStateOf(false) }
    fun collapseEmptyReaderPane() {
        isReaderPaneCollapsed = true
        readerManuallyCollapsed = false
        readerManuallyExpanded = false
    }
    fun toggleFeedPaneCollapse() {
        val next = !isFeedPaneCollapsed
        isFeedPaneCollapsed = next
        if (next) isReaderPaneCollapsed = false
    }
    fun toggleReaderPaneCollapse() {
        val next = !isReaderPaneCollapsed
        isReaderPaneCollapsed = next
        readerManuallyCollapsed = next
        readerManuallyExpanded = !next
        if (next) isFeedPaneCollapsed = false
    }
    fun handleSplitPaneDirectionShortcut(foldLeft: Boolean): Boolean {
        val hasBlockingModal = BackNavigationBridge.hasActiveInterceptors ||
            overlays.hasBlockingModalForSplitShortcut(community.page != null)
        if (!isWideLayout || !feed.wideSplitEnabled || feed.currentTab != MainTab.HOME || hasBlockingModal) {
            return false
        }
        val (nextFeed, nextReader) = resolveSplitPaneArrowShortcut(
            isFeedCollapsed = isFeedPaneCollapsed,
            isReaderCollapsed = isReaderPaneCollapsed,
            canFoldLeft = feed.activeTopicSummary != null,
            foldLeft = foldLeft
        )
        isFeedPaneCollapsed = nextFeed
        isReaderPaneCollapsed = nextReader
        readerManuallyCollapsed = nextReader
        readerManuallyExpanded = !nextReader
        return true
    }
    val latestSplitDirHandler by rememberUpdatedState(::handleSplitPaneDirectionShortcut)
    DisposableEffect(Unit) {
        SplitPaneShortcutBridge.onDirectionShortcut = { foldLeft ->
            latestSplitDirHandler(foldLeft)
        }
        onDispose {
            SplitPaneShortcutBridge.onDirectionShortcut = null
        }
    }
    val verifyWaiters = remember { mutableSetOf<(VerificationDialogResult) -> Unit>() }
    fun isVerificationModalOpen(): Boolean =
        overlays.showSiteVerifySheet ||
            PlatformSessionRecovery.isBridgeModalVisible?.invoke() == true ||
            overlays.activeWebLoginUrl?.let { do_.linux.lindo.core.network.webPagePurpose(it) == do_.linux.lindo.core.network.WebPagePurpose.VERIFICATION } == true
    LaunchedEffect(overlays.activeWebLoginUrl, overlays.showSiteVerifySheet) {
        if (overlays.activeWebLoginUrl != null || overlays.showSiteVerifySheet) {
            overlays.openingVerifyModal = false
        }
    }
    fun openEmbeddedPage(url: String) {
        QrLoginManager.dismiss(overlays.windowOtp)
        overlays.windowOtp = null
        overlays.networkOpenedPageGeneration = null
        overlays.embeddedPageGeneration++
        if (url.endsWith("#lindo-verify", ignoreCase = true)) {
            LinDoDiagnosticLogger.recordBreadcrumb("UI", "sheet=SiteVerify")
            LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "SiteVerify", platformCopy("请求打开站点确认窗口", "Yêu cầu mở cửa sổ xác nhận trang web"))
        }
        overlays.activeWebLoginUrl = url
    }
    DisposableEffect(Unit) {
        val prevProvider = LinDoDiagnosticLogger.uiStateSnapshotProvider
        val currentProvider: () -> String = ::buildLinDoUiStateSnapshot
        LinDoDiagnosticLogger.uiStateSnapshotProvider = currentProvider
        onDispose {
            if (LinDoDiagnosticLogger.uiStateSnapshotProvider === currentProvider) {
                LinDoDiagnosticLogger.uiStateSnapshotProvider = prevProvider
            }
        }
    }
    fun finishVerifyWaiters(result: VerificationDialogResult) {
        val callbacks = verifyWaiters.toList()
        verifyWaiters.clear()
        callbacks.forEach { it(result) }
    }

    fun cancelPendingVerifyModalIfAny() {
        finishVerifyWaiters(VerificationDialogResult.Expired)
    }

    fun checkPassedConnection(explicitRetry: Boolean) {
        val check = PlatformSessionRecovery.checkForumConnection ?: return
        val generation = UserApiKeyAuthManager.sessionGeneration
        val waiters = verifyWaiters.toList()
        verifyWaiters.clear()
        scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            var result = VerificationDialogResult.Expired
            try {
                val started = kotlin.time.TimeSource.Monotonic.markNow()
                val ready = check(explicitRetry)
                if (generation != UserApiKeyAuthManager.sessionGeneration) return@launch
                LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "ForumRecovery", platformCopy("论坛连接检查完成 (ready=$ready, checkMs=${started.elapsedNow().inWholeMilliseconds})", "Kiểm tra kết nối diễn đàn đã hoàn tất (ready=$ready, checkMs=${started.elapsedNow().inWholeMilliseconds})"))
                result = if (ready) VerificationDialogResult.Passed else VerificationDialogResult.Unavailable
                if (ready) {
                    do_.linux.lindo.core.network.NetworkPolicyEngine.clearVerifyAttentionAndSnooze()
                    do_.linux.lindo.core.network.NetworkPolicyEngine.cf429Classifier.reset()
                    do_.linux.lindo.core.network.NetworkPolicyEngine.backgroundChallengeTracker.reset()
                    LinuxDoRepository.clearChallengeCooldown()
                    LinuxDoRepository.clearLocalChallengeRateLimitCooldown()
                    LinuxDoRepository.armPostVerifyBackgroundQuietWindow()
                    PlatformSessionRecovery.verifyPillVisible = false
                    overlays.verificationFeedbackNotice = platformCopy("论坛连接已恢复", "Đã khôi phục kết nối diễn đàn")
                    siteVerificationRestoreVersion++
                }
            } finally {
                waiters.forEach { it(result) }
            }
        }
    }

    fun handleConnectionAction(): Boolean = when (PlatformSessionRecovery.forumConnection.stage) {
        ForumConnectionStage.Checking -> true
        ForumConnectionStage.Retry -> { checkPassedConnection(explicitRetry = true); true }
        ForumConnectionStage.VerifyAgain -> { PlatformSessionRecovery.forumConnection.beginRequestedVerification(); false }
        ForumConnectionStage.Idle -> false
    }
    LaunchedEffect(authVersion) {
        topicDetailUiCache.clear()
        PlatformSessionRecovery.preferredVerifyPageUrl = null
    }

    fun openDiagnosticChat(channel: Int) {
        overlays.showAboutSheet = false
        community.open("https://linux.do/chat/c/-/$channel")
    }

    fun openFeature(item: NativeFeature) {
        if (authCompleting || SavedAccounts.busy || overlays.showSiteVerifySheet) return
        if (item == NativeFeature.APPS) community.open(CommunityPage.APPS.web) else overlays.feature = item
    }

    fun openWebPage(url: String) {
        resolveFeature(url)?.let { openFeature(it); return }
        rootFocusManager.clearFocus(force = true)
        rootKeyboardController?.hide()
        overlays.guestLoginPrompt = null
        val rawTrimmed = url.trim()
        val isForceRefreshVerify = rawTrimmed.endsWith("#lindo-verify-force", ignoreCase = true)
        // Write / upload challenges (`#lindo-verify-force`) arm one-shot `forceRefresh = true`
        // routing straight to `https://linux.do/challenge`; reactive read "去验证" and general
        // web links keep `forceRefresh = false` (never sticky!).
        PlatformWebLoginHost.armOneShotForceRefresh(isForceRefreshVerify)
        val trimmed = if (isForceRefreshVerify) {
            rawTrimmed.dropLast("#lindo-verify-force".length) + "#lindo-verify"
        } else {
            rawTrimmed
        }
        val isExplicitVerifyTarget = trimmed.endsWith("#lindo-verify", ignoreCase = true)
        val isSiteRecovery = trimmed.trimEnd('/').equals("https://linux.do", ignoreCase = true)
        if ((isExplicitVerifyTarget || isSiteRecovery) && (isVerificationModalOpen() || overlays.openingVerifyModal || handleConnectionAction())) {
            if (isForceRefreshVerify) PlatformWebLoginHost.armOneShotForceRefresh(false)
            return
        }
        if (isExplicitVerifyTarget || isSiteRecovery) {
            do_.linux.lindo.core.network.NetworkPolicyEngine.verifyCoordinator.clearCooldownForManualVerify()
            LinuxDoRepository.clearChallengeCooldown()
            do_.linux.lindo.core.network.NetworkPolicyEngine.clearUserDismissedVerify()
            do_.linux.lindo.core.network.NetworkPolicyEngine.updateVerifyAttentionNeeded(false)
            PlatformSessionRecovery.verifyPillVisible = false
        }
        if (isExplicitVerifyTarget) {
            // Preserve the affected topic/page URL for read verification while forcing `null`
            // (`https://linux.do/challenge`) whenever `isForceRefreshVerify == true`.
            PlatformSessionRecovery.preferredVerifyPageUrl = if (isForceRefreshVerify) {
                null
            } else {
                do_.linux.lindo.core.cf.AndroidVerificationEnginePolicy.resolveExplicitVerifyPageUrl(trimmed)
            }
            overlays.pendingVerifyTargetUrl = "https://linux.do/challenge#lindo-verify"
            overlays.showSiteVerifySheet = true
        } else if (isSiteRecovery) {
            PlatformSessionRecovery.preferredVerifyPageUrl = null
            overlays.pendingVerifyTargetUrl = "https://linux.do/challenge#lindo-verify"
            overlays.showSiteVerifySheet = true
        } else if (hasEmbeddedWebLogin) {
            cancelPendingVerifyModalIfAny()
            openEmbeddedPage(url)
        } else {
            val normalized = trimmed.trimEnd('/')
            if (normalized.equals("https://linux.do", ignoreCase = true)) {
                overlays.showSiteVerifySheet = true
            } else {
                UserApiKeyAuthManager.openExternalUrlLauncher?.invoke(url)
            }
        }
    }

    fun requestGuestLogin(
        title: String = LinDoAuthCopy.GUEST_DEFAULT_TITLE.text,
        subtitle: String = LinDoAuthCopy.GUEST_DEFAULT_SUBTITLE.text
    ) {
        rootKeyboardController?.hide()
        overlays.showAuthSheet = false
        overlays.authStatusHint = null
        overlays.guestLoginPrompt = GuestLoginPrompt(title = title, subtitle = subtitle)
    }

    fun requestGuestLogin(scenario: GuestGateScenario) {
        if (scenario == GuestGateScenario.PUBLISH_TOPIC) guestReturn.newTopic = true
        requestGuestLogin(scenario.titleCopy.text, scenario.subtitleCopy.text)
    }

    fun showLoginOptions() {
        LinDoDiagnosticLogger.recordBreadcrumb("UI", "sheet=Login")
        requestGuestLogin()
    }

    fun openAccountManagement() {
        if (!isAuthorized && SavedAccounts.accounts.isEmpty()) {
            showLoginOptions()
            return
        }
        LinDoDiagnosticLogger.recordBreadcrumb("UI", "sheet=Auth")
        overlays.guestLoginPrompt = null
        overlays.authStatusHint = null
        overlays.showAuthSheet = true
    }

    fun openQrLoginInstead() {
        UserApiKeyAuthManager.cancelPendingBrowserAuthorization()
        overlays.authStatusHint = null
        overlays.qrLoginDeepLinkToken = null
        overlays.qrLoginSheetMode = QrLoginMode.REDEEM
    }

    fun triggerBrowserOneClickLogin() {
        rootKeyboardController?.hide()
        overlays.guestLoginPrompt = null
        overlays.showSiteVerifySheet = false
        // An accepted Custom Tabs intent says nothing about connectivity in the browser.
        // Keep the current login choices mounted until a verified callback takes over.
        val retainOptions = hasEmbeddedWebLogin && UserApiKeyAuthManager.openAuthTabLauncher != null
        overlays.showAuthSheet = retainOptions && (overlays.showAuthSheet || isGuestMode)
        overlays.authStatusHint = if (retainOptions) platformCopy("系统浏览器使用自己的网络。授权页打不开时，可在这里登录或扫码。", "Trình duyệt hệ thống dùng mạng riêng. Nếu không mở được trang ủy quyền, hãy đăng nhập hoặc quét mã tại đây.") else null
        try {
            val url = UserApiKeyAuthManager.startBrowserOneClickAuth()
            if (UserApiKeyAuthManager.openAuthTabLauncher == null &&
                UserApiKeyAuthManager.openExternalUrlLauncher == null && hasEmbeddedWebLogin) openWebPage(url)
        } catch (_: Exception) {
            overlays.authStatusHint = platformCopy("无法打开系统浏览器，请检查默认浏览器设置或使用站内登录。", "Không mở được trình duyệt hệ thống. Hãy kiểm tra trình duyệt mặc định hoặc đăng nhập trong ứng dụng.")
            overlays.showAuthSheet = true
        }
    }

    fun triggerPrimaryLogin() {
        if (primaryLoginRunning || overlays.activeWebLoginUrl != null) return
        UserApiKeyAuthManager.cancelPendingBrowserAuthorization()
        rootKeyboardController?.hide()
        overlays.guestLoginPrompt = null
        overlays.showAuthSheet = false
        overlays.showSiteVerifySheet = false
        overlays.authStatusHint = null
        val nativeLogin = PlatformSessionRecovery.loginSession
        when {
            hasEmbeddedWebLogin -> {

                PlatformWebLoginHost.armOneShotForceRefresh(false)
                openEmbeddedPage("https://linux.do/login")
            }
            nativeLogin != null -> {
                primaryLoginRunning = true
                scope.launch {
                    try {
                        if (nativeLogin()) {
                            isGuestMode = false
                            authVersion++
                            LinuxDoRepository.prepareForManualRecovery()
                            siteVerificationRestoreVersion++
                            networkRestoreVersion++
                        } else {
                            if (SavedAccounts.adding) SavedAccounts.cancelAdd()
                            overlays.authStatusHint = PlatformSessionRecovery.verificationMessage
                                ?: platformCopy("登录尚未完成，请重试。", "Chưa đăng nhập xong, vui lòng thử lại.")
                            overlays.showAuthSheet = true
                        }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        if (SavedAccounts.adding) runCatching { SavedAccounts.cancelAdd() }
                        overlays.authStatusHint = platformCopy("暂时无法打开登录，请重试或使用系统浏览器授权。", "Tạm thời không mở được trang đăng nhập. Hãy thử lại hoặc ủy quyền qua trình duyệt hệ thống.")
                        overlays.showAuthSheet = true
                    } finally {
                        primaryLoginRunning = false
                    }
                }
            }
            else -> triggerBrowserOneClickLogin()
        }
    }

    fun addAccount(browser: Boolean = false) {
        scope.launch {
            try {
                if (!browser && !SavedAccounts.adding) SavedAccounts.beginAdd()
                if (browser) triggerBrowserOneClickLogin() else triggerPrimaryLogin()
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { overlays.authStatusHint = platformCopy("暂时无法添加账号，请重试", "Tạm thời không thêm được tài khoản, vui lòng thử lại"); overlays.showAuthSheet = true }
        }
    }

    fun selectSavedAccount(username: String) {
        scope.launch {
            try {
                if (SavedAccounts.switchTo(username)) {
                    overlays.showAuthSheet = false
                    authVersion++
                } else if (isAuthorized) {
                    addAccount()
                } else {
                    requestGuestLogin(platformCopy("重新登录 LINUX DO", "Đăng nhập lại LINUX DO"), platformCopy("该账号需要重新登录，请选择登录方式。", "Tài khoản này cần đăng nhập lại, hãy chọn cách đăng nhập."))
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { overlays.authStatusHint = platformCopy("切换未完成，账号仍保存在列表中，请重试", "Chưa chuyển xong, tài khoản vẫn được lưu trong danh sách, vui lòng thử lại"); overlays.showAuthSheet = true }
        }
    }

    fun openGlobalSearch() {
        LinDoDiagnosticLogger.recordBreadcrumb("UI", "sheet=GlobalSearch")
        overlays.returnToGlobalSearchAfterInspect = false
        overlays.showGlobalSearchSheet = true
    }

    fun dismissCoveringSheets() {
        overlays.showGlobalSearchSheet = false
        overlays.returnToGlobalSearchAfterInspect = false
        overlays.showNotificationsSheet = false
        overlays.showMyTopicsSheet = false
        overlays.showActivitiesSheet = false
        overlays.showBookmarksSheet = false
        overlays.showPinnedTopicsSheet = false
        overlays.showReadHistorySheet = false
        overlays.showCloudDraftsSheet = false
        overlays.showFollowSheet = false
        overlays.showAboutSheet = false
        overlays.showDebugDiagnosticsSheet = false
        overlays.showBadgesCenterSheet = false
        overlays.badgesCenterUsername = null
        overlays.showAppIconPage = false
        overlays.activeProfileSettingsGroup = null
        overlays.showPrivateMessagesSheet = false
        overlays.pmStart = null
        overlays.qrLoginSheetMode = null
        overlays.qrLoginDeepLinkToken = null
        overlays.pmInitialRecipient = null
        overlays.pmInitialDraft = null
        overlays.clearUserCard()
        overlays.inspectedBadge = null
        community.page = null
        community.channel = null
    }

    fun closeMobileTopicDetail() {
        feed.mobileShowingDetail = false
        val returnTarget = feed.mobileDetailReturnSheet
        feed.mobileDetailReturnSheet = null
        val originTab = feed.returnOriginTab
        feed.returnOriginTab = null
        if (originTab != null) {
            feed.currentTab = originTab
        }
        when (returnTarget) {
            MobileDetailReturnSheet.GlobalSearch -> overlays.showGlobalSearchSheet = true
            MobileDetailReturnSheet.Notifications -> overlays.showNotificationsSheet = true
            MobileDetailReturnSheet.MyTopics -> overlays.showMyTopicsSheet = true
            MobileDetailReturnSheet.Activities -> overlays.showActivitiesSheet = true
            MobileDetailReturnSheet.Bookmarks -> overlays.showBookmarksSheet = true
            MobileDetailReturnSheet.PinnedTopics -> overlays.showPinnedTopicsSheet = true
            MobileDetailReturnSheet.ReadHistory -> overlays.showReadHistorySheet = true
            MobileDetailReturnSheet.CloudDrafts -> overlays.showCloudDraftsSheet = true
            MobileDetailReturnSheet.Follow -> overlays.showFollowSheet = true
            is MobileDetailReturnSheet.PrivateMessages -> {
                overlays.pmStart = PrivateMailboxStart(returnTarget.owner, mode = returnTarget.box)
                overlays.pmInitialRecipient = null
                overlays.pmInitialDraft = null
                overlays.showPrivateMessagesSheet = true
            }
            is MobileDetailReturnSheet.UserProfile -> {
                overlays.openUserCard(returnTarget.username)
            }
            null -> Unit
        }
    }

    fun applyConfirmedFloorToSummary(item: TopicSummary, confirmedFloor: Int?): TopicSummary {
        val localFloor = ScreenTrackEngine.getLocalViewedMaxFloor(item.id)
        val visited = ScreenTrackEngine.isTopicVisitedLocally(item.id)
        val effFloor = maxOf(confirmedFloor ?: 0, localFloor)
        if (!visited && effFloor <= 0) return item
        val res = resolveDiscourseTopicUnread(
            rawUnseen = item.unseen,
            rawUnreadPosts = item.unreadPosts,
            highestPostNumber = item.highestPostNumber,
            postsCount = item.postsCount,
            visitedLocally = visited,
            effectiveReadFloor = effFloor
        )
        return if (res.effectiveUnseen != item.unseen || res.effectiveUnreadPosts != item.unreadPosts) {
            item.copy(unseen = res.effectiveUnseen, unreadPosts = res.effectiveUnreadPosts)
        } else {
            item
        }
    }

    fun normalizeReadTopics(list: List<TopicSummary>): List<TopicSummary> =
        list.map { item ->
            val confirmed = serverConfirmedTopicFloors[item.id]
                ?: LinuxDoRepository.getServerConfirmedReadFloor(item.id)
            applyConfirmedFloorToSummary(item, confirmed)
        }

    DisposableEffect(discoverList) {
        val prevFloorListener = LinuxDoRepository.onTopicReadFloorConfirmed
        LinuxDoRepository.onTopicReadFloorConfirmed = { topicId, confirmedFloor ->
            prevFloorListener?.invoke(topicId, confirmedFloor)
            scope.launch {
                val updatedFloor = maxOf(serverConfirmedTopicFloors[topicId] ?: 0, confirmedFloor)
                serverConfirmedTopicFloors[topicId] = updatedFloor
                topics = topics.map {
                    if (it.id == topicId) applyConfirmedFloorToSummary(it, updatedFloor) else it
                }
                feed.discoverHotTopics = feed.discoverHotTopics.map {
                    if (it.id == topicId) applyConfirmedFloorToSummary(it, updatedFloor) else it
                }
                discoverList.weekly.value = discoverList.weekly.value.map {
                    if (it.id == topicId) applyConfirmedFloorToSummary(it, updatedFloor) else it
                }
                feed.pendingFeedSnapshot = feed.pendingFeedSnapshot.mapTopics {
                    if (it.id == topicId) applyConfirmedFloorToSummary(it, updatedFloor) else it
                }
                feed.activeTopicSummary?.takeIf { it.id == topicId }?.let { current ->
                    feed.activeTopicSummary = applyConfirmedFloorToSummary(current, updatedFloor)
                }
            }
        }
        onDispose {
            LinuxDoRepository.onTopicReadFloorConfirmed = prevFloorListener
        }
    }

    var profileSyncJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var lastProfileSyncedAtMs by remember { mutableStateOf(0L) }
    var unreadSyncJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var lastUnreadSyncedAtMs by remember { mutableStateOf(0L) }
    var unreadSyncFailureStreak by remember { mutableStateOf(0) }
    var unreadSyncBackoffUntilMs by remember { mutableStateOf(0L) }

    fun resetSessionUiState(resetScreenTrack: Boolean = true) {
        feed.selectedCategoryId = null
        feed.selectedTag = null
        feed.currentSort = FeedSortFilter.LATEST
        feed.latestSubFilter = LatestFeedSubFilter.ACTIVITY
        feed.loadedLatestOrder = null
        feed.searchQuery = ""
        feed.loadTopicsJob?.cancel()
        feed.loadMoreJob?.cancel()
        feed.detailLoadJob?.cancel()
        profileSyncJob?.cancel()
        unreadSyncJob?.cancel()
        feed.feedGeneration++
        feed.isLoadingTopics = false
        feed.isLoadingMoreTopics = false
        feed.isLoadingDetail = false
        feed.feedError = null
        feed.feedErrorIsChallenge429 = false
        feed.loadMoreError = false
        feed.loadMoreErrorIsChallenge429 = false
        feed.currentPage = 0
        feed.hasMoreTopics = true
        feed.pendingFeedSnapshot = PendingFeedSnapshot()
        fullUserProfile = null
        isSyncingUserProfile = false
        profileEarnedBadges = emptyList()
        isLoadingProfileBadges = false
        liveUnreadNotificationCount = 0
        lastProfileSyncedAtMs = 0L
        lastUnreadSyncedAtMs = 0L
        unreadSyncFailureStreak = 0
        unreadSyncBackoffUntilMs = 0L
        LinuxDoRepository.pendingForcedUnreadRefresh.set(false)
        serverConfirmedTopicFloors.clear()
        if (resetScreenTrack) ScreenTrackEngine.resetSessionState()
        overlays.resetSessionOverlays()
        feed.mobileDetailReturnSheet = null
        feed.messagesSubTab = MessagesSubTab.NOTIFICATIONS
        feed.messagesCategoryFilter = NotificationCategoryFilter.ALL
    }

    fun syncUnreadNotificationsNow(background: Boolean = true, force: Boolean = false) {
        if (!UserApiKeyAuthManager.isAuthorized()) {
            liveUnreadNotificationCount = 0
            return
        }
        if (background && homeReadySession != UserApiKeyAuthManager.sessionGeneration) return
        val now = System.currentTimeMillis()
        if (unreadSyncJob?.isActive == true) {
            if (force && background) {
                LinuxDoRepository.pendingForcedUnreadRefresh.set(true)
                return
            }
            if (!force) return
        }
        if (!force && background && now < unreadSyncBackoffUntilMs) return
        if (!force && background && now - lastUnreadSyncedAtMs in 1 until 8_000L) return
        LinuxDoRepository.pendingForcedUnreadRefresh.set(false)
        unreadSyncJob?.cancel()
        val generation = UserApiKeyAuthManager.sessionGeneration
        unreadSyncJob = scope.launch {
            val prevUnread = liveUnreadNotificationCount
            val outcome = runCatching {
                LinuxDoRepository.refreshUnreadNotificationsOutcome(background = background)
            }.getOrDefault(LinuxDoRepository.UnreadRefreshOutcome.Failed)
            if (!isActive || generation != UserApiKeyAuthManager.sessionGeneration) return@launch
            val hadPendingForce = LinuxDoRepository.pendingForcedUnreadRefresh.getAndSet(false)
            when (outcome) {
                is LinuxDoRepository.UnreadRefreshOutcome.Updated -> {
                    val refreshed = outcome.total
                    liveUnreadNotificationCount = refreshed
                    fullUserProfile = fullUserProfile?.copy(unreadNotifications = refreshed)
                    lastUnreadSyncedAtMs = System.currentTimeMillis()
                    unreadSyncFailureStreak = 0
                    unreadSyncBackoffUntilMs = 0L
                    if (refreshed > prevUnread) community.nudgePoll()
                    if (hadPendingForce && !LinuxDoRepository.hasActiveServerRateLimitWait()) {
                        unreadSyncJob = null
                        syncUnreadNotificationsNow(background = true, force = true)
                    }
                }
                LinuxDoRepository.UnreadRefreshOutcome.LocalCooldown -> if (background) {
                    unreadSyncBackoffUntilMs = System.currentTimeMillis() + 6_000L
                    if (hadPendingForce) lastUnreadSyncedAtMs = 0L
                }
                LinuxDoRepository.UnreadRefreshOutcome.Failed -> if (background) {
                    val streak = (unreadSyncFailureStreak + 1).coerceAtMost(4)
                    unreadSyncFailureStreak = streak
                    val backoffMs = (UNREAD_BACKOFF_BASE_MS shl (streak - 1)).coerceAtMost(UNREAD_BACKOFF_MAX_MS)
                    unreadSyncBackoffUntilMs = System.currentTimeMillis() + backoffMs
                }
            }
        }
    }

    fun syncUserProfile(background: Boolean = false, force: Boolean = false) {
        if (!UserApiKeyAuthManager.isAuthorized()) return
        if (background && homeReadySession != UserApiKeyAuthManager.sessionGeneration) return
        val now = System.currentTimeMillis()
        val activeUsername = UserApiKeyAuthManager.currentUser?.username
            ?.takeIf { it.isNotBlank() && it != "linuxdo_user" }
            ?: fullUserProfile?.username?.takeIf { it.isNotBlank() }
        val cachedBadges = activeUsername?.let { LinuxDoRepository.getCachedUserBadges(it) }.orEmpty()
        if (cachedBadges.isNotEmpty() && profileEarnedBadges.isEmpty()) {
            profileEarnedBadges = cachedBadges
        }
        val needsBadges = !activeUsername.isNullOrBlank() && profileEarnedBadges.isEmpty() && cachedBadges.isEmpty()
        if (!force && profileSyncJob?.isActive == true && !(needsBadges && !background)) return
        if (!force && background && fullUserProfile != null && !needsBadges && now - lastProfileSyncedAtMs in 0 until 90_000L) return
        profileSyncJob?.cancel()
        val session = UserApiKeyAuthManager.sessionGeneration
        isSyncingUserProfile = true
        if (needsBadges) {
            isLoadingProfileBadges = true
        }
        var currentJob: kotlinx.coroutines.Job? = null
        currentJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                val badgesDeferred = if (!activeUsername.isNullOrBlank()) {
                    async {
                        runCatching {
                            LinuxDoRepository.fetchUserBadges(
                                username = activeUsername,
                                background = background && (profileEarnedBadges.isNotEmpty() || cachedBadges.isNotEmpty())
                            )
                        }.getOrNull()
                    }
                } else {
                    null
                }
                val profile = LinuxDoRepository.fetchCurrentUserProfile(background = background)
                val fetchedBadges = badgesDeferred?.await()
                if (session == UserApiKeyAuthManager.sessionGeneration) {
                    if (!fetchedBadges.isNullOrEmpty()) {
                        profileEarnedBadges = fetchedBadges
                    } else if (!activeUsername.isNullOrBlank() && profileEarnedBadges.isEmpty()) {
                        LinuxDoRepository.getCachedUserBadges(activeUsername)
                            ?.takeIf { it.isNotEmpty() }
                            ?.let { profileEarnedBadges = it }
                    }
                }
                if (profile != null && session == UserApiKeyAuthManager.sessionGeneration) {
                    val prevUnread = liveUnreadNotificationCount
                    val adjustedUnread = profile.unreadNotifications
                    fullUserProfile = profile
                    if (profileEarnedBadges.isEmpty() && !profile.username.isBlank()) {
                        val fallbackBadges = runCatching {
                            LinuxDoRepository.fetchUserBadges(
                                username = profile.username,
                                background = background && profile.badges.isNotEmpty()
                            )
                        }.getOrNull()
                        if (!fallbackBadges.isNullOrEmpty() && session == UserApiKeyAuthManager.sessionGeneration) {
                            profileEarnedBadges = fallbackBadges
                        }
                    }
                    liveUnreadNotificationCount = adjustedUnread
                    lastUnreadSyncedAtMs = System.currentTimeMillis()
                    lastProfileSyncedAtMs = System.currentTimeMillis()
                    if (adjustedUnread > prevUnread) community.nudgePoll()
                }
            } finally {
                if (profileSyncJob === currentJob) {
                    isSyncingUserProfile = false
                    isLoadingProfileBadges = false
                }
            }
            // 不在启动/资料同步时预拉取全站 /badges.json 或 /emojis.json（避免触发 Cloudflare 429 突发挑战），改为打开徽章页或表情面板时按需懒加载
        }
        profileSyncJob = currentJob
        currentJob.start()
    }

    fun loadTopics(
        sort: FeedSortFilter = feed.currentSort,
        categoryId: Int? = feed.selectedCategoryId,
        tag: String? = feed.selectedTag,
        topPeriod: TopPeriodFilter = feed.currentTopPeriod,
        customRangeOverride: CustomTopRangeConfig? = feed.customTopRangeConfig,
        isManualRefresh: Boolean = false,
        excludedTopicId: Int? = null,
        suppressUpToDateNotice: Boolean = false,
        automaticRecovery: Boolean = false,
        subFilter: LatestFeedSubFilter = feed.latestSubFilter
    ) {
        feed.loadMoreJob?.cancel()
        feed.loadTopicsJob?.cancel()
        feed.feedGeneration++
        if (sort == FeedSortFilter.TOP && topPeriod == TopPeriodFilter.CUSTOM && customRangeOverride == null) {
            feed.isLoadingTopics = false
            feed.isLoadingMoreTopics = false
            feed.loadMoreError = false
            feed.feedError = null
            feed.feedErrorIsChallenge429 = false
            feed.pendingFeedSnapshot = PendingFeedSnapshot()
            feed.hasMoreTopics = false
            return
        }
        val hadPreviousError = feed.feedError != null || feed.loadMoreError
        val requestSession = UserApiKeyAuthManager.sessionGeneration
        feed.loadTopicsJob = scope.launch {
            val previousTopId = topics.firstOrNull()?.id
            val previousTopPostsCount = topics.firstOrNull()?.postsCount
            feed.isLoadingTopics = true
            feed.isLoadingMoreTopics = false
            feed.loadMoreError = false
            feed.loadMoreErrorMessage = LinDoCommonCopy.NETWORK_ERROR.text
            feed.loadMoreErrorIsChallenge429 = false
            feed.feedError = null
            feed.feedErrorIsChallenge429 = false
            feed.refreshUpToDateNotice = false
            feed.pendingFeedSnapshot = PendingFeedSnapshot()
            if (topics.isEmpty() || !isManualRefresh) {
                feed.currentPage = 0
                feed.hasMoreTopics = true
            }
            try {
                if (isManualRefresh || hadPreviousError) {
                    LinuxDoRepository.prepareForManualRecovery(explicitRetry = isManualRefresh && !automaticRecovery)
                }
                val requestOrder = resolveFeedRequestOrderParam(sort, subFilter)
                val page = kotlinx.coroutines.withTimeoutOrNull(34_000L) {
                    if (sort == FeedSortFilter.TOP && topPeriod == TopPeriodFilter.CUSTOM && customRangeOverride != null) {
                        LinuxDoRepository.fetchCustomRangeTopTopics(
                            afterDate = customRangeOverride.afterDate,
                            beforeDate = customRangeOverride.beforeDate,
                            orderBy = customRangeOverride.orderBy.apiOrder,
                            categorySlug = LinuxDoRepository.resolveCategorySearchSlug(categoryId),
                            tag = tag,
                            page = 1,
                            forceRefresh = isManualRefresh
                        )
                    } else {
                        LinuxDoRepository.fetchTopicsPage(
                            path = sort.apiPath,
                            categoryId = categoryId,
                            page = 0,
                            tag = tag,
                            topPeriod = if (sort == FeedSortFilter.TOP) topPeriod.apiPeriod else null,
                            order = requestOrder
                        )
                    }
                } ?: throw ApiReadException(ApiFailureKind.Connection)
                if (requestSession == UserApiKeyAuthManager.sessionGeneration) homeReadySession = requestSession
                feed.currentPage = 0
                feed.loadedLatestOrder = requestOrder
                val fetched = page.topics
                feed.hasMoreTopics = page.hasMore
                if (fetched.isNotEmpty()) {
                    val isUnchanged = isManualRefresh &&
                        !suppressUpToDateNotice &&
                        previousTopId != null &&
                        fetched.first().id == previousTopId &&
                        fetched.first().postsCount == previousTopPostsCount
                    val filtered = if (excludedTopicId == null) fetched else fetched.filterNot { it.id == excludedTopicId }
                    topics = normalizeReadTopics(filtered)
                    feed.pendingFeedSnapshot = if (requestOrder == null) {
                        PendingFeedSnapshot(
                            baselineMaxTopicId = topics.maxOfOrNull { it.id } ?: 0,
                            newTopicsOnly = sort == FeedSortFilter.LATEST && CommunityCustomization.preferences.pendingFeedNewTopicsOnly
                        )
                    } else {
                        PendingFeedSnapshot()
                    }
                    lastTopicsSyncedAtMs = System.currentTimeMillis()
                    if (isUnchanged) {
                        feed.refreshUpToDateNotice = true
                        scope.launch {
                            delay(2200L)
                            feed.refreshUpToDateNotice = false
                        }
                    }
                    if (!(isManualRefresh && hadPreviousError) && topics.isNotEmpty() &&
                        (feedListState.firstVisibleItemIndex != 0 || feedListState.firstVisibleItemScrollOffset != 0)
                    ) {
                        feedListState.requestScrollToItem(0)
                    }
                } else {
                    topics = emptyList()
                    lastTopicsSyncedAtMs = System.currentTimeMillis()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (error: Exception) {
                val apiErr = error as? ApiReadException
                val errMsg = apiErr?.message ?: LinDoCommonCopy.LOAD_FAILED.text
                feed.feedErrorIsChallenge429 = apiErr?.isChallenge429 == true
                if (!isManualRefresh || topics.isEmpty()) {
                    topics = emptyList()
                    feed.currentPage = 0
                    feed.feedError = errMsg
                    feed.hasMoreTopics = false
                } else {
                    // 手动下拉刷新失败时保留已加载列表与真实 currentPage，避免后续下滑分页误拿旧页判空锁死 hasMoreTopics
                    feed.feedError = errMsg
                }
            } finally {
                if (isActive) feed.isLoadingTopics = false
            }
        }
    }

    fun applyPendingNewTopics() {
        val nowMs = System.currentTimeMillis()
        val snapshot = feed.pendingFeedSnapshot
        feed.pendingFeedSnapshot = PendingFeedSnapshot()
        when (val decision = resolvePendingFeedApply(snapshot, topics, nowMs)) {
            PendingFeedApplyDecision.FetchLivePageZero -> {
                scope.launch {
                    feedListState.animateScrollToItem(0)
                }
                loadTopics(isManualRefresh = true, suppressUpToDateNotice = true)
            }
            is PendingFeedApplyDecision.ApplyInstant -> {
                feed.feedGeneration++
                topics = normalizeReadTopics(decision.nextTopics)
                feed.pendingFeedSnapshot = PendingFeedSnapshot(
                    baselineMaxTopicId = topics.maxOfOrNull { it.id } ?: 0,
                    newTopicsOnly = feed.currentSort == FeedSortFilter.LATEST && CommunityCustomization.preferences.pendingFeedNewTopicsOnly
                )
                lastTopicsSyncedAtMs = nowMs
                if (decision.resetPageToZero || feed.currentPage < 0) {
                    feed.currentPage = 0
                }
                feed.hasMoreTopics = true
                scope.launch {
                    feedListState.animateScrollToItem(0)
                }
            }
        }
    }

    fun handleSelectSort(sort: FeedSortFilter) {
        if (sort == feed.currentSort) {
            if (pendingNewCount > 0) {
                applyPendingNewTopics()
            } else {
                scope.launch {
                    runCatching { feedListState.animateScrollToItem(0) }
                }
                loadTopics(sort, feed.selectedCategoryId, feed.selectedTag, feed.currentTopPeriod, isManualRefresh = true)
            }
        } else {
            LinDoDiagnosticLogger.recordBreadcrumb("UI", "filter=sort:${sort.name}")
            feed.currentSort = sort
            feed.latestSubFilter = LatestFeedSubFilter.ACTIVITY
            feed.loadedLatestOrder = null
            loadTopics(sort, feed.selectedCategoryId, feed.selectedTag, feed.currentTopPeriod, subFilter = LatestFeedSubFilter.ACTIVITY)
        }
    }

    fun handleSelectLatestSubFilter(next: LatestFeedSubFilter) {
        if (next == feed.latestSubFilter && !feed.isLoadingTopics) return
        val needsReload = requiresNetworkReloadOnSubFilterChange(
            sort = feed.currentSort,
            prevOrder = feed.loadedLatestOrder,
            nextSubFilter = next,
            hasLoadedTopics = topics.isNotEmpty() && feed.feedError == null
        )
        feed.latestSubFilter = next
        if (needsReload) {
            feed.pendingFeedSnapshot = PendingFeedSnapshot()
            loadTopics(feed.currentSort, feed.selectedCategoryId, feed.selectedTag, feed.currentTopPeriod, subFilter = next)
        } else {
            scope.launch {
                runCatching { feedListState.animateScrollToItem(0) }
            }
        }
    }

    fun loadNextPageTopics(forcePrepareRecovery: Boolean = false, automaticRecovery: Boolean = false) {
        if (feed.searchQuery.isNotBlank()) return
        if (feed.isLoadingTopics || feed.isLoadingMoreTopics || !feed.hasMoreTopics) return
        val retryingAfterError = feed.loadMoreError || forcePrepareRecovery
        if (!forcePrepareRecovery && feed.loadMoreError && feed.loadMoreErrorMessage.isSiteVerificationError()) {
            openWebPage("https://linux.do/")
            return
        }
        feed.loadMoreJob = scope.launch {
            feed.isLoadingMoreTopics = true
            feed.loadMoreError = false
            feed.loadMoreErrorIsChallenge429 = false
            try {
                if (retryingAfterError) {
                    LinuxDoRepository.prepareForManualRecovery(explicitRetry = !automaticRecovery)
                }
                val nextPage = feed.currentPage + 1
                val activeCustomRange = feed.customTopRangeConfig
                val page = if (feed.currentSort == FeedSortFilter.TOP && feed.currentTopPeriod == TopPeriodFilter.CUSTOM && activeCustomRange != null) {
                    LinuxDoRepository.fetchCustomRangeTopTopics(
                        afterDate = activeCustomRange.afterDate,
                        beforeDate = activeCustomRange.beforeDate,
                        orderBy = activeCustomRange.orderBy.apiOrder,
                        categorySlug = LinuxDoRepository.resolveCategorySearchSlug(feed.selectedCategoryId),
                        tag = feed.selectedTag,
                        page = nextPage + 1
                    )
                } else {
                    LinuxDoRepository.fetchTopicsPage(
                        path = feed.currentSort.apiPath,
                        categoryId = feed.selectedCategoryId,
                        page = nextPage,
                        tag = feed.selectedTag,
                        topPeriod = if (feed.currentSort == FeedSortFilter.TOP) feed.currentTopPeriod.apiPeriod else null,
                        order = resolveFeedRequestOrderParam(feed.currentSort, feed.latestSubFilter)
                    )
                }
                val existingIds = topics.mapTo(HashSet()) { it.id }
                topics = topics + normalizeReadTopics(page.topics.filter { existingIds.add(it.id) })
                feed.currentPage = nextPage
                feed.hasMoreTopics = page.hasMore
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (err: Throwable) {
                val apiErr = err as? ApiReadException
                feed.loadMoreErrorMessage = apiErr?.message?.takeIf { it.isNotBlank() }
                    ?: LinDoCommonCopy.NETWORK_ERROR.text
                feed.loadMoreErrorIsChallenge429 = apiErr?.isChallenge429 == true
                feed.loadMoreError = true
            } finally {
                feed.isLoadingMoreTopics = false
            }
        }
    }

    fun syncUpdatedTopicDetail(updated: TopicDetailModel) {
        if (updated.loadError == null && updated.posts.isNotEmpty()) {
            topicDetailUiCache[updated.id] = System.currentTimeMillis() to updated
            while (topicDetailUiCache.size > 28) {
                val eldestKey = topicDetailUiCache.keys.firstOrNull() ?: break
                topicDetailUiCache.remove(eldestKey)
            }
        }
        if (feed.activeTopicSummary?.id == updated.id) {
            feed.activeTopicDetail = updated
            feed.activeTopicSummary = feed.activeTopicSummary?.let { cur ->
                cur.copy(
                    title = updated.title.ifBlank { cur.title },
                    categoryId = updated.categoryId.takeIf { it > 0 } ?: cur.categoryId,
                    categoryName = updated.categoryName.ifBlank { cur.categoryName },
                    categoryColorHex = updated.categoryColorHex.ifBlank { cur.categoryColorHex },
                    tags = updated.tags,
                    postsCount = maxOf(cur.postsCount, updated.postsCount)
                )
            }
        }
        topics = topics.map { item ->
            if (item.id == updated.id) {
                item.copy(
                    title = updated.title.ifBlank { item.title },
                    categoryId = updated.categoryId.takeIf { it > 0 } ?: item.categoryId,
                    categoryName = updated.categoryName.ifBlank { item.categoryName },
                    categoryColorHex = updated.categoryColorHex.ifBlank { item.categoryColorHex },
                    tags = updated.tags,
                    postsCount = maxOf(item.postsCount, updated.postsCount)
                )
            } else item
        }
    }

    fun appendLiveReplies(topicId: Int, posts: List<PostItemModel>) {
        val current = feed.activeTopicDetail?.takeIf { feed.activeTopicSummary?.id == topicId && it.id == topicId } ?: return
        val merged = do_.linux.lindo.core.model.TopicTailRefresh.mergeLiveReplies(current, posts)
        if (merged !== current) syncUpdatedTopicDetail(merged)
    }

    fun openTopic(
        topic: TopicSummary,
        targetPostNumber: Int? = null,
        isManualRetry: Boolean = false,
        bypassCache: Boolean = false,
        bypassComposerGuard: Boolean = false,
        returnSheet: MobileDetailReturnSheet? = null,
        resumeTab: Boolean = false,
        focusPostFooter: Boolean = false,
        automaticRecovery: Boolean = false,
        pushBackStack: Boolean = false,
        explicitRestoredView: OpenTopicView? = null
    ) {
        if (topic.id <= 0) return
        if (!isAuthorized && topic.categoryId > 0) {
            val catMeta = LinuxDoRepository.findCategoryById(topic.categoryId)
            if (shouldGateCategoryForGuest(isAuthorized = false, category = catMeta)) {
                requestGuestLogin(
                    title = LinDoAuthCopy.GUEST_RESTRICTED_TOPIC_TITLE.format(catMeta!!.displayName),
                    subtitle = LinDoAuthCopy.GUEST_RESTRICTED_TOPIC_SUBTITLE.text
                )
                return
            }
        }
        if (
            !isManualRetry &&
            !bypassCache &&
            targetPostNumber == null &&
            isWideLayout &&
            feed.currentTab == MainTab.HOME &&
            feed.activeTopicSummary?.id == topic.id &&
            feed.activeTopicDetail != null &&
            feed.activeTopicDetail?.loadError == null &&
            feed.activeTopicDetail?.unavailable != true
        ) {
            return
        }
        if (!bypassComposerGuard && feed.activeTopicSummary != null && feed.activeTopicSummary?.id != topic.id) {
            readerComposerExitInterceptor.guardNavigation {
                openTopic(
                    topic = topic,
                    targetPostNumber = targetPostNumber,
                    isManualRetry = isManualRetry,
                    bypassCache = bypassCache,
                    bypassComposerGuard = true,
                    returnSheet = returnSheet,
                    resumeTab = resumeTab,
                    automaticRecovery = automaticRecovery,
                    focusPostFooter = focusPostFooter,
                    pushBackStack = pushBackStack,
                    explicitRestoredView = explicitRestoredView
                )
            }
            return
        }
        val prevActive = feed.activeTopicSummary
        if (pushBackStack && prevActive != null && prevActive.id != topic.id) {
            topicBackStack.push(
                TopicReaderBackStack.Entry(
                    summary = prevActive,
                    view = activePositionStore.view(prevActive.id),
                    floor = activePositionStore.floor(prevActive.id),
                    returnSheet = feed.mobileDetailReturnSheet
                )
            )
        } else if (explicitRestoredView == null && !pushBackStack && !isManualRetry && !automaticRecovery && prevActive?.id != topic.id) {
            topicBackStack.clear()
        }
        val effectiveTargetFloor = targetPostNumber?.takeIf { it > 0 } ?: if (focusPostFooter) 1 else null
        val openFloorPlan = do_.linux.lindo.core.site.resolveTopicOpenFloor(
            explicitTargetFloor = effectiveTargetFloor,
            isManualRetry = isManualRetry,
            bypassCache = bypassCache,
            openTabFloor = openTabs?.floor(topic.id),
            rememberReadingFloor = CommunityCustomization.preferences.rememberReadingFloor,
            localLastViewedFloor = do_.linux.lindo.core.site.TopicLastViewedFloorStore.get(topic.id),
            serverLastReadFloor = if (isAuthorized) LinuxDoRepository.getServerConfirmedReadFloor(topic.id) else null,
            topicHighestPostNumber = maxOf(topic.highestPostNumber, topic.postsCount)
        )
        val destinationFloor = openFloorPlan.targetFloor
        val resumedFromHistory = openFloorPlan.resumedFromHistory && !focusPostFooter && destinationFloor != null && destinationFloor > 1
        readerClosed = false
        isReaderPaneCollapsed = false
        readerManuallyCollapsed = false
        readerManuallyExpanded = false
        openTabs?.open(topic)
        if (openTabs == null) {
            backStackPositionTracker.retainOnly(setOf(topic.id) + topicBackStack.topicIds())
            backStackPositionTracker.open(topic)
        }
        val hadDetailError = feed.activeTopicSummary?.id == topic.id && feed.activeTopicDetail?.loadError != null
        val wasMobileShowingDetail = feed.mobileShowingDetail
        feed.detailLoadJob?.cancel()
        val preDismissTab = feed.currentTab
        // Dismiss any full-screen overlay sheets so the Topic Reader is never hidden underneath (C5)
        dismissCoveringSheets()
        if (returnSheet != null) {
            if (isWideLayout && preDismissTab != MainTab.HOME) {
                feed.returnOriginTab = preDismissTab
            } else if (!isWideLayout) {
                feed.returnOriginTab = null
            }
            feed.mobileDetailReturnSheet = returnSheet
        } else if (explicitRestoredView != null || pushBackStack) {
            // Preserve existing mobileDetailReturnSheet across in-reader back stack transitions
        } else if (isWideLayout || !wasMobileShowingDetail) {
            feed.mobileDetailReturnSheet = null
            feed.returnOriginTab = null
        }
        val savedView = explicitRestoredView ?: if (resumeTab) openTabs?.view(topic.id) else null
        resumedTabView = savedView
        if (savedView != null) {
            feed.targetFloorJumpNonce++
            feed.activeTopicSummary = topic
            feed.activeTargetPostNumber = null
            feed.activeResumedFromHistory = false
            feed.activeTargetFocusFooter = false
            feed.activeTopicDetail = savedView.detail
            feed.isLoadingDetail = false
            if (isWideLayout) feed.currentTab = MainTab.HOME
            feed.mobileShowingDetail = true
            return
        }
        val nowOpenMs = System.currentTimeMillis()
        if (!isManualRetry && !bypassCache && !hadDetailError && !focusPostFooter) {
            val cachedEntry = topicDetailUiCache[topic.id]
            val cacheSatisfiesTarget = cachedEntry != null && (
                if (destinationFloor == null || destinationFloor <= 1) {
                    cachedEntry.second.posts.any { it.postNumber == 1 }
                } else {
                    cachedEntry.second.posts.any { it.postNumber == destinationFloor }
                }
                )
            if (cachedEntry != null &&
                cacheSatisfiesTarget &&
                nowOpenMs - cachedEntry.first <= 90_000L &&
                cachedEntry.second.loadError == null &&
                cachedEntry.second.posts.isNotEmpty()
            ) {
                if (isAuthorized && UserApiKeyAuthManager.isAuthorized()) {
                    ScreenTrackEngine.markTopicVisitedLocally(
                        topicId = topic.id,
                        initialFloor = cachedEntry.second.lastReadPostNumber ?: 0
                    )
                }
                LinDoDiagnosticLogger.recordBreadcrumb(
                    "Nav",
                    "openTopic(topicId=${topic.id}, cacheHit=true, resumed=$resumedFromHistory, hasTargetFloor=${destinationFloor != null})"
                )
                feed.targetFloorJumpNonce++
                feed.activeTopicSummary = topic
                feed.activeTargetPostNumber = destinationFloor
                feed.activeResumedFromHistory = resumedFromHistory
                feed.activeTargetFocusFooter = false
                feed.activeTopicDetail = cachedEntry.second
                feed.isLoadingDetail = false
                if (isWideLayout) feed.currentTab = MainTab.HOME
                feed.mobileShowingDetail = true
                return
            }
        }
        val keepReader = isManualRetry && (isWideLayout || wasMobileShowingDetail) && feed.activeTopicSummary?.id == topic.id && feed.activeTopicDetail?.posts?.isNotEmpty() == true
        if (!keepReader) {
            feed.targetFloorJumpNonce++
            feed.activeTopicDetail = null
        }
        feed.activeTopicSummary = topic
        feed.activeTargetPostNumber = destinationFloor
        feed.activeResumedFromHistory = resumedFromHistory
        feed.activeTargetFocusFooter = focusPostFooter
        LinDoDiagnosticLogger.recordBreadcrumb(
            "Nav",
            "openTopic(topicId=${topic.id}, cacheHit=false, resumed=$resumedFromHistory, hasTargetFloor=${destinationFloor != null}, retry=$isManualRetry)"
        )
        if (isWideLayout) feed.currentTab = MainTab.HOME
        feed.mobileShowingDetail = true
        val prevOpenMs = lastTopicOpenDispatchedAtMs
        lastTopicOpenDispatchedAtMs = nowOpenMs
        val openSessionGen = UserApiKeyAuthManager.sessionGeneration
        feed.detailLoadJob = scope.launch {
            val thisJob = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
            feed.isLoadingDetail = true
            try {
                if (!isManualRetry && !hadDetailError && prevOpenMs > 0L && nowOpenMs - prevOpenMs < 320L) {
                    delay(95L)
                }
                if (UserApiKeyAuthManager.sessionGeneration != openSessionGen) return@launch
                if (isManualRetry || hadDetailError) {
                    LinuxDoRepository.prepareForManualRecovery(explicitRetry = isManualRetry && !automaticRecovery)
                }
                val dispatchNowMs = System.currentTimeMillis()
                val shouldTrackVisit = isAuthorized && (isManualRetry || dispatchNowMs - lastTopicVisitTrackedAtMs >= 1_800L)
                if (shouldTrackVisit) {
                    lastTopicVisitTrackedAtMs = dispatchNowMs
                }
                val result = LinuxDoRepository.fetchTopicDetail(
                    topicId = topic.id,
                    summaryFallback = topic,
                    trackVisit = shouldTrackVisit,
                    targetPostNumber = destinationFloor
                )
                if (UserApiKeyAuthManager.sessionGeneration != openSessionGen) return@launch
                val fellBackFromMissingFloor = result.unavailable && destinationFloor != null && destinationFloor > 1
                val loaded = if (fellBackFromMissingFloor) {
                    LinuxDoRepository.fetchTopicDetail(topicId = topic.id, summaryFallback = topic, trackVisit = false)
                } else result
                if (UserApiKeyAuthManager.sessionGeneration != openSessionGen) return@launch
                if (fellBackFromMissingFloor && !loaded.unavailable) {
                    feed.activeTargetPostNumber = null
                    feed.activeResumedFromHistory = false
                    do_.linux.lindo.core.site.TopicLastViewedFloorStore.remove(topic.id, persistNow = true)
                }
                if (!loaded.unavailable && loaded.loadError == null && loaded.posts.isNotEmpty()) {
                    val nowCacheMs = System.currentTimeMillis()
                    val existingCache = topicDetailUiCache[topic.id]
                    val mergedToCache = if (existingCache != null &&
                        nowCacheMs - existingCache.first <= 90_000L &&
                        existingCache.second.loadError == null &&
                        existingCache.second.posts.isNotEmpty()
                    ) {
                        loaded.copy(posts = mergeTopicPosts(existingCache.second.posts, loaded.posts))
                    } else {
                        loaded
                    }
                    topicDetailUiCache[topic.id] = nowCacheMs to mergedToCache
                    while (topicDetailUiCache.size > 28) {
                        val eldestKey = topicDetailUiCache.keys.firstOrNull() ?: break
                        topicDetailUiCache.remove(eldestKey)
                    }
                }
                if (!loaded.unavailable) {
                    if (loaded.loadError == null && loaded.posts.isNotEmpty() && isAuthorized && UserApiKeyAuthManager.isAuthorized()) {
                        ScreenTrackEngine.markTopicVisitedLocally(
                            topicId = topic.id,
                            initialFloor = loaded.lastReadPostNumber ?: 0
                        )
                    }
                    val refreshedHighest = maxOf(
                        topic.highestPostNumber,
                        loaded.highestPostNumber ?: 0,
                        loaded.postsCount
                    )
                    if (refreshedHighest > topic.highestPostNumber || loaded.postsCount > topic.postsCount) {
                        topics = topics.map {
                            if (it.id == topic.id) {
                                it.copy(
                                    postsCount = maxOf(it.postsCount, loaded.postsCount),
                                    highestPostNumber = maxOf(it.highestPostNumber, refreshedHighest)
                                )
                            } else it
                        }
                    }
                }
                if (feed.activeTopicSummary?.id == topic.id && !(keepReader && loaded.loadError != null)) feed.activeTopicDetail = loaded
            } finally {
                if (feed.detailLoadJob === thisJob || feed.detailLoadJob?.isActive != true) {
                    feed.isLoadingDetail = false
                }
            }
        }
    }

    fun popTopicBackStack(): Boolean {
        if (!topicBackStack.isNotEmpty) return false
        readerComposerExitInterceptor.guardNavigation {
            val prev = topicBackStack.pop() ?: return@guardNavigation
            feed.mobileDetailReturnSheet = prev.returnSheet
            openTopic(
                topic = prev.summary,
                targetPostNumber = if (prev.view == null) prev.floor else null,
                bypassComposerGuard = true,
                returnSheet = prev.returnSheet,
                explicitRestoredView = prev.view
            )
        }
        return true
    }

    fun closeTopic(id: Int) {
        if (feed.activeTopicSummary?.id != id) {
            openTabs?.remove(id)
            topicBackStack.removeTopic(id)
            return
        }
        readerComposerExitInterceptor.guardNavigation {
            topicBackStack.clear()
            val topics = openTabs?.topics
            val index = topics?.indexOfFirst { it.id == id } ?: -1
            val neighbour = if (topics != null && index >= 0) topics.getOrNull(index + 1) ?: topics.getOrNull(index - 1) else null
            openTabs?.remove(id)
            if (openTabs == null) backStackPositionTracker.clearAll()
            if (neighbour != null) {
                openTopic(neighbour, bypassComposerGuard = true, resumeTab = true)
            } else {
                readerClosed = true
                feed.detailLoadJob?.cancel()
                resumedTabView = null
                feed.activeTopicSummary = null
                feed.activeTopicDetail = null
                feed.activeTargetPostNumber = null
                feed.isLoadingDetail = false
                isFeedPaneCollapsed = false
                collapseEmptyReaderPane()
                if (feed.mobileShowingDetail) closeMobileTopicDetail()
            }
        }
    }

    fun performCloseAllTopics() {
        readerComposerExitInterceptor.guardNavigation {
            topicBackStack.clear()
            openTabs?.clearAll()
            backStackPositionTracker.clearAll()
            readerClosed = true
            feed.detailLoadJob?.cancel()
            resumedTabView = null
            feed.activeTopicSummary = null
            feed.activeTopicDetail = null
            feed.activeTargetPostNumber = null
            feed.isLoadingDetail = false
            isFeedPaneCollapsed = false
            collapseEmptyReaderPane()
            if (feed.mobileShowingDetail) closeMobileTopicDetail()
        }
    }
    fun requestCloseAllTopics() {
        val openIds = openTabs?.topics?.mapTo(hashSetOf()) { it.id }.orEmpty()
        if (openIds.isEmpty()) return
        val owner = currentUser?.username.orEmpty()
        val hasSavedDraft = owner.isNotBlank() &&
            do_.linux.lindo.core.compose.LocalComposerDrafts.all(owner).any { d ->
                d.topicId != null && d.topicId in openIds && d.hasContent
            }
        if (hasSavedDraft) {
            overlays.showCloseAllTabsConfirm = true
        } else {
            performCloseAllTopics()
        }
    }

    val closeSingleTopic: (() -> Unit)? = feed.activeTopicSummary?.takeUnless { keepOpenTopics }?.let { topic ->
        { closeTopic(topic.id) }
    }
    val topicBar: (@Composable (Int?) -> Unit)? = openTabs?.let { tabs ->
        { activeId ->
            OpenTopicBar(
                tabs = tabs,
                activeId = activeId,
                select = { openTopic(it, resumeTab = true) },
                close = ::closeTopic,
                closeAll = ::requestCloseAllTopics
            )
        }
    }

    fun switchMainTabSafely(targetTab: MainTab, fromNavigation: Boolean = true) {
        val hadCoveringProfileSubPage =
            overlays.showMyTopicsSheet ||
                overlays.showActivitiesSheet ||
                overlays.showBookmarksSheet ||
                overlays.showReadHistorySheet ||
                overlays.showCloudDraftsSheet ||
                overlays.showFollowSheet ||
                overlays.showAboutSheet ||
                overlays.showDebugDiagnosticsSheet ||
                overlays.showBadgesCenterSheet ||
                overlays.showAppIconPage ||
                overlays.activeProfileSettingsGroup != null
        if (fromNavigation && hadCoveringProfileSubPage) {
            dismissCoveringSheets()
        }
        if (fromNavigation && targetTab != feed.currentTab) {
            if (feed.currentTab == MainTab.MESSAGES) {
                messageLists.markLeftMessagesTab()
            }
            feed.mobileDetailReturnSheet = null
            feed.returnOriginTab = null
        }
        if (fromNavigation && isAuthorized && targetTab == MainTab.MESSAGES) {
            messageLists.reselectNonce++
        }
        if (feed.currentTab == targetTab) {
            if (!isWideLayout && feed.mobileShowingDetail) {
                feed.mobileShowingDetail = false
                feed.mobileDetailReturnSheet = null
                lastHomeTabTapAtMs = 0L
                return
            }
            feed.mobileDetailReturnSheet = null
            if (isFeedPaneCollapsed) isFeedPaneCollapsed = false
            if (targetTab == MainTab.PROFILE && !hadCoveringProfileSubPage) {
                if (profileList.firstVisibleItemIndex > 0 || profileList.firstVisibleItemScrollOffset > 0) {
                    scope.launch { runCatching { profileList.animateScrollToItem(0) } }
                }
            } else if (targetTab == MainTab.HOME) {
                val nowMs = System.currentTimeMillis()
                val isDoubleTap = lastHomeTabTapAtMs > 0L &&
                    (nowMs - lastHomeTabTapAtMs) <= MAIN_TAB_DOUBLE_TAP_WINDOW_MS &&
                    (nowMs - lastHomeDoubleRefreshAtMs) >= HOME_TAB_DOUBLE_TAP_COOLDOWN_MS
                if (isDoubleTap) {
                    lastHomeTabTapAtMs = 0L
                    lastHomeDoubleRefreshAtMs = nowMs
                    if (pendingNewCount > 0) {
                        applyPendingNewTopics()
                    } else {
                        scope.launch {
                            runCatching { feedListState.animateScrollToItem(0) }
                        }
                        loadTopics(
                            feed.currentSort,
                            feed.selectedCategoryId,
                            feed.selectedTag,
                            feed.currentTopPeriod,
                            isManualRefresh = true
                        )
                    }
                } else {
                    lastHomeTabTapAtMs = nowMs
                    if (feedListState.firstVisibleItemIndex > 0 || feedListState.firstVisibleItemScrollOffset > 0) {
                        scope.launch {
                            runCatching { feedListState.animateScrollToItem(0) }
                        }
                    }
                }
            } else if (isReaderPaneCollapsed && feed.activeTopicSummary != null) {
                isReaderPaneCollapsed = false
            }
            return
        }
        lastHomeTabTapAtMs = 0L
        if (isWideLayout && feed.currentTab == MainTab.HOME) {
            readerComposerExitInterceptor.guardNavigation {
                LinDoDiagnosticLogger.recordBreadcrumb("UI", "tab=${targetTab.name}")
                feed.mobileShowingDetail = false
                feed.mobileDetailReturnSheet = null
                feed.currentTab = targetTab
            }
        } else {
            LinDoDiagnosticLogger.recordBreadcrumb("UI", "tab=${targetTab.name}")
            if (isWideLayout && targetTab == MainTab.HOME) {
                resumedTabView = feed.activeTopicSummary?.let { activePositionStore.view(it.id) }
            }
            feed.mobileShowingDetail = false
            feed.mobileDetailReturnSheet = null
            feed.currentTab = targetTab
        }
    }

    LaunchedEffect(isWideLayout) {
        if (isWideLayout && feed.mobileShowingDetail && feed.activeTopicSummary != null && feed.currentTab != MainTab.HOME) {
            feed.mobileDetailReturnSheet = null
            feed.currentTab = MainTab.HOME
        }
    }

    DisposableEffect(Unit) {
        val prevCallback = UserApiKeyAuthManager.onAuthStateChanged
        UserApiKeyAuthManager.onAuthStateChanged = {
            if (UserApiKeyAuthManager.pendingOtpToken != null) otpExchangeInProgress = true
            prevCallback?.invoke()
            authVersion++
        }
        val prevNetRestore = UserApiKeyAuthManager.onNetworkRestored
        UserApiKeyAuthManager.onNetworkRestored = {
            prevNetRestore?.invoke()
            networkRestoreVersion++
        }
        val prevUnreadCallback = UserApiKeyAuthManager.onUnreadCountChanged
        UserApiKeyAuthManager.onUnreadCountChanged = { count ->
            prevUnreadCallback?.invoke(count)
            scope.launch {
                liveUnreadNotificationCount = count
            }
        }
        onDispose {
            UserApiKeyAuthManager.onAuthStateChanged = prevCallback
            UserApiKeyAuthManager.onNetworkRestored = prevNetRestore
            UserApiKeyAuthManager.onUnreadCountChanged = prevUnreadCallback
        }
    }

    // 平台站点验证 / verifySession ⇄ UI 桥：需人工确认时原位展开验证面板并可 await 结果；完成后自动重试视图
    DisposableEffect(hasEmbeddedWebLogin) {
        PlatformSessionRecovery.openEmbeddedVerifyModal = { onResult ->
            val target = "https://linux.do/challenge#lindo-verify"
            if (PlatformSessionRecovery.forumConnection.stage != ForumConnectionStage.Idle ||
                (overlays.activeWebLoginUrl != null && overlays.activeWebLoginUrl != target)
            ) {
                onResult(VerificationDialogResult.Unavailable)
            } else {
                verifyWaiters.add(onResult)
                if (overlays.activeWebLoginUrl != target) {
                    PlatformWebLoginHost.armOneShotForceRefresh(false)
                    overlays.pendingVerifyTargetUrl = target
                    if (hasEmbeddedWebLogin) openEmbeddedPage(target) else overlays.showSiteVerifySheet = true
                    overlays.networkOpenedPageGeneration = overlays.embeddedPageGeneration
                }
            }
            val generation = overlays.embeddedPageGeneration
            val detach: () -> Unit = {
                if (verifyWaiters.remove(onResult) && verifyWaiters.isEmpty() && generation == overlays.networkOpenedPageGeneration) {
                    if (overlays.activeWebLoginUrl == target) overlays.activeWebLoginUrl = null
                    overlays.showSiteVerifySheet = false
                }
            }
            detach
        }
        PlatformSessionRecovery.onSilentVerifyPassed = {
            do_.linux.lindo.core.network.NetworkPolicyEngine.clearVerifyAttentionAndSnooze()
            PlatformSessionRecovery.verifyPillVisible = false
            overlays.lastSiteVerifiedAtMs = System.currentTimeMillis()
            siteVerificationRestoreVersion++
        }
        PlatformSessionRecovery.onBridgeVerified = { autoReplaying, refreshBlocked ->
            do_.linux.lindo.core.network.NetworkPolicyEngine.clearVerifyAttentionAndSnooze()
            PlatformSessionRecovery.verifyPillVisible = false
            val detailVisible = (feed.mobileShowingDetail && !isWideLayout) || (isWideLayout && feed.currentTab == MainTab.HOME)
            val detailSettledBlocked = detailVisible &&
                feed.activeTopicSummary != null &&
                !feed.isLoadingDetail &&
                feed.activeTopicDetail?.let {
                    it.loadError.isVerificationRecoverableError(it.loadErrorIsChallenge429)
                } == true
            val feedSettledBlocked = feed.currentTab == MainTab.HOME &&
                (isWideLayout || !feed.mobileShowingDetail) &&
                !feed.isLoadingTopics &&
                feed.feedError.isVerificationRecoverableError(feed.feedErrorIsChallenge429)
            val loadMoreSettledBlocked = feed.currentTab == MainTab.HOME &&
                (isWideLayout || !feed.mobileShowingDetail) &&
                feed.loadMoreError &&
                !feed.isLoadingMoreTopics &&
                feed.loadMoreErrorMessage.isVerificationRecoverableError(feed.loadMoreErrorIsChallenge429)
            val hasSettledBlockedSurface = detailSettledBlocked || feedSettledBlocked || loadMoreSettledBlocked
            if (autoReplaying || !refreshBlocked) {
                // Rust 1x auto-replay is already in flight: only recover another visible surface
                // already sitting in a settled verification error, avoiding a post-verify 2x burst.
                if (hasSettledBlockedSurface) {
                    siteVerificationRestoreVersion++
                }
                scope.launch {
                    delay(800L)
                    overlays.lastSiteVerifiedAtMs = System.currentTimeMillis()
                }
            } else {
                overlays.lastSiteVerifiedAtMs = System.currentTimeMillis()
                siteVerificationRestoreVersion++
            }
        }
        PlatformSessionRecovery.dismissStaleVerifyModalOnLongResume = {
            PlatformSessionRecovery.onDismissBridgeModal?.invoke()
            if (overlays.activeWebLoginUrl?.let { do_.linux.lindo.core.network.webPagePurpose(it) } ==
                do_.linux.lindo.core.network.WebPagePurpose.VERIFICATION || overlays.showSiteVerifySheet || verifyWaiters.isNotEmpty()) {
                if (overlays.activeWebLoginUrl?.let { do_.linux.lindo.core.network.webPagePurpose(it) } ==
                    do_.linux.lindo.core.network.WebPagePurpose.VERIFICATION) overlays.activeWebLoginUrl = null
                overlays.showSiteVerifySheet = false
                PlatformWebLoginHost.armOneShotForceRefresh(false)
                finishVerifyWaiters(VerificationDialogResult.Expired)
            }
        }
        onDispose {
            finishVerifyWaiters(VerificationDialogResult.Expired)
            PlatformSessionRecovery.openEmbeddedVerifyModal = null
            PlatformSessionRecovery.onSilentVerifyPassed = null
            PlatformSessionRecovery.onBridgeVerified = null
            PlatformSessionRecovery.dismissStaleVerifyModalOnLongResume = null
        }
    }

    LaunchedEffect(networkRestoreVersion) {
        if (networkRestoreVersion == 0) return@LaunchedEffect
        if (LinuxDoRepository.isRateLimitedNow() ||
            LinuxDoRepository.isChallengeCooldownActive() ||
            NetworkRecoveryPolicy.verifying
        ) {
            return@LaunchedEffect
        }
        val shouldRetryLoadMore = feed.loadMoreError && isSafeCanaryRecoverableError(feed.loadMoreErrorMessage)
        val hasRecoverableFeedError = (isAuthorized || isGuestMode) && !feed.isLoadingTopics && isSafeCanaryRecoverableError(feed.feedError)
        val currentSummary = feed.activeTopicSummary
        val currentDetailErr = feed.activeTopicDetail?.loadError
        val hasRecoverableDetailError = (isAuthorized || isGuestMode) &&
            (feed.mobileShowingDetail || isWideLayout) &&
            currentSummary != null &&
            !feed.isLoadingDetail &&
            feed.activeTopicDetail?.posts.isNullOrEmpty() &&
            isSafeCanaryRecoverableError(currentDetailErr)

        val canRetryLoadMore = shouldRetryLoadMore && (isAuthorized || isGuestMode) && !feed.isLoadingTopics && !feed.isLoadingMoreTopics && topics.isNotEmpty()
        val hadRecoverableForegroundError = hasRecoverableDetailError || hasRecoverableFeedError || canRetryLoadMore

        // 错峰恢复：先只恢复用户当前眼睛正在看的 1 个主视图，彻底避免切网瞬间齐射 4~6 个请求触发 Cloudflare 429 限流
        when {
            hasRecoverableDetailError -> {
                currentSummary?.let { openTopic(it, feed.activeTargetPostNumber, isManualRetry = true, automaticRecovery = true) }
            }
            hasRecoverableFeedError -> {
                if (topics.isNotEmpty()) feed.feedError = null
                loadTopics(feed.currentSort, feed.selectedCategoryId, feed.selectedTag, feed.currentTopPeriod, isManualRefresh = true, automaticRecovery = true)
            }
            canRetryLoadMore -> {
                feed.loadMoreError = false
                feed.loadMoreErrorMessage = LinDoCommonCopy.NETWORK_ERROR.text
                loadNextPageTopics(forcePrepareRecovery = true, automaticRecovery = true)
            }
        }

        // 无前台待恢复错误时不在切网后主动发起后台请求（避免新 IP 下携带旧 cf_clearance 触发 403/429）；
        // 仅在刚恢复了前台报错后延后 1.8s 温和同步未读通知，且遇限流/验证自动让路。
        if (!hadRecoverableForegroundError) return@LaunchedEffect
        kotlinx.coroutines.delay(1_800L)
        if (LinuxDoRepository.isRateLimitedNow() ||
            LinuxDoRepository.isChallengeCooldownActive() ||
            NetworkRecoveryPolicy.verifying
        ) {
            return@LaunchedEffect
        }
        if (isAuthorized && feed.feedError == null) {
            syncUnreadNotificationsNow(background = true, force = false)
        }
    }

    // Observe a reading context for its lifetime. Clearing an error while fetching must not
    // cancel the retry loop and give the same failed read a fresh three-attempt budget.
    LaunchedEffect(
        UserApiKeyAuthManager.sessionGeneration, isAuthorized, isGuestMode, feed.currentTab,
        feed.activeTopicSummary?.id, feed.activeTargetPostNumber, feed.mobileShowingDetail, isWideLayout,
        feed.selectedCategoryId, feed.selectedTag, feed.currentSort, feed.currentTopPeriod, feed.currentPage
    ) {
        if (!isAuthorized && !isGuestMode) return@LaunchedEffect
        fun failedRead(): RecoverableRead? = when {
            (feed.mobileShowingDetail || isWideLayout) && feed.activeTopicSummary != null &&
                feed.activeTopicDetail?.posts.isNullOrEmpty() &&
                isSafeCanaryRecoverableError(feed.activeTopicDetail?.loadError) -> RecoverableRead.TOPIC
            feed.currentTab == MainTab.HOME && isSafeCanaryRecoverableError(feed.feedError) -> RecoverableRead.FEED
            feed.currentTab == MainTab.HOME && feed.loadMoreError && topics.isNotEmpty() &&
                isSafeCanaryRecoverableError(feed.loadMoreErrorMessage) -> RecoverableRead.NEXT_PAGE
            else -> null
        }
        observeReadRecovery(::failedRead) { target, attempt ->
            androidx.compose.runtime.snapshotFlow {
                !feed.isLoadingTopics && !feed.isLoadingMoreTopics && !feed.isLoadingDetail
            }.first { it }
            if (failedRead() != target || !do_.linux.lindo.core.connect.UserPresenceService.isForeground ||
                overlays.activeWebLoginUrl != null || overlays.showSiteVerifySheet || NetworkRecoveryPolicy.verifying ||
                LinuxDoRepository.isRateLimitedNow() || LinuxDoRepository.isChallengeCooldownActive()
            ) return@observeReadRecovery false
            LinDoDiagnosticLogger.info(
                DiagnosticCategory.NETWORK, "RecoveryCanary",
                "Single-flight auto-recovery probe ($target, topic=${feed.activeTopicSummary?.id}, attempt=$attempt/3)"
            )
            val job = when (target) {
                RecoverableRead.TOPIC -> {
                    feed.activeTopicSummary?.let { openTopic(it, feed.activeTargetPostNumber, isManualRetry = true, automaticRecovery = true) }
                    feed.detailLoadJob
                }
                RecoverableRead.FEED -> {
                    loadTopics(feed.currentSort, feed.selectedCategoryId, feed.selectedTag, feed.currentTopPeriod, isManualRefresh = true, automaticRecovery = true)
                    feed.loadTopicsJob
                }
                RecoverableRead.NEXT_PAGE -> {
                    loadNextPageTopics(forcePrepareRecovery = true, automaticRecovery = true)
                    feed.loadMoreJob
                }
            }
            job?.join()
            failedRead() == target
        }
    }

    LaunchedEffect(siteVerificationRestoreVersion) {
        if (siteVerificationRestoreVersion == 0) return@LaunchedEffect
        if ((!isAuthorized && !isGuestMode) || LinuxDoRepository.hasActiveServerRateLimitWait()) return@LaunchedEffect
        val summary = feed.activeTopicSummary
        val detailNeedsReload = feed.activeTopicDetail?.let { detail ->
            detail.loadError.isVerificationRecoverableError(detail.loadErrorIsChallenge429)
        } == true
        val feedNeedsReload = feed.feedError.isVerificationRecoverableError(feed.feedErrorIsChallenge429)
        val loadMoreNeedsReload = feed.loadMoreErrorMessage.isVerificationRecoverableError(feed.loadMoreErrorIsChallenge429)
        val detailVisible = (feed.mobileShowingDetail && !isWideLayout) || (isWideLayout && feed.currentTab == MainTab.HOME)
        val reloadDetail = detailVisible && summary != null && !feed.isLoadingDetail && detailNeedsReload
        val reloadFeed = feed.currentTab == MainTab.HOME && (isWideLayout || !feed.mobileShowingDetail) && !feed.isLoadingTopics && feedNeedsReload
        val reloadLoadMore = feed.currentTab == MainTab.HOME && !reloadFeed && (isWideLayout || !feed.mobileShowingDetail) && feed.loadMoreError && !feed.isLoadingMoreTopics && loadMoreNeedsReload
        if (reloadDetail) {
            openTopic(summary!!, feed.activeTargetPostNumber, isManualRetry = true, automaticRecovery = true)
        }
        if (reloadFeed || reloadLoadMore) {
            if (reloadDetail) {
                val read = feed.detailLoadJob
                read?.join()
                if (read !== feed.detailLoadJob || feed.currentTab != MainTab.HOME ||
                    feed.activeTopicDetail?.loadError != null || LinuxDoRepository.isRateLimitedNow() ||
                    LinuxDoRepository.isChallengeCooldownActive() || NetworkRecoveryPolicy.verifying
                ) return@LaunchedEffect
            }
            if (reloadFeed) {
                loadTopics(feed.currentSort, feed.selectedCategoryId, feed.selectedTag, feed.currentTopPeriod, isManualRefresh = true, automaticRecovery = true)
            } else if (reloadLoadMore) {
                loadNextPageTopics(forcePrepareRecovery = true, automaticRecovery = true)
            }
        }
    }

    // Auth notifications are emitted during OTP redemption (including profile
    // hydration). A LaunchedEffect(authVersion) cancels its own exchange at that
    // point. Collect serially in a stable effect instead of restarting the job.
    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { authVersion to UserApiKeyAuthManager.authStateTick.value }.collect {
            val otp = UserApiKeyAuthManager.consumePendingOtpToken() ?: return@collect
            otpExchangeInProgress = true
            try {
                val platformOwnsVerification = UserApiKeyAuthManager.platformHandlesChallengeAndRateLimit
                if (UserApiKeyAuthManager.isAuthorized() && !SavedAccounts.adding) SavedAccounts.beginAdd()
                if (otp.isNotBlank() && hasEmbeddedWebLogin && platformOwnsVerification) {
                    if (!SavedAccounts.adding) UserApiKeyAuthManager.onPrepareFreshAuthExchange?.invoke()
                    overlays.showAuthSheet = false
                    overlays.authStatusHint = null
                    val segment = java.net.URLEncoder.encode(otp, "UTF-8").replace("+", "%20")
                    openWebPage("https://linux.do/session/otp/$segment")
                    overlays.windowOtp = otp
                    LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "BrowserAuth", platformCopy("已打开站点的一次性授权确认页", "Trang xác nhận ủy quyền một lần của trang web đã được mở"))
                    return@collect
                }
                var sessionAccepted = false
                var otpRejected = false
                var challenged = false
                var redeemed = LinuxDoRepository.redeemOtpSilently(
                    otp = otp,
                    onSessionAccepted = { sessionAccepted = true },
                    onOtpRejected = { otpRejected = true },
                    onSiteChallenge = { challenged = true }
                )
                val verifyHandler = PlatformSessionRecovery.verifySession
                var verifyAttemptedAndFailed = false
                val needsLoginVerification = challenged && !platformOwnsVerification && !sessionAccepted && !otpRejected
                LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "BrowserAuth",
                    "Exchange result (redeemed=$redeemed, accepted=$sessionAccepted, rejected=$otpRejected, challenge=$challenged, platformRecovery=$platformOwnsVerification)")
                if (!redeemed && needsLoginVerification && verifyHandler != null) {
                    // External browser OTP was blocked by a site challenge before Discourse saw it.
                    // Complete site verification in WebKit first, then redeem the unconsumed OTP without asking for a password.
                    if (verifyHandler()) {
                        redeemed = LinuxDoRepository.redeemOtpSilently(
                            otp = otp,
                            onSessionAccepted = { sessionAccepted = true },
                            onOtpRejected = { otpRejected = true }
                        )
                    } else {
                        verifyAttemptedAndFailed = true
                    }
                }
                if (redeemed) {
                    // Reauthorizing the same cached account is still a completed login.
                    overlays.authStatusHint = null
                    overlays.showAuthSheet = false
                    overlays.showSiteVerifySheet = false
                    overlays.guestLoginPrompt = null
                    cancelPendingVerifyModalIfAny()
                    overlays.activeWebLoginUrl = null
                    isGuestMode = false
                    authVersion++
                    LinuxDoRepository.prepareForManualRecovery()
                    siteVerificationRestoreVersion++
                    networkRestoreVersion++
                } else if (sessionAccepted && UserApiKeyAuthManager.isAuthorized()) {
                    // OTP 已兑换且会话 Cookie 已就位（仅资料拉取暂未成功，如首装撞 Cloudflare）：
                    // 直接进入 App，绝不停留在登录页；确有站点验证时再原位展开验证。
                    overlays.authStatusHint = null
                    overlays.showAuthSheet = false
                    overlays.guestLoginPrompt = null
                    cancelPendingVerifyModalIfAny()
                    overlays.activeWebLoginUrl = null
                    isGuestMode = false
                    authVersion++
                    networkRestoreVersion++
                } else if (otpRejected) {
                    if (SavedAccounts.adding) runCatching { SavedAccounts.cancelAdd() }
                    overlays.authStatusHint = platformCopy("授权令牌无效或已过期，请重新点击浏览器授权。", "Mã ủy quyền không hợp lệ hoặc đã hết hạn, hãy bấm ủy quyền qua trình duyệt lại.")
                    overlays.showAuthSheet = true
                } else if (sessionAccepted) {
                    // OTP 已被服务端接受，但会话同步未完成：绝不回放一次性 /session/otp
                    if (SavedAccounts.adding) runCatching { SavedAccounts.cancelAdd() }
                    overlays.authStatusHint = platformCopy("授权已完成，但登录状态同步未完成，请再点一次登录。", "Đã ủy quyền nhưng chưa đồng bộ trạng thái đăng nhập, hãy bấm đăng nhập lần nữa.")
                    overlays.showAuthSheet = true
                } else if (needsLoginVerification && hasEmbeddedWebLogin && !verifyAttemptedAndFailed && verifyHandler == null && !LinuxDoRepository.isRateLimitedNow()) {
                    val segment = java.net.URLEncoder.encode(otp, "UTF-8").replace("+", "%20")
                    openWebPage("https://linux.do/session/otp/$segment")
                    overlays.windowOtp = otp
                } else {
                    if (SavedAccounts.adding) runCatching { SavedAccounts.cancelAdd() }
                    overlays.authStatusHint = when {
                        LinuxDoRepository.isRateLimitedNow() -> platformCopy("站点暂时限流，请稍后重新授权。", "Trang đang tạm giới hạn truy cập, vui lòng ủy quyền lại sau.")
                        challenged -> PlatformSessionRecovery.verificationMessage ?: platformCopy("站点仍需安全确认，请稍后重新授权。", "Trang vẫn cần xác minh bảo mật, vui lòng ủy quyền lại sau.")
                        else -> platformCopy("未能确认登录结果，请检查连接后重新授权。", "Không xác nhận được kết quả đăng nhập, hãy kiểm tra kết nối rồi ủy quyền lại.")
                    }
                    overlays.showAuthSheet = true
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (SavedAccounts.adding) runCatching { SavedAccounts.cancelAdd() }
                overlays.authStatusHint = platformCopy("无法准备登录会话，请重新授权。", "Không chuẩn bị được phiên đăng nhập, vui lòng ủy quyền lại.")
                overlays.showAuthSheet = true
            } finally {
                if (overlays.windowOtp != otp) QrLoginManager.dismiss(otp)
                otpExchangeInProgress = false
            }
        }
    }

    LaunchedEffect(SavedAccounts.busy) {
        if (SavedAccounts.busy) {
            guestReturn.clear()
            resetSessionUiState()
            wasAuthorized = false
            lastAuthenticatedUsername = null
            topics = emptyList()
            feed.discoverHotTopics = emptyList()
            feed.activeTopicDetail = null
            feed.activeTopicSummary = null
            feed.activeTargetPostNumber = null
            feed.mobileShowingDetail = false
            collapseEmptyReaderPane()
        }
    }

    LaunchedEffect(authVersion, globalAuthTick, SavedAccounts.busy, authCompleting, overlays.showSiteVerifySheet) {
        if (SavedAccounts.busy || authCompleting || overlays.showSiteVerifySheet) return@LaunchedEffect
        var preFetchedProfile: UserFullProfileSummary? = null
        if (UserApiKeyAuthManager.isAuthorized() &&
            UserApiKeyAuthManager.currentUser?.username?.takeIf { it.isNotBlank() && it != "linuxdo_user" } == null
        ) {
            LinuxDoRepository.fetchCurrentUserProfile()?.let { profile ->
                preFetchedProfile = profile
                UserApiKeyAuthManager.persistSessionQuietly()
            }
        }
        val nowAuth = UserApiKeyAuthManager.isAuthorized()
        val nowUsername = UserApiKeyAuthManager.currentUser?.username?.takeIf { it.isNotBlank() && it != "linuxdo_user" }
        val switchedUser = nowAuth &&
            wasAuthorized &&
            nowUsername != null &&
            lastAuthenticatedUsername != null &&
            !nowUsername.equals(lastAuthenticatedUsername, ignoreCase = true)
        if ((nowAuth && !wasAuthorized) || switchedUser) {
            if (switchedUser) {
                resetSessionUiState(resetScreenTrack = false)
                topics = emptyList()
                feed.discoverHotTopics = emptyList()
                savedGlobalSearchState = null
                overlays.returnToGlobalSearchAfterInspect = false
                feed.activeTopicDetail = null
                feed.activeTopicSummary = null
                feed.activeTargetPostNumber = null
                feed.mobileShowingDetail = false
                collapseEmptyReaderPane()
            }
            val fetched = preFetchedProfile
            if (fetched != null && (nowUsername == null || fetched.username.equals(nowUsername, ignoreCase = true))) {
                val adjustedUnread = fetched.unreadNotifications
                fullUserProfile = fetched
                liveUnreadNotificationCount = adjustedUnread
            }
            wasAuthorized = true
            lastAuthenticatedUsername = nowUsername
            isGuestMode = false
            sessionExpiredBannerUser = null
            GuestStartup.select(GuestChoice.WELCOME)
            UserApiKeyAuthManager.clearExpiredSessionNotice()
            overlays.guestLoginPrompt = null
            cancelPendingVerifyModalIfAny()
            overlays.activeWebLoginUrl = null
            overlays.showAuthSheet = false
            val resume = guestReturn.waiting?.takeIf { !switchedUser && feed.activeTopicSummary?.id == it.topic &&
                (feed.mobileShowingDetail || isWideLayout) }
            val recipient = guestReturn.resumeRecipient(nowUsername, switchedUser)
            val chatTarget = guestReturn.resumeDirectChatRecipient(nowUsername, switchedUser)
            if (recipient != null) {
                overlays.clearUserCard()
                overlays.returnToGlobalSearchAfterInspect = false
                overlays.pmInitialDraft = null
                overlays.pmStart = null
                overlays.pmInitialRecipient = recipient
                overlays.showPrivateMessagesSheet = true
            } else if (chatTarget != null) {
                overlays.clearUserCard()
                overlays.returnToGlobalSearchAfterInspect = false
                scope.launch {
                    runCatching { LinuxDoRepository.openOrCreateDirectChatChannel(chatTarget) }
                        .onSuccess { created -> community.openDirectChannel(created) }
                }
            }
            if (!switchedUser && guestReturn.newTopic) overlays.showCreateTopicSheet = true
            if (!switchedUser && guestReturn.restrictedCategory != null) {
                feed.selectedCategoryId = guestReturn.restrictedCategory
                feed.selectedTag = null
                feed.currentTab = MainTab.HOME
            }
            guestReturn.clear()
            loadTopics(feed.currentSort, feed.selectedCategoryId, feed.selectedTag, feed.currentTopPeriod)
            if (!switchedUser) {
                topicDetailUiCache.clear()
                feed.activeTopicSummary?.takeIf { recipient == null && (feed.mobileShowingDetail || isWideLayout) }?.let {
                    openTopic(it, resume?.floor ?: feed.activeTargetPostNumber, bypassCache = true)
                    guestReturn.ready = resume
                }
            }
        } else if (!nowAuth && wasAuthorized) {
            guestReturn.clear()
            val expiredUser = UserApiKeyAuthManager.expiredSessionUsername
            wasAuthorized = false
            lastAuthenticatedUsername = null
            resetSessionUiState()
            if (feed.currentSort !in setOf(FeedSortFilter.LATEST, FeedSortFilter.HOT, FeedSortFilter.TOP)) {
                feed.currentSort = FeedSortFilter.LATEST
            }
            if (expiredUser != null) {
                // 被动会话过期：保留当前公开阅读现场并平滑切入访客模式，同时弹出统一「登录已过期 · 重新登录」提示条
                sessionExpiredBannerUser = expiredUser
                if (GuestStartup.persist != null) GuestStartup.select(GuestChoice.EXPIRED)
                topicDetailUiCache.clear()
                // Do not issue a second homepage request merely because the session expired.
                topics = topics.filter { LinuxDoRepository.findCategoryById(it.categoryId)?.readRestricted == false }
                    .map { it.copy(unreadPosts = 0, unseen = false) }
                feed.discoverHotTopics = emptyList()
                if (feed.activeTopicDetail?.archetype != "regular" || feed.activeTopicSummary?.let {
                        LinuxDoRepository.findCategoryById(it.categoryId)?.readRestricted
                    } != false) {
                    feed.activeTopicSummary = null
                    feed.activeTopicDetail = null
                    feed.mobileShowingDetail = false
                }
                isGuestMode = true
                if (feed.currentTab !in setOf(MainTab.HOME, MainTab.DISCOVER)) {
                    feed.currentTab = MainTab.HOME
                }
                if (topics.isEmpty() && !LinuxDoRepository.isRateLimitedNow() &&
                    !LinuxDoRepository.isChallengeCooldownActive() && !NetworkRecoveryPolicy.verifying) {
                    loadTopics(feed.currentSort, feed.selectedCategoryId, feed.selectedTag, feed.currentTopPeriod)
                }
            } else {
                topics = emptyList()
                feed.discoverHotTopics = emptyList()
                savedGlobalSearchState = null
                overlays.returnToGlobalSearchAfterInspect = false
                feed.activeTopicDetail = null
                feed.activeTopicSummary = null
                feed.activeTargetPostNumber = null
                feed.mobileShowingDetail = false
                collapseEmptyReaderPane()
                if (isGuestMode) {
                    loadTopics(feed.currentSort, feed.selectedCategoryId, feed.selectedTag, feed.currentTopPeriod)
                }
            }
        } else {
            val fetched = preFetchedProfile
            if (fetched != null) {
                val adjustedUnread = fetched.unreadNotifications
                fullUserProfile = fetched
                liveUnreadNotificationCount = adjustedUnread
            }
            if (!nowAuth && feed.currentSort !in setOf(FeedSortFilter.LATEST, FeedSortFilter.HOT, FeedSortFilter.TOP)) {
                feed.currentSort = FeedSortFilter.LATEST
            }
            if (nowAuth && lastUnreadSyncedAtMs == 0L) {
                syncUnreadNotificationsNow(background = true, force = true)
            }
            if (nowAuth && nowUsername != null && lastAuthenticatedUsername == null) {
                lastAuthenticatedUsername = nowUsername
            }
            wasAuthorized = nowAuth
        }
    }

    fun refreshDiscoverHotTopics() {
        if (feed.isLoadingDiscoverHot) return
        val period = discoverList.hotPeriod.value
        scope.launch {
            feed.isLoadingDiscoverHot = true
            try {
                val hot = LinuxDoRepository.fetchDiscoverHotTopics(limit = 10, period = period)
                if (hot.isNotEmpty() && listSession == UserApiKeyAuthManager.sessionGeneration) {
                    if (period == "weekly") discoverList.weekly.value = normalizeReadTopics(hot)
                    else feed.discoverHotTopics = normalizeReadTopics(hot)
                }
            } finally {
                feed.isLoadingDiscoverHot = false
            }
        }
    }

    LaunchedEffect(feed.currentTab) {
        if (feed.currentTab == MainTab.DISCOVER && feed.discoverHotTopics.isEmpty()) {
            refreshDiscoverHotTopics()
        }
    }

    // P1-13: 前台克制 Discourse MessageBus 实时同步（未读通知计数 + 当前正在阅读的话题新回复推送）
    val msgBusUserId = fullUserProfile?.id?.takeIf { it > 0 } ?: currentUser?.userId?.takeIf { it > 0 }
    val msgBusForeground = UserPresenceService.isForegroundState
    val chatUser = currentUser?.username?.takeIf { isAuthorized }
    val chatUserId = currentUser?.userId?.takeIf { it > 0 }
        ?: fullUserProfile?.takeIf { it.username == chatUser }?.id?.takeIf { it > 0 }
    val chatUnreadCount by remember(community) { derivedStateOf { community.directUnreadCount } }
    val chatScope = rememberCoroutineScope()
    DisposableEffect(community) {
        community.readScope = chatScope
        onDispose { community.readScope = null }
    }
    val canSyncMessages = homeReady && msgBusForeground && overlays.activeWebLoginUrl == null &&
        !overlays.showSiteVerifySheet && !authCompleting && !SavedAccounts.busy
    val chatVisible = canSyncMessages && chatUser != null
    LaunchedEffect(community, chatUserId, chatVisible) {
        community.paused = !chatVisible || chatUserId == null
        if (chatUser != null && chatUserId != null && chatVisible) {
            community.retryList = {
                community.readChannels(chatUserId, interactive = true)
            }
            try {
                do_.linux.lindo.core.network.directChatUnreadUpdates(
                    fetch = { community.cachedFreshSnapshot(8_000L) ?: community.readChannels(chatUserId) },
                    locallyDeferred = { LinuxDoRepository.isDirectChatSnapshotLocallyDeferred() || community.lookingUp },
                    initialAgeMs = community.snapshotAgeMs,
                    onMessage = community::receive,
                    initialSnapshot = community.cachedFreshSnapshot(),
                    bindWake = community::bindWake
                ).collect { /* Badges derive from the same channel snapshot and confirmed read position. */ }
            } finally {
                community.retryList = null
            }
        }
    }
    LaunchedEffect(community, feed.currentTab, feed.messagesSubTab, community.page, chatUserId, chatVisible) {
        val chatTabActive = feed.currentTab == MainTab.MESSAGES && feed.messagesSubTab == MessagesSubTab.CHAT
        if (chatVisible && (feed.currentTab == MainTab.MESSAGES || community.page == CommunityPage.CHAT)) {
            community.refreshStaleChannels()
        }
        if (chatVisible && chatUserId != null && (chatTabActive || community.page == CommunityPage.CHAT) &&
            (community.channels == null || community.listFailed)
        ) {
            community.readChannels(chatUserId, interactive = true)
        }
    }
    LaunchedEffect(msgBusForeground) {
        if (msgBusForeground) {
            do_.linux.lindo.core.network.discourseMessageBus.onForegroundResumed()
        }
    }
    var latestPushNotification by remember {
        mutableStateOf<do_.linux.lindo.core.notify.LivePushNotificationMeta?>(null)
    }
    DisposableEffect(isAuthorized, msgBusUserId, homeReady) {
        if (!homeReady || !isAuthorized || msgBusUserId == null) {
            latestPushNotification = null
            onDispose { }
        } else {
            do_.linux.lindo.core.network.discourseMessageBus.resetForSession()
            val unsub = do_.linux.lindo.core.network.discourseMessageBus.subscribe(
                channel = "/notification/$msgBusUserId"
            ) { payload, _ ->
                if (payload != null) {
                    val owner = fullUserProfile?.username ?: currentUser?.username.orEmpty()
                    latestPushNotification = do_.linux.lindo.core.notify.LocalMessageNotificationBridge
                        .extractPushNotificationFromMessageBus(owner, payload, latestPushNotification)
                }
                // Push aggregates cannot distinguish a stale read from a new row; force immediate
                // background verification unless an explicit server 429 Retry-After wait is active.
                if (!LinuxDoRepository.hasActiveServerRateLimitWait()) {
                    syncUnreadNotificationsNow(background = true, force = true)
                }
            }
            onDispose { unsub() }
        }
    }
    suspend fun refreshEditedTopic(topicId: Int) {
        val previous = feed.activeTopicDetail?.takeIf { it.id == topicId } ?: return
        val summary = feed.activeTopicSummary?.takeIf { it.id == topicId } ?: return
        val refreshed = LinuxDoRepository.fetchTopicDetail(topicId, summary, trackVisit = false, background = true)
        if (refreshed.loadError != null || refreshed.posts.isEmpty()) return
        val knownIds = previous.streamIds.toHashSet().also { ids -> refreshed.posts.forEach { ids.add(it.id) } }
        val tailIds = refreshed.streamIds.filterNot { it in knownIds }.takeLast(20)
        val tail = if (tailIds.isEmpty()) emptyList() else LinuxDoRepository.fetchMoreTopicPosts(topicId, tailIds, background = true)
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        if (feed.activeTopicDetail === previous && feed.activeTopicSummary?.id == topicId) {
            syncUpdatedTopicDetail(mergeMessageBusTopicRefresh(previous, refreshed, tail))
        }
    }

    fun closeWebPage() {
        val closedUrl = overlays.activeWebLoginUrl

        QrLoginManager.dismiss(overlays.windowOtp)
        overlays.windowOtp = null
        val wasEditingProfile = closedUrl?.endsWith("/preferences/profile") == true
        val wasLinuxDoPage = closedUrl != null && (
            closedUrl.startsWith("https://linux.do") || closedUrl.contains(".linux.do")
        )
        overlays.activeWebLoginUrl = null
        PlatformWebLoginHost.armOneShotForceRefresh(false)
        if (closedUrl?.let(::webPagePurpose) == WebPagePurpose.LOGIN) {
            if (!UserApiKeyAuthManager.isAuthorized()) guestReturn.clear()
            LinDoDiagnosticLogger.info(DiagnosticCategory.AUTH, "WebLogin", platformCopy("用户关闭了登录页", "Người dùng đã đóng trang đăng nhập"))
        }
        if (closedUrl != null && do_.linux.lindo.core.network.webPagePurpose(closedUrl) == do_.linux.lindo.core.network.WebPagePurpose.VERIFICATION) {
            do_.linux.lindo.core.network.NetworkPolicyEngine.recordUserDismissedVerify()
            PlatformSessionRecovery.verifyPillVisible = true
            finishVerifyWaiters(VerificationDialogResult.Dismissed)
            overlays.showSiteVerifySheet = false
            return
        }
        cancelPendingVerifyModalIfAny()
        if (SavedAccounts.adding) {
            scope.launch {
                runCatching { SavedAccounts.cancelAdd() }.onFailure {
                    overlays.authStatusHint = platformCopy("暂时无法返回原账号，可从已登录账号列表重试", "Tạm thời không quay lại được tài khoản cũ, hãy thử lại từ danh sách tài khoản đã đăng nhập")
                    overlays.showAuthSheet = true
                }
            }
            return
        }
        if (closedUrl?.let(::webPagePurpose) == WebPagePurpose.LOGIN && !UserApiKeyAuthManager.isAuthorized()) return
        if (wasEditingProfile) syncUserProfile()
        if (wasLinuxDoPage && !isConnectWebUrl(closedUrl.orEmpty())) {
            scope.launch {
                LinuxDoRepository.prepareForManualRecovery()
                siteVerificationRestoreVersion++
                networkRestoreVersion++
                if (feed.feedError != null || topics.isEmpty()) {
                    loadTopics(feed.currentSort, feed.selectedCategoryId, feed.selectedTag, feed.currentTopPeriod, isManualRefresh = true)
                }
                if (feed.loadMoreError) {
                    feed.loadMoreError = false
                    loadNextPageTopics()
                }
                if (feed.activeTopicDetail?.loadError != null && feed.activeTopicSummary != null) {
                    openTopic(feed.activeTopicSummary!!, feed.activeTargetPostNumber, isManualRetry = true)
                }
            }
        }
    }

    fun returnFromUnavailableTopic() {
        val unavailableId = feed.activeTopicSummary?.id
        feed.detailLoadJob?.cancel()
        if (!isWideLayout) {
            closeMobileTopicDetail()
        } else {
            feed.mobileShowingDetail = false
            feed.mobileDetailReturnSheet = null
        }
        feed.activeTopicSummary = null
        feed.activeTopicDetail = null
        feed.activeTargetPostNumber = null
        collapseEmptyReaderPane()
        overlays.pendingReplyDraft = null
        topics = topics.filterNot { it.id == unavailableId }
        loadTopics(isManualRefresh = true, excludedTopicId = unavailableId)
    }

    fun openTopicById(
        topicId: Int,
        fallbackTitle: String = LinDoCommonCopy.TOPIC_NUMBER_FALLBACK.format(topicId),
        targetPostNumber: Int? = null,
        categoryId: Int? = null,
        categoryName: String = "",
        categoryColorHex: String = "",
        forceRefresh: Boolean = false,
        returnSheet: MobileDetailReturnSheet? = null,
        focusPostFooter: Boolean = false,
        pushBackStack: Boolean = false
    ) {
        if (topicId <= 0) return
        val effectiveTargetFloor = targetPostNumber?.takeIf { it > 0 } ?: if (focusPostFooter) 1 else null
        val currentSummary = feed.activeTopicSummary?.takeIf { it.id == topicId }
        val currentDetail = feed.activeTopicDetail?.takeIf { currentSummary != null && !it.unavailable && it.loadError == null }
        if (!forceRefresh && currentSummary != null && currentDetail != null && effectiveTargetFloor != null &&
            currentDetail.posts.any { it.postNumber == effectiveTargetFloor }
        ) {
            val wasMobileShowingDetail = feed.mobileShowingDetail
            dismissCoveringSheets()
            if (isWideLayout) {
                feed.mobileDetailReturnSheet = null
                feed.currentTab = MainTab.HOME
            } else if (returnSheet != null) {
                feed.mobileDetailReturnSheet = returnSheet
            } else if (!wasMobileShowingDetail) {
                feed.mobileDetailReturnSheet = null
            }
            feed.mobileShowingDetail = true
            feed.activeTargetPostNumber = effectiveTargetFloor
            feed.activeResumedFromHistory = false
            feed.activeTargetFocusFooter = focusPostFooter
            feed.targetFloorJumpNonce++
            return
        }
        val catMeta = LinuxDoRepository.findCategoryById(categoryId)
        val resolvedCatId = catMeta?.id ?: categoryId ?: 0
        val resolvedCatName = categoryName.ifBlank { catMeta?.displayName.orEmpty() }
        val resolvedCatColor = categoryColorHex.ifBlank { catMeta?.colorHex ?: "808281" }
        val safePostsCount = if (targetPostNumber != null && targetPostNumber < 999_999) maxOf(1, targetPostNumber) else 1
        val knownSummary = currentSummary
            ?: topics.firstOrNull { it.id == topicId }
            ?: feed.discoverHotTopics.firstOrNull { it.id == topicId }
        val defaultTopicFallback = LinDoCommonCopy.TOPIC_NUMBER_FALLBACK.format(topicId)
        val topicFallbackPrefix = LinDoCommonCopy.TOPIC_NUMBER_FALLBACK.format("")
        val existing = if (knownSummary != null) {
            val hasRealFallbackTitle = fallbackTitle.isNotBlank() && fallbackTitle != defaultTopicFallback
            if (knownSummary.title.startsWith(topicFallbackPrefix) && hasRealFallbackTitle) {
                knownSummary.copy(title = fallbackTitle)
            } else {
                knownSummary
            }
        } else {
            TopicSummary(
                id = topicId,
                title = fallbackTitle,
                postsCount = safePostsCount,
                replyCount = 0,
                views = 0,
                likeCount = 0,
                categoryId = resolvedCatId,
                categoryName = resolvedCatName,
                categoryColorHex = resolvedCatColor,
                tags = emptyList(),
                lastPostedAt = "",
                originalPoster = TopicUser(id = 0, username = "linuxdo")
            )
        }
        openTopic(
            existing,
            effectiveTargetFloor,
            bypassCache = forceRefresh,
            returnSheet = returnSheet,
            focusPostFooter = focusPostFooter,
            pushBackStack = pushBackStack
        )
    }

    fun selectCategoryWithGuestGuard(cid: Int?, navigateToHome: Boolean = false) {
        if (cid != null) {
            val catMeta = LinuxDoRepository.findCategoryById(cid)
            if (shouldGateCategoryForGuest(isAuthorized = isAuthorized, category = catMeta)) {
                guestReturn.restrictedCategory = cid
                requestGuestLogin(
                    title = LinDoAuthCopy.GUEST_RESTRICTED_CATEGORY_TITLE.format(catMeta!!.displayName),
                    subtitle = LinDoAuthCopy.GUEST_RESTRICTED_CATEGORY_SUBTITLE.text
                )
                return
            }
        }
        LinDoDiagnosticLogger.recordBreadcrumb("UI", "filter=category:${cid ?: "all"}")
        if (navigateToHome) {
            dismissCoveringSheets()
            feed.selectedCategoryId = cid
            feed.selectedTag = null
            feed.searchQuery = ""
            feed.mobileShowingDetail = false
            feed.mobileDetailReturnSheet = null
            feed.currentTab = MainTab.HOME
            loadTopics(feed.currentSort, cid, null, feed.currentTopPeriod)
        } else {
            feed.selectedCategoryId = cid
            loadTopics(feed.currentSort, cid, feed.selectedTag, feed.currentTopPeriod)
        }
    }

    fun selectCategoryExternally(cid: Int?) {
        selectCategoryWithGuestGuard(cid, navigateToHome = true)
    }

    fun selectTagExternally(tag: String?) {
        dismissCoveringSheets()
        feed.selectedTag = tag
        feed.selectedCategoryId = null
        feed.searchQuery = ""
        feed.mobileShowingDetail = false
        feed.mobileDetailReturnSheet = null
        feed.currentTab = MainTab.HOME
        loadTopics(feed.currentSort, null, tag, feed.currentTopPeriod)
    }


    // 站内链接原生智能路由：点击帖子内的话题、标签、分类、用户名片链接时直接在 App 原生界面打开，避免跳转 WebView 触发 Cloudflare 验证
    fun openSmartUrl(rawUrl: String, returnSheet: MobileDetailReturnSheet? = null, fromInReaderLink: Boolean = false) {
        resolveFeature(rawUrl)?.let { openFeature(it); return }
        val rawTrimmed = rawUrl.trim()
        if (rawTrimmed.isEmpty()) return
        val trimmed = when {
            rawTrimmed.startsWith("//") -> "https:$rawTrimmed"
            rawTrimmed.startsWith("/t/") ||
                rawTrimmed.startsWith("/u/") ||
                rawTrimmed.startsWith("/tag/") ||
                rawTrimmed.startsWith("/c/") ||
                rawTrimmed.startsWith("/badges") ||
                rawTrimmed.startsWith("/about") ||
                rawTrimmed.startsWith("/leaderboard") ||
                rawTrimmed.startsWith("/my/") ||
                (rawTrimmed.startsWith("/") && !rawTrimmed.startsWith("//")) -> "https://linux.do$rawTrimmed"
            else -> rawTrimmed
        }
        if (!isAuthorized) {
            resolveGuestLoginPromptForUrl(trimmed)?.let { prompt ->
                requestGuestLogin(title = prompt.title, subtitle = prompt.subtitle)
                return
            }
        }
        val (forceWeb, cleanedWebUrl) = stripWebOneQueryParam(trimmed)
        if (forceWeb || trimmed.endsWith("#lindo-verify", ignoreCase = true)) {
            openWebPage(cleanedWebUrl)
            return
        }
        if (trimmed == CommunityPage.CHAT.web || trimmed == CommunityPage.CHAT.web + "/") {
            dismissCoveringSheets()
            community.page = null
            community.channel = null
            feed.mobileShowingDetail = false
            feed.mobileDetailReturnSheet = null
            feed.currentTab = MainTab.MESSAGES
            feed.messagesSubTab = MessagesSubTab.CHAT
            return
        }
        val chatRoomMatch = Regex(
            """^https?://(?:www\.)?linux\.do/chat/c/[^/?#]+/(\d+)(?:[?#].*)?$""",
            RegexOption.IGNORE_CASE
        ).matchEntire(trimmed)
        if (isAuthorized && chatRoomMatch != null) {
            val channelId = chatRoomMatch.groupValues[1].toIntOrNull()
            if (channelId != null && channelId > 0) {
                community.openRoomFromMessagesTab(channelId)
                return
            }
        }
        if (community.open(trimmed)) return
        AppLibrary.record(community.owner, trimmed)
        val topicTarget = parseSmartTopicUrlTarget(trimmed)
        if (topicTarget != null) {
            val (tid, pnum) = topicTarget
            openTopicById(
                tid,
                LinDoCommonCopy.TOPIC_NUMBER_FALLBACK.format(tid),
                pnum,
                returnSheet = returnSheet,
                pushBackStack = fromInReaderLink
            )
            return
        }
        val shortPostId = parseShortPostPermalink(trimmed)
        if (shortPostId != null) {
            scope.launch {
                val loc = LinuxDoRepository.fetchPostLocationById(shortPostId)
                if (loc != null) {
                    openTopicById(
                        loc.first,
                        LinDoCommonCopy.TOPIC_NUMBER_FALLBACK.format(loc.first),
                        loc.second,
                        returnSheet = returnSheet,
                        pushBackStack = fromInReaderLink
                    )
                } else {
                    openWebPage(trimmed)
                }
            }
            return
        }
        val tagMatch = Regex(
            """^https?://(?:www\.)?linux\.do/(?:tag|tags(?:/c/(?:[^/?#]+/)*\d+)?)/([^/?#]+)(?:[/?#].*)?$""",
            RegexOption.IGNORE_CASE
        ).find(trimmed)
        if (tagMatch != null) {
            val decodedTag = runCatching {
                java.net.URLDecoder.decode(tagMatch.groupValues[1], "UTF-8")
            }.getOrDefault(tagMatch.groupValues[1])
            if (decodedTag.isNotBlank()) {
                selectTagExternally(decodedTag)
                return
            }
        }
        val catMatch = Regex(
            """^https?://(?:www\.)?linux\.do/c/(?:[^/?#]+/)*(\d+)(?:[/?#].*)?$""",
            RegexOption.IGNORE_CASE
        ).find(trimmed)
        if (catMatch != null) {
            val cid = catMatch.groupValues[1].toIntOrNull()
            if (cid != null && cid > 0) {
                selectCategoryExternally(cid)
                return
            }
        }
        val catSlugMatch = Regex(
            """^https?://(?:www\.)?linux\.do/c/([^/?#]+)(?:/([^/?#]+))?(?:[/?#].*)?$""",
            RegexOption.IGNORE_CASE
        ).find(trimmed)
        if (catSlugMatch != null) {
            val seg1 = catSlugMatch.groupValues[1]
            val seg2 = catSlugMatch.groupValues.getOrNull(2).orEmpty()
            val targetSlug = seg2.takeIf { it.isNotBlank() && it.toIntOrNull() == null } ?: seg1
            val matchedCat = LinuxDoRepository.categories.firstOrNull {
                it.slug.equals(targetSlug, ignoreCase = true) ||
                    it.slug.substringAfterLast('/').equals(targetSlug, ignoreCase = true)
            }
            if (matchedCat != null) {
                selectCategoryExternally(matchedCat.id)
                return
            }
        }
        val badgeMatch = Regex(
            """^https?://(?:www\.)?linux\.do/badges(?:/(\d+)(?:/([^/?#]+))?)?(?:[/?#].*)?$""",
            RegexOption.IGNORE_CASE
        ).find(trimmed)
        if (badgeMatch != null) {
            val bid = badgeMatch.groupValues.getOrNull(1)?.toIntOrNull()
            val bSlug = badgeMatch.groupValues.getOrNull(2)
            if (bid != null && bid > 0) {
                val resolved = BadgeInjector.lookupBadgeById(bid)
                    ?: GrantedBadge(
                        id = bid,
                        name = bSlug?.replace("-", " ") ?: LinDoCommonCopy.BADGE_NUMBER_FALLBACK.format(bid),
                        slug = bSlug.orEmpty()
                    )
                overlays.inspectedBadge = resolved
            } else {
                overlays.badgesCenterUsername = fullUserProfile?.username ?: currentUser?.username
                overlays.showBadgesCenterSheet = true
            }
            return
        }
        val userBadgesMatch = Regex(
            """^https?://(?:www\.)?linux\.do/u/([^/?#]+)/badges(?:[/?#].*)?$""",
            RegexOption.IGNORE_CASE
        ).find(trimmed)
        if (userBadgesMatch != null) {
            val uname = userBadgesMatch.groupValues[1]
            if (uname.isNotBlank()) {
                overlays.badgesCenterUsername = uname
                overlays.showBadgesCenterSheet = true
                return
            }
        }
        val userMatch = Regex(
            """^https?://(?:www\.)?linux\.do/u/([^/?#]+)(?:/(?:summary|activity))?/?(?:[?#].*)?$""",
            RegexOption.IGNORE_CASE
        ).find(trimmed)
        if (userMatch != null) {
            val uname = userMatch.groupValues[1]
            if (uname.isNotBlank() && !uname.equals("account-created", ignoreCase = true)) {
                overlays.openUserCard(uname)
                return
            }
        }
        if (isConnectWebUrl(trimmed)) {
            openWebPage(trimmed)
            return
        }
        if (Regex("""^https?://(?:www\.)?linux\.do/about(?:[/?#].*)?$""", RegexOption.IGNORE_CASE).matches(trimmed)) {
            overlays.showAboutSheet = true
            return
        }
        if (Regex("""^https?://(?:www\.)?linux\.do/u/[^/?#]+/follow(?:[/?#].*)?$""", RegexOption.IGNORE_CASE).matches(trimmed)) {
            if (isAuthorized) overlays.showFollowSheet = true else requestGuestLogin(GuestGateScenario.FOLLOW_LIST)
            return
        }
        if (Regex("""^https?://(?:www\.)?linux\.do/(?:my|u/[^/?#]+)/preferences/profile(?:[/?#].*)?$""", RegexOption.IGNORE_CASE).matches(trimmed)) {
            if (isAuthorized) overlays.editProfileRequest = EditProfileRequest() else requestGuestLogin(GuestGateScenario.EDIT_PROFILE_WEB)
            return
        }
        if (Regex("""^https?://(?:www\.)?linux\.do/(?:my|u/[^/?#]+)/preferences(?:/.*)?$""", RegexOption.IGNORE_CASE).matches(trimmed)) {
            if (isAuthorized) overlays.showAccountPreferencesSheet = true else requestGuestLogin(GuestGateScenario.PREFERENCES)
            return
        }
        val assessment = LinuxDoSiteRules.classifyExternalUrl(trimmed)
        val externalLauncher = UserApiKeyAuthManager.openExternalUrlLauncher
        when (assessment.tier) {
            LinuxDoSiteRules.ExternalUrlSafetyTier.BLOCKED -> {
                overlays.blockedExternalLinkNotice =
                    assessment.riskReason ?: LinDoReaderCopy.EXTERNAL_LINK_BLOCKED_DEFAULT.text
            }
            LinuxDoSiteRules.ExternalUrlSafetyTier.INTERNAL -> {
                if (assessment.hostname == "mailto") {
                    externalLauncher?.invoke(assessment.normalizedUrl)
                } else {
                    openWebPage(assessment.normalizedUrl)
                }
            }
            LinuxDoSiteRules.ExternalUrlSafetyTier.TRUSTED -> {
                val openInBuiltIn = do_.linux.lindo.core.links.AndroidExternalBrowserPolicy.shouldOpenExternalUrlInBuiltInWebView(
                    url = assessment.normalizedUrl,
                    preferInAppBrowser = CommunityCustomization.preferences.openExternalLinksInAppTab,
                    hasEmbeddedWebView = hasEmbeddedWebLogin
                )
                if (openInBuiltIn) {
                    openWebPage(assessment.normalizedUrl)
                } else if (externalLauncher != null) {
                    externalLauncher(assessment.normalizedUrl)
                } else {
                    openWebPage(assessment.normalizedUrl)
                }
            }
            LinuxDoSiteRules.ExternalUrlSafetyTier.STANDARD,
            LinuxDoSiteRules.ExternalUrlSafetyTier.RISKY -> {
                overlays.pendingExternalLink = assessment
            }
        }
    }

    val pendingIncomingDeepLink by do_.linux.lindo.core.links.PlatformDeepLinkBridge.pendingIncomingDeepLinkUrl.collectAsState()
    LaunchedEffect(pendingIncomingDeepLink, homeReady, isGuestMode, isAuthorized, GuestStartup.deferred, SavedAccounts.busy, authCompleting) {
        val targetUrl = pendingIncomingDeepLink ?: return@LaunchedEffect
        if (!isAuthorized && !isGuestMode) {
            if (!GuestStartup.deferred && !SavedAccounts.busy && !authCompleting) {
                GuestStartup.select(GuestChoice.BROWSE)
                isGuestMode = true
            }
            return@LaunchedEffect
        }
        if (homeReady || isGuestMode || isAuthorized) {
            val consumed = do_.linux.lindo.core.links.PlatformDeepLinkBridge.consume(targetUrl) ?: return@LaunchedEffect
            openSmartUrl(consumed)
        }
    }

    val pendingIncomingQrUri by do_.linux.lindo.core.links.PlatformDeepLinkBridge.pendingIncomingQrLoginUri.collectAsState()
    LaunchedEffect(pendingIncomingQrUri) {
        val rawQr = pendingIncomingQrUri ?: return@LaunchedEffect
        val consumed = do_.linux.lindo.core.links.PlatformDeepLinkBridge.consumeQrLogin(rawQr) ?: return@LaunchedEffect
        overlays.qrLoginDeepLinkToken = consumed
        overlays.qrLoginSheetMode = QrLoginMode.REDEEM
    }

    LaunchedEffect(feed.activeTopicSummary?.id, feed.currentTab, feed.mobileShowingDetail, isWideLayout) {
        val target = guestReturn.waiting ?: guestReturn.ready ?: return@LaunchedEffect
        if (target.topic != feed.activeTopicSummary?.id || feed.currentTab != MainTab.HOME || (!feed.mobileShowingDetail && !isWideLayout)) {
            guestReturn.clear()
        }
    }
    LaunchedEffect(isAuthorized, GuestStartup.deferred, SavedAccounts.busy, authCompleting) {
        if (isAuthorized) {
            if (!authCompleting && !SavedAccounts.busy) GuestStartup.select(GuestChoice.WELCOME)
        } else if (guestBoot(GuestStartup.choice, false, GuestStartup.deferred || SavedAccounts.busy || authCompleting) &&
            !overlays.showAuthSheet && !wasAuthorized) {
            isGuestMode = true
        }
    }
    LaunchedEffect(homeReady, isGuestMode, isAuthorized, authCompleting, SavedAccounts.busy) {
        if (!homeReady || !isGuestMode || isAuthorized || authCompleting || SavedAccounts.busy) return@LaunchedEffect
        if (!LinuxDoRepository.isRateLimitedNow() && !LinuxDoRepository.isChallengeCooldownActive() &&
            !NetworkRecoveryPolicy.verifying) LinuxDoRepository.syncSiteCategories()
    }
    var initialFeedBootstrapped by remember { mutableStateOf(false) }
    LaunchedEffect(isAuthorized, isGuestMode) {
        if (!isAuthorized && !isGuestMode) {
            initialFeedBootstrapped = false
            return@LaunchedEffect
        }
        if (initialFeedBootstrapped) return@LaunchedEffect
        initialFeedBootstrapped = true
        if (topics.isEmpty() && feed.loadTopicsJob?.isActive != true) {
            val bootSort = feedSortFilterFromPrefKey(CommunityCustomization.preferences.defaultFeedSort, isAuthorized)
            feed.currentSort = bootSort
            feed.latestSubFilter = LatestFeedSubFilter.ACTIVITY
            feed.loadedLatestOrder = null
            loadTopics(bootSort, null, subFilter = LatestFeedSubFilter.ACTIVITY)
        }
    }
    LaunchedEffect(homeReady, isAuthorized, homeReadySession) {
        if (!homeReady || !isAuthorized) return@LaunchedEffect
        val session = homeReadySession
        fun ready() = session == UserApiKeyAuthManager.sessionGeneration &&
            !LinuxDoRepository.isRateLimitedNow() && !LinuxDoRepository.isChallengeCooldownActive() &&
            !NetworkRecoveryPolicy.verifying
        delay(1_200L)
        unreadSyncJob?.join()
        if (!ready()) return@LaunchedEffect
        LinuxDoRepository.confirmHomeSession()
        delay(2_000L)
        if (ready()) LinuxDoRepository.syncSiteCategories()
    }

    val isAppForeground = UserPresenceService.isForegroundState
    var wasAppForegroundForUnread by remember { mutableStateOf(isAppForeground) }
    LaunchedEffect(isAuthorized, isAppForeground, canSyncMessages, community) {
        if (!isAppForeground) wasAppForegroundForUnread = false
        if (!isAuthorized || !canSyncMessages) return@LaunchedEffect
        val resumedFromBackground = !wasAppForegroundForUnread
        wasAppForegroundForUnread = true
        if (resumedFromBackground) delay(UNREAD_RESUME_SYNC_DELAY_MS)
        fun steadyUnreadIntervalMs(): Long =
            if (do_.linux.lindo.core.network.discourseMessageBus.isLiveConnected) {
                UNREAD_FOREGROUND_LIVE_FALLBACK_POLL_INTERVAL_MS
            } else {
                UNREAD_FOREGROUND_POLL_INTERVAL_MS
            }
        var maxAge = if (resumedFromBackground) UNREAD_RESUME_SYNC_MIN_AGE_MS else steadyUnreadIntervalMs()
        while (isActive && UserPresenceService.isForeground) {
            val now = System.currentTimeMillis()
            val age = now - lastUnreadSyncedAtMs
            val remaining = maxOf(maxAge - age, unreadSyncBackoffUntilMs - now)
            if (remaining > 0 && age >= 0) {
                delay(remaining.coerceAtMost(UNREAD_BACKOFF_MAX_MS))
                continue
            }
            if (unreadSyncJob?.isActive == true || LinuxDoRepository.isChallengeCooldownActive() ||
                LinuxDoRepository.isDirectChatSnapshotLocallyDeferred()
            ) {
                delay(5_000L)
                continue
            }
            maxAge = steadyUnreadIntervalMs()
            syncUnreadNotificationsNow(background = true)
            delay(8_000L)
        }
    }

    val appTimingBootAtMs = remember { System.currentTimeMillis() }
    var flushedForCurrentBackgroundSession by remember { mutableStateOf(false) }
    LaunchedEffect(isAuthorized, isAppForeground) {
        if (!isAuthorized) {
            flushedForCurrentBackgroundSession = false
            return@LaunchedEffect
        }
        fun shouldDeferColdStartUncachedCsrfTimings(): Boolean =
            System.currentTimeMillis() - appTimingBootAtMs < 15_000L &&
                LinuxDoRepository.getCachedCsrfToken().isNullOrBlank()
        suspend fun flushPendingBatchesOnce() {
            while (isAuthorized) {
                val batch = LinuxDoRepository.pollReadingTimings() ?: break
                var status: Int? = null
                try { status = LinuxDoRepository.sendTopicTimings(batch) }
                catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (_: Exception) { status = null }
                finally { ScreenTrackEngine.onBatchSendResult(batch, status) }
                if (status == null || status !in 200..299) break
            }
        }
        if (!isAppForeground) {
            if (!flushedForCurrentBackgroundSession && ScreenTrackEngine.hasPendingWork()) {
                flushedForCurrentBackgroundSession = true
                flushPendingBatchesOnce()
            }
            return@LaunchedEffect
        }
        flushedForCurrentBackgroundSession = false
        if (ScreenTrackEngine.hasPendingWork() && !shouldDeferColdStartUncachedCsrfTimings()) {
            flushPendingBatchesOnce()
        }
        while (isAuthorized && UserPresenceService.isForeground) {
            ScreenTrackEngine.awaitFlushSignalOrTimeout(2000L)
            if (!UserPresenceService.isForeground) break
            if (!shouldDeferColdStartUncachedCsrfTimings()) {
                flushPendingBatchesOnce()
            }
        }
    }

    suspend fun checkPendingNewTopicsOnce() {
        if (!do_.linux.lindo.core.connect.UserPresenceService.isForeground) return
        if (feed.currentTab != MainTab.HOME || (feed.mobileShowingDetail && !isWideLayout)) return
        if (feed.currentSort == FeedSortFilter.HOT || feed.currentSort == FeedSortFilter.TOP || feed.currentSort == FeedSortFilter.FOLLOW) return
        if (feed.currentSort == FeedSortFilter.LATEST && feed.latestSubFilter != LatestFeedSubFilter.ACTIVITY) return
        if (overlays.activeWebLoginUrl != null ||
            feed.feedError.isVerificationRecoverableError(feed.feedErrorIsChallenge429) ||
            LinuxDoRepository.isChallengeCooldownActive() ||
            LinuxDoRepository.isRateLimitedNow()
        ) return
        val allowEmptySortPoll = lastTopicsSyncedAtMs > 0L &&
            (feed.currentSort == FeedSortFilter.NEW || feed.currentSort == FeedSortFilter.UNREAD)
        if (!feed.isLoadingTopics && !feed.isLoadingMoreTopics && (topics.isNotEmpty() || allowEmptySortPoll) && feed.searchQuery.isBlank()) {
            val genBefore = feed.feedGeneration
            val fresh = try {
                LinuxDoRepository.fetchTopics(
                    path = feed.currentSort.apiPath,
                    categoryId = feed.selectedCategoryId,
                    page = 0,
                    tag = feed.selectedTag,
                    topPeriod = null,
                    background = true
                )
            } catch (_: Throwable) {
                emptyList()
            }
            if (fresh.isNotEmpty() && genBefore == feed.feedGeneration && !feed.isLoadingTopics && !feed.isLoadingMoreTopics) {
                val nowMs = System.currentTimeMillis()
                lastTopicsSyncedAtMs = nowMs
                val normalizedFresh = normalizeReadTopics(fresh)
                feed.pendingFeedSnapshot = evaluatePendingFeedPoll(
                    prev = feed.pendingFeedSnapshot,
                    currentTopics = topics,
                    freshPage0 = normalizedFresh,
                    nowMs = nowMs,
                    allowEmptyCurrent = allowEmptySortPoll,
                    newTopicsOnly = feed.currentSort == FeedSortFilter.LATEST &&
                        CommunityCustomization.preferences.pendingFeedNewTopicsOnly
                )
            }
        }
    }

    // 实时新帖子推送检测（180s 稳定定时器，不因进出详情页或上滑分页重置；从详情或后台返回首页超过 180s 时延迟 3.2s 温和补检，避开前台突发期）
    LaunchedEffect(isAuthorized, isGuestMode, feed.currentSort, feed.selectedCategoryId, feed.selectedTag, feed.currentTopPeriod) {
        if (!isAuthorized && !isGuestMode) return@LaunchedEffect
        while (true) {
            delay(180_000L)
            checkPendingNewTopicsOnce()
        }
    }
    LaunchedEffect(feed.currentTab, feed.mobileShowingDetail, isWideLayout, isAppForeground) {
        val latestSyncOrPollMs = maxOf(lastTopicsSyncedAtMs, feed.pendingFeedSnapshot.fetchedAtMs)
        if (isAppForeground &&
            feed.currentTab == MainTab.HOME &&
            (!feed.mobileShowingDetail || isWideLayout) &&
            System.currentTimeMillis() - latestSyncOrPollMs >= 180_000L
        ) {
            delay(3_200L)
            checkPendingNewTopicsOnce()
        }
    }

    val hasOpenOverlay = BackNavigationBridge.hasActiveInterceptors ||
        overlays.hasOpenOverlay(community.page != null)
    SideEffect {
        val canIntercept = hasOpenOverlay ||
            (feed.mobileShowingDetail && !isWideLayout) ||
            (isWideLayout && feed.currentTab == MainTab.HOME && feed.mobileDetailReturnSheet != null) ||
            (isFeedPaneCollapsed && isWideLayout && feed.currentTab == MainTab.HOME) ||
            shouldInterceptBackToRestoreReader(
                isWideHome = isWideLayout && feed.currentTab == MainTab.HOME,
                isReaderCollapsed = isReaderPaneCollapsed,
                hasActiveTopic = feed.activeTopicSummary != null,
                readerManuallyCollapsed = readerManuallyCollapsed
            ) ||
            feed.currentTab != MainTab.HOME
        BackNavigationBridge.canGoBack = canIntercept
        BackNavigationBridge.onBack = {
            when {
                overlays.activeWebLoginUrl != null -> {
                    closeWebPage()
                    true
                }
                overlays.showSiteVerifySheet -> {
                    overlays.showSiteVerifySheet = false
                    true
                }
                overlays.showAuthSheet -> {
                    overlays.showAuthSheet = false
                    true
                }
                overlays.showLogoutConfirm -> {
                    overlays.showLogoutConfirm = false
                    true
                }
                overlays.showAppIconPage -> {
                    overlays.showAppIconPage = false
                    true
                }
                overlays.inspectedBadge != null -> {
                    overlays.inspectedBadge = null
                    true
                }
                overlays.inspectedUsername != null -> {
                    overlays.clearUserCard()
                    if (overlays.returnToGlobalSearchAfterInspect) {
                        overlays.returnToGlobalSearchAfterInspect = false
                        overlays.showGlobalSearchSheet = true
                    }
                    true
                }
                overlays.pendingEditDraft != null -> {
                    overlays.pendingEditDraft = null
                    true
                }
                overlays.showBadgesCenterSheet -> {
                    overlays.showBadgesCenterSheet = false
                    true
                }
                overlays.showGlobalSearchSheet -> {
                    overlays.showGlobalSearchSheet = false
                    true
                }
                overlays.showCreateTopicSheet -> {
                    overlays.showCreateTopicSheet = false
                    overlays.pendingNewTopicDraft = null
                    true
                }
                overlays.showNotificationsSheet -> {
                    overlays.showNotificationsSheet = false
                    true
                }
                overlays.showMyTopicsSheet -> {
                    overlays.showMyTopicsSheet = false
                    true
                }
                overlays.showActivitiesSheet -> {
                    overlays.showActivitiesSheet = false
                    true
                }
                overlays.showBookmarksSheet -> {
                    overlays.showBookmarksSheet = false
                    true
                }
                overlays.showPinnedTopicsSheet -> {
                    overlays.showPinnedTopicsSheet = false
                    true
                }
                overlays.showReadHistorySheet -> {
                    overlays.showReadHistorySheet = false
                    true
                }
                overlays.showCloudDraftsSheet -> {
                    overlays.showCloudDraftsSheet = false
                    true
                }
                overlays.showPrivateMessagesSheet -> {
                    overlays.showPrivateMessagesSheet = false
                    overlays.pmStart = null
                    overlays.pmInitialRecipient = null
                    overlays.pmInitialDraft = null
                    true
                }
                community.page != null -> { community.back(); true }
                overlays.showEditProfileSheet -> {
                    overlays.editProfileRequest = null
                    true
                }
                overlays.showFollowSheet -> {
                    overlays.showFollowSheet = false
                    true
                }
                overlays.showAccountPreferencesSheet -> {
                    overlays.showAccountPreferencesSheet = false
                    true
                }
                overlays.showDebugDiagnosticsSheet -> {
                    overlays.showDebugDiagnosticsSheet = false
                    true
                }
                overlays.showAboutSheet -> {
                    overlays.showAboutSheet = false
                    true
                }
                overlays.activeProfileSettingsGroup != null -> {
                    overlays.activeProfileSettingsGroup = null
                    true
                }
                topicBackStack.isNotEmpty && ((feed.mobileShowingDetail && !isWideLayout) || (isWideLayout && feed.currentTab == MainTab.HOME && feed.activeTopicSummary != null)) -> {
                    popTopicBackStack()
                    true
                }
                feed.mobileShowingDetail && !isWideLayout -> {
                    closeMobileTopicDetail()
                    true
                }
                isWideLayout && feed.currentTab == MainTab.HOME && feed.mobileDetailReturnSheet != null -> {
                    closeMobileTopicDetail()
                    true
                }
                isFeedPaneCollapsed && isWideLayout && feed.currentTab == MainTab.HOME -> {
                    isFeedPaneCollapsed = false
                    true
                }
                shouldInterceptBackToRestoreReader(
                    isWideHome = isWideLayout && feed.currentTab == MainTab.HOME,
                    isReaderCollapsed = isReaderPaneCollapsed,
                    hasActiveTopic = feed.activeTopicSummary != null,
                    readerManuallyCollapsed = readerManuallyCollapsed
                ) -> {
                    isReaderPaneCollapsed = false
                    readerManuallyCollapsed = false
                    readerManuallyExpanded = true
                    true
                }
                feed.currentTab != MainTab.HOME -> {
                    feed.currentTab = MainTab.HOME
                    true
                }
                else -> false
            }
        }
    }

    val displayedTopics = remember(topics, feed.searchQuery, feed.currentSort, feed.latestSubFilter) {
        val q = feed.searchQuery.trim()
        val matched = if (q.isEmpty()) {
            topics
        } else {
            topics.filter { topic ->
                val authorDisplay = topic.originalPoster.name?.ifBlank { topic.originalPoster.username }
                    ?: topic.originalPoster.username
                topic.title.contains(q, ignoreCase = true) ||
                    authorDisplay.contains(q, ignoreCase = true) ||
                    topic.originalPoster.username.contains(q, ignoreCase = true) ||
                    topic.tags.any { it.contains(q, ignoreCase = true) }
            }
        }
        filterZeroReplyTopics(
            matched,
            (feed.currentSort == FeedSortFilter.LATEST || feed.currentSort == FeedSortFilter.NEW) &&
                feed.latestSubFilter == LatestFeedSubFilter.UNANSWERED
        )
    }

    val baseDensity = LocalDensity.current
    val targetFontScale = baseDensity.fontScale * fontScale
    val scaledDensity = remember(baseDensity.density, targetFontScale) {
        Density(
            density = baseDensity.density,
            fontScale = targetFontScale
        )
    }
    val materialScheme = remember(palette) { buildMaterialSchemeFromPalette(palette) }

    val forumCounts by forumUnread.counts.collectAsState()
    val effectiveUnreadCount = if (isAuthorized) {
        forumCounts?.total ?: liveUnreadNotificationCount.coerceAtLeast(0)
    } else {
        0
    }
    // Forum pagination, read-all and persisted notification counts must never include chat.
    val messageBadgeCount = if (isAuthorized) messageBadgeTotal(effectiveUnreadCount, chatUnreadCount) else 0
    val pmUnreadCount = if (isAuthorized) forumCounts?.privateMessages ?: 0 else 0
    val notificationCount = (effectiveUnreadCount - pmUnreadCount).coerceAtLeast(0)
    LaunchedEffect(messageBadgeCount, notificationCount, pmUnreadCount, currentUser?.username, isAuthorized) {
        if (isAuthorized) LinDoDiagnosticLogger.info(DiagnosticCategory.NETWORK, "Unread",
            "total=$messageBadgeCount notifications=$notificationCount pm=$pmUnreadCount chat=$chatUnreadCount")
        onMessageBadgeChanged(messageBadgeCount, currentUser?.username?.takeIf { isAuthorized && it.isNotBlank() })
    }
    LaunchedEffect(effectiveUnreadCount, currentUser?.username, isAuthorized) {
        onUnreadStateChanged(effectiveUnreadCount, currentUser?.username?.takeIf { isAuthorized && it.isNotBlank() })
    }
    do_.linux.lindo.ui.messages.LinDoLocalMessageNotificationEffect(
        isAuthorized = isAuthorized,
        homeReady = homeReady,
        username = fullUserProfile?.username ?: currentUser?.username.orEmpty(),
        notificationCount = notificationCount,
        pmUnreadCount = pmUnreadCount,
        chatUnreadCount = chatUnreadCount,
        forumReady = forumCounts != null,
        chatReady = community.channels != null,
        unreadSyncGeneration = forumUnread.version.toLong(),
        latestPushNotification = latestPushNotification,
        currentTab = feed.currentTab,
        messagesSubTab = feed.messagesSubTab,
        communityPage = community.page,
        onOpenMessagesRoute = { targetSubTab ->
            dismissCoveringSheets()
            feed.mobileShowingDetail = false
            feed.mobileDetailReturnSheet = null
            feed.messagesSubTab = targetSubTab
            feed.currentTab = MainTab.MESSAGES
            messageLists.reselectNonce++
        }
    )

    val verificationActive = overlays.showSiteVerifySheet ||
        overlays.activeWebLoginUrl?.endsWith("#lindo-verify", ignoreCase = true) == true ||
        PlatformSessionRecovery.isBridgeModalVisible?.invoke() == true
    SideEffect {
        PlatformSessionRecovery.verifying = verificationActive
        PlatformSessionRecovery.cancelVerification = {
            PlatformSessionRecovery.onDismissBridgeModal?.invoke()
            overlays.showSiteVerifySheet = false
            if (overlays.activeWebLoginUrl?.endsWith("#lindo-verify", ignoreCase = true) == true) closeWebPage()
        }
    }
    DisposableEffect(Unit) { onDispose {
        PlatformSessionRecovery.verifying = false
        PlatformSessionRecovery.cancelVerification = null
    } }
    val appTypography = MaterialTheme.typography
    val effectiveUiMotion = systemAnimationsEnabled && !palette.isLightweight
    val effectiveHeavyEffects = enableAnimations && systemAnimationsEnabled && !palette.isLightweight
    val lightweightSharpShapes = remember {
        val sharp = RoundedCornerShape(0.dp)
        androidx.compose.material3.Shapes(
            extraSmall = sharp,
            small = sharp,
            medium = sharp,
            large = sharp,
            extraLarge = sharp
        )
    }
    LinDoRootThemeShell(
        palette = palette,
        homeReady = homeReady,
        effectiveUiMotion = effectiveUiMotion,
        effectiveHeavyEffects = effectiveHeavyEffects,
        allowProgressSpin = systemAnimationsEnabled,
        isDarkTheme = isDarkTheme,
        effectiveHideMascot = effectiveHideMascot,
        appIcon = appIcon,
        fontScale = fontScale,
        targetFontScale = targetFontScale,
        networkRestoreVersion = networkRestoreVersion,
        siteVerificationRestoreVersion = siteVerificationRestoreVersion,
        isWebModalActive = (overlays.activeWebLoginUrl != null),
        openWebPage = ::openWebPage,
        requestGuestLogin = ::requestGuestLogin,
        guestReturn = guestReturn,
        featureOpen = ::openFeature,
        scaledDensity = scaledDensity,
        materialScheme = materialScheme,
        appTypography = appTypography
    ) {
                LaunchedEffect(PlatformSessionRecovery.verifying, overlays.showSiteVerifySheet, overlays.activeWebLoginUrl) {
                    if (PlatformSessionRecovery.verifying && !overlays.showSiteVerifySheet && overlays.activeWebLoginUrl == null) {
                        kotlinx.coroutines.delay(do_.linux.lindo.core.policy.VerifyCoordinator.PILL_DELAY_MS)
                        overlays.delayedVerifyPill = true
                    } else {
                        overlays.delayedVerifyPill = false
                    }
                }
                val showVerifyAttentionPill = do_.linux.lindo.core.network.NetworkPolicyEngine.verifyAttentionNeeded
                val forumStage = PlatformSessionRecovery.forumConnection.stage
                val bridgeModalOpen = PlatformSessionRecovery.isBridgeModalVisible?.invoke() == true
                val showVerificationStatus = (forumStage != ForumConnectionStage.Idle || overlays.delayedVerifyPill || PlatformSessionRecovery.verifyPillVisible || showVerifyAttentionPill) && !overlays.showSiteVerifySheet && !bridgeModalOpen && overlays.activeWebLoginUrl == null && !authCompleting
                val showReadingSyncPill = isAuthorized &&
                    do_.linux.lindo.core.network.NetworkPolicyEngine.readingSyncVerifyNeeded &&
                    !showVerificationStatus &&
                    !overlays.showSiteVerifySheet &&
                    !bridgeModalOpen &&
                    overlays.activeWebLoginUrl == null &&
                    !authCompleting &&
                    !overlays.showAuthSheet &&
                    overlays.guestLoginPrompt == null
                val activeExpiredUser = sessionExpiredBannerUser?.takeIf {
                    !isAuthorized && !overlays.showAuthSheet && overlays.activeWebLoginUrl == null && overlays.guestLoginPrompt == null
                }

                val pauseLiveReplies = verificationActive || showVerificationStatus || authCompleting ||
                    overlays.showAuthSheet || overlays.activeWebLoginUrl != null || overlays.guestLoginPrompt != null
                val showSessionNotices = showVerificationStatus || showReadingSyncPill || activeExpiredUser != null
                val sessionNotices: @Composable androidx.compose.foundation.layout.BoxScope.(
                    useWide: Boolean,
                    viewportWidth: Dp,
                    dockHeight: Dp
                ) -> Unit = { useWide, _, dockHeight ->
                    LinDoSessionNoticesOverlay(
                        useWide = useWide,
                        dockHeight = dockHeight,
                        overlays = overlays,
                        mobileShowingDetail = feed.mobileShowingDetail,
                        showVerificationStatus = showVerificationStatus,
                        showVerifyAttentionPill = showVerifyAttentionPill,
                        showReadingSyncPill = showReadingSyncPill,
                        forumStage = forumStage,
                        activeExpiredUser = activeExpiredUser,
                        isVerificationModalOpen = ::isVerificationModalOpen,
                        handleConnectionAction = ::handleConnectionAction,
                        openEmbeddedPage = ::openEmbeddedPage,
                        scope = scope,
                        hasEmbeddedWebLogin = hasEmbeddedWebLogin,
                        activeTopicSummary = feed.activeTopicSummary,
                        onOpenTopicRetry = { curTopic ->
                            openTopic(curTopic, isManualRetry = true, bypassCache = true)
                        },
                        onRefreshTopics = { loadTopics(isManualRefresh = true) },
                        onRequestGuestLogin = ::requestGuestLogin,
                        onClearExpiredBanner = {
                            sessionExpiredBannerUser = null
                            UserApiKeyAuthManager.clearExpiredSessionNotice()
                        }
                    )
                }

                val renderNonHomeTabContent: @Composable (MainTab, Boolean) -> Unit = { tab, switchHomeBeforeOpen ->
                    when (tab) {
                        MainTab.DISCOVER -> {
                            CommunityDiscoverScreen(
                                browse = discoverList,
                                hotTopics = feed.discoverHotTopics.ifEmpty { topics.filterNot { it.pinned }.take(5) },
                                isLoadingHot = feed.isLoadingDiscoverHot,
                                isAuthorized = isAuthorized,
                                onRefreshHot = ::refreshDiscoverHotTopics,
                                onSelectCategory = { catId -> selectCategoryExternally(catId) },
                                onSelectTag = { tag -> selectTagExternally(tag) },
                                onSelectTopic = { topic ->
                                    if (switchHomeBeforeOpen) feed.currentTab = MainTab.HOME
                                    openTopic(topic)
                                },
                                onOpenGlobalSearch = ::openGlobalSearch,
                                onOpenWebUrl = { openSmartUrl(it) }
                            )
                        }
                        MainTab.MESSAGES -> key(messageLists) {
                            CommunityMessagesScreen(
                                chatUnread = chatUnreadCount > 0,
                                chatUnreadCount = chatUnreadCount,
                                isAuthorized = isAuthorized,
                                username = fullUserProfile?.username ?: currentUser?.username.orEmpty(),
                                globalUnreadCount = notificationCount,
                                pmUnreadCount = pmUnreadCount,
                                selectedSubTab = feed.messagesSubTab,
                                onSelectSubTab = { feed.messagesSubTab = it },
                                selectedCategoryFilter = feed.messagesCategoryFilter,
                                onSelectCategoryFilter = { feed.messagesCategoryFilter = it },
                                lists = messageLists,
                                community = community,
                                externalRefreshNonce = feed.messagesExternalRefreshNonce,
                                onRefreshStateChanged = { loading, failed ->
                                    feed.isLoadingMessagesScreen = loading
                                    feed.messagesScreenFailed = failed
                                },
                                onRequestLogin = ::showLoginOptions,
                                onSelectTopicId = { tid, title, postNum, focusFooter ->
                                    if (switchHomeBeforeOpen) feed.currentTab = MainTab.HOME
                                    openTopicById(
                                        tid,
                                        title,
                                        postNum,
                                        forceRefresh = true,
                                        focusPostFooter = focusFooter
                                    )
                                },
                                onSelectMessageTopic = { topic ->
                                    if (switchHomeBeforeOpen) feed.currentTab = MainTab.HOME
                                    openTopic(topic)
                                },
                                onInspectUser = { uname -> overlays.openUserCard(uname) },
                                onInspectBadge = { badge -> overlays.inspectedBadge = badge },
                                onUnreadCountSynced = { unread ->
                                    liveUnreadNotificationCount = unread
                                    fullUserProfile = fullUserProfile?.copy(unreadNotifications = unread)
                                },
                                onManagePrivateMessages = { start ->
                                    overlays.pmStart = start
                                    overlays.pmInitialRecipient = null
                                    overlays.pmInitialDraft = null
                                    overlays.showPrivateMessagesSheet = true
                                },
                                onOpenWebUrl = { openSmartUrl(it) },
                                onMarkedAllRead = {
                                    val remaining = UserApiKeyAuthManager.cachedUnreadNotificationCount
                                    liveUnreadNotificationCount = remaining
                                    fullUserProfile = fullUserProfile?.copy(unreadNotifications = remaining)
                                }
                            )
                        }
                        MainTab.PROFILE -> {
                            CommunityProfileScreen(
                                listState = profileList,
                                isDarkTheme = isDarkTheme,
                                wideSplitEnabled = feed.wideSplitEnabled,
                                showWideLayoutOption = feed.windowSupportsWide,
                                onToggleWideSplit = {
                                    feed.wideSplitEnabled = !feed.wideSplitEnabled
                                    UserApiKeyAuthManager.updateWideSplitPref(feed.wideSplitEnabled)
                                },
                                fontScale = fontScale,
                                enableAnimations = enableAnimations,
                                themeOption = themeOption,
                                themeStyle = themeStyle,
                                isCompactFeed = isCompactFeed,
                                defaultSearchExpanded = defaultSearchExpanded,
                                isAuthorized = isAuthorized,
                                currentUser = currentUser,
                                fullProfile = fullUserProfile,
                                earnedBadges = profileEarnedBadges,
                                isLoadingProfile = isSyncingUserProfile,
                                isLoadingBadges = isLoadingProfileBadges,
                                onAutoRefreshProfile = {
                                    // Visible PROFILE tab with missing profile/badges MUST run as foreground (`background = false`)
                                    // so it preempts background ReadingSync `/challenge` locks instead of starving for 22s.
                                    val coldVisibleProfile = fullUserProfile == null || profileEarnedBadges.isEmpty()
                                    syncUserProfile(background = !coldVisibleProfile)
                                },
                                onToggleDark = { updateThemePref(!isDarkTheme) },
                                onChangeFontScale = { updateFontScalePref(it) },
                                onToggleAnimations = { updateAnimationsPref(!enableAnimations) },
                                onSelectThemeOption = { updateBrandThemeOption(it) },
                                onSelectThemeStyle = { updateThemeStyle(it) },
                                onOpenAppIcon = openAppIconPage,
                                onToggleCompactFeed = { updateCompactFeedMode(!isCompactFeed) },
                                onDefaultSearchExpandedChange = {
                                    defaultSearchExpanded = it
                                    UserApiKeyAuthManager.updateHomeSearchExpanded(it)
                                },
                                onOpenNotifications = { feed.currentTab = MainTab.MESSAGES },
                                onOpenMyTopics = { overlays.showMyTopicsSheet = true },
                                onOpenActivities = {
                                    overlays.activitiesInitialTab = UserActionFilterTab.ALL
                                    overlays.showActivitiesSheet = true
                                },
                                onOpenBookmarks = { overlays.showBookmarksSheet = true },
                                onOpenPinnedTopics = { overlays.showPinnedTopicsSheet = true },
                                onOpenFeedbackTopic = {
                                    openTopicById(
                                        topicId = LINDO_FEEDBACK_TOPIC_ID,
                                        fallbackTitle = platformCopy("Lindo 社区主贴与更新日志", "Bài chính cộng đồng Lindo và nhật ký cập nhật"),
                                        forceRefresh = false
                                    )
                                },
                                onMessageAuthor = {
                                    if (isAuthorized) {
                                        overlays.pmInitialDraft = null
                                        overlays.pmInitialRecipient = AuthorFeedbackSpec.AUTHOR_USERNAME
                                        overlays.showPrivateMessagesSheet = true
                                    } else {
                                        guestReturn.privateRecipient = AuthorFeedbackSpec.AUTHOR_USERNAME
                                        requestGuestLogin(
                                            title = LinDoAuthCopy.GUEST_PRIVATE_MESSAGE_TITLE.text,
                                            subtitle = LinDoAuthCopy.GUEST_PRIVATE_MESSAGE_SUBTITLE.format(
                                                AuthorFeedbackSpec.AUTHOR_USERNAME
                                            )
                                        )
                                    }
                                },
                                onOpenReadHistory = { overlays.showReadHistorySheet = true },
                                onOpenCloudDrafts = { overlays.showCloudDraftsSheet = true },
                                onOpenPrivateMessages = {
                                    overlays.pmInitialRecipient = null
                                    overlays.pmInitialDraft = null
                                    overlays.showPrivateMessagesSheet = true
                                },
                                onOpenFollowSheet = { overlays.showFollowSheet = true },
                                onOpenAboutSheet = { overlays.showAboutSheet = true },
                                onOpenDebugDiagnostics = { overlays.showDebugDiagnosticsSheet = true },
                                onInspectBadge = { overlays.inspectedBadge = it },
                                onOpenBadgesCenter = {
                                    overlays.badgesCenterUsername = fullUserProfile?.username ?: currentUser?.username
                                    overlays.showBadgesCenterSheet = true
                                },
                                onOpenAuthSheet = ::openAccountManagement,
                                onGenerateQrLogin = {
                                    overlays.qrLoginDeepLinkToken = null
                                    overlays.qrLoginSheetMode = QrLoginMode.GENERATE
                                },
                                onScanQrLogin = ::openQrLoginInstead,
                                onOpenWebUrl = { openSmartUrl(it) },
                                onRequestLogin = ::showLoginOptions,
                                onRequestGuestLogin = ::requestGuestLogin,
                                onLogout = {
                                    overlays.showLogoutConfirm = true
                                },
                                activeSettingsGroup = overlays.activeProfileSettingsGroup,
                                onSelectSettingsGroup = { overlays.activeProfileSettingsGroup = it }
                            )
                        }
                        MainTab.HOME -> Unit
                    }
                }

                val canCheckUpdates = isAppForeground && AppUpdateManager.apkInstaller != null &&
                    !AppUpdateManager.downloading && !AppUpdateManager.dialogVisible && !AppUpdateManager.betaDialogVisible
                LaunchedEffect(canCheckUpdates) {
                    if (!canCheckUpdates) return@LaunchedEffect
                    delay(4000L)
                    while (isActive) {
                        AppUpdateManager.refreshIfStale()
                        delay(AppUpdateManager.timeUntilNextCheck().coerceAtLeast(1000L))
                    }
                }
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val canUseWideLayout = shouldUseWideSplitLayout(maxWidth.value, maxHeight.value)
                    // 移动端平板/折叠屏可在设置里改为单栏（按直板布局放宽）
                    val useWideLayout = canUseWideLayout && feed.wideSplitEnabled
                    var navigationDockHeightPx by remember(useWideLayout) { mutableIntStateOf(0) }
                    val navigationDockHeight = with(scaledDensity) { navigationDockHeightPx.toDp() }
                    val measureNavigationDock = Modifier.onSizeChanged { navigationDockHeightPx = it.height }
                    val isCompactWideRail = maxWidth < 760.dp
                    SideEffect {
                        isWideLayout = useWideLayout
                        compactWideRail = isCompactWideRail
                        feed.windowSupportsWide = canUseWideLayout
                    }
                    LaunchedEffect(useWideLayout) {
                        if (!useWideLayout) {
                            isFeedPaneCollapsed = false
                            isReaderPaneCollapsed = false
                        } else {
                            isReaderPaneCollapsed = resolveReaderPaneCollapsedOnWideLayout(
                                hasActiveTopic = feed.activeTopicSummary != null,
                                manuallyExpanded = readerManuallyExpanded
                            )
                        }
                    }
                    LaunchedEffect(useWideLayout, autoOpenFirstTopic, feed.currentTab, isAuthorized, isGuestMode, topics.isNotEmpty(), readerManuallyCollapsed) {
                        if (!useWideLayout || !autoOpenFirstTopic || !canAutoOpenFirstTopic(readerClosed, readerManuallyCollapsed) || feed.currentTab != MainTab.HOME ||
                            (!isAuthorized && !isGuestMode) || feed.activeTopicSummary != null) return@LaunchedEffect
                        val first = topics.firstOrNull { !it.pinned } ?: topics.firstOrNull() ?: return@LaunchedEffect
                        if (!isAuthorized && LinuxDoRepository.findCategoryById(first.categoryId)?.readRestricted != false) return@LaunchedEffect
                        isReaderPaneCollapsed = false
                        feed.activeTopicSummary = first
                        openTabs?.open(first)
                        feed.detailLoadJob = scope.launch {
                            feed.isLoadingDetail = true
                            try {
                                val loaded = LinuxDoRepository.fetchTopicDetail(first.id, first, trackVisit = false)
                                if (feed.activeTopicSummary?.id == first.id) feed.activeTopicDetail = loaded
                            } finally {
                                if (feed.activeTopicSummary?.id == first.id) feed.isLoadingDetail = false
                            }
                        }
                    }

                    Column(Modifier.fillMaxSize()) {
                    if (!isAuthorized && !isGuestMode) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                        ) {
                            GoogleWelcomeLoginScreen(
                                statusMessage = overlays.authStatusHint,
                                onOpenAppIcon = openAppIconPage,
                                onOpenSavedAccounts = (::openAccountManagement).takeIf { SavedAccounts.accounts.isNotEmpty() },
                                onPrimaryWebLogin = ::triggerPrimaryLogin,
                                onBrowserOneClickAuth = {
                                    triggerBrowserOneClickLogin()
                                },
                                onScanQrLogin = ::openQrLoginInstead,
                                secondaryActionLabel = LinDoAuthCopy.SYSTEM_BROWSER_AUTH.text,
                                secondaryActionIcon = LinDoIcons.Globe,
                                onToggleDark = { updateThemePref(!isDarkTheme) },
                                onGuestBrowse = {
                                    if (!GuestStartup.deferred && !SavedAccounts.busy && !authCompleting && !UserApiKeyAuthManager.isAuthorized()) {
                                        feed.currentSort = FeedSortFilter.LATEST
                                        isGuestMode = true
                                        sessionExpiredBannerUser = null
                                    }
                                }
                            )
                        }
                    } else if (useWideLayout) {
                        val mobileWideNav = true
                        var readerActionsWidth by remember { mutableStateOf(0.dp) }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onKeyEvent { event ->
                                    val foldLeft = resolveSplitPaneKeyEventDirection(event)
                                    if (foldLeft != null) handleSplitPaneDirectionShortcut(foldLeft) else false
                                }
                        ) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(palette.cardSurface)
                                    .windowInsetsPadding(
                                        WindowInsets.systemBars
                                            .union(WindowInsets.displayCutout)
                                            .only(WindowInsetsSides.Horizontal)
                                    )
                            ) {
                            when (feed.currentTab) {
                                MainTab.HOME -> {
                                    var isDraggingSplitter by remember { mutableStateOf(false) }
                                    var latestDraggedFraction by remember { mutableFloatStateOf(splitFraction) }
                                    var hasDraggedFractionChange by remember { mutableStateOf(false) }
                                    val collapseState = isFeedPaneCollapsed to isReaderPaneCollapsed
                                    var settledCollapseState by remember { mutableStateOf(collapseState) }
                                    var animateDoubleTapReset by remember { mutableStateOf(false) }
                                    val splitDensity = LocalDensity.current
                                    val currentSplitFraction by rememberUpdatedState(splitFraction)
                                    val currentUpdateSplitFraction by rememberUpdatedState<(Float, Boolean) -> Unit> { next, persist ->
                                        updateSplitFraction(next, persist)
                                    }

                                    fun finishSplitterDrag() {
                                        if (!isDraggingSplitter && !hasDraggedFractionChange) return
                                        val shouldPersist = hasDraggedFractionChange
                                        val finalFraction = if (shouldPersist) latestDraggedFraction else currentSplitFraction
                                        isDraggingSplitter = false
                                        hasDraggedFractionChange = false
                                        if (shouldPersist) {
                                            currentUpdateSplitFraction(finalFraction, true)
                                        }
                                    }

                                    DisposableEffect(Unit) {
                                        onDispose {
                                            finishSplitterDrag()
                                        }
                                    }
                                    LaunchedEffect(isFeedPaneCollapsed, isReaderPaneCollapsed) {
                                        if ((isFeedPaneCollapsed || isReaderPaneCollapsed) && (isDraggingSplitter || hasDraggedFractionChange)) {
                                            finishSplitterDrag()
                                        }
                                    }

                                    BoxWithConstraints(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(palette.canvas)
                                    ) {
                                        val paneContainerWidthDp = maxWidth.value
                                        val currentPaneContainerWidthDp by rememberUpdatedState(paneContainerWidthDp)
                                        val leftPaneWidthDp = computeSplitPaneLeftWidthDp(
                                            availableContentWidthDp = paneContainerWidthDp,
                                            fraction = splitFraction
                                        )
                                        val leftPaneWidth = leftPaneWidthDp.dp
                                        val minRightWidthDp = if (paneContainerWidthDp < 700f) {
                                            FOLDABLE_COMPACT_MIN_RIGHT_PANE_WIDTH_DP
                                        } else {
                                            MIN_RIGHT_PANE_WIDTH_DP
                                        }
                                        val splitRightPaneWidth = (paneContainerWidthDp - leftPaneWidthDp - 1f)
                                            .coerceAtLeast(minRightWidthDp).dp
                                        val paneTargets = computeWidePaneLayoutTargets(
                                            containerWidthDp = paneContainerWidthDp,
                                            splitFraction = splitFraction,
                                            isFeedCollapsed = isFeedPaneCollapsed,
                                            isReaderCollapsed = isReaderPaneCollapsed
                                        )
                                        val isCollapseTransitioning = collapseState != settledCollapseState
                                        val allowPaneMotion = LocalLinDoAnimations.current &&
                                            !isDraggingSplitter &&
                                            (isCollapseTransitioning || animateDoubleTapReset)
                                        val paneAnimSpec: androidx.compose.animation.core.AnimationSpec<Dp> = if (allowPaneMotion) {
                                            tween(
                                                durationMillis = 240,
                                                easing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                                            )
                                        } else {
                                            androidx.compose.animation.core.snap()
                                        }
                                        val animatedFeedLeadingPadState = androidx.compose.animation.core.animateDpAsState(
                                            targetValue = paneTargets.feedLeadingPadDp.dp,
                                            animationSpec = paneAnimSpec,
                                            label = "animatedFeedLeadingPad"
                                        )
                                        val animatedLeftPaneWidthState = androidx.compose.animation.core.animateDpAsState(
                                            targetValue = paneTargets.feedWidthDp.dp,
                                            animationSpec = paneAnimSpec,
                                            label = "animatedLeftPaneWidth"
                                        )
                                        val animatedReaderWidthState = androidx.compose.animation.core.animateDpAsState(
                                            targetValue = paneTargets.readerWidthDp.dp,
                                            animationSpec = paneAnimSpec,
                                            label = "animatedReaderWidth"
                                        )
                                        val animatedReaderCenterInsetState = androidx.compose.animation.core.animateDpAsState(
                                            targetValue = paneTargets.readerCenterInsetDp.dp,
                                            animationSpec = paneAnimSpec,
                                            label = "animatedReaderCenterInset"
                                        )
                                        if (allowPaneMotion) {
                                            val animationsSettled =
                                                kotlin.math.abs(animatedFeedLeadingPadState.value.value - paneTargets.feedLeadingPadDp) <= 0.5f &&
                                                    kotlin.math.abs(animatedLeftPaneWidthState.value.value - paneTargets.feedWidthDp) <= 0.5f &&
                                                    kotlin.math.abs(animatedReaderWidthState.value.value - paneTargets.readerWidthDp) <= 0.5f &&
                                                    kotlin.math.abs(animatedReaderCenterInsetState.value.value - paneTargets.readerCenterInsetDp) <= 0.5f
                                            LaunchedEffect(collapseState, animateDoubleTapReset, animationsSettled) {
                                                if (animationsSettled) {
                                                    settledCollapseState = collapseState
                                                    animateDoubleTapReset = false
                                                }
                                            }
                                        } else if (isCollapseTransitioning || animateDoubleTapReset) {
                                            LaunchedEffect(collapseState, animateDoubleTapReset, allowPaneMotion) {
                                                settledCollapseState = collapseState
                                                animateDoubleTapReset = false
                                            }
                                        }
                                        val effectiveFeedLeadingPad = if (allowPaneMotion) animatedFeedLeadingPadState.value else paneTargets.feedLeadingPadDp.dp
                                        val effectiveLeftPaneWidth = if (allowPaneMotion) animatedLeftPaneWidthState.value else paneTargets.feedWidthDp.dp
                                        val effectiveReaderWidth = if (allowPaneMotion) animatedReaderWidthState.value else paneTargets.readerWidthDp.dp
                                        val effectiveReaderCenterInset = if (allowPaneMotion) animatedReaderCenterInsetState.value else paneTargets.readerCenterInsetDp.dp
                                        val showCenteredFeedFlanks = effectiveFeedLeadingPad > 0.5.dp
                                        val showSplitDivider = !isFeedPaneCollapsed &&
                                            !isReaderPaneCollapsed &&
                                            effectiveLeftPaneWidth > 0.5.dp &&
                                            effectiveReaderWidth > 0.5.dp

                                        Row(modifier = Modifier.fillMaxSize()) {
                                            if (effectiveFeedLeadingPad > 0.5.dp) {
                                                Spacer(modifier = Modifier.width(effectiveFeedLeadingPad))
                                            }
                                            if (effectiveLeftPaneWidth > 0.5.dp) {
                                                val innerFeedWidth = if (isFeedPaneCollapsed) {
                                                    leftPaneWidth
                                                } else {
                                                    effectiveLeftPaneWidth.coerceAtLeast(leftPaneWidth)
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .width(effectiveLeftPaneWidth)
                                                        .fillMaxHeight()
                                                        .testTag("wide_feed_pane_container")
                                                        .graphicsLayer { clip = true }
                                                        .drawWithContent {
                                                            drawContent()
                                                            if (showCenteredFeedFlanks) {
                                                                val strokePx = 0.5.dp.toPx()
                                                                drawLine(
                                                                    color = palette.hairline,
                                                                    start = Offset(strokePx / 2f, 0f),
                                                                    end = Offset(strokePx / 2f, size.height),
                                                                    strokeWidth = strokePx
                                                                )
                                                                drawLine(
                                                                    color = palette.hairline,
                                                                    start = Offset(size.width - strokePx / 2f, 0f),
                                                                    end = Offset(size.width - strokePx / 2f, size.height),
                                                                    strokeWidth = strokePx
                                                                )
                                                            }
                                                        }
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .wrapContentWidth(Alignment.End, unbounded = true)
                                                            .width(innerFeedWidth)
                                                            .fillMaxHeight()
                                                    ) {
                                                        CommunityHomeFeedPane(
                                                            openTopicsBar = if (isWideLayout) null else topicBar,
                                                            topics = displayedTopics,
                                                            listState = feedListState,
                                                            pinnedExpansion = homePinnedExpanded,
                                                            selectedTopicId = feed.activeTopicSummary?.id,
                                                            selectedCategoryId = feed.selectedCategoryId,
                                                            selectedTag = feed.selectedTag,
                                                            currentSort = feed.currentSort,
                                                            latestSubFilter = feed.latestSubFilter,
                                                            onSelectLatestSubFilter = ::handleSelectLatestSubFilter,
                                                            currentTopPeriod = feed.currentTopPeriod,
                                                            searchQuery = feed.searchQuery,
                                                            isLoading = feed.isLoadingTopics,
                                                            isLoadingMore = feed.isLoadingMoreTopics,
                                                            hasMoreTopics = feed.hasMoreTopics,
                                                            loadMoreError = feed.loadMoreError,
                                                            loadMoreErrorMessage = feed.loadMoreErrorMessage,
                                                            loadMoreErrorIsChallenge429 = feed.loadMoreErrorIsChallenge429,
                                                            navigationDockHeight = navigationDockHeight,
                                                            useWideFeedSurface = true,
                                                            errorMessage = feed.feedError,
                                                            errorIsChallenge429 = feed.feedErrorIsChallenge429,
                                                            refreshUpToDateNotice = feed.refreshUpToDateNotice,
                                                            pendingNewCount = if (feed.currentSort == FeedSortFilter.LATEST && feed.latestSubFilter != LatestFeedSubFilter.ACTIVITY) 0 else pendingNewCount,
                                                            pendingNewTopicsOnly = feed.currentSort == FeedSortFilter.LATEST &&
                                                                CommunityCustomization.preferences.pendingFeedNewTopicsOnly,
                                                            customTopRangeConfig = feed.customTopRangeConfig,
                                                            onApplyCustomTopRange = { cfg ->
                                                                feed.customTopRangeConfig = cfg
                                                                loadTopics(
                                                                    sort = FeedSortFilter.TOP,
                                                                    categoryId = feed.selectedCategoryId,
                                                                    tag = feed.selectedTag,
                                                                    topPeriod = TopPeriodFilter.CUSTOM,
                                                                    customRangeOverride = cfg
                                                                )
                                                            },
                                                            enableAnimations = enableAnimations,
                                                            fontScale = fontScale,
                                                            isCompactFeed = isCompactFeed,
                                                            defaultSearchExpanded = defaultSearchExpanded,
                                                            isReaderPaneCollapsed = isReaderPaneCollapsed,
                                                            onToggleReaderPaneCollapse = ::toggleReaderPaneCollapse,
                                                            isAuthorized = isAuthorized,
                                                            currentUser = currentUser,
                                                            unreadNotificationCount = messageBadgeCount,
                                                            onRequestLogin = ::showLoginOptions,
                                                            onSearchChange = { feed.searchQuery = it },
                                                            onOpenGlobalSearch = ::openGlobalSearch,
                                                            onOpenPinnedTopics = { overlays.showPinnedTopicsSheet = true },
                                                            onOpenCreateTopic = {
                                                                if (isAuthorized) {
                                                                    overlays.pendingNewTopicDraft = null
                                                                    overlays.showCreateTopicSheet = true
                                                                } else {
                                                                    requestGuestLogin(GuestGateScenario.PUBLISH_TOPIC)
                                                                }
                                                            },
                                                            onOpenNotifications = {
                                                                switchMainTabSafely(MainTab.MESSAGES, fromNavigation = false)
                                                            },
                                                            onToggleCompactMode = {
                                                                updateCompactFeedMode(!isCompactFeed)
                                                            },
                                                            onSelectCategory = { catId ->
                                                                selectCategoryWithGuestGuard(catId)
                                                            },
                                                            onSelectTag = { tag ->
                                                                LinDoDiagnosticLogger.recordBreadcrumb("UI", if (tag.isNullOrBlank()) "filter=tag:clear" else "filter=tag:set")
                                                                feed.selectedTag = tag
                                                                loadTopics(feed.currentSort, feed.selectedCategoryId, tag, feed.currentTopPeriod)
                                                            },
                                                            onSearchTags = { q ->
                                                                LinuxDoRepository.searchBrowseTags(q)
                                                            },
                                                            onSelectSort = ::handleSelectSort,
                                                            onSelectTopPeriod = { period ->
                                                                if (period == TopPeriodFilter.CUSTOM && !isAuthorized) {
                                                                    requestGuestLogin(
                                                                        title = platformCopy("登录后使用自定义热榜区间", "Đăng nhập để dùng khoảng thời gian nổi bật tùy chỉnh"),
                                                                        subtitle = platformCopy("自定义时间范围与排序热榜基于社区搜索接口，登录账号后即可使用。", "Bảng nổi bật theo khoảng thời gian và cách sắp xếp tùy chỉnh dựa trên API tìm kiếm của cộng đồng; đăng nhập là dùng được.")
                                                                    )
                                                                } else {
                                                                    feed.currentTopPeriod = period
                                                                    if (period != TopPeriodFilter.CUSTOM || feed.customTopRangeConfig != null) {
                                                                        loadTopics(FeedSortFilter.TOP, feed.selectedCategoryId, feed.selectedTag, period)
                                                                    }
                                                                }
                                                            },
                                                            onApplyPendingNewTopics = { applyPendingNewTopics() },
                                                            onRefresh = { loadTopics(feed.currentSort, feed.selectedCategoryId, feed.selectedTag, feed.currentTopPeriod, isManualRefresh = true) },
                                                            onLoadMore = { loadNextPageTopics() },
                                                            onClearLoadMoreError = { feed.loadMoreError = false },
                                                            onOpenWebUrl = { openWebPage(it) },
                                                            onOpenTopicById = { tid, title -> openTopicById(tid, title) },
                                                            onSelectTopic = { openTopic(it, resumeTab = true) },
                                                            onAvatarClick = { switchMainTabSafely(MainTab.PROFILE) }
                                                        )
                                                    }
                                                }
                                            }

                                            if (showSplitDivider) {
                                                Box(
                                                    modifier = Modifier
                                                        .width(if (isDraggingSplitter) 1.5.dp else 1.dp)
                                                        .fillMaxHeight()
                                                        .background(
                                                            if (isDraggingSplitter) palette.tabIndicatorColor.copy(alpha = 0.85f)
                                                            else palette.hairline
                                                        )
                                                )
                                            }

                                            if (effectiveReaderWidth > 0.5.dp) {
                                                val readerContainerModifier = if (!isReaderPaneCollapsed) {
                                                    Modifier
                                                        .weight(1f)
                                                        .fillMaxHeight()
                                                } else {
                                                    Modifier
                                                        .width(effectiveReaderWidth)
                                                        .fillMaxHeight()
                                                        .graphicsLayer {
                                                            clip = true
                                                            alpha = (effectiveReaderWidth.value / 120f).coerceIn(0f, 1f)
                                                        }
                                                }
                                                Box(modifier = readerContainerModifier) {
                                                    val readerInnerModifier = if (isReaderPaneCollapsed) {
                                                        Modifier
                                                            .wrapContentWidth(Alignment.Start, unbounded = true)
                                                            .width(splitRightPaneWidth)
                                                            .fillMaxHeight()
                                                    } else {
                                                        Modifier.fillMaxSize()
                                                    }
                                                    Box(modifier = readerInnerModifier) {
                                                        CommunityTopicReaderPane(
                                                            openTopicsBar = topicBar,
                                                            openTabs = activePositionStore, resumedTabView = resumedTabView,
                                                            onCloseTopic = closeSingleTopic,
                                                            pauseLiveUpdates = pauseLiveReplies,
                                                            onLivePosts = ::appendLiveReplies,
                                                            onTopicEdited = if (isAuthorized) ::refreshEditedTopic else null,
                                                            summary = feed.activeTopicSummary,
                                                            detail = feed.activeTopicDetail,
                                                            targetPostNumber = feed.activeTargetPostNumber,
                                                            resumedFromHistory = feed.activeResumedFromHistory,
                                                            targetPostFooter = feed.activeTargetFocusFooter,
                                                            targetFloorJumpNonce = feed.targetFloorJumpNonce,
                                                            isAuthorized = isAuthorized,
                                                            initialReplyDraft = overlays.pendingReplyDraft,
                                                            onConsumeReplyDraft = { overlays.pendingReplyDraft = null },
                                                            composerExitInterceptor = readerComposerExitInterceptor,
                                                            isLoading = feed.isLoadingDetail,
                                                            enableAnimations = enableAnimations,
                                                            showBackButton = topicBackStack.isNotEmpty || feed.mobileDetailReturnSheet != null,
                                                            navigationDockHeight = navigationDockHeight,
                                                            onFloatingActionsWidth = if (mobileWideNav) ({ readerActionsWidth = it }) else null,
                                                            horizontalCenterInset = effectiveReaderCenterInset,
                                                            isFeedPaneCollapsed = isFeedPaneCollapsed,
                                                            onToggleFeedPaneCollapse = if (isFeedPaneCollapsed || feed.activeTopicSummary != null) {
                                                                ::toggleFeedPaneCollapse
                                                            } else {
                                                                null
                                                            },
                                                            onBack = { if (!popTopicBackStack() && feed.mobileDetailReturnSheet != null) closeMobileTopicDetail() },
                                                            onRefresh = {
                                                                val retryFloor = if (feed.activeTopicDetail?.loadError != null) feed.activeTargetPostNumber else null
                                                                feed.activeTopicSummary?.let { openTopic(it, retryFloor, isManualRetry = true) }
                                                            },
                                                            onUnavailable = ::returnFromUnavailableTopic,
                                                            onDetailUpdated = ::syncUpdatedTopicDetail,
                                                            onInspectBadge = { overlays.inspectedBadge = it },
                                                            onInspectUser = { overlays.openUserCard(it) },
                                                            onSelectTag = { tag -> selectTagExternally(tag) },
                                                            onOpenWebUrl = { openSmartUrl(it, fromInReaderLink = true) },
                                                            onRequestLogin = ::showLoginOptions
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        val showSplitHandle = !isFeedPaneCollapsed &&
                                            !isReaderPaneCollapsed &&
                                            (isDraggingSplitter || animateDoubleTapReset || (
                                                effectiveFeedLeadingPad <= 0.5.dp &&
                                                    kotlin.math.abs(effectiveLeftPaneWidth.value - leftPaneWidth.value) <= 1f
                                            ))
                                        val currentAnimationsEnabled by rememberUpdatedState(LocalLinDoAnimations.current)
                                        val effectiveLeftPaneWidthState = rememberUpdatedState(effectiveLeftPaneWidth)
                                        if (showSplitHandle) {
                                            LinDoResizableSplitHandleOverlay(
                                                seamOffsetXProvider = { effectiveLeftPaneWidthState.value },
                                                isActiveDrag = isDraggingSplitter,
                                                onDragStart = {
                                                    val startFraction = if (animateDoubleTapReset) {
                                                        computeUpdatedSplitFractionAfterDrag(
                                                            availableContentWidthDp = currentPaneContainerWidthDp,
                                                            currentLeftWidthDp = effectiveLeftPaneWidthState.value.value,
                                                            dragDeltaDp = 0f
                                                        )
                                                    } else {
                                                        currentSplitFraction
                                                    }
                                                    animateDoubleTapReset = false
                                                    settledCollapseState = collapseState
                                                    latestDraggedFraction = startFraction
                                                    val changedFromTarget = startFraction != currentSplitFraction
                                                    hasDraggedFractionChange = changedFromTarget
                                                    if (changedFromTarget) {
                                                        updateSplitFraction(startFraction, persist = false)
                                                    }
                                                    isDraggingSplitter = true
                                                },
                                                onDragDeltaPx = { deltaPx ->
                                                    val deltaDp = with(splitDensity) { deltaPx.toDp().value }
                                                    val containerWidthDp = currentPaneContainerWidthDp
                                                    val currentActualLeftDp = computeSplitPaneLeftWidthDp(
                                                        availableContentWidthDp = containerWidthDp,
                                                        fraction = latestDraggedFraction
                                                    )
                                                    val nextFraction = computeUpdatedSplitFractionAfterDrag(
                                                        availableContentWidthDp = containerWidthDp,
                                                        currentLeftWidthDp = currentActualLeftDp,
                                                        dragDeltaDp = deltaDp
                                                    )
                                                    latestDraggedFraction = nextFraction
                                                    hasDraggedFractionChange = true
                                                    updateSplitFraction(nextFraction, persist = false)
                                                },
                                                onDragEnd = { finishSplitterDrag() },
                                                onDoubleTapReset = {
                                                    isDraggingSplitter = false
                                                    hasDraggedFractionChange = false
                                                    latestDraggedFraction = defaultSplitFractionForPlatform
                                                    animateDoubleTapReset = currentAnimationsEnabled &&
                                                        kotlin.math.abs(currentSplitFraction - defaultSplitFractionForPlatform) > 0.001f
                                                    updateSplitFraction(defaultSplitFractionForPlatform, persist = true)
                                                }
                                            )
                                        }
                                    }
                                }

                                MainTab.DISCOVER, MainTab.MESSAGES, MainTab.PROFILE -> {
                                    renderNonHomeTabContent(feed.currentTab, true)
                                }
                            }
                            }
                        }
                        if (mobileWideNav) {
                            GoogleM3NavigationBar(
                                currentTab = feed.currentTab,
                                trailingActionsWidth = readerActionsWidth,
                                unreadCount = messageBadgeCount,
                                chatUnread = chatUnreadCount > 0,
                                hasUpdate = AppUpdateManager.latestInfo?.hasUpdate == true,
                                onSelectTab = ::switchMainTabSafely,
                                onPublishClick = {
                                    if (isAuthorized) {
                                        overlays.pendingNewTopicDraft = null
                                        overlays.showCreateTopicSheet = true
                                    } else {
                                        requestGuestLogin(GuestGateScenario.PUBLISH_TOPIC)
                                    }
                                },
                                modifier = Modifier.align(Alignment.BottomCenter)
                                    .then(measureNavigationDock)
                                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                            )
                        }
                        }
                    } else {
                        // 移动端布局（直板机竖屏 / 双折叠外屏：沉浸式全屏阅读或底部 5-Tab 理想型社区导航栏，自动避让左右挖孔与手势安全区）
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(palette.cardSurface)
                                .windowInsetsPadding(
                                    WindowInsets.systemBars
                                        .union(WindowInsets.displayCutout)
                                        .only(WindowInsetsSides.Horizontal)
                                )
                        ) {
                        if (feed.mobileShowingDetail && feed.activeTopicSummary != null) {
                            CommunityTopicReaderPane(
                                openTopicsBar = topicBar,
                                openTabs = activePositionStore, resumedTabView = resumedTabView,
                                onCloseTopic = closeSingleTopic,
                                pauseLiveUpdates = pauseLiveReplies,
                                onLivePosts = ::appendLiveReplies,
                                onTopicEdited = if (isAuthorized) ::refreshEditedTopic else null,
                                summary = feed.activeTopicSummary,
                                detail = feed.activeTopicDetail,
                                targetPostNumber = feed.activeTargetPostNumber,
                                resumedFromHistory = feed.activeResumedFromHistory,
                                targetPostFooter = feed.activeTargetFocusFooter,
                                targetFloorJumpNonce = feed.targetFloorJumpNonce,
                                isAuthorized = isAuthorized,
                                initialReplyDraft = overlays.pendingReplyDraft,
                                onConsumeReplyDraft = { overlays.pendingReplyDraft = null },
                                composerExitInterceptor = readerComposerExitInterceptor,
                                isLoading = feed.isLoadingDetail,
                                enableAnimations = enableAnimations,
                                showBackButton = true,
                                onBack = { if (!popTopicBackStack()) closeMobileTopicDetail() },
                                onRefresh = {
                                    val retryFloor = if (feed.activeTopicDetail?.loadError != null) feed.activeTargetPostNumber else null
                                    feed.activeTopicSummary?.let { openTopic(it, retryFloor, isManualRetry = true) }
                                },
                                onUnavailable = ::returnFromUnavailableTopic,
                                onDetailUpdated = ::syncUpdatedTopicDetail,
                                onInspectBadge = { overlays.inspectedBadge = it },
                                onInspectUser = { overlays.openUserCard(it) },
                                onSelectTag = { tag -> selectTagExternally(tag) },
                                onOpenWebUrl = { openSmartUrl(it, fromInReaderLink = true) },
                                onRequestLogin = ::showLoginOptions
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxSize()) {
                                Box(
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    when (feed.currentTab) {
                                        MainTab.HOME -> {
                                            CommunityHomeFeedPane(
                                                openTopicsBar = if (isWideLayout) null else topicBar,
                                                topics = displayedTopics,
                                                navigationDockHeight = navigationDockHeight,
                                                listState = feedListState,
                                                pinnedExpansion = homePinnedExpanded,
                                                selectedTopicId = null,
                                                selectedCategoryId = feed.selectedCategoryId,
                                                selectedTag = feed.selectedTag,
                                                currentSort = feed.currentSort,
                                                latestSubFilter = feed.latestSubFilter,
                                                onSelectLatestSubFilter = ::handleSelectLatestSubFilter,
                                                currentTopPeriod = feed.currentTopPeriod,
                                                searchQuery = feed.searchQuery,
                                                isLoading = feed.isLoadingTopics,
                                                isLoadingMore = feed.isLoadingMoreTopics,
                                                hasMoreTopics = feed.hasMoreTopics,
                                                loadMoreError = feed.loadMoreError,
                                                loadMoreErrorMessage = feed.loadMoreErrorMessage,
                                                loadMoreErrorIsChallenge429 = feed.loadMoreErrorIsChallenge429,
                                                errorMessage = feed.feedError,
                                                errorIsChallenge429 = feed.feedErrorIsChallenge429,
                                                refreshUpToDateNotice = feed.refreshUpToDateNotice,
                                                pendingNewCount = if (feed.currentSort == FeedSortFilter.LATEST && feed.latestSubFilter != LatestFeedSubFilter.ACTIVITY) 0 else pendingNewCount,
                                                pendingNewTopicsOnly = feed.currentSort == FeedSortFilter.LATEST &&
                                                    CommunityCustomization.preferences.pendingFeedNewTopicsOnly,
                                                customTopRangeConfig = feed.customTopRangeConfig,
                                                onApplyCustomTopRange = { cfg ->
                                                    feed.customTopRangeConfig = cfg
                                                    loadTopics(
                                                        sort = FeedSortFilter.TOP,
                                                        categoryId = feed.selectedCategoryId,
                                                        tag = feed.selectedTag,
                                                        topPeriod = TopPeriodFilter.CUSTOM,
                                                        customRangeOverride = cfg
                                                    )
                                                },
                                                enableAnimations = enableAnimations,
                                                fontScale = fontScale,
                                                isCompactFeed = isCompactFeed,
                                                defaultSearchExpanded = defaultSearchExpanded,
                                                isAuthorized = isAuthorized,
                                                currentUser = currentUser,
                                                unreadNotificationCount = messageBadgeCount,
                                                onRequestLogin = ::showLoginOptions,
                                                onSearchChange = { feed.searchQuery = it },
                                                onOpenGlobalSearch = ::openGlobalSearch,
                                                onOpenPinnedTopics = { overlays.showPinnedTopicsSheet = true },
                                                onOpenCreateTopic = {
                                                    if (isAuthorized) {
                                                        overlays.pendingNewTopicDraft = null
                                                        overlays.showCreateTopicSheet = true
                                                    } else {
                                                        requestGuestLogin(GuestGateScenario.PUBLISH_TOPIC)
                                                    }
                                                },
                                                onOpenNotifications = {
                                                    feed.currentTab = MainTab.MESSAGES
                                                },
                                                onToggleCompactMode = {
                                                    updateCompactFeedMode(!isCompactFeed)
                                                },
                                                onSelectCategory = { catId ->
                                                    selectCategoryWithGuestGuard(catId)
                                                },
                                                onSelectTag = { tag ->
                                                    LinDoDiagnosticLogger.recordBreadcrumb("UI", if (tag.isNullOrBlank()) "filter=tag:clear" else "filter=tag:set")
                                                    feed.selectedTag = tag
                                                    loadTopics(feed.currentSort, feed.selectedCategoryId, tag, feed.currentTopPeriod)
                                                },
                                                onSearchTags = { q ->
                                                    LinuxDoRepository.searchBrowseTags(q)
                                                },
                                                onSelectSort = ::handleSelectSort,
                                                onSelectTopPeriod = { period ->
                                                    if (period == TopPeriodFilter.CUSTOM && !isAuthorized) {
                                                        requestGuestLogin(
                                                            title = platformCopy("登录后使用自定义热榜区间", "Đăng nhập để dùng khoảng thời gian nổi bật tùy chỉnh"),
                                                            subtitle = platformCopy("自定义时间范围与排序热榜基于社区搜索接口，登录账号后即可使用。", "Bảng nổi bật theo khoảng thời gian và cách sắp xếp tùy chỉnh dựa trên API tìm kiếm của cộng đồng; đăng nhập là dùng được.")
                                                        )
                                                    } else {
                                                        feed.currentTopPeriod = period
                                                        if (period != TopPeriodFilter.CUSTOM || feed.customTopRangeConfig != null) {
                                                            loadTopics(FeedSortFilter.TOP, feed.selectedCategoryId, feed.selectedTag, period)
                                                        }
                                                    }
                                                },
                                                onApplyPendingNewTopics = { applyPendingNewTopics() },
                                                onRefresh = { loadTopics(feed.currentSort, feed.selectedCategoryId, feed.selectedTag, feed.currentTopPeriod, isManualRefresh = true) },
                                                onLoadMore = { loadNextPageTopics() },
                                                onClearLoadMoreError = { feed.loadMoreError = false },
                                                onOpenWebUrl = { openWebPage(it) },
                                                onOpenTopicById = { tid, title -> openTopicById(tid, title) },
                                                onSelectTopic = { openTopic(it, resumeTab = true) },
                                                onAvatarClick = { feed.currentTab = MainTab.PROFILE }
                                            )
                                        }

                                        MainTab.DISCOVER, MainTab.MESSAGES, MainTab.PROFILE -> {
                                            renderNonHomeTabContent(feed.currentTab, false)
                                        }
                                    }
                                }

                                GoogleM3NavigationBar(
                                    currentTab = feed.currentTab,
                                    unreadCount = messageBadgeCount,
                                    chatUnread = chatUnreadCount > 0,
                                    hasUpdate = AppUpdateManager.latestInfo?.hasUpdate == true,
                                    onSelectTab = ::switchMainTabSafely,
                                    onPublishClick = {
                                        if (isAuthorized) {
                                            overlays.pendingNewTopicDraft = null
                                            overlays.showCreateTopicSheet = true
                                        } else {
                                            requestGuestLogin(GuestGateScenario.PUBLISH_TOPIC)
                                        }
                                    },
                                    modifier = Modifier.align(Alignment.BottomCenter).then(measureNavigationDock)
                                )
                            }
                        }
                        }
                    }
                    }
                    val isRootImeVisible by rememberImeVisibleState()
                    if (showSessionNotices) {
                        sessionNotices(useWideLayout, maxWidth, navigationDockHeight)
                    } else if (canCheckUpdates && (isAuthorized || isGuestMode) &&
                        AppUpdateManager.hasPendingNotice && LocalWindowInfo.current.isWindowFocused &&
                        !isRootImeVisible &&
                        !hasOpenOverlay && !authCompleting && !SavedAccounts.busy &&
                        overlays.guestLoginPrompt == null && overlays.qrLoginSheetMode == null && overlays.pendingExternalLink == null &&
                        overlays.blockedExternalLinkNotice == null && (!feed.mobileShowingDetail || useWideLayout)
                    ) {
                        val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                        AppUpdateManager.latestInfo?.let { release ->
                            LindoAppUpdateNotice(
                                release,
                                Modifier.align(if (useWideLayout) Alignment.BottomEnd else Alignment.BottomCenter)
                                    .padding(horizontal = 12.dp)
                                    .padding(bottom = maxOf(navigationDockHeight, navInset) + 10.dp)
                            )
                        }
                    }
                    val floatingPrefs = CommunityCustomization.preferences
                    val floatingVisible = floatingPrefs.floatingRefreshButton &&
                        (isAuthorized || isGuestMode) &&
                        (feed.currentTab != MainTab.PROFILE || (!useWideLayout && feed.mobileShowingDetail)) &&
                        !isRootImeVisible &&
                        !hasOpenOverlay && !overlays.showAppIconPage && !authCompleting && !SavedAccounts.busy &&
                        overlays.guestLoginPrompt == null && overlays.qrLoginSheetMode == null && overlays.activeWebLoginUrl == null &&
                        overlays.pendingExternalLink == null && overlays.blockedExternalLinkNotice == null
                    if (floatingVisible) {
                        LinDoRootFloatingRefreshOverlay(
                            floatingRefreshOnRight = floatingPrefs.floatingRefreshOnRight,
                            floatingRefreshYRatio = floatingPrefs.floatingRefreshYRatio,
                            useWideLayout = useWideLayout,
                            mobileShowingDetail = feed.mobileShowingDetail,
                            currentTab = feed.currentTab,
                            isFeedPaneCollapsed = isFeedPaneCollapsed,
                            activeTopicSummary = feed.activeTopicSummary,
                            activeTopicDetail = feed.activeTopicDetail,
                            activeTargetPostNumber = feed.activeTargetPostNumber,
                            isLoadingDetail = feed.isLoadingDetail,
                            isLoadingDiscoverHot = feed.isLoadingDiscoverHot,
                            isLoadingMessagesScreen = feed.isLoadingMessagesScreen,
                            messagesScreenFailed = feed.messagesScreenFailed,
                            isLoadingTopics = feed.isLoadingTopics,
                            feedError = feed.feedError,
                            currentSort = feed.currentSort,
                            selectedCategoryId = feed.selectedCategoryId,
                            maxWidth = maxWidth,
                            maxHeight = maxHeight,
                            navigationDockHeight = navigationDockHeight,
                            onRefreshReader = { summary, retryFloor ->
                                openTopic(summary, retryFloor, isManualRetry = true)
                            },
                            onRefreshDiscover = ::refreshDiscoverHotTopics,
                            onRefreshMessages = { feed.messagesExternalRefreshNonce++ },
                            onRefreshHome = {
                                if (pendingNewCount > 0) {
                                    applyPendingNewTopics()
                                } else {
                                    scope.launch {
                                        runCatching { feedListState.animateScrollToItem(0) }
                                    }
                                    loadTopics(
                                        feed.currentSort,
                                        feed.selectedCategoryId,
                                        feed.selectedTag,
                                        feed.currentTopPeriod,
                                        isManualRefresh = true
                                    )
                                }
                            }
                        )
                    }
                }

                LinDoSecondaryBrowseSheets(
                    overlays = overlays,
                    appIcon = appIcon,
                    onApplyAppIcon = onApplyAppIcon,
                    searchOwner = searchOwner,
                    searchQuery = feed.searchQuery,
                    savedGlobalSearchState = savedGlobalSearchState,
                    onSaveGlobalSearchState = { savedGlobalSearchState = it },
                    listSession = listSession,
                    mobileDetailReturnSheet = feed.mobileDetailReturnSheet,
                    notificationCount = notificationCount,
                    fullUserProfile = fullUserProfile,
                    currentUser = currentUser,
                    onFullUserProfileChange = { fullUserProfile = it },
                    onLiveUnreadNotificationCountChange = { liveUnreadNotificationCount = it },
                    isWideLayout = isWideLayout,
                    wideSplitEnabled = feed.wideSplitEnabled,
                    isFeedPaneCollapsed = isFeedPaneCollapsed,
                    isReaderPaneCollapsed = isReaderPaneCollapsed,
                    onReaderPaneCollapseChange = { isReaderPaneCollapsed = it },
                    onReaderClosedChange = { readerClosed = it },
                    splitFraction = splitFraction,
                    knownTopics = if (feed.currentSort == FeedSortFilter.FOLLOW) emptyList() else topics,
                    isAuthorized = isAuthorized,
                    community = community,
                    onOpenTopicById = { tid, title, postNum, forceRefresh, returnSheet, focusFooter, categoryName ->
                        openTopicById(
                            topicId = tid,
                            fallbackTitle = title,
                            targetPostNumber = postNum,
                            forceRefresh = forceRefresh,
                            returnSheet = returnSheet,
                            focusPostFooter = focusFooter,
                            categoryName = categoryName.orEmpty()
                        )
                    },
                    onOpenTopic = { topic, returnSheet -> openTopic(topic, returnSheet = returnSheet) },
                    onSelectTagExternally = ::selectTagExternally,
                    onSyncUserProfile = { force -> syncUserProfile(force = force) },
                    onOpenWebPage = ::openWebPage,
                    onOpenSmartUrl = { url, returnSheet -> openSmartUrl(url, returnSheet = returnSheet) },
                    onOpenDiagnosticChat = ::openDiagnosticChat
                )
                LinDoDetailAndConfirmOverlays(
                    overlays = overlays,
                    themeStyle = themeStyle,
                    onUpdateThemeStyle = ::updateThemeStyle,
                    onOpenDiagnosticChat = ::openDiagnosticChat,
                    onOpenWebPage = ::openWebPage,
                    onOpenSmartUrl = { url, returnSheet -> openSmartUrl(url, returnSheet = returnSheet) },
                    selectedCategoryId = feed.selectedCategoryId,
                    currentSort = feed.currentSort,
                    onReloadTopics = { loadTopics(feed.currentSort, feed.selectedCategoryId) },
                    onOpenTopicById = { tid, title, postNum, returnSheet ->
                        openTopicById(tid, title, postNum, returnSheet = returnSheet)
                    },
                    topics = topics,
                    activeTopicSummary = feed.activeTopicSummary,
                    activeTopicDetail = feed.activeTopicDetail,
                    scope = scope,
                    onUpdateTopics = { topics = it },
                    onUpdateActiveSummary = { feed.activeTopicSummary = it },
                    onUpdateActiveDetail = { feed.activeTopicDetail = it },
                    listSession = listSession,
                    searchOwner = searchOwner,
                    mobileDetailReturnSheet = feed.mobileDetailReturnSheet,
                    fullUserProfile = fullUserProfile,
                    currentUser = currentUser,
                    isAuthorized = isAuthorized,
                    community = community,
                    guestReturn = guestReturn,
                    onRequestGuestLogin = { title, subtitle -> requestGuestLogin(title, subtitle) },
                    onSyncUserProfile = { force -> syncUserProfile(force = force) },
                    onTriggerPrimaryLogin = ::triggerPrimaryLogin,
                    onTriggerBrowserOneClickLogin = ::triggerBrowserOneClickLogin,
                    onOpenQrLoginInstead = ::openQrLoginInstead,
                    onOpenAccountManagement = ::openAccountManagement,
                    openTabCount = openTabs?.topics?.size ?: 0,
                    onPerformCloseAllTopics = ::performCloseAllTopics
                )
                LinDoAuthAndWebOverlays(
                    overlays = overlays,
                    authCompleting = authCompleting,
                    isAuthorized = isAuthorized,
                    wasAuthorized = wasAuthorized,
                    currentUser = currentUser,
                    fullUserProfile = fullUserProfile,
                    hasEmbeddedWebLogin = hasEmbeddedWebLogin,
                    verifyWaiters = verifyWaiters,
                    siteVerificationRestoreVersion = siteVerificationRestoreVersion,
                    onIncrementSiteVerificationRestoreVersion = { siteVerificationRestoreVersion++ },
                    onIncrementNetworkRestoreVersion = { networkRestoreVersion++ },
                    onIncrementAuthVersion = { authVersion++ },
                    onRequestGuestLogin = ::showLoginOptions,
                    onTriggerPrimaryLogin = ::triggerPrimaryLogin,
                    onTriggerBrowserOneClickLogin = ::triggerBrowserOneClickLogin,
                    onAddAccount = { browser -> addAccount(browser = browser) },
                    onSelectSavedAccount = ::selectSavedAccount,
                    onOpenQrLoginInstead = ::openQrLoginInstead,
                    onOpenEmbeddedPage = ::openEmbeddedPage,
                    onCloseWebPage = ::closeWebPage,
                    onFinishVerifyWaiters = ::finishVerifyWaiters,
                    onCheckPassedConnection = { explicitRetry -> checkPassedConnection(explicitRetry = explicitRetry) },
                    onLogoutConfirmed = {
                        wasAuthorized = false
                        lastAuthenticatedUsername = null
                        sessionExpiredBannerUser = null
                        UserApiKeyAuthManager.clearExpiredSessionNotice()
                        isGuestMode = false
                        GuestStartup.select(GuestChoice.WELCOME)
                        guestReturn.clear()
                        resetSessionUiState()
                        UserApiKeyAuthManager.logout()
                        feed.selectedCategoryId = null
                        feed.selectedTag = null
                        feed.currentSort = FeedSortFilter.LATEST
                        feed.currentTopPeriod = TopPeriodFilter.DAILY
                        feed.searchQuery = ""
                        topics = emptyList()
                        feed.discoverHotTopics = emptyList()
                        feed.activeTopicDetail = null
                        feed.activeTopicSummary = null
                        feed.activeTargetPostNumber = null
                        feed.mobileShowingDetail = false
                        feed.mobileDetailReturnSheet = null
                        collapseEmptyReaderPane()
                        feed.currentTab = MainTab.HOME
                    },
                    onGuestModeChange = { isGuestMode = it },
                    onClearActiveTopicAndReturnHome = {
                        feed.currentTab = MainTab.HOME
                        feed.mobileShowingDetail = false
                        feed.mobileDetailReturnSheet = null
                        feed.activeTopicSummary = null
                        feed.activeTopicDetail = null
                        feed.activeTargetPostNumber = null
                        collapseEmptyReaderPane()
                    },
                    hasActiveTopicOrGuest = (feed.activeTopicSummary != null || isGuestMode),
                    scope = scope,
                    community = community,
                    guestReturn = guestReturn,
                    onPostLoginRefresh = {
                        loadTopics(feed.currentSort, feed.selectedCategoryId, feed.selectedTag, feed.currentTopPeriod, isManualRefresh = true)
                        if (feed.currentTab == MainTab.PROFILE) syncUserProfile(force = true)
                    },
                    onPostLoginRetryActiveTopic = {
                        if ((isWideLayout || feed.mobileShowingDetail) && feed.activeTopicDetail?.loadError != null && feed.activeTopicSummary != null) {
                            openTopic(feed.activeTopicSummary!!, feed.activeTargetPostNumber, isManualRetry = true)
                        }
                    }
                )
            }
}

